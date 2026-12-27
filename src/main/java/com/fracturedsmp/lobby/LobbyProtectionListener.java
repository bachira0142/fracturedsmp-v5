package com.fracturedsmp.lobby;

import com.fracturedsmp.lobby.LeaderboardService.PlayerSnapshot;
import com.fracturedsmp.lobby.LeaderboardService.RoleMeta;
import io.papermc.paper.event.player.AsyncChatEvent;
import java.time.Duration;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.configuration.file.FileConfiguration;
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
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.weather.ThunderChangeEvent;
import org.bukkit.event.weather.WeatherChangeEvent;
import org.bukkit.scheduler.BukkitTask;

/**
 * Standalone Lobby protection & polish: spawn TP, void rescue, weather & time lock, container
 * protection, anti-grief, welcome title, join/quit messages, and SMP-role-tagged lobby chat.
 */
public final class LobbyProtectionListener implements Listener {
    private final FracturedLobbyPlugin plugin;
    private final ProxyBridge proxy;
    private final LeaderboardService leaderboards;
    private BukkitTask timeLockTask;

    public LobbyProtectionListener(
            FracturedLobbyPlugin plugin, ProxyBridge proxy, LeaderboardService leaderboards) {
        this.plugin = plugin;
        this.proxy = proxy;
        this.leaderboards = leaderboards;
    }

    public void startTasks() {
        stopTasks();
        timeLockTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (!enabled() || !plugin.getConfig().getBoolean("lobby.lock-time", true)) {
                return;
            }
            long fixedTime = plugin.getConfig().getLong("lobby.fixed-time", 6000L);
            for (World world : Bukkit.getWorlds()) {
                if (Math.abs(world.getTime() - fixedTime) > 100L) {
                    world.setTime(fixedTime);
                }
                if (plugin.getConfig().getBoolean("lobby.lock-weather", true)) {
                    if (world.hasStorm()) world.setStorm(false);
                    if (world.isThundering()) world.setThundering(false);
                }
            }
        }, 20L, 100L);
    }

    public void stopTasks() {
        if (timeLockTask != null) {
            timeLockTask.cancel();
            timeLockTask = null;
        }
    }

    private boolean enabled() {
        return plugin.getConfig().getBoolean("lobby.protection-enabled", true);
    }

    private boolean bypass(Player player) {
        return player != null && player.hasPermission("fracturedlobby.build");
    }

    public Location spawnLocation() {
        FileConfiguration c = plugin.getConfig();
        String worldName = c.getString("lobby.spawn.world", "");
        World world = (worldName != null && !worldName.isBlank()) ? Bukkit.getWorld(worldName) : null;
        if (world == null && !Bukkit.getWorlds().isEmpty()) {
            return Bukkit.getWorlds().getFirst().getSpawnLocation();
        }
        if (world == null) {
            return null;
        }
        return new Location(
                world,
                c.getDouble("lobby.spawn.x", 0.5),
                c.getDouble("lobby.spawn.y", 65.0),
                c.getDouble("lobby.spawn.z", 0.5),
                (float) c.getDouble("lobby.spawn.yaw", 0.0),
                (float) c.getDouble("lobby.spawn.pitch", 0.0));
    }

    public void saveSpawn(Location loc) {
        if (loc == null || loc.getWorld() == null) return;
        FileConfiguration c = plugin.getConfig();
        c.set("lobby.spawn.world", loc.getWorld().getName());
        c.set("lobby.spawn.x", loc.getX());
        c.set("lobby.spawn.y", loc.getY());
        c.set("lobby.spawn.z", loc.getZ());
        c.set("lobby.spawn.yaw", (double) loc.getYaw());
        c.set("lobby.spawn.pitch", (double) loc.getPitch());
        plugin.saveConfig();
    }

    public boolean teleportToSpawn(Player player) {
        if (player == null || !player.isOnline()) return false;
        Location spawn = spawnLocation();
        if (spawn == null) return false;
        player.setFallDistance(0F);
        return player.teleport(spawn);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        FileConfiguration c = plugin.getConfig();

        PlayerSnapshot snap = leaderboards.playerStats(player.getUniqueId());
        RoleMeta roleMeta = LeaderboardService.roleMeta(snap == null ? "member" : snap.roleId());
        String rolePrefix = roleMeta.id().equals("member") ? "" : (roleMeta.prefix() + " ");

        String joinTpl = c.getString("lobby.join-message", "");
        if (joinTpl == null || joinTpl.isBlank()) {
            event.joinMessage(null);
        } else {
            event.joinMessage(TextUtil.parse(joinTpl
                    .replace("{player}", TextUtil.escape(player.getName()))
                    .replace("{role_prefix}", rolePrefix)));
        }

        if (c.getBoolean("lobby.welcome-title.enabled", true)) {
            Component title = TextUtil.parse(
                    c.getString("lobby.welcome-title.title", "<gradient:#3fe0d0:#7c5cff><bold>FRACTURED SMP</bold></gradient>"));
            Component subtitle = TextUtil.parse(
                    c.getString("lobby.welcome-title.subtitle", "<gray>Right-click the compass to play!"));
            player.showTitle(Title.title(
                    title,
                    subtitle,
                    Title.Times.times(Duration.ofMillis(300), Duration.ofMillis(2400), Duration.ofMillis(500))));
        }

        if (!enabled()) return;
        if (c.getBoolean("lobby.force-adventure-mode", true) && !bypass(player)) {
            player.setGameMode(GameMode.ADVENTURE);
        }
        player.setFoodLevel(20);
        player.setSaturation(20.0f);
        player.setFireTicks(0);
        if (c.getBoolean("lobby.teleport-on-join", true)) {
            Location spawn = spawnLocation();
            if (spawn != null) {
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    if (player.isOnline()) {
                        player.teleport(spawn);
                    }
                }, 1L);
            }
        }
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent event) {
        if (!enabled()) return;
        Location spawn = spawnLocation();
        if (spawn != null) {
            event.setRespawnLocation(spawn);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        proxy.clearCooldown(player.getUniqueId());
        String quitTpl = plugin.getConfig().getString("lobby.quit-message", "");
        if (quitTpl == null || quitTpl.isBlank()) {
            event.quitMessage(null);
        } else {
            event.quitMessage(TextUtil.parse(quitTpl.replace("{player}", TextUtil.escape(player.getName()))));
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        if (!plugin.getConfig().getBoolean("chat.enabled", true)) return;
        Player source = event.getPlayer();
        PlayerSnapshot snap = leaderboards.playerStats(source.getUniqueId());
        RoleMeta meta = LeaderboardService.roleMeta(snap == null ? "member" : snap.roleId());
        String rolePrefix = meta.id().equals("member") ? "" : (meta.prefix() + " ");
        String clanTag = (snap != null && !"None".equalsIgnoreCase(snap.clan()))
                ? ("<aqua>[" + TextUtil.escape(snap.clan()) + "]</aqua> ")
                : "";
        String format = plugin.getConfig().getString(
                "chat.format",
                "{clan_tag}{role_prefix}<{role_color}>{player}</{role_color}> <dark_gray>»</dark_gray> <white>{message}</white>");
        String escapedMsg = TextUtil.escape(TextUtil.plain(event.message()));
        Component rendered = TextUtil.parse(format
                .replace("{clan_tag}", clanTag)
                .replace("{role_prefix}", rolePrefix)
                .replace("{role_color}", meta.color())
                .replace("{player}", TextUtil.escape(source.getName()))
                .replace("{message}", escapedMsg));
        event.renderer((chatSource, displayName, message, viewer) -> rendered);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        if (!enabled()) return;
        if (event.getTo() == null) return;
        double voidY = plugin.getConfig().getDouble("lobby.void-rescue-y", 0.0);
        if (event.getTo().getY() < voidY) {
            teleportToSpawn(event.getPlayer());
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        if (!enabled() || !(event.getEntity() instanceof Player player)) return;
        if (event instanceof EntityDamageByEntityEvent
                && plugin.getConfig().getBoolean("lobby.disable-pvp", true)
                && !bypass(player)) {
            event.setCancelled(true);
            return;
        }
        if (plugin.getConfig().getBoolean("lobby.disable-damage", true)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHunger(FoodLevelChangeEvent event) {
        if (enabled() && plugin.getConfig().getBoolean("lobby.disable-hunger", true)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        if (enabled()
                && plugin.getConfig().getBoolean("lobby.protect-blocks", true)
                && !bypass(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        if (enabled()
                && plugin.getConfig().getBoolean("lobby.protect-blocks", true)
                && !bypass(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onContainerInteract(PlayerInteractEvent event) {
        if (!enabled() || !plugin.getConfig().getBoolean("lobby.protect-containers", true)) return;
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || bypass(event.getPlayer())) return;
        Block block = event.getClickedBlock();
        if (block == null) return;
        Material type = block.getType();
        if (type == Material.CHEST
                || type == Material.TRAPPED_CHEST
                || type == Material.BARREL
                || type == Material.ENDER_CHEST
                || type == Material.FURNACE
                || type == Material.BLAST_FURNACE
                || type == Material.SMOKER
                || type == Material.HOPPER
                || type == Material.DISPENSER
                || type == Material.DROPPER
                || type == Material.ANVIL
                || type == Material.CHIPPED_ANVIL
                || type == Material.DAMAGED_ANVIL
                || type == Material.CRAFTING_TABLE
                || type == Material.BREWING_STAND
                || type.name().endsWith("_TRAPDOOR")
                || type.name().endsWith("_FENCE_GATE")) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent event) {
        if (enabled()
                && plugin.getConfig().getBoolean("lobby.protect-item-drop", true)
                && !bypass(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent event) {
        if (enabled()
                && plugin.getConfig().getBoolean("lobby.protect-item-pickup", true)
                && event.getEntity() instanceof Player player
                && !bypass(player)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onWeatherChange(WeatherChangeEvent event) {
        if (enabled()
                && plugin.getConfig().getBoolean("lobby.lock-weather", true)
                && event.toWeatherState()) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onThunderChange(ThunderChangeEvent event) {
        if (enabled()
                && plugin.getConfig().getBoolean("lobby.lock-weather", true)
                && event.toThunderState()) {
            event.setCancelled(true);
        }
    }
}
