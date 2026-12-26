package com.fracturedsmp.modules.spawn;

import com.fracturedsmp.core.teleport.TeleportService;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.modules.endgame.EndDimensionService;
import com.fracturedsmp.modules.factions.FactionService;
import com.fracturedsmp.modules.world.WorldTeleportService;
import com.fracturedsmp.modules.zones.ZoneService;
import com.fracturedsmp.storage.DatabaseManager;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.plugin.Plugin;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class SpawnService implements Listener {
    private final Plugin plugin;
    private final DatabaseManager db;
    private final TeleportService teleports;
    private final ZoneService zones;
    private FactionService factions;
    private EndDimensionService endDimension;
    private WorldTeleportService worldTeleports;
    private final Random random = new Random();

    private volatile Location spawnLocation;
    private final Map<UUID, Location> lastLocations = new ConcurrentHashMap<>();
    private final Map<UUID, Long> rtpCooldowns = new ConcurrentHashMap<>();

    public SpawnService(Plugin plugin, DatabaseManager db, TeleportService teleports, ZoneService zones) {
        this.plugin = plugin;
        this.db = db;
        this.teleports = teleports;
        this.zones = zones;
    }

    public void setFactions(FactionService factions) { this.factions = factions; }
    public void setTravelHelpers(EndDimensionService endDimension, WorldTeleportService worldTeleports) { this.endDimension = endDimension; this.worldTeleports = worldTeleports; }

    public void reload() {
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("SELECT world, x, y, z, yaw, pitch FROM server_spawn WHERE id = 1");
             ResultSet rs = ps.executeQuery()) {
            if (rs.next()) {
                World w = Bukkit.getWorld(rs.getString(1));
                if (w != null) {
                    this.spawnLocation = new Location(w, rs.getDouble(2), rs.getDouble(3), rs.getDouble(4), rs.getFloat(5), rs.getFloat(6));
                    return;
                }
            }
        } catch (SQLException ignored) {}
        if (!Bukkit.getWorlds().isEmpty()) {
            this.spawnLocation = Bukkit.getWorlds().getFirst().getSpawnLocation();
        }
    }

    public Location getSpawn() {
        if (spawnLocation != null && spawnLocation.getWorld() != null) return spawnLocation.clone();
        return Bukkit.getWorlds().isEmpty() ? null : Bukkit.getWorlds().getFirst().getSpawnLocation();
    }

    public boolean setSpawn(Location loc) {
        if (loc == null || loc.getWorld() == null) return false;
        String sql = db.isMysql()
                ? "INSERT INTO server_spawn (id, world, x, y, z, yaw, pitch) VALUES (1, ?, ?, ?, ?, ?, ?) ON DUPLICATE KEY UPDATE world=VALUES(world), x=VALUES(x), y=VALUES(y), z=VALUES(z), yaw=VALUES(yaw), pitch=VALUES(pitch)"
                : "INSERT INTO server_spawn (id, world, x, y, z, yaw, pitch) VALUES (1, ?, ?, ?, ?, ?, ?) ON CONFLICT(id) DO UPDATE SET world=excluded.world, x=excluded.x, y=excluded.y, z=excluded.z, yaw=excluded.yaw, pitch=excluded.pitch";
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, loc.getWorld().getName());
            ps.setDouble(2, loc.getX());
            ps.setDouble(3, loc.getY());
            ps.setDouble(4, loc.getZ());
            ps.setFloat(5, loc.getYaw());
            ps.setFloat(6, loc.getPitch());
            ps.executeUpdate();
            this.spawnLocation = loc.clone();
            loc.getWorld().setSpawnLocation(loc);
            return true;
        } catch (SQLException e) {
            return false;
        }
    }

    /** Generates a clean, symmetrical FracturedSMP Quartz/Deepslate Spawn Platform + Beacon + SafeZone/WarZone. */
    public void buildCustomSpawnPlatform(Player admin) {
        Location center = admin.getLocation().toBlockLocation();
        World w = center.getWorld();
        if (w == null) return;

        int cx = center.getBlockX();
        int cy = center.getBlockY() - 1;
        int cz = center.getBlockZ();
        int r = 10;

        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                double dist = Math.hypot(dx, dz);
                if (dist > r + 0.3) continue;

                // Clear 7 blocks of air above
                for (int dy = 1; dy <= 7; dy++) {
                    w.getBlockAt(cx + dx, cy + dy, cz + dz).setType(Material.AIR, false);
                }

                // Stylized floor layers
                Material floor;
                if (dist <= 1.5) floor = Material.SEA_LANTERN;
                else if (dist >= r - 0.8) floor = Material.POLISHED_DEEPSLATE;
                else if (Math.abs(dx) == 0 || Math.abs(dz) == 0) floor = Material.QUARTZ_PILLAR;
                else if ((dx + dz) % 2 == 0) floor = Material.POLISHED_BLACKSTONE_BRICKS;
                else floor = Material.SMOOTH_QUARTZ;

                w.getBlockAt(cx + dx, cy, cz + dz).setType(floor, false);
                w.getBlockAt(cx + dx, cy - 1, cz + dz).setType(Material.DEEPSLATE_BRICKS, false);

                // Glowing accent lanterns at cardinal points
                if (dist >= r - 1.2 && (Math.abs(dx) <= 1 || Math.abs(dz) <= 1)) {
                    w.getBlockAt(cx + dx, cy, cz + dz).setType(Material.SEA_LANTERN, false);
                }
            }
        }

        // Beacon pyramid underneath center
        for (int bx = -1; bx <= 1; bx++) {
            for (int bz = -1; bz <= 1; bz++) {
                w.getBlockAt(cx + bx, cy - 2, cz + bz).setType(Material.DIAMOND_BLOCK, false);
            }
        }
        w.getBlockAt(cx, cy - 1, cz).setType(Material.BEACON, false);
        w.getBlockAt(cx, cy, cz).setType(Material.CYAN_STAINED_GLASS, false);

        Location spawnPoint = new Location(w, cx + 0.5, cy + 1.0, cz + 0.5, 0f, 0f);
        setSpawn(spawnPoint);
        zones.saveZone("spawn", ZoneService.ZoneType.SAFEZONE, spawnPoint, 32.0);
        zones.saveZone("warzone", ZoneService.ZoneType.WARZONE, spawnPoint, 120.0);
        admin.teleport(spawnPoint);
        admin.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "<bold>✔ CUSTOM SPAWN BUILT!</bold> "
                + GuiTheme.MUTED + "Auto-created <green>SafeZone (32m)</green> & <red>WarZone (120m)</red> around spawn!"));
    }

    public void teleportToSpawn(Player player) {
        Location loc = getSpawn();
        if (loc == null) {
            player.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Spawn is not set yet. Ask an admin to run /setspawn."));
            return;
        }
        teleports.teleport(player, loc, "Spawn");
    }

    public void randomTeleport(Player player) {
        randomTeleport(player, null);
    }

    /** Multi-world safe /rtp [world] — works cleanly in Overworld, Nether (under bedrock roof), and The End! */
    public void randomTeleport(Player player, String requestedWorld) {
        if (!plugin.getConfig().getBoolean("rtp.enabled", true)) {
            player.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Random teleport is disabled."));
            return;
        }
        long cdSec = plugin.getConfig().getLong("rtp.cooldown-seconds", 60);
        long now = System.currentTimeMillis();
        long until = rtpCooldowns.getOrDefault(player.getUniqueId(), 0L);
        if (!player.hasPermission("fractured.staff.menu") && now < until) {
            player.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "RTP cooldown: <white>" + ((until - now + 999L) / 1000L) + "s" + GuiTheme.DANGER + " remaining."));
            return;
        }

        World w;
        if (requestedWorld != null && !requestedWorld.isBlank() && worldTeleports != null) {
            w = worldTeleports.resolveWorld(requestedWorld);
            if (w == null) {
                player.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "World '" + requestedWorld + "' not found for /rtp."));
                return;
            }
        } else {
            // If standing in Nether/End/Survival world, RTP there; if in a lobby/spawn world, RTP into default survival world!
            World cur = player.getWorld();
            String defWorld = plugin.getConfig().getString("rtp.world", "world");
            if (cur.getEnvironment() == World.Environment.NETHER || cur.getEnvironment() == World.Environment.THE_END
                    || cur.getName().equalsIgnoreCase(defWorld)) {
                w = cur;
            } else {
                w = Bukkit.getWorld(defWorld);
                if (w == null) w = cur;
            }
        }

        if (w.getEnvironment() == World.Environment.THE_END && endDimension != null && endDimension.isEndLocked()) {
            boolean allowed = player.hasPermission("fractured.end.bypass")
                    || (plugin.getConfig().getBoolean("end-dimension.allow-voidborn-home", true)
                        && factions != null && factions.isInClan(player.getUniqueId(), "voidborn"));
            if (!allowed) {
                player.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "🐉 The End is LOCKED! Opens in " + endDimension.formattedCountdown()));
                return;
            }
        }

        int minR = Math.max(100, plugin.getConfig().getInt("rtp.min-radius", 300));
        int maxR = Math.max(minR + 200, plugin.getConfig().getInt("rtp.max-radius", 4500));
        if (w.getEnvironment() == World.Environment.NETHER) {
            minR = Math.min(minR, 150);
            maxR = Math.min(maxR, 1500);
        } else if (w.getEnvironment() == World.Environment.THE_END) {
            minR = 800;
            maxR = Math.max(1200, Math.min(maxR, 3000));
        }

        Location origin = (getSpawn() != null && getSpawn().getWorld().equals(w)) ? getSpawn() : w.getSpawnLocation();
        Location found = null;
        for (int tries = 0; tries < 30; tries++) {
            double angle = random.nextDouble() * Math.PI * 2.0;
            double dist = minR + random.nextDouble() * (maxR - minR);
            int x = (int) Math.round(origin.getX() + Math.cos(angle) * dist);
            int z = (int) Math.round(origin.getZ() + Math.sin(angle) * dist);

            Location candidate = findSafeColumn(w, x, z);
            if (candidate == null) continue;
            if (zones.getZoneTypeAt(candidate) != ZoneService.ZoneType.WILDERNESS) continue;
            found = candidate;
            break;
        }

        if (found == null) {
            player.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Could not find a safe wilderness spot in " + w.getName() + " — try /rtp again!"));
            return;
        }
        String label = (worldTeleports != null ? worldTeleports.prettyWorldName(w) : w.getName())
                + " (" + found.getBlockX() + ", " + found.getBlockZ() + ")";
        if (teleports.teleport(player, found, label)) {
            rtpCooldowns.put(player.getUniqueId(), now + (cdSec * 1000L));
        }
    }

    private Location findSafeColumn(World w, int x, int z) {
        if (w.getEnvironment() == World.Environment.NETHER) {
            for (int y = 34; y <= 114; y++) {
                Block ground = w.getBlockAt(x, y, z);
                Block b1 = w.getBlockAt(x, y + 1, z);
                Block b2 = w.getBlockAt(x, y + 2, z);
                if (isSafeGround(ground.getType()) && b1.getType().isAir() && b2.getType().isAir()) {
                    return new Location(w, x + 0.5, y + 1.0, z + 0.5);
                }
            }
            return null;
        }
        int y = w.getHighestBlockYAt(x, z);
        if (w.getEnvironment() == World.Environment.THE_END && y < 45) return null;
        if (y <= w.getMinHeight() + 2) return null;
        Block ground = w.getBlockAt(x, y, z);
        if (!isSafeGround(ground.getType())) return null;
        return new Location(w, x + 0.5, y + 1.0, z + 0.5);
    }

    private static boolean isSafeGround(Material gm) {
        return gm.isSolid() && gm != Material.LAVA && gm != Material.WATER && gm != Material.FIRE
                && gm != Material.CACTUS && gm != Material.MAGMA_BLOCK && gm != Material.POWDER_SNOW && gm != Material.BEDROCK;
    }

    public void teleportBack(Player player) {
        if (!player.hasPermission("fractured.back") && !player.hasPermission("fractured.staff")) {
            player.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "/back requires Fractured+ rank or higher!"));
            return;
        }
        Location prev = lastLocations.get(player.getUniqueId());
        if (prev == null || prev.getWorld() == null) {
            player.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "No previous location saved."));
            return;
        }
        teleports.teleport(player, prev, "Previous Location");
    }

    @EventHandler
    public void onFirstJoin(PlayerJoinEvent event) {
        Player p = event.getPlayer();
        if (!p.hasPlayedBefore() && plugin.getConfig().getBoolean("spawn.teleport-first-join", true)) {
            Location loc = getSpawn();
            if (loc != null) {
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    if (!p.isOnline()) return;
                    p.teleport(loc);
                    String t = plugin.getConfig().getString("spawn.welcome-title", GuiTheme.PRIMARY + "<bold>FRACTURED SMP</bold>");
                    String s = plugin.getConfig().getString("spawn.welcome-subtitle", GuiTheme.MUTED + "Type <white>/hub</white> or <white>/rtp</white> to begin!");
                    p.showTitle(Title.title(GuiTheme.mm(t), GuiTheme.mm(s), Title.Times.times(Duration.ofMillis(300), Duration.ofSeconds(3), Duration.ofMillis(500))));
                }, 5L);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onRespawn(PlayerRespawnEvent event) {
        if (!event.isBedSpawn() && !event.isAnchorSpawn()) {
            if (factions != null && factions.isRespawnAtClanDimension()) {
                FactionService.FactionDef clan = factions.getPlayerFaction(event.getPlayer().getUniqueId());
                if (clan != null) {
                    Location dimSpawn = factions.resolveClanDimensionSpawn(clan);
                    if (dimSpawn != null) {
                        event.setRespawnLocation(dimSpawn);
                        return;
                    }
                }
            }
            if (plugin.getConfig().getBoolean("spawn.respawn-at-spawn-if-no-bed", true)) {
                Location loc = getSpawn();
                if (loc != null) event.setRespawnLocation(loc);
            }
        }
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        Player p = event.getEntity();
        Location loc = p.getLocation();
        lastLocations.put(p.getUniqueId(), loc.clone());
        p.sendMessage(GuiTheme.mm(GuiTheme.GOLD + "☠ Death Location: <white>" + loc.getWorld().getName()
                + " (" + loc.getBlockX() + ", " + loc.getBlockY() + ", " + loc.getBlockZ() + ")"));
    }

    @EventHandler(ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        if (event.getCause() == PlayerTeleportEvent.TeleportCause.PLUGIN || event.getCause() == PlayerTeleportEvent.TeleportCause.COMMAND) {
            lastLocations.put(event.getPlayer().getUniqueId(), event.getFrom().clone());
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onVoidFallInSafeZone(PlayerMoveEvent event) {
        int rescueY = plugin.getConfig().getInt("spawn.void-rescue-y", -60);
        if (event.getTo().getY() > rescueY) return;
        Player p = event.getPlayer();
        if (zones.getZoneTypeAt(p.getLocation()) == ZoneService.ZoneType.SAFEZONE) {
            Location loc = getSpawn();
            if (loc != null) {
                p.setFallDistance(0f);
                p.teleport(loc);
                p.sendActionBar(GuiTheme.mm(GuiTheme.ACCENT + "Rescued from the Void back to Spawn!"));
            }
        }
    }
}
