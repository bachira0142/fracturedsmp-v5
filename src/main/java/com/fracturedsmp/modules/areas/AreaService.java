package com.fracturedsmp.modules.areas;

import com.fracturedsmp.storage.DatabaseManager;
import org.bukkit.Location;
import org.bukkit.plugin.Plugin;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/** Persistent storage and lookup cache for v3 cuboid Lobby/World areas. */
public final class AreaService {
    private final Plugin plugin;
    private final DatabaseManager db;
    private final Map<String, Area> areas = new ConcurrentHashMap<>();

    public AreaService(Plugin plugin, DatabaseManager db) {
        this.plugin = plugin;
        this.db = db;
    }

    public void reload() {
        areas.clear();
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement(
                     "SELECT name, area_type, world, min_x, min_y, min_z, max_x, max_y, max_z, created_at FROM areas");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                String name = rs.getString("name");
                Area.Type type = Area.Type.fromString(rs.getString("area_type")).orElse(Area.Type.WORLD);
                Area area = new Area(
                        name, type, rs.getString("world"),
                        rs.getInt("min_x"), rs.getInt("min_y"), rs.getInt("min_z"),
                        rs.getInt("max_x"), rs.getInt("max_y"), rs.getInt("max_z"),
                        rs.getLong("created_at"));
                areas.put(name.toLowerCase(Locale.ROOT), area);
            }
        } catch (SQLException e) {
            plugin.getLogger().warning("Failed to load cuboid areas: " + e.getMessage());
        }
    }

    public boolean save(Area area) {
        String sql = db.isMysql()
                ? "INSERT INTO areas (name, area_type, world, min_x, min_y, min_z, max_x, max_y, max_z, created_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?) "
                  + "ON DUPLICATE KEY UPDATE area_type=VALUES(area_type), world=VALUES(world), min_x=VALUES(min_x), min_y=VALUES(min_y), min_z=VALUES(min_z), max_x=VALUES(max_x), max_y=VALUES(max_y), max_z=VALUES(max_z)"
                : "INSERT OR REPLACE INTO areas (name, area_type, world, min_x, min_y, min_z, max_x, max_y, max_z, created_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, area.name());
            ps.setString(2, area.type().id());
            ps.setString(3, area.world());
            ps.setInt(4, area.minX());
            ps.setInt(5, area.minY());
            ps.setInt(6, area.minZ());
            ps.setInt(7, area.maxX());
            ps.setInt(8, area.maxY());
            ps.setInt(9, area.maxZ());
            ps.setLong(10, area.createdAt());
            ps.executeUpdate();
            areas.put(area.name().toLowerCase(Locale.ROOT), area);
            return true;
        } catch (SQLException e) {
            plugin.getLogger().warning("Failed to save area " + area.name() + ": " + e.getMessage());
            return false;
        }
    }

    public boolean delete(String name) {
        String key = name.toLowerCase(Locale.ROOT);
        Area removed = areas.remove(key);
        if (removed == null) return false;
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("DELETE FROM areas WHERE LOWER(name) = ?")) {
            ps.setString(1, key);
            ps.executeUpdate();
            return true;
        } catch (SQLException e) {
            plugin.getLogger().warning("Failed to delete area " + name + ": " + e.getMessage());
            return false;
        }
    }

    public Optional<Area> find(String name) {
        if (name == null) return Optional.empty();
        return Optional.ofNullable(areas.get(name.toLowerCase(Locale.ROOT)));
    }

    /** Returns the highest-priority area at a location (LOBBY wins over WORLD if overlapping). */
    public Optional<Area> at(Location location) {
        if (location == null || location.getWorld() == null) return Optional.empty();
        Area worldMatch = null;
        for (Area area : areas.values()) {
            if (area.contains(location)) {
                if (area.type() == Area.Type.LOBBY) {
                    return Optional.of(area);
                }
                worldMatch = area;
            }
        }
        return Optional.ofNullable(worldMatch);
    }

    public Collection<Area> all() {
        List<Area> sorted = new ArrayList<>(areas.values());
        sorted.sort((a, b) -> a.name().compareToIgnoreCase(b.name()));
        return Collections.unmodifiableList(sorted);
    }
}
