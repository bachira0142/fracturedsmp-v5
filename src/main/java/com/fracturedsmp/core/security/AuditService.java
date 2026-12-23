package com.fracturedsmp.core.security;

import com.fracturedsmp.storage.DatabaseManager;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

public final class AuditService {
    public record AuditEntry(long id, String actor, String category, String details, long createdAt) {}

    private final Plugin plugin;
    private final DatabaseManager db;

    public AuditService(Plugin plugin, DatabaseManager db) {
        this.plugin = plugin;
        this.db = db;
    }

    public void log(String actor, String category, String details) {
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try (Connection c = db.getConnection();
                 PreparedStatement ps = c.prepareStatement("INSERT INTO audit_logs (actor_name, category, details, created_at) VALUES (?, ?, ?, ?)")) {
                ps.setString(1, actor);
                ps.setString(2, category);
                ps.setString(3, details.length() > 250 ? details.substring(0, 250) : details);
                ps.setLong(4, System.currentTimeMillis());
                ps.executeUpdate();
            } catch (SQLException ignored) {}
        });
    }

    public List<AuditEntry> getRecent(int limit, int offset, String actorFilter) {
        List<AuditEntry> list = new ArrayList<>();
        String sql = (actorFilter == null || actorFilter.isBlank())
                ? "SELECT id, actor_name, category, details, created_at FROM audit_logs ORDER BY id DESC LIMIT ? OFFSET ?"
                : "SELECT id, actor_name, category, details, created_at FROM audit_logs WHERE LOWER(actor_name) = LOWER(?) ORDER BY id DESC LIMIT ? OFFSET ?";
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            if (actorFilter == null || actorFilter.isBlank()) {
                ps.setInt(1, limit);
                ps.setInt(2, offset);
            } else {
                ps.setString(1, actorFilter);
                ps.setInt(2, limit);
                ps.setInt(3, offset);
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(new AuditEntry(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getLong(5)));
                }
            }
        } catch (SQLException ignored) {}
        return list;
    }
}
