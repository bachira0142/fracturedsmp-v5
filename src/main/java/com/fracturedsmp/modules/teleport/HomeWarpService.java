package com.fracturedsmp.modules.teleport;

import com.fracturedsmp.storage.DatabaseManager;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.plugin.Plugin;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class HomeWarpService {
    public record WarpEntry(String name, Location location, long costCents) {}

    private final Plugin plugin;
    private final DatabaseManager db;

    public HomeWarpService(Plugin plugin, DatabaseManager db) {
        this.plugin = plugin;
        this.db = db;
    }

    public Map<String, Location> getHomes(UUID uuid) {
        Map<String, Location> map = new LinkedHashMap<>();
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("SELECT home_name, world, x, y, z, yaw, pitch FROM player_homes WHERE uuid = ? ORDER BY home_name ASC")) {
            ps.setString(1, uuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    World w = Bukkit.getWorld(rs.getString(2));
                    if (w != null) {
                        map.put(rs.getString(1), new Location(w, rs.getDouble(3), rs.getDouble(4), rs.getDouble(5), rs.getFloat(6), rs.getFloat(7)));
                    }
                }
            }
        } catch (SQLException ignored) {}
        return map;
    }

    public String setHome(UUID uuid, String name, Location loc, int maxHomes) {
        if (!name.matches("[A-Za-z0-9_]{1,20}")) return "Home name must be 1-20 alphanumeric characters.";
        Map<String, Location> existing = getHomes(uuid);
        String key = name.toLowerCase();
        if (!existing.containsKey(key) && existing.size() >= maxHomes) {
            return "You reached your home limit (" + maxHomes + ").";
        }
        String sql = db.isMysql()
                ? "INSERT INTO player_homes (uuid, home_name, world, x, y, z, yaw, pitch) VALUES (?, ?, ?, ?, ?, ?, ?, ?) ON DUPLICATE KEY UPDATE world=VALUES(world), x=VALUES(x), y=VALUES(y), z=VALUES(z), yaw=VALUES(yaw), pitch=VALUES(pitch)"
                : "INSERT INTO player_homes (uuid, home_name, world, x, y, z, yaw, pitch) VALUES (?, ?, ?, ?, ?, ?, ?, ?) ON CONFLICT(uuid, home_name) DO UPDATE SET world=excluded.world, x=excluded.x, y=excluded.y, z=excluded.z, yaw=excluded.yaw, pitch=excluded.pitch";
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, uuid.toString());
            ps.setString(2, key);
            ps.setString(3, loc.getWorld().getName());
            ps.setDouble(4, loc.getX());
            ps.setDouble(5, loc.getY());
            ps.setDouble(6, loc.getZ());
            ps.setFloat(7, loc.getYaw());
            ps.setFloat(8, loc.getPitch());
            ps.executeUpdate();
            return null;
        } catch (SQLException e) {
            return "Database error: " + e.getMessage();
        }
    }

    public boolean deleteHome(UUID uuid, String name) {
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("DELETE FROM player_homes WHERE uuid = ? AND home_name = ?")) {
            ps.setString(1, uuid.toString());
            ps.setString(2, name.toLowerCase());
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            return false;
        }
    }

    public List<WarpEntry> getWarps() {
        List<WarpEntry> list = new ArrayList<>();
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("SELECT warp_name, world, x, y, z, yaw, pitch, cost_cents FROM server_warps ORDER BY warp_name ASC");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                World w = Bukkit.getWorld(rs.getString(2));
                if (w != null) {
                    list.add(new WarpEntry(rs.getString(1), new Location(w, rs.getDouble(3), rs.getDouble(4), rs.getDouble(5), rs.getFloat(6), rs.getFloat(7)), rs.getLong(8)));
                }
            }
        } catch (SQLException ignored) {}
        return list;
    }

    public WarpEntry getWarp(String name) {
        for (WarpEntry w : getWarps()) {
            if (w.name().equalsIgnoreCase(name)) return w;
        }
        return null;
    }

    public String setWarp(String name, Location loc, long costCents) {
        if (!name.matches("[A-Za-z0-9_]{1,20}")) return "Warp name must be 1-20 alphanumeric characters.";
        String sql = db.isMysql()
                ? "INSERT INTO server_warps (warp_name, world, x, y, z, yaw, pitch, cost_cents) VALUES (?, ?, ?, ?, ?, ?, ?, ?) ON DUPLICATE KEY UPDATE world=VALUES(world), x=VALUES(x), y=VALUES(y), z=VALUES(z), yaw=VALUES(yaw), pitch=VALUES(pitch), cost_cents=VALUES(cost_cents)"
                : "INSERT INTO server_warps (warp_name, world, x, y, z, yaw, pitch, cost_cents) VALUES (?, ?, ?, ?, ?, ?, ?, ?) ON CONFLICT(warp_name) DO UPDATE SET world=excluded.world, x=excluded.x, y=excluded.y, z=excluded.z, yaw=excluded.yaw, pitch=excluded.pitch, cost_cents=excluded.cost_cents";
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, name.toLowerCase());
            ps.setString(2, loc.getWorld().getName());
            ps.setDouble(3, loc.getX());
            ps.setDouble(4, loc.getY());
            ps.setDouble(5, loc.getZ());
            ps.setFloat(6, loc.getYaw());
            ps.setFloat(7, loc.getPitch());
            ps.setLong(8, Math.max(0L, costCents));
            ps.executeUpdate();
            return null;
        } catch (SQLException e) {
            return "Database error: " + e.getMessage();
        }
    }

    public boolean deleteWarp(String name) {
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("DELETE FROM server_warps WHERE warp_name = ?")) {
            ps.setString(1, name.toLowerCase());
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            return false;
        }
    }
}
