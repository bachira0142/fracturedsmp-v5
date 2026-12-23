package com.fracturedsmp.modules.grace;

import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.storage.DatabaseManager;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.Plugin;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class GracePeriodService implements Listener {
    private final Plugin plugin;
    private final DatabaseManager db;
    private final Map<UUID, Long> graceUntil = new ConcurrentHashMap<>();

    public GracePeriodService(Plugin plugin, DatabaseManager db) {
        this.plugin = plugin;
        this.db = db;
    }

    public boolean isProtected(UUID uuid) {
        return remainingSeconds(uuid) > 0;
    }

    public long remainingSeconds(UUID uuid) {
        if (!plugin.getConfig().getBoolean("grace-period.enabled", true)) return 0L;
        Long until = graceUntil.get(uuid);
        if (until == null) return 0L;
        long diff = until - System.currentTimeMillis();
        return diff > 0 ? (diff + 999L) / 1000L : 0L;
    }

    public String formattedRemaining(UUID uuid) {
        long secs = remainingSeconds(uuid);
        if (secs <= 0) return "";
        return (secs / 60) + "m " + (secs % 60) + "s";
    }

    public boolean disableEarly(Player player) {
        if (!isProtected(player.getUniqueId())) return false;
        graceUntil.put(player.getUniqueId(), 0L);
        saveAsync(player.getUniqueId(), 0L);
        return true;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        if (!plugin.getConfig().getBoolean("grace-period.enabled", true)) return;
        Player p = event.getPlayer();
        UUID id = p.getUniqueId();
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            Long loaded = loadFromDb(id);
            if (loaded != null) {
                graceUntil.put(id, loaded);
                return;
            }
            long mins = Math.max(0L, plugin.getConfig().getLong("grace-period.duration-minutes", 45L));
            long exp = mins > 0 ? System.currentTimeMillis() + (mins * 60_000L) : 0L;
            graceUntil.put(id, exp);
            saveSync(id, exp);
            if (mins > 0) {
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (p.isOnline()) {
                        p.sendMessage(GuiTheme.mm(
                                GuiTheme.SUCCESS + "<bold>🛡 NEWBIE GRACE PERIOD!</bold> "
                                + GuiTheme.MUTED + "You have <white>" + mins + " minutes" + GuiTheme.MUTED
                                + " of PvP protection to gear up. Type <white>/grace disable" + GuiTheme.MUTED + " anytime to fight early."
                        ));
                    }
                });
            }
        });
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPvp(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player victim)) return;
        Player attacker = null;
        if (event.getDamager() instanceof Player p) attacker = p;
        else if (event.getDamager() instanceof Projectile proj && proj.getShooter() instanceof Player p) attacker = p;
        if (attacker == null || attacker.equals(victim)) return;

        if (isProtected(victim.getUniqueId())) {
            event.setCancelled(true);
            attacker.sendActionBar(GuiTheme.mm(GuiTheme.SUCCESS + "🛡 " + victim.getName() + " is under Newbie Grace Protection (" + formattedRemaining(victim.getUniqueId()) + ")!"));
            return;
        }
        if (isProtected(attacker.getUniqueId())) {
            event.setCancelled(true);
            attacker.sendActionBar(GuiTheme.mm(GuiTheme.GOLD + "🛡 You cannot attack players during Grace Period! Run /grace disable to opt into PvP."));
        }
    }

    private Long loadFromDb(UUID uuid) {
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("SELECT expires_at FROM player_grace WHERE uuid = ?")) {
            ps.setString(1, uuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return rs.getLong(1);
            }
        } catch (SQLException ignored) {}
        return null;
    }

    private void saveAsync(UUID uuid, long exp) {
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> saveSync(uuid, exp));
    }

    private void saveSync(UUID uuid, long exp) {
        String sql = db.isMysql()
                ? "INSERT INTO player_grace (uuid, expires_at) VALUES (?, ?) ON DUPLICATE KEY UPDATE expires_at = VALUES(expires_at)"
                : "INSERT INTO player_grace (uuid, expires_at) VALUES (?, ?) ON CONFLICT(uuid) DO UPDATE SET expires_at = excluded.expires_at";
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, uuid.toString());
            ps.setLong(2, exp);
            ps.executeUpdate();
        } catch (SQLException ignored) {}
    }
}
