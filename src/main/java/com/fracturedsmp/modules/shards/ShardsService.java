package com.fracturedsmp.modules.shards;

import com.fracturedsmp.core.security.AuditService;
import com.fracturedsmp.storage.DatabaseManager;
import org.bukkit.plugin.Plugin;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Ledger-backed secondary Shards currency ported from FracturedSMP v3. */
public final class ShardsService {
    public record TopEntry(UUID uuid, String name, long shards) {}

    private final Plugin plugin;
    private final DatabaseManager db;
    private final AuditService audit;
    private final Map<UUID, Long> cache = new ConcurrentHashMap<>();
    private final Object lock = new Object();

    public ShardsService(Plugin plugin, DatabaseManager db, AuditService audit) {
        this.plugin = plugin;
        this.db = db;
        this.audit = audit;
    }

    public void ensureAccount(UUID uuid, String name) {
        long now = System.currentTimeMillis();
        String sql = db.isMysql()
                ? "INSERT INTO player_shards (uuid, name, shards, updated_at) VALUES (?, ?, 0, ?) ON DUPLICATE KEY UPDATE name=VALUES(name)"
                : "INSERT INTO player_shards (uuid, name, shards, updated_at) VALUES (?, ?, 0, ?) ON CONFLICT(uuid) DO UPDATE SET name=excluded.name";
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, uuid.toString());
            ps.setString(2, name != null ? name : "Unknown");
            ps.setLong(3, now);
            ps.executeUpdate();
        } catch (SQLException e) {
            plugin.getLogger().warning("Shards ensureAccount failed: " + e.getMessage());
        }
    }

    public long getShards(UUID uuid) {
        Long cached = cache.get(uuid);
        if (cached != null) return cached;
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("SELECT shards FROM player_shards WHERE uuid = ?")) {
            ps.setString(1, uuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                long bal = rs.next() ? rs.getLong(1) : 0L;
                cache.put(uuid, bal);
                return bal;
            }
        } catch (SQLException e) {
            return 0L;
        }
    }

    public boolean addShards(UUID uuid, String actorName, long amount, String reason) {
        if (amount <= 0) return false;
        synchronized (lock) {
            long current = getShards(uuid);
            long updated = Math.addExact(current, amount);
            if (!saveBalance(uuid, actorName, updated)) return false;
            logLedger(uuid, actorName, amount, reason);
            return true;
        }
    }

    public boolean takeShards(UUID uuid, String actorName, long amount, String reason) {
        if (amount <= 0) return false;
        synchronized (lock) {
            long current = getShards(uuid);
            if (current < amount) return false;
            long updated = current - amount;
            if (!saveBalance(uuid, actorName, updated)) return false;
            logLedger(uuid, actorName, -amount, reason);
            return true;
        }
    }

    public boolean setShards(UUID uuid, String targetName, long amount, String actorName) {
        if (amount < 0) return false;
        synchronized (lock) {
            long previous = getShards(uuid);
            if (!saveBalance(uuid, targetName, amount)) return false;
            logLedger(uuid, actorName, amount - previous, "admin:set");
            audit.log(actorName, "SHARDS_SET", "Set " + targetName + " shards to " + amount);
            return true;
        }
    }

    public String payShards(UUID fromUuid, String fromName, UUID toUuid, String toName, long amount) {
        if (amount <= 0) return "Amount must be a positive whole number.";
        if (fromUuid.equals(toUuid)) return "You cannot send shards to yourself.";
        synchronized (lock) {
            long senderBal = getShards(fromUuid);
            if (senderBal < amount) {
                return "Insufficient shards. You only have " + senderBal + " shards.";
            }
            long receiverBal = getShards(toUuid);
            if (!saveBalance(fromUuid, fromName, senderBal - amount)) return "Database error updating sender shards.";
            if (!saveBalance(toUuid, toName, receiverBal + amount)) {
                saveBalance(fromUuid, fromName, senderBal);
                return "Database error updating receiver shards.";
            }
            logLedger(fromUuid, fromName, -amount, "pay:to:" + toName);
            logLedger(toUuid, fromName, amount, "pay:from:" + fromName);
            return null;
        }
    }

    public List<TopEntry> getTop(int limit) {
        List<TopEntry> list = new ArrayList<>();
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement(
                     "SELECT uuid, name, shards FROM player_shards WHERE shards > 0 ORDER BY shards DESC LIMIT ?")) {
            ps.setInt(1, Math.max(1, limit));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(new TopEntry(
                            UUID.fromString(rs.getString("uuid")),
                            rs.getString("name") != null ? rs.getString("name") : "Unknown",
                            rs.getLong("shards")));
                }
            }
        } catch (SQLException ignored) {}
        return list;
    }

    public void invalidateCache() {
        cache.clear();
    }

    private boolean saveBalance(UUID uuid, String name, long shards) {
        long now = System.currentTimeMillis();
        String sql = db.isMysql()
                ? "INSERT INTO player_shards (uuid, name, shards, updated_at) VALUES (?, ?, ?, ?) ON DUPLICATE KEY UPDATE name=COALESCE(VALUES(name), name), shards=VALUES(shards), updated_at=VALUES(updated_at)"
                : "INSERT INTO player_shards (uuid, name, shards, updated_at) VALUES (?, ?, ?, ?) ON CONFLICT(uuid) DO UPDATE SET name=COALESCE(excluded.name, name), shards=excluded.shards, updated_at=excluded.updated_at";
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, uuid.toString());
            ps.setString(2, name != null ? name : "Unknown");
            ps.setLong(3, shards);
            ps.setLong(4, now);
            ps.executeUpdate();
            cache.put(uuid, shards);
            return true;
        } catch (SQLException e) {
            plugin.getLogger().warning("Shards saveBalance failed: " + e.getMessage());
            return false;
        }
    }

    private void logLedger(UUID uuid, String actorName, long delta, String reason) {
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement(
                     "INSERT INTO shards_ledger (uuid, actor_name, delta, reason, created_at) VALUES (?, ?, ?, ?, ?)")) {
            ps.setString(1, uuid.toString());
            ps.setString(2, actorName != null ? actorName : "SYSTEM");
            ps.setLong(3, delta);
            ps.setString(4, reason);
            ps.setLong(5, System.currentTimeMillis());
            ps.executeUpdate();
        } catch (SQLException ignored) {}
    }
}
