package com.fracturedsmp.modules.analytics;

import com.fracturedsmp.storage.DatabaseManager;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class RetentionService implements Listener {
    public record RetentionReport(
            int totalUnique,
            int active24h,
            int active7d,
            int d3Eligible,
            int d3Returned,
            int d7Eligible,
            int d7Returned,
            long avgPlaytimeSec
    ) {}

    private static final long DAY_MS = 86_400_000L;

    private final Plugin plugin;
    private final DatabaseManager db;
    private final Map<UUID, Long> sessionStart = new ConcurrentHashMap<>();

    public RetentionService(Plugin plugin, DatabaseManager db) {
        this.plugin = plugin;
        this.db = db;
    }

    public void shutdown() {
        long now = System.currentTimeMillis();
        for (Map.Entry<UUID, Long> e : sessionStart.entrySet()) {
            long sec = Math.max(0L, (now - e.getValue()) / 1000L);
            addPlaytimeSync(e.getKey(), sec);
        }
        sessionStart.clear();
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player p = event.getPlayer();
        UUID id = p.getUniqueId();
        String name = p.getName();
        long now = System.currentTimeMillis();
        sessionStart.put(id, now);

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try (Connection c = db.getConnection()) {
                long firstJoin = -1L;
                boolean d3 = false;
                boolean d7 = false;
                try (PreparedStatement sel = c.prepareStatement("SELECT first_join, returned_d3, returned_d7 FROM player_retention WHERE uuid = ?")) {
                    sel.setString(1, id.toString());
                    try (ResultSet rs = sel.executeQuery()) {
                        if (rs.next()) {
                            firstJoin = rs.getLong(1);
                            d3 = rs.getBoolean(2);
                            d7 = rs.getBoolean(3);
                        }
                    }
                }
                if (firstJoin < 0L) {
                    try (PreparedStatement ins = c.prepareStatement(
                            "INSERT INTO player_retention (uuid, player_name, first_join, last_join, total_playtime_sec, returned_d3, returned_d7) VALUES (?, ?, ?, ?, 0, 0, 0)")) {
                        ins.setString(1, id.toString());
                        ins.setString(2, name);
                        ins.setLong(3, now);
                        ins.setLong(4, now);
                        ins.executeUpdate();
                    }
                } else {
                    long ageMs = now - firstJoin;
                    boolean newD3 = d3 || ageMs >= (2L * DAY_MS);
                    boolean newD7 = d7 || ageMs >= (6L * DAY_MS);
                    try (PreparedStatement upd = c.prepareStatement(
                            "UPDATE player_retention SET player_name = ?, last_join = ?, returned_d3 = ?, returned_d7 = ? WHERE uuid = ?")) {
                        upd.setString(1, name);
                        upd.setLong(2, now);
                        upd.setBoolean(3, newD3);
                        upd.setBoolean(4, newD7);
                        upd.setString(5, id.toString());
                        upd.executeUpdate();
                    }
                }
            } catch (SQLException ignored) {}
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        Long start = sessionStart.remove(id);
        if (start == null) return;
        long sec = Math.max(0L, (System.currentTimeMillis() - start) / 1000L);
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> addPlaytimeSync(id, sec));
    }

    private void addPlaytimeSync(UUID id, long deltaSec) {
        if (deltaSec <= 0L) return;
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("UPDATE player_retention SET total_playtime_sec = total_playtime_sec + ? WHERE uuid = ?")) {
            ps.setLong(1, deltaSec);
            ps.setString(2, id.toString());
            ps.executeUpdate();
        } catch (SQLException ignored) {}
    }

    public RetentionReport computeReport() {
        long now = System.currentTimeMillis();
        int total = 0, a24 = 0, a7d = 0, d3Elig = 0, d3Ret = 0, d7Elig = 0, d7Ret = 0;
        long totalPlay = 0L;
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("SELECT first_join, last_join, total_playtime_sec, returned_d3, returned_d7 FROM player_retention");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                total++;
                long first = rs.getLong(1);
                long last = rs.getLong(2);
                totalPlay += rs.getLong(3);
                boolean r3 = rs.getBoolean(4);
                boolean r7 = rs.getBoolean(5);
                if (now - last <= DAY_MS) a24++;
                if (now - last <= 7L * DAY_MS) a7d++;
                if (now - first >= 2L * DAY_MS) { d3Elig++; if (r3) d3Ret++; }
                if (now - first >= 6L * DAY_MS) { d7Elig++; if (r7) d7Ret++; }
            }
        } catch (SQLException ignored) {}
        return new RetentionReport(total, a24, a7d, d3Elig, d3Ret, d7Elig, d7Ret, total == 0 ? 0L : totalPlay / total);
    }
}
