package com.fracturedsmp.core.security;

import com.fracturedsmp.core.integrations.DiscordBridge;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.storage.DatabaseManager;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class ModerationService {
    public record MuteEntry(UUID uuid, String playerName, String reason, long expiresAt, String staffName) {
        public boolean isActive() {
            return expiresAt == 0L || System.currentTimeMillis() < expiresAt;
        }
        public long remainingSeconds() {
            if (expiresAt == 0L) return Long.MAX_VALUE;
            return Math.max(0L, (expiresAt - System.currentTimeMillis()) / 1000L);
        }
    }

    private final Plugin plugin;
    private final DatabaseManager db;
    private final AuditService audit;
    private final DiscordBridge discord;
    private final Map<UUID, MuteEntry> muteCache = new ConcurrentHashMap<>();

    public ModerationService(Plugin plugin, DatabaseManager db, AuditService audit, DiscordBridge discord) {
        this.plugin = plugin;
        this.db = db;
        this.audit = audit;
        this.discord = discord;
    }

    public void reload() {
        muteCache.clear();
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("SELECT uuid, player_name, reason, expires_at, staff_name FROM player_mutes");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                MuteEntry m = new MuteEntry(UUID.fromString(rs.getString(1)), rs.getString(2), rs.getString(3), rs.getLong(4), rs.getString(5));
                if (m.isActive()) muteCache.put(m.uuid(), m);
            }
        } catch (SQLException ignored) {}
    }

    public MuteEntry getActiveMute(UUID uuid) {
        MuteEntry m = muteCache.get(uuid);
        if (m == null) return null;
        if (!m.isActive()) {
            unmute(uuid, "System");
            return null;
        }
        return m;
    }

    public void mute(Player target, Duration duration, String reason, String staffName) {
        long exp = duration == null ? 0L : System.currentTimeMillis() + duration.toMillis();
        MuteEntry entry = new MuteEntry(target.getUniqueId(), target.getName(), reason, exp, staffName);
        muteCache.put(target.getUniqueId(), entry);
        String durStr = duration == null ? "Permanent" : formatDuration(duration.toSeconds());

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            String sql = db.isMysql()
                    ? "INSERT INTO player_mutes (uuid, player_name, reason, expires_at, staff_name) VALUES (?, ?, ?, ?, ?) ON DUPLICATE KEY UPDATE reason=VALUES(reason), expires_at=VALUES(expires_at), staff_name=VALUES(staff_name)"
                    : "INSERT INTO player_mutes (uuid, player_name, reason, expires_at, staff_name) VALUES (?, ?, ?, ?, ?) ON CONFLICT(uuid) DO UPDATE SET reason=excluded.reason, expires_at=excluded.expires_at, staff_name=excluded.staff_name";
            try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
                ps.setString(1, entry.uuid().toString());
                ps.setString(2, entry.playerName());
                ps.setString(3, entry.reason());
                ps.setLong(4, entry.expiresAt());
                ps.setString(5, entry.staffName());
                ps.executeUpdate();
            } catch (SQLException ignored) {}
        });

        audit.log(staffName, "MUTE", target.getName() + " (" + durStr + "): " + reason);
        if (discord != null) {
            discord.sendEmbed(DiscordBridge.Channel.STAFF, "🔇 Player Muted",
                    "**" + target.getName() + "** muted for **" + durStr + "** by **" + staffName + "**\nReason: " + reason, 16753920);
        }
        target.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "<bold>🔇 YOU WERE MUTED!</bold> "
                + GuiTheme.MUTED + "Duration: <white>" + durStr + GuiTheme.MUTED + " | Reason: <white>" + reason));
    }

    public void unmute(UUID uuid, String staffName) {
        MuteEntry removed = muteCache.remove(uuid);
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try (Connection c = db.getConnection();
                 PreparedStatement ps = c.prepareStatement("DELETE FROM player_mutes WHERE uuid = ?")) {
                ps.setString(1, uuid.toString());
                ps.executeUpdate();
            } catch (SQLException ignored) {}
        });
        if (removed != null) {
            audit.log(staffName, "UNMUTE", removed.playerName());
            Player online = Bukkit.getPlayer(uuid);
            if (online != null && online.isOnline()) {
                online.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "🔊 You have been unmuted."));
            }
        }
    }

    public void quickBan(Player target, Duration duration, String reason, String staffName) {
        String durStr = duration == null ? "Permanent" : formatDuration(duration.toSeconds());
        audit.log(staffName, "BAN", target.getName() + " (" + durStr + "): " + reason);
        if (discord != null) {
            discord.sendEmbed(DiscordBridge.Channel.STAFF, "🔨 Player Banned",
                    "**" + target.getName() + "** banned for **" + durStr + "** by **" + staffName + "**\nReason: " + reason, 15158332);
        }
        Bukkit.broadcast(GuiTheme.mm(GuiTheme.DANGER + "<bold>🔨 STAFF PUNISH:</bold> <white>" + target.getName()
                + GuiTheme.MUTED + " was banned (<white>" + durStr + GuiTheme.MUTED + ") — " + reason));
        target.ban("§c§lFRACTURED SMP BAN\n§7Reason: §f" + reason + "\n§7Duration: §e" + durStr + "\n§7Staff: §f" + staffName,
                duration, staffName, true);
    }

    public static String formatDuration(long secs) {
        if (secs == Long.MAX_VALUE) return "Permanent";
        if (secs >= 86400) return (secs / 86400) + "d " + ((secs % 86400) / 3600) + "h";
        if (secs >= 3600) return (secs / 3600) + "h " + ((secs % 3600) / 60) + "m";
        if (secs >= 60) return (secs / 60) + "m " + (secs % 60) + "s";
        return secs + "s";
    }
}
