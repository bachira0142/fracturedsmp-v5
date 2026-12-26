package com.fracturedsmp.economy;

import com.fracturedsmp.core.cache.CacheService;
import com.fracturedsmp.core.integrations.DiscordBridge;
import com.fracturedsmp.core.security.AuditService;
import com.fracturedsmp.core.security.SecurityMonitor;
import com.fracturedsmp.modules.events.CommunityMilestoneService;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.storage.DatabaseManager;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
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

public final class EconomyService {
    public record BaltopEntry(UUID uuid, String name, long balanceCents) {}
    public record EcoLogEntry(long id, String actorName, String targetName, String txType, long amountCents, String details, long createdAt) {}

    private final Plugin plugin;
    private final DatabaseManager db;
    private final AuditService audit;
    private final CacheService cache;
    private DiscordBridge discord;
    private SecurityMonitor securityMonitor;
    private CommunityMilestoneService milestones;
    private final Object lock = new Object();

    public EconomyService(Plugin plugin, DatabaseManager db, AuditService audit, CacheService cache) {
        this.plugin = plugin;
        this.db = db;
        this.audit = audit;
        this.cache = cache;
    }

    public void setDiscord(DiscordBridge discord) {
        this.discord = discord;
    }

    public void setSecurityMonitor(SecurityMonitor securityMonitor) {
        this.securityMonitor = securityMonitor;
    }

    public void setMilestones(CommunityMilestoneService milestones) {
        this.milestones = milestones;
    }

    public String symbol() { return plugin.getConfig().getString("economy.currency-symbol", "$"); }

    public long startingBalance() {
        long parsed = MoneyUtil.parseCents(plugin.getConfig().getString("economy.starting-balance", "500.00"));
        return Math.max(0L, parsed);
    }

    public void ensureAccount(UUID uuid, String name) {
        synchronized (lock) {
            try (Connection c = db.getConnection()) {
                try (PreparedStatement ps = c.prepareStatement("SELECT balance_cents FROM balances WHERE uuid = ?")) {
                    ps.setString(1, uuid.toString());
                    try (ResultSet rs = ps.executeQuery()) {
                        if (rs.next()) {
                            cache.putBalance(uuid, rs.getLong(1));
                            if (name != null) {
                                try (PreparedStatement upd = c.prepareStatement("UPDATE balances SET name = ?, updated_at = ? WHERE uuid = ?")) {
                                    upd.setString(1, name);
                                    upd.setLong(2, System.currentTimeMillis());
                                    upd.setString(3, uuid.toString());
                                    upd.executeUpdate();
                                }
                            }
                            return;
                        }
                    }
                }
                long start = startingBalance();
                try (PreparedStatement ins = c.prepareStatement("INSERT INTO balances (uuid, name, balance_cents, updated_at) VALUES (?, ?, ?, ?)")) {
                    ins.setString(1, uuid.toString());
                    ins.setString(2, name == null ? "Unknown" : name);
                    ins.setLong(3, start);
                    ins.setLong(4, System.currentTimeMillis());
                    ins.executeUpdate();
                }
                cache.putBalance(uuid, start);
            } catch (SQLException e) {
                plugin.getLogger().warning("ensureAccount failed: " + e.getMessage());
            }
        }
    }

    public long getBalance(UUID uuid) {
        Long cached = cache.getBalance(uuid);
        if (cached != null) return cached;
        synchronized (lock) {
            try (Connection c = db.getConnection();
                 PreparedStatement ps = c.prepareStatement("SELECT balance_cents FROM balances WHERE uuid = ?")) {
                ps.setString(1, uuid.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        long bal = rs.getLong(1);
                        cache.putBalance(uuid, bal);
                        return bal;
                    }
                }
            } catch (SQLException ignored) {}
        }
        return startingBalance();
    }

    public boolean withdraw(UUID uuid, long cents, String reason) {
        if (cents <= 0) return false;
        synchronized (lock) {
            ensureAccount(uuid, null);
            long current = getBalance(uuid);
            if (current < cents) return false;
            return persistBalance(uuid, current - cents, -cents, reason);
        }
    }

    public boolean deposit(UUID uuid, long cents, String reason) {
        if (cents <= 0) return false;
        synchronized (lock) {
            ensureAccount(uuid, null);
            long current = getBalance(uuid);
            boolean ok = persistBalance(uuid, Math.addExact(current, cents), cents, reason);
            if (ok) {
                logLargeTxAsync(uuid, uuid, "DEPOSIT", cents, reason);
                if (securityMonitor != null) securityMonitor.recordCredit(uuid, Bukkit.getOfflinePlayer(uuid).getName(), cents, reason);
                checkSpikeAlert(uuid, cents, reason);
            }
            return ok;
        }
    }

    public boolean setBalance(UUID uuid, long cents, String reason) {
        if (cents < 0) return false;
        synchronized (lock) {
            ensureAccount(uuid, null);
            long current = getBalance(uuid);
            return persistBalance(uuid, cents, cents - current, reason);
        }
    }

    public boolean transfer(UUID from, UUID to, long cents, String reason) {
        if (cents <= 0 || from.equals(to)) return false;
        long feeBps = Math.max(0L, plugin.getConfig().getLong("economy.pay-fee-basis-points", 0L));
        long fee = Math.round(cents * (feeBps / 10_000.0));
        long totalDebit = Math.addExact(cents, fee);
        synchronized (lock) {
            ensureAccount(from, null);
            ensureAccount(to, null);
            long fromBal = getBalance(from);
            if (fromBal < totalDebit) return false;
            if (!persistBalance(from, fromBal - totalDebit, -totalDebit, reason + ":out")) return false;
            long toBal = getBalance(to);
            persistBalance(to, toBal + cents, cents, reason + ":in");
            logLargeTxAsync(from, to, "TRANSFER", cents, reason);
            if (securityMonitor != null) securityMonitor.recordCredit(to, Bukkit.getOfflinePlayer(to).getName(), cents, reason);
            checkSpikeAlert(to, cents, reason);
            return true;
        }
    }

    private boolean persistBalance(UUID uuid, long newBalance, long delta, String reason) {
        String actorName = Bukkit.getOfflinePlayer(uuid).getName();
        if (actorName == null) actorName = uuid.toString().substring(0, 8);
        try (Connection c = db.getConnection()) {
            try (PreparedStatement ps = c.prepareStatement("UPDATE balances SET balance_cents = ?, updated_at = ? WHERE uuid = ?")) {
                ps.setLong(1, newBalance);
                ps.setLong(2, System.currentTimeMillis());
                ps.setString(3, uuid.toString());
                ps.executeUpdate();
            }
            try (PreparedStatement log = c.prepareStatement("INSERT INTO ledger (uuid, actor_name, delta_cents, reason, created_at) VALUES (?, ?, ?, ?, ?)")) {
                log.setString(1, uuid.toString());
                log.setString(2, actorName);
                log.setLong(3, delta);
                log.setString(4, reason);
                log.setLong(5, System.currentTimeMillis());
                log.executeUpdate();
            }
            cache.putBalance(uuid, newBalance);
        if (milestones != null && newBalance >= 100_000_000L) {
            Player online = Bukkit.getPlayer(uuid);
            if (online != null) milestones.checkTycoon(online, newBalance);
        }
            return true;
        } catch (SQLException e) {
            plugin.getLogger().warning("persistBalance failed: " + e.getMessage());
            return false;
        }
    }

    private void checkSpikeAlert(UUID uuid, long delta, String reason) {
        long threshold = MoneyUtil.parseCents(plugin.getConfig().getString("economy.security-spike-threshold", "250000.00"));
        if (threshold > 0 && delta >= threshold) {
            String name = Bukkit.getOfflinePlayer(uuid).getName();
            String safeName = name == null ? uuid.toString() : name;
            if (audit != null) audit.log(safeName, "ECO_SPIKE", "Received " + MoneyUtil.format(symbol(), delta) + " via " + reason);
            if (discord != null) discord.sendEmbed(DiscordBridge.Channel.STAFF, "Economy Spike Alert", safeName + " received " + MoneyUtil.format(symbol(), delta) + " (" + reason + ")", 15548997);
            String msg = GuiTheme.DANGER + "[SecurityMonitor] <#fbbf24>" + safeName
                    + GuiTheme.MUTED + " received " + GuiTheme.GOLD + MoneyUtil.format(symbol(), delta)
                    + GuiTheme.MUTED + " (" + reason + ")";
            for (Player staff : Bukkit.getOnlinePlayers()) {
                if (staff.hasPermission("fractured.staff.menu")) staff.sendMessage(GuiTheme.mm(msg));
            }
        }
    }


    public void logLargeTxAsync(UUID actorUuid, UUID targetUuid, String txType, long amountCents, String details) {
        long minAudit = MoneyUtil.parseCents(plugin.getConfig().getString("economy.audit-log-threshold", "50000.00"));
        if (minAudit <= 0 || Math.abs(amountCents) < minAudit) return;
        String actorName = actorUuid == null ? "SYSTEM" : Bukkit.getOfflinePlayer(actorUuid).getName();
        String targetName = targetUuid == null ? "" : Bukkit.getOfflinePlayer(targetUuid).getName();
        String safeActor = actorName == null ? "Unknown" : actorName;
        String safeTarget = targetName == null ? "" : targetName;
        String safeDetails = details == null ? "" : (details.length() > 155 ? details.substring(0, 155) : details);

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try (Connection c = db.getConnection();
                 PreparedStatement ps = c.prepareStatement(
                         "INSERT INTO economy_logs (actor_uuid, actor_name, target_uuid, target_name, tx_type, amount_cents, details, created_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?)")) {
                ps.setString(1, actorUuid == null ? "SYSTEM" : actorUuid.toString());
                ps.setString(2, safeActor);
                ps.setString(3, targetUuid == null ? "" : targetUuid.toString());
                ps.setString(4, safeTarget);
                ps.setString(5, txType);
                ps.setLong(6, amountCents);
                ps.setString(7, safeDetails);
                ps.setLong(8, System.currentTimeMillis());
                ps.executeUpdate();
            } catch (SQLException ignored) {}
        });
    }

    public List<EcoLogEntry> getRecentEcoLogs(String filterPlayer, int limit) {
        List<EcoLogEntry> out = new ArrayList<>();
        boolean filtered = filterPlayer != null && !filterPlayer.isBlank();
        String sql = filtered
                ? "SELECT id, actor_name, target_name, tx_type, amount_cents, details, created_at FROM economy_logs WHERE LOWER(actor_name) = ? OR LOWER(target_name) = ? ORDER BY id DESC LIMIT ?"
                : "SELECT id, actor_name, target_name, tx_type, amount_cents, details, created_at FROM economy_logs ORDER BY id DESC LIMIT ?";
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            if (filtered) {
                String q = filterPlayer.toLowerCase();
                ps.setString(1, q);
                ps.setString(2, q);
                ps.setInt(3, Math.clamp(limit, 1, 50));
            } else {
                ps.setInt(1, Math.clamp(limit, 1, 50));
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(new EcoLogEntry(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getLong(5), rs.getString(6), rs.getLong(7)));
                }
            }
        } catch (SQLException ignored) {}
        return out;
    }

    public List<BaltopEntry> getTop(int limit, int offset) {
        List<BaltopEntry> list = new ArrayList<>();
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("SELECT uuid, name, balance_cents FROM balances ORDER BY balance_cents DESC LIMIT ? OFFSET ?")) {
            ps.setInt(1, limit);
            ps.setInt(2, offset);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) list.add(new BaltopEntry(UUID.fromString(rs.getString(1)), rs.getString(2), rs.getLong(3)));
            }
        } catch (SQLException ignored) {}
        return list;
    }
}
