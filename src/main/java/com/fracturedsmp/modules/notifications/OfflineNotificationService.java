package com.fracturedsmp.modules.notifications;

import com.fracturedsmp.core.config.SoundProfile;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.storage.DatabaseManager;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.Plugin;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Queues notifications for offline players (Auction sales, filled Buy Orders, unread Team messages)
 * and delivers a crisp 3-line summary automatically when they log back in.
 */
public final class OfflineNotificationService implements Listener {
    private final Plugin plugin;
    private final DatabaseManager db;
    private final SoundProfile sounds;

    public OfflineNotificationService(Plugin plugin, DatabaseManager db, SoundProfile sounds) {
        this.plugin = plugin;
        this.db = db;
        this.sounds = sounds;
    }

    /** Queues a notification only if the target player is currently offline. */
    public void notifyIfOffline(UUID uuid, String miniMessageLine) {
        if (uuid == null || miniMessageLine == null || miniMessageLine.isBlank()) return;
        Player online = Bukkit.getPlayer(uuid);
        if (online != null && online.isOnline()) return;

        String safe = miniMessageLine.length() > 245 ? miniMessageLine.substring(0, 245) : miniMessageLine;
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try (Connection c = db.getConnection();
                 PreparedStatement ps = c.prepareStatement(
                         "INSERT INTO offline_notifications (uuid, message, created_at) VALUES (?, ?, ?)")) {
                ps.setString(1, uuid.toString());
                ps.setString(2, safe);
                ps.setLong(3, System.currentTimeMillis());
                ps.executeUpdate();
            } catch (SQLException ignored) {}
        });
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player p = event.getPlayer();
        UUID id = p.getUniqueId();
        Bukkit.getScheduler().runTaskLaterAsynchronously(plugin, () -> {
            List<String> pending = new ArrayList<>();
            try (Connection c = db.getConnection()) {
                try (PreparedStatement sel = c.prepareStatement(
                        "SELECT message FROM offline_notifications WHERE uuid = ? ORDER BY id DESC LIMIT 10")) {
                    sel.setString(1, id.toString());
                    try (ResultSet rs = sel.executeQuery()) {
                        while (rs.next()) pending.add(rs.getString(1));
                    }
                }
                if (pending.isEmpty()) return;
                try (PreparedStatement del = c.prepareStatement("DELETE FROM offline_notifications WHERE uuid = ?")) {
                    del.setString(1, id.toString());
                    del.executeUpdate();
                }
            } catch (SQLException ignored) {
                return;
            }

            Bukkit.getScheduler().runTask(plugin, () -> {
                if (!p.isOnline()) return;
                sounds.play(p, SoundProfile.Cue.SUCCESS);
                p.sendMessage(GuiTheme.mm(GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"));
                p.sendMessage(GuiTheme.mm(GuiTheme.PRIMARY + "<bold>📬 WHILE YOU WERE OFFLINE:</bold>"));
                int shown = Math.min(3, pending.size());
                for (int i = 0; i < shown; i++) {
                    p.sendMessage(GuiTheme.mm(" " + GuiTheme.ACCENT + "• " + pending.get(i)));
                }
                if (pending.size() > 3) {
                    p.sendMessage(GuiTheme.mm(" " + GuiTheme.MUTED + "(+" + (pending.size() - 3) + " more updates — check /mailbox!)"));
                }
                p.sendMessage(GuiTheme.mm(GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"));
            });
        }, 45L);
    }
}
