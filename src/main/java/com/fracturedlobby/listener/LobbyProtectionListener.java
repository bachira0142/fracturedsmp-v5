package com.fracturedlobby.listener;

import com.fracturedlobby.config.LobbyConfig;
import com.fracturedlobby.db.SmpDatabaseService;
import com.fracturedlobby.display.ScoreboardManager;
import com.fracturedlobby.display.TablistManager;
import com.fracturedlobby.hologram.HologramManager;
import com.fracturedlobby.hotbar.HotbarManager;
import com.fracturedlobby.npc.NpcHookManager;
import com.fracturedlobby.proxy.ProxyService;
import com.fracturedlobby.util.CooldownMap;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.player.PlayerGameModeChangeEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerToggleFlightEvent;
import org.bukkit.event.weather.WeatherChangeEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.Vector;

import java.util.UUID;

/**
 * Handles lobby protection, QoL, double-jump, player lifecycle, and hologram chunk syncing.
 */
public final class LobbyProtectionListener implements Listener {

    public static final String DOUBLE_JUMP_PERMISSION = "fracturedlobby.doublejump";

    private final Plugin plugin;
    private volatile LobbyConfig config;
    private final SmpDatabaseService databaseService;
    private final ProxyService proxyService;
    private final HologramManager hologramManager;
    private final NpcHookManager npcHookManager;
    private final HotbarManager hotbarManager;
    private final ScoreboardManager scoreboardManager;
    private final TablistManager tablistManager;

    private final CooldownMap doubleJumpCooldown = new CooldownMap();

    public LobbyProtectionListener(
        Plugin plugin,
        LobbyConfig config,
        SmpDatabaseService databaseService,
        ProxyService proxyService,
        HologramManager hologramManager,
        NpcHookManager npcHookManager,
        HotbarManager hotbarManager,
        ScoreboardManager scoreboardManager,
        TablistManager tablistManager
    ) {
        this.plugin = plugin;
        this.config = config;
        this.databaseService = databaseService;
        this.proxyService = proxyService;
        this.hologramManager = hologramManager;
        this.npcHookManager = npcHookManager;
        this.hotbarManager = hotbarManager;
        this.scoreboardManager = scoreboardManager;
        this.tablistManager = tablistManager;
    }

    public void reload(LobbyConfig newConfig) {
        this.config = newConfig;
        for (Player player : Bukkit.getOnlinePlayers()) {
            refreshFlightFlag(player, newConfig);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onJoin(PlayerJoinEvent event) {
        LobbyConfig cfg = this.config;
        Player player = event.getPlayer();

        if (cfg.isTeleportOnJoin()) {
            Location spawn = cfg.resolveSpawnLocation();
            if (spawn != null) {
                player.teleport(spawn);
            }
        }
        if (cfg.isAdventureModeOnJoin() && !player.hasPermission(HotbarManager.BUILD_PERMISSION)) {
            player.setGameMode(GameMode.ADVENTURE);
        }

        AttributeInstance maxHealth = player.getAttribute(Attribute.MAX_HEALTH);
        if (maxHealth != null) {
            player.setHealth(maxHealth.getValue());
        }
        player.setFoodLevel(20);
        player.setSaturation(20.0f);
        player.setFireTicks(0);
        player.setFallDistance(0.0f);

        hotbarManager.giveHotbarItems(player);
        hotbarManager.applyVisibilityOnJoin(player);
        scoreboardManager.setupPlayer(player);
        tablistManager.updatePlayer(player);
        refreshFlightFlag(player, cfg);

        // Fetch player's SMP stats asynchronously and refresh UI on the main thread
        databaseService.loadPlayerStatsAsync(player.getUniqueId(), player.getName())
            .thenAccept(stats -> Bukkit.getScheduler().runTask(plugin, () -> {
                if (player.isOnline()) {
                    scoreboardManager.updatePlayer(player);
                    tablistManager.updatePlayer(player);
                }
            }));

        // Poll proxy counts shortly after join so a fresh empty lobby populates quickly
        Bukkit.getScheduler().runTaskLater(plugin, proxyService::pollPlayerCounts, 20L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        databaseService.evictPlayer(uuid);
        proxyService.evictPlayer(uuid);
        npcHookManager.evictPlayer(uuid);
        hotbarManager.evictPlayer(uuid);
        scoreboardManager.evictPlayer(uuid);
        doubleJumpCooldown.clear(uuid);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onRespawn(PlayerRespawnEvent event) {
        LobbyConfig cfg = this.config;
        if (cfg.isTeleportOnRespawn()) {
            Location spawn = cfg.resolveSpawnLocation();
            if (spawn != null) {
                event.setRespawnLocation(spawn);
            }
        }
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            Player player = event.getPlayer();
            if (player.isOnline()) {
                hotbarManager.giveHotbarItems(player);
                refreshFlightFlag(player, cfg);
            }
        }, 1L);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onGameModeChange(PlayerGameModeChangeEvent event) {
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (event.getPlayer().isOnline()) {
                refreshFlightFlag(event.getPlayer(), config);
            }
        }, 1L);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        if (!event.hasChangedPosition()) {
            return;
        }
        LobbyConfig cfg = this.config;
        Player player = event.getPlayer();
        Location to = event.getTo();

        if (to.getY() < cfg.getVoidYThreshold()) {
            Location spawn = cfg.resolveSpawnLocation();
            if (spawn != null) {
                player.setFallDistance(0.0f);
                player.teleport(spawn);
                return;
            }
        }

        if (cfg.isDoubleJumpEnabled()
            && !isFreeFlightMode(player)
            && player.hasPermission(DOUBLE_JUMP_PERMISSION)
            && !player.getAllowFlight()
            && isGrounded(to)) {
            player.setAllowFlight(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onToggleFlight(PlayerToggleFlightEvent event) {
        LobbyConfig cfg = this.config;
        if (!cfg.isDoubleJumpEnabled()) {
            return;
        }
        Player player = event.getPlayer();
        if (isFreeFlightMode(player) || !player.hasPermission(DOUBLE_JUMP_PERMISSION)) {
            return;
        }
        event.setCancelled(true);
        player.setAllowFlight(false);
        player.setFlying(false);

        if (!doubleJumpCooldown.tryAcquire(player.getUniqueId(), cfg.getDoubleJumpCooldownMs())) {
            return;
        }

        Vector dir = player.getLocation().getDirection().setY(0.0);
        if (dir.lengthSquared() > 0.0001) {
            dir.normalize().multiply(cfg.getDoubleJumpVelocityForward());
        }
        dir.setY(cfg.getDoubleJumpVelocityY());
        player.setVelocity(dir);

        try {
            Sound sound = Sound.sound(
                Key.key(cfg.getDoubleJumpSound()),
                Sound.Source.PLAYER,
                cfg.getDoubleJumpSoundVolume(),
                cfg.getDoubleJumpSoundPitch()
            );
            player.playSound(sound);
        } catch (IllegalArgumentException ignored) {
        }

        if (cfg.getDoubleJumpParticleCount() > 0) {
            player.getWorld().spawnParticle(
                cfg.getDoubleJumpParticle(),
                player.getLocation().add(0.0, 0.15, 0.0),
                cfg.getDoubleJumpParticleCount(),
                0.35, 0.1, 0.35, 0.05
            );
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamageByEntity(EntityDamageByEntityEvent event) {
        if (config.isDisablePvp() && event.getEntity() instanceof Player victim) {
            if (!victim.hasPermission(HotbarManager.BUILD_PERMISSION)
                && (!(event.getDamager() instanceof Player attacker) || !attacker.hasPermission(HotbarManager.BUILD_PERMISSION))) {
                event.setCancelled(true);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        if (config.isDisableDamage() && event.getEntity() instanceof Player) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHunger(FoodLevelChangeEvent event) {
        if (config.isDisableHunger() && event.getEntity() instanceof Player player) {
            event.setCancelled(true);
            player.setFoodLevel(20);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        if (config.isDisableBlockBreak() && !event.getPlayer().hasPermission(HotbarManager.BUILD_PERMISSION)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) {
        if (config.isDisableBlockPlace() && !event.getPlayer().hasPermission(HotbarManager.BUILD_PERMISSION)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent event) {
        if (config.isDisableItemPickup() && event.getEntity() instanceof Player player && !player.hasPermission(HotbarManager.BUILD_PERMISSION)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPhysicalInteract(PlayerInteractEvent event) {
        if (config.isDisablePhysicalInteract()
            && event.getAction() == Action.PHYSICAL
            && !event.getPlayer().hasPermission(HotbarManager.BUILD_PERMISSION)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onWeatherChange(WeatherChangeEvent event) {
        if (config.isDisableWeather() && event.toWeatherState()) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onChunkLoad(ChunkLoadEvent event) {
        hologramManager.handleChunkLoad(event.getChunk());
    }

    private static void refreshFlightFlag(Player player, LobbyConfig cfg) {
        if (isFreeFlightMode(player)) {
            player.setAllowFlight(true);
            return;
        }
        player.setAllowFlight(cfg.isDoubleJumpEnabled() && player.hasPermission(DOUBLE_JUMP_PERMISSION));
    }

    private static boolean isFreeFlightMode(Player player) {
        GameMode gm = player.getGameMode();
        return gm == GameMode.CREATIVE || gm == GameMode.SPECTATOR;
    }

    private static boolean isGrounded(Location loc) {
        return loc.clone().subtract(0.0, 0.15, 0.0).getBlock().getType().isSolid();
    }
}
