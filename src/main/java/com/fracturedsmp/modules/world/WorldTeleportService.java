package com.fracturedsmp.modules.world;

import com.fracturedsmp.core.teleport.TeleportService;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.modules.endgame.EndDimensionService;
import com.fracturedsmp.modules.factions.FactionService;
import com.fracturedsmp.modules.spawn.SpawnService;
import com.fracturedsmp.storage.DatabaseManager;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.WorldType;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.generator.ChunkGenerator;
import org.bukkit.plugin.Plugin;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Built-in Multiverse-style World Teleportation & World Manager (/mvtp, /world, /worlds, /wtp):
 *  - Everyone can use /spawn, /world, /world <name>, /worlds, /mvtp <world>, and /rtp [world]
 *  - Supports friendly aliases (overworld, nether, end, spawn) AND any loaded Multiverse/Bukkit world
 *  - Safe arrival checks in Overworld, Nether (below ceiling), and The End (never drops in void!)
 *  - Respects End Lock (allowing VoidBorn clan & bypass), Combat Tag, and per-world custom spawns
 */
public final class WorldTeleportService {
    private final Plugin plugin;
    private final DatabaseManager db;
    private final TeleportService teleports;
    private final SpawnService spawn;
    private final FactionService factions;
    private final EndDimensionService endDimension;

    private final Map<String, Location> customWorldSpawns = new ConcurrentHashMap<>();

    public WorldTeleportService(
            Plugin plugin,
            DatabaseManager db,
            TeleportService teleports,
            SpawnService spawn,
            FactionService factions,
            EndDimensionService endDimension
    ) {
        this.plugin = plugin;
        this.db = db;
        this.teleports = teleports;
        this.spawn = spawn;
        this.factions = factions;
        this.endDimension = endDimension;
    }

    public void reload() {
        customWorldSpawns.clear();
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("SELECT world_name, x, y, z, yaw, pitch FROM world_spawns");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                String wName = rs.getString(1);
                World w = Bukkit.getWorld(wName);
                if (w != null) {
                    customWorldSpawns.put(wName.toLowerCase(Locale.ROOT),
                            new Location(w, rs.getDouble(2), rs.getDouble(3), rs.getDouble(4), rs.getFloat(5), rs.getFloat(6)));
                }
            }
        } catch (SQLException ignored) {}
    }

    public String getDefaultWorldName() {
        return plugin.getConfig().getString("world-tp.default-world", "world");
    }

    public boolean isEnabled() {
        return plugin.getConfig().getBoolean("world-tp.enabled", true);
    }

    public boolean isWorldBlocked(String worldName) {
        if (worldName == null) return false;
        for (String blocked : plugin.getConfig().getStringList("world-tp.blocked-worlds")) {
            if (blocked.equalsIgnoreCase(worldName)) return true;
        }
        return false;
    }

    /** Normalizes friendly aliases into canonical world tokens. */
    public static String normalizeWorldAlias(String raw, String defaultWorld) {
        if (raw == null || raw.isBlank()) return defaultWorld == null ? "world" : defaultWorld;
        String k = raw.trim().toLowerCase(Locale.ROOT);
        return switch (k) {
            case "overworld", "survival", "main", "smp", "normal" -> defaultWorld == null ? "world" : defaultWorld;
            case "nether", "hell" -> "world_nether";
            case "end", "the_end", "theend", "void" -> "world_the_end";
            case "spawn", "hub", "lobby" -> "__spawn__";
            default -> raw.trim();
        };
    }

    /** Resolves an alias or world name to a currently loaded Bukkit World. */
    public World resolveWorld(String raw) {
        String normalized = normalizeWorldAlias(raw, getDefaultWorldName());
        if ("__spawn__".equals(normalized)) {
            Location sp = spawn.getSpawn();
            return sp != null ? sp.getWorld() : (Bukkit.getWorlds().isEmpty() ? null : Bukkit.getWorlds().getFirst());
        }

        World exact = Bukkit.getWorld(normalized);
        if (exact != null) return exact;

        // Case-insensitive match across all loaded worlds (including Multiverse worlds!)
        for (World w : Bukkit.getWorlds()) {
            if (w.getName().equalsIgnoreCase(normalized)) return w;
        }

        // Environment fallback for nether / end / overworld if server uses custom world names
        if ("world_nether".equalsIgnoreCase(normalized)) {
            for (World w : Bukkit.getWorlds()) if (w.getEnvironment() == World.Environment.NETHER) return w;
        } else if ("world_the_end".equalsIgnoreCase(normalized)) {
            for (World w : Bukkit.getWorlds()) if (w.getEnvironment() == World.Environment.THE_END) return w;
        } else if (getDefaultWorldName().equalsIgnoreCase(normalized)) {
            for (World w : Bukkit.getWorlds()) if (w.getEnvironment() == World.Environment.NORMAL) return w;
        }
        return null;
    }

    public List<World> getAccessibleWorlds(Player viewer) {
        List<World> out = new ArrayList<>();
        boolean bypass = viewer == null || viewer.hasPermission("fractured.world.tp.bypass");
        for (World w : Bukkit.getWorlds()) {
            if (bypass || !isWorldBlocked(w.getName())) out.add(w);
        }
        return out;
    }

    public List<String> getTabSuggestions(Player viewer) {
        List<String> list = new ArrayList<>();
        list.add("spawn");
        list.add("overworld");
        list.add("nether");
        list.add("end");
        for (World w : getAccessibleWorlds(viewer)) {
            if (!list.contains(w.getName())) list.add(w.getName());
        }
        return list;
    }

    public String prettyWorldName(World w) {
        if (w == null) return "Unknown";
        return switch (w.getEnvironment()) {
            case NORMAL -> w.getName().equalsIgnoreCase("world") ? "Overworld" : w.getName();
            case NETHER -> w.getName().equalsIgnoreCase("world_nether") ? "The Nether" : w.getName();
            case THE_END -> w.getName().equalsIgnoreCase("world_the_end") ? "The End" : w.getName();
            default -> w.getName();
        };
    }

    public boolean saveWorldSpawn(Location loc) {
        if (loc == null || loc.getWorld() == null) return false;
        String wName = loc.getWorld().getName();
        String sql = db.isMysql()
                ? "INSERT INTO world_spawns (world_name, x, y, z, yaw, pitch) VALUES (?, ?, ?, ?, ?, ?) ON DUPLICATE KEY UPDATE x=VALUES(x), y=VALUES(y), z=VALUES(z), yaw=VALUES(yaw), pitch=VALUES(pitch)"
                : "INSERT INTO world_spawns (world_name, x, y, z, yaw, pitch) VALUES (?, ?, ?, ?, ?, ?) ON CONFLICT(world_name) DO UPDATE SET x=excluded.x, y=excluded.y, z=excluded.z, yaw=excluded.yaw, pitch=excluded.pitch";
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, wName);
            ps.setDouble(2, loc.getX());
            ps.setDouble(3, loc.getY());
            ps.setDouble(4, loc.getZ());
            ps.setFloat(5, loc.getYaw());
            ps.setFloat(6, loc.getPitch());
            ps.executeUpdate();
            customWorldSpawns.put(wName.toLowerCase(Locale.ROOT), loc.clone());
            loc.getWorld().setSpawnLocation(loc);
            return true;
        } catch (SQLException e) {
            return false;
        }
    }

    public Location resolveSafeWorldSpawn(World w) {
        if (w == null) return null;
        Location custom = customWorldSpawns.get(w.getName().toLowerCase(Locale.ROOT));
        if (custom != null && custom.getWorld() != null) return custom.clone();

        if (w.getEnvironment() == World.Environment.NETHER) {
            FactionService.FactionDef arcs = factions != null ? factions.getFaction("arcs") : null;
            if (arcs != null && w.getName().equalsIgnoreCase(arcs.dimensionWorld())) {
                Location clanSp = factions.resolveClanDimensionSpawn(arcs);
                if (clanSp != null) return clanSp;
            }
            return findSafeNetherCenter(w);
        }
        if (w.getEnvironment() == World.Environment.THE_END) {
            FactionService.FactionDef vb = factions != null ? factions.getFaction("voidborn") : null;
            if (vb != null && w.getName().equalsIgnoreCase(vb.dimensionWorld())) {
                Location clanSp = factions.resolveClanDimensionSpawn(vb);
                if (clanSp != null) return clanSp;
            }
            Location sp = w.getSpawnLocation();
            int y = w.getHighestBlockYAt(sp.getBlockX(), sp.getBlockZ());
            if (y > 40) return new Location(w, sp.getBlockX() + 0.5, y + 1.0, sp.getBlockZ() + 0.5);
            return new Location(w, 100.5, 50.0, 0.5);
        }

        Location sp = w.getSpawnLocation();
        int y = w.getHighestBlockYAt(sp.getBlockX(), sp.getBlockZ());
        return new Location(w, sp.getBlockX() + 0.5, Math.max(w.getMinHeight() + 2, y + 1.0), sp.getBlockZ() + 0.5, sp.getYaw(), sp.getPitch());
    }

    private Location findSafeNetherCenter(World nether) {
        for (int r = 0; r <= 24; r += 4) {
            for (int y = 40; y <= 105; y++) {
                Block floor = nether.getBlockAt(r, y, r);
                Block b1 = nether.getBlockAt(r, y + 1, r);
                Block b2 = nether.getBlockAt(r, y + 2, r);
                if (floor.getType().isSolid() && floor.getType() != Material.LAVA && floor.getType() != Material.MAGMA_BLOCK
                        && b1.getType().isAir() && b2.getType().isAir()) {
                    return new Location(nether, r + 0.5, y + 1.0, r + 0.5);
                }
            }
        }
        return nether.getSpawnLocation();
    }

    /** Teleports a player safely to a world by alias or name (returns error string or null on success). */
    public String teleportToWorld(Player target, String rawWorld, boolean instantAdmin) {
        if (!isEnabled() && !instantAdmin) return "World teleportation is currently disabled.";
        String normalized = normalizeWorldAlias(rawWorld, getDefaultWorldName());
        if ("__spawn__".equals(normalized)) {
            if (instantAdmin) {
                Location sp = spawn.getSpawn();
                if (sp != null) target.teleport(sp);
            } else {
                spawn.teleportToSpawn(target);
            }
            return null;
        }

        World world = resolveWorld(rawWorld);
        if (world == null) {
            return "World '" + rawWorld + "' not found! Available: " + String.join(", ", getAccessibleWorlds(target).stream().map(World::getName).toList());
        }
        if (!instantAdmin && !target.hasPermission("fractured.world.tp.bypass") && isWorldBlocked(world.getName())) {
            return "You cannot teleport directly to world '" + world.getName() + "'.";
        }
        if (!instantAdmin && world.getEnvironment() == World.Environment.THE_END && endDimension != null && endDimension.isEndLocked()) {
            boolean allowed = target.hasPermission("fractured.end.bypass")
                    || (plugin.getConfig().getBoolean("end-dimension.allow-voidborn-home", true)
                        && factions != null && factions.isInClan(target.getUniqueId(), "voidborn"));
            if (!allowed) {
                return "🐉 The End is LOCKED! Opens in " + endDimension.formattedCountdown() + " (VoidBorn Clan can access home).";
            }
        }

        Location dest = resolveSafeWorldSpawn(world);
        if (dest == null) return "Could not resolve a safe spawn in '" + world.getName() + "'.";

        String label = prettyWorldName(world);
        if (instantAdmin) {
            target.teleport(dest);
            target.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "🌍 Teleported to <white>" + label + GuiTheme.MUTED + " (" + world.getName() + ")."));
        } else {
            teleports.teleport(target, dest, label);
        }
        return null;
    }

    /** Creates or loads a world right inside FracturedSMP (Multiverse-style /world create & /world load!). */
    public String createOrLoadWorld(String rawName, String envArg) {
        if (rawName == null || !rawName.matches("[A-Za-z0-9_-]{2,32}")) {
            return "World name must be 2-32 letters, numbers, underscores, or hyphens.";
        }
        World existing = Bukkit.getWorld(rawName);
        if (existing != null) return "World '" + existing.getName() + "' is already loaded!";

        WorldCreator wc = new WorldCreator(rawName);
        String mode = envArg == null ? "NORMAL" : envArg.trim().toUpperCase(Locale.ROOT);
        switch (mode) {
            case "NETHER" -> wc.environment(World.Environment.NETHER);
            case "THE_END", "END" -> wc.environment(World.Environment.THE_END);
            case "FLAT" -> { wc.environment(World.Environment.NORMAL); wc.type(WorldType.FLAT); }
            case "VOID" -> {
                wc.environment(World.Environment.NORMAL);
                wc.generator(new ChunkGenerator() {});
            }
            default -> wc.environment(World.Environment.NORMAL);
        }
        World created = wc.createWorld();
        if (created == null) return "Failed to create/load world '" + rawName + "'.";
        if ("VOID".equals(mode)) {
            for (int dx = -2; dx <= 2; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    created.getBlockAt(dx, 63, dz).setType(Material.QUARTZ_BLOCK, false);
                }
            }
            saveWorldSpawn(new Location(created, 0.5, 64.0, 0.5));
        }
        return null;
    }
}
