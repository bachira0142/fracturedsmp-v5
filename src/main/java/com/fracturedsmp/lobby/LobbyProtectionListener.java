package com.fracturedsmp.lobby;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.weather.ThunderChangeEvent;
import org.bukkit.event.weather.WeatherChangeEvent;

/** Lightweight standalone Lobby protection: spawn TP, void rescue, weather lock, and anti-grief. */
public final class LobbyProtectionListener implements Listener {
    private final FracturedLobbyPlugin plugin;
    private final ProxyBridge proxy;

    public LobbyProtectionListener(FracturedLobbyPlugin plugin, ProxyBridge proxy) {
        this.plugin = plugin;
        this.proxy = proxy;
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
        if (!enabled()) return;
        Player player = event.getPlayer();
        if (plugin.getConfig().getBoolean("lobby.force-adventure-mode", true) && !bypass(player)) {
            player.setGameMode(GameMode.ADVENTURE);
        }
        player.setFoodLevel(20);
        if (plugin.getConfig().getBoolean("lobby.teleport-on-join", true)) {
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
        proxy.clearCooldown(event.getPlayer().getUniqueId());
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
