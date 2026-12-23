package com.fracturedsmp.modules.teleport;

import com.fracturedsmp.core.combat.CombatTagService;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.economy.EconomyService;
import com.fracturedsmp.economy.MoneyUtil;
import com.fracturedsmp.storage.DatabaseManager;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class PlayerWarpService {
    public static final class PlayerWarp {
        public final String name;
        public final UUID ownerUuid;
        public final String ownerName;
        public final String description;
        public final String world;
        public final double x, y, z;
        public final float yaw, pitch;
        public int visits;
        public final long createdAt;

        public PlayerWarp(String name, UUID ownerUuid, String ownerName, String description,
                          String world, double x, double y, double z, float yaw, float pitch, int visits, long createdAt) {
            this.name = name;
            this.ownerUuid = ownerUuid;
            this.ownerName = ownerName;
            this.description = description;
            this.world = world;
            this.x = x;
            this.y = y;
            this.z = z;
            this.yaw = yaw;
            this.pitch = pitch;
            this.visits = visits;
            this.createdAt = createdAt;
        }

        public Location toLocation() {
            World w = Bukkit.getWorld(world);
            return w == null ? null : new Location(w, x, y, z, yaw, pitch);
        }
    }

    private final Plugin plugin;
    private final DatabaseManager db;
    private final EconomyService economy;
    private final CombatTagService combat;
    private final Map<String, PlayerWarp> warps = new ConcurrentHashMap<>();

    public PlayerWarpService(Plugin plugin, DatabaseManager db, EconomyService economy, CombatTagService combat) {
        this.plugin = plugin;
        this.db = db;
        this.economy = economy;
        this.combat = combat;
    }

    public static boolean isValidName(String raw) {
        return raw != null && raw.matches("[A-Za-z0-9_-]{3,16}");
    }

    public void reload() {
        warps.clear();
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement(
                     "SELECT name, owner_uuid, owner_name, description, world, x, y, z, yaw, pitch, visits, created_at FROM player_warps");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                PlayerWarp pw = new PlayerWarp(
                        rs.getString(1).toLowerCase(Locale.ROOT),
                        UUID.fromString(rs.getString(2)),
                        rs.getString(3),
                        rs.getString(4),
                        rs.getString(5),
                        rs.getDouble(6), rs.getDouble(7), rs.getDouble(8),
                        rs.getFloat(9), rs.getFloat(10),
                        rs.getInt(11), rs.getLong(12)
                );
                warps.put(pw.name, pw);
            }
        } catch (SQLException ignored) {}
    }

    public List<PlayerWarp> listSortedByVisits() {
        List<PlayerWarp> list = new ArrayList<>(warps.values());
        list.sort(Comparator.comparingInt((PlayerWarp w) -> w.visits).reversed().thenComparing(w -> w.name));
        return list;
    }

    public PlayerWarp get(String rawName) {
        return rawName == null ? null : warps.get(rawName.toLowerCase(Locale.ROOT));
    }

    public String createWarp(Player owner, String rawName, String rawDesc) {
        if (!plugin.getConfig().getBoolean("player-warps.enabled", true)) return "Player Warps are currently disabled.";
        if (combat.isInCombat(owner.getUniqueId())) return "You cannot create a player warp while in combat.";
        if (!isValidName(rawName)) return "Warp name must be 3-16 letters, numbers, underscores, or hyphens.";

        String key = rawName.toLowerCase(Locale.ROOT);
        PlayerWarp existing = warps.get(key);
        if (existing != null && !existing.ownerUuid.equals(owner.getUniqueId()) && !owner.hasPermission("fractured.staff.menu")) {
            return "A player warp named '" + key + "' already exists!";
        }

        int maxWarps = Math.max(1, plugin.getConfig().getInt("player-warps.max-per-player", 3));
        long owned = warps.values().stream().filter(w -> w.ownerUuid.equals(owner.getUniqueId())).count();
        if (existing == null && owned >= maxWarps && !owner.hasPermission("fractured.staff.menu")) {
            return "You reached the limit of " + maxWarps + " player warps! Delete one with /pwarp delete <name>.";
        }

        Location loc = owner.getLocation();
        Material below = loc.clone().subtract(0, 1, 0).getBlock().getType();
        if (below.isAir() || below == Material.LAVA || below == Material.FIRE || below == Material.MAGMA_BLOCK) {
            return "Stand on solid, safe ground to create a Player Warp!";
        }

        long cost = existing == null ? Math.max(0L, MoneyUtil.parseCents(plugin.getConfig().getString("player-warps.create-cost", "10000.00"))) : 0L;
        if (cost > 0 && !economy.withdraw(owner.getUniqueId(), cost, "pwarp:create:" + key)) {
            return "You need " + MoneyUtil.format(economy.symbol(), cost) + " to create a public Player Warp.";
        }

        String desc = (rawDesc == null || rawDesc.isBlank()) ? "Community Shop & Hangout" : rawDesc.trim();
        if (desc.length() > 75) desc = desc.substring(0, 75);

        PlayerWarp pw = new PlayerWarp(
                key, owner.getUniqueId(), owner.getName(), desc,
                loc.getWorld().getName(), loc.getX(), loc.getY(), loc.getZ(), loc.getYaw(), loc.getPitch(),
                existing != null ? existing.visits : 0, System.currentTimeMillis()
        );
        warps.put(key, pw);
        saveAsync(pw);

        owner.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "✔ Public Player Warp <white>/pwarp " + key + GuiTheme.SUCCESS + " is now LIVE!"
                + (cost > 0 ? GuiTheme.MUTED + " (Fee: " + MoneyUtil.format(economy.symbol(), cost) + ")" : "")));
        return null;
    }

    public String deleteWarp(Player actor, String rawName) {
        String key = rawName.toLowerCase(Locale.ROOT);
        PlayerWarp pw = warps.get(key);
        if (pw == null) return "Player warp '" + rawName + "' not found.";
        if (!pw.ownerUuid.equals(actor.getUniqueId()) && !actor.hasPermission("fractured.staff.menu")) {
            return "You can only delete your own player warps.";
        }
        warps.remove(key);
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try (Connection c = db.getConnection();
                 PreparedStatement ps = c.prepareStatement("DELETE FROM player_warps WHERE name = ?")) {
                ps.setString(1, key);
                ps.executeUpdate();
            } catch (SQLException ignored) {}
        });
        actor.sendMessage(GuiTheme.mm(GuiTheme.GOLD + "Deleted player warp '" + key + "'."));
        return null;
    }

    public void recordVisit(PlayerWarp pw) {
        pw.visits++;
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try (Connection c = db.getConnection();
                 PreparedStatement ps = c.prepareStatement("UPDATE player_warps SET visits = visits + 1 WHERE name = ?")) {
                ps.setString(1, pw.name);
                ps.executeUpdate();
            } catch (SQLException ignored) {}
        });
    }

    private void saveAsync(PlayerWarp pw) {
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            String sql = db.isMysql()
                    ? "INSERT INTO player_warps (name, owner_uuid, owner_name, description, world, x, y, z, yaw, pitch, visits, created_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) ON DUPLICATE KEY UPDATE owner_name=VALUES(owner_name), description=VALUES(description), world=VALUES(world), x=VALUES(x), y=VALUES(y), z=VALUES(z), yaw=VALUES(yaw), pitch=VALUES(pitch)"
                    : "INSERT INTO player_warps (name, owner_uuid, owner_name, description, world, x, y, z, yaw, pitch, visits, created_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) ON CONFLICT(name) DO UPDATE SET owner_name=excluded.owner_name, description=excluded.description, world=excluded.world, x=excluded.x, y=excluded.y, z=excluded.z, yaw=excluded.yaw, pitch=excluded.pitch";
            try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
                ps.setString(1, pw.name);
                ps.setString(2, pw.ownerUuid.toString());
                ps.setString(3, pw.ownerName);
                ps.setString(4, pw.description);
                ps.setString(5, pw.world);
                ps.setDouble(6, pw.x);
                ps.setDouble(7, pw.y);
                ps.setDouble(8, pw.z);
                ps.setFloat(9, pw.yaw);
                ps.setFloat(10, pw.pitch);
                ps.setInt(11, pw.visits);
                ps.setLong(12, pw.createdAt);
                ps.executeUpdate();
            } catch (SQLException ignored) {}
        });
    }
}
