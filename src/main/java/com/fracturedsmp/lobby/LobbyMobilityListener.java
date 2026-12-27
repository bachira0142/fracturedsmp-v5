package com.fracturedsmp.lobby;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerGameModeChangeEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerToggleFlightEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

/** Lobby mobility features: double jump, launch pads, speed boost, and /fly state management. */
public final class LobbyMobilityListener implements Listener {
    private final FracturedLobbyPlugin plugin;
    private final Set<UUID> flyingPlayers = ConcurrentHashMap.newKeySet();
    private final Map<UUID, Long> doubleJumpCooldowns = new ConcurrentHashMap<>();
    private final Map<UUID, Long> launchPadCooldowns = new ConcurrentHashMap<>();

    public LobbyMobilityListener(FracturedLobbyPlugin plugin) {
        this.plugin = plugin;
    }

    public boolean toggleFly(Player player) {
        UUID id = player.getUniqueId();
        boolean next = !flyingPlayers.contains(id);
        if (next) {
            flyingPlayers.add(id);
            player.setAllowFlight(true);
            player.setFlying(true);
        } else {
            flyingPlayers.remove(id);
            player.setFlying(false);
            if (isSurvivalLike(player)) {
                player.setAllowFlight(doubleJumpEnabled());
            }
        }
        return next;
    }

    public boolean isFlightToggled(Player player) {
        return player != null && flyingPlayers.contains(player.getUniqueId());
    }

    public void applyJoinEffects(Player player) {
        if (player == null || !player.isOnline()) return;
        if (plugin.getConfig().getBoolean("mobility.speed-boost.enabled", true)) {
            int amp = Math.max(0, Math.min(4, plugin.getConfig().getInt("mobility.speed-boost.amplifier", 0)));
            player.addPotionEffect(
                    new PotionEffect(PotionEffectType.SPEED, PotionEffect.INFINITE_DURATION, amp, true, false, false));
        }
        if (isSurvivalLike(player) && !flyingPlayers.contains(player.getUniqueId())) {
            player.setAllowFlight(doubleJumpEnabled());
        }
    }

    private boolean doubleJumpEnabled() {
        return plugin.getConfig().getBoolean("mobility.double-jump.enabled", true);
    }

    private static boolean isSurvivalLike(Player player) {
        GameMode gm = player.getGameMode();
        return gm == GameMode.ADVENTURE || gm == GameMode.SURVIVAL;
    }

    private static boolean isStandingOnSolid(Player player) {
        Location below = player.getLocation().clone().subtract(0.0, 0.15, 0.0);
        return below.getBlock().getType().isSolid();
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        applyJoinEffects(event.getPlayer());
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent event) {
        Player player = event.getPlayer();
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> applyJoinEffects(player), 1L);
    }

    @EventHandler
    public void onGameModeChange(PlayerGameModeChangeEvent event) {
        Player player = event.getPlayer();
        if (event.getNewGameMode() == GameMode.ADVENTURE || event.getNewGameMode() == GameMode.SURVIVAL) {
            plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
                if (player.isOnline()) {
                    player.setAllowFlight(flyingPlayers.contains(player.getUniqueId()) || doubleJumpEnabled());
                }
            }, 1L);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        flyingPlayers.remove(id);
        doubleJumpCooldowns.remove(id);
        launchPadCooldowns.remove(id);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onToggleFlight(PlayerToggleFlightEvent event) {
        Player player = event.getPlayer();
        if (!doubleJumpEnabled() || !isSurvivalLike(player) || flyingPlayers.contains(player.getUniqueId())) {
            return;
        }
        event.setCancelled(true);
        player.setAllowFlight(false);
        player.setFlying(false);

        long now = System.currentTimeMillis();
        long cd = Math.max(0L, plugin.getConfig().getLong("mobility.double-jump.cooldown-ms", 1500L));
        Long last = doubleJumpCooldowns.get(player.getUniqueId());
        if (cd > 0L && last != null && (now - last) < cd) {
            return;
        }
        doubleJumpCooldowns.put(player.getUniqueId(), now);

        double forward = plugin.getConfig().getDouble("mobility.double-jump.forward-power", 1.1);
        double upward = plugin.getConfig().getDouble("mobility.double-jump.upward-power", 0.75);
        Vector dir = player.getLocation().getDirection().setY(0);
        if (dir.lengthSquared() > 0.0001) {
            dir.normalize().multiply(forward);
        }
        dir.setY(upward);
        player.setVelocity(dir);
        player.playSound(player.getLocation(), Sound.ENTITY_ENDER_DRAGON_FLAP, 0.7f, 1.4f);
        player.getWorld().spawnParticle(Particle.CLOUD, player.getLocation(), 10, 0.3, 0.1, 0.3, 0.05);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        if (!doubleJumpEnabled()) return;
        Player player = event.getPlayer();
        if (!isSurvivalLike(player) || flyingPlayers.contains(player.getUniqueId()) || player.getAllowFlight()) {
            return;
        }
        if (isStandingOnSolid(player)) {
            player.setAllowFlight(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onLaunchPad(PlayerInteractEvent event) {
        if (event.getAction() != Action.PHYSICAL) return;
        if (!plugin.getConfig().getBoolean("mobility.launch-pads.enabled", true)) return;
        Block clicked = event.getClickedBlock();
        if (clicked == null) return;

        Material plate = Material.matchMaterial(
                plugin.getConfig().getString("mobility.launch-pads.plate-material", "LIGHT_WEIGHTED_PRESSURE_PLATE"));
        if (plate == null || clicked.getType() != plate) return;

        String baseName = plugin.getConfig().getString("mobility.launch-pads.base-block", "ANY").trim();
        if (!baseName.equalsIgnoreCase("ANY")) {
            Material baseMat = Material.matchMaterial(baseName);
            if (baseMat != null && clicked.getRelative(BlockFace.DOWN).getType() != baseMat) {
                return;
            }
        }

        Player player = event.getPlayer();
        long now = System.currentTimeMillis();
        long cd = Math.max(0L, plugin.getConfig().getLong("mobility.launch-pads.cooldown-ms", 800L));
        Long last = launchPadCooldowns.get(player.getUniqueId());
        if (cd > 0L && last != null && (now - last) < cd) {
            return;
        }
        launchPadCooldowns.put(player.getUniqueId(), now);

        double forward = plugin.getConfig().getDouble("mobility.launch-pads.forward-power", 1.65);
        double upward = plugin.getConfig().getDouble("mobility.launch-pads.upward-power", 0.95);
        Vector dir = player.getLocation().getDirection().setY(0);
        if (dir.lengthSquared() > 0.0001) {
            dir.normalize().multiply(forward);
        }
        dir.setY(upward);
        player.setVelocity(dir);
        player.playSound(player.getLocation(), Sound.ENTITY_FIREWORK_ROCKET_LAUNCH, 0.8f, 1.3f);
        player.getWorld().spawnParticle(Particle.FIREWORK, player.getLocation(), 12, 0.3, 0.1, 0.3, 0.05);
    }
}
