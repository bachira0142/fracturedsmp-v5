package com.fracturedsmp.core.security;

import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.storage.DatabaseManager;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerLoginEvent;
import org.bukkit.plugin.Plugin;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class AltProtectionService implements Listener {
    private final Plugin plugin;
    private final DatabaseManager db;
    private final Set<String> whitelist = ConcurrentHashMap.newKeySet();
    private final Set<String> dailyIpClaimed = ConcurrentHashMap.newKeySet();

    public AltProtectionService(Plugin plugin, DatabaseManager db) {
        this.plugin = plugin;
        this.db = db;
    }

    public void reload() {
        whitelist.clear();
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("SELECT entry FROM ip_whitelist");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) whitelist.add(rs.getString(1).toLowerCase(Locale.ROOT));
        } catch (SQLException ignored) {}
    }

    public boolean addWhitelist(String entry, String staffName) {
        String clean = entry.trim().toLowerCase(Locale.ROOT);
        if (clean.isEmpty()) return false;
        whitelist.add(clean);
        String sql = db.isMysql()
                ? "INSERT INTO ip_whitelist (entry, added_by, created_at) VALUES (?, ?, ?) ON DUPLICATE KEY UPDATE added_by=VALUES(added_by)"
                : "INSERT INTO ip_whitelist (entry, added_by, created_at) VALUES (?, ?, ?) ON CONFLICT(entry) DO UPDATE SET added_by=excluded.added_by";
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, clean);
            ps.setString(2, staffName);
            ps.setLong(3, System.currentTimeMillis());
            ps.executeUpdate();
            return true;
        } catch (SQLException e) {
            return false;
        }
    }

    public boolean removeWhitelist(String entry) {
        String clean = entry.trim().toLowerCase(Locale.ROOT);
        whitelist.remove(clean);
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("DELETE FROM ip_whitelist WHERE entry = ?")) {
            ps.setString(1, clean);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            return false;
        }
    }

    public List<String> listWhitelist() {
        return new ArrayList<>(whitelist);
    }

    public boolean isWhitelisted(String ip, String playerName) {
        if (ip != null && whitelist.contains(ip.toLowerCase(Locale.ROOT))) return true;
        return playerName != null && whitelist.contains(playerName.toLowerCase(Locale.ROOT));
    }

    public String getPlayerIp(Player p) {
        if (p == null || p.getAddress() == null || p.getAddress().getAddress() == null) return "";
        return p.getAddress().getAddress().getHostAddress();
    }

    /** Prevents alt accounts on the same IP from farming /daily or /refer rewards. */
    public boolean canClaimIpLimitedReward(Player player, String bucketKey) {
        if (!plugin.getConfig().getBoolean("alt-protection.block-same-ip-refer-daily", true)) return true;
        if (player.hasPermission("fractured.alt.bypass")) return true;
        String ip = getPlayerIp(player);
        if (ip.isEmpty() || isWhitelisted(ip, player.getName())) return true;
        String key = bucketKey + ":" + ip;
        return dailyIpClaimed.add(key);
    }

    public boolean shareSameIp(UUID uuidA, UUID uuidB) {
        if (uuidA == null || uuidB == null) return false;
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement(
                     "SELECT 1 FROM ip_accounts a JOIN ip_accounts b ON a.ip = b.ip WHERE a.uuid = ? AND b.uuid = ? LIMIT 1")) {
            ps.setString(1, uuidA.toString());
            ps.setString(2, uuidB.toString());
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        } catch (SQLException ignored) {
            return false;
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onLogin(PlayerLoginEvent event) {
        if (!plugin.getConfig().getBoolean("alt-protection.enabled", true)) return;
        Player p = event.getPlayer();
        if (p.hasPermission("fractured.alt.bypass")) return;
        String ip = event.getAddress() != null ? event.getAddress().getHostAddress() : "";
        if (ip.isEmpty() || isWhitelisted(ip, p.getName())) return;

        int maxAccounts = Math.max(1, plugin.getConfig().getInt("alt-protection.max-accounts-per-ip", 2));
        List<String> knownUuids = new ArrayList<>();
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("SELECT uuid FROM ip_accounts WHERE ip = ?")) {
            ps.setString(1, ip);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) knownUuids.add(rs.getString(1));
            }
        } catch (SQLException ignored) {}

        String myUuid = p.getUniqueId().toString();
        if (!knownUuids.contains(myUuid) && knownUuids.size() >= maxAccounts) {
            event.disallow(PlayerLoginEvent.Result.KICK_OTHER, GuiTheme.mm(
                    GuiTheme.DANGER + "<bold>ALT-ACCOUNT LIMIT REACHED</bold>\n\n"
                    + GuiTheme.MUTED + "Max <white>" + maxAccounts + " accounts</white> per IP are allowed on FracturedSMP.\n"
                    + GuiTheme.ACCENT + "Playing with siblings/friends on shared Wi-Fi? Open a Discord ticket for IP Whitelist!"
            ));
            return;
        }

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            String sql = db.isMysql()
                    ? "INSERT INTO ip_accounts (ip, uuid, player_name, last_seen) VALUES (?, ?, ?, ?) ON DUPLICATE KEY UPDATE player_name=VALUES(player_name), last_seen=VALUES(last_seen)"
                    : "INSERT INTO ip_accounts (ip, uuid, player_name, last_seen) VALUES (?, ?, ?, ?) ON CONFLICT(ip, uuid) DO UPDATE SET player_name=excluded.player_name, last_seen=excluded.last_seen";
            try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
                ps.setString(1, ip);
                ps.setString(2, myUuid);
                ps.setString(3, p.getName());
                ps.setLong(4, System.currentTimeMillis());
                ps.executeUpdate();
            } catch (SQLException ignored) {}
        });
    }
}
