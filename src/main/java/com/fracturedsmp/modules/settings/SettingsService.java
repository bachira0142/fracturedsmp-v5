package com.fracturedsmp.modules.settings;

import com.fracturedsmp.core.security.VanishService;
import com.fracturedsmp.core.teleport.TeleportService;
import com.fracturedsmp.core.ui.GuiTheme;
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
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class SettingsService implements Listener {
    public enum Toggle {
        SCOREBOARD, BOSSBARS, DEATH_MESSAGES, TRADE_REQUESTS,
        PMS, PARTICLES, SOUNDS, TPA, AUCTION_ALERTS
    }
    public enum UiMode { DIALOG, INVENTORY }
    public record PlayerPrefs(
            boolean scoreboard,
            boolean sounds,
            boolean pms,
            boolean tpa,
            boolean auctionAlerts,
            boolean bossbars,
            boolean deathMessages,
            boolean tradeRequests,
            boolean particles,
            UiMode uiMode
    ) {}
    public record TpaRequest(UUID requester, long expiresAt) {}

    private final Plugin plugin;
    private final DatabaseManager db;
    private final TeleportService teleports;
    private final VanishService vanish;
    private final Map<UUID, PlayerPrefs> cache = new ConcurrentHashMap<>();
    private final Map<UUID, UUID> lastReplyTarget = new ConcurrentHashMap<>();
    private final Map<UUID, TpaRequest> incomingTpa = new ConcurrentHashMap<>();

    public SettingsService(Plugin plugin, DatabaseManager db, TeleportService teleports, VanishService vanish) {
        this.plugin = plugin;
        this.db = db;
        this.teleports = teleports;
        this.vanish = vanish;
    }

    public UiMode defaultUiMode() {
        String raw = plugin.getConfig().getString("ui.default-mode", "DIALOG").toUpperCase(Locale.ROOT);
        return raw.equals("INVENTORY") ? UiMode.INVENTORY : UiMode.DIALOG;
    }

    public PlayerPrefs get(UUID uuid) {
        return cache.computeIfAbsent(uuid, this::loadFromDb);
    }

    public UiMode getUiMode(UUID uuid) { return get(uuid).uiMode(); }

    public void setUiMode(UUID uuid, UiMode mode) {
        PlayerPrefs c = get(uuid);
        PlayerPrefs next = new PlayerPrefs(c.scoreboard(), c.sounds(), c.pms(), c.tpa(), c.auctionAlerts(),
                c.bossbars(), c.deathMessages(), c.tradeRequests(), c.particles(), mode);
        cache.put(uuid, next);
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> saveToDb(uuid, next));
    }

    public UiMode toggleUiMode(UUID uuid) {
        UiMode next = getUiMode(uuid) == UiMode.DIALOG ? UiMode.INVENTORY : UiMode.DIALOG;
        setUiMode(uuid, next);
        return next;
    }

    public boolean isEnabled(UUID uuid, Toggle toggle) {
        PlayerPrefs p = get(uuid);
        return switch (toggle) {
            case SCOREBOARD -> p.scoreboard();
            case SOUNDS -> p.sounds();
            case PMS -> p.pms();
            case TPA -> p.tpa();
            case AUCTION_ALERTS -> p.auctionAlerts();
            case BOSSBARS -> p.bossbars();
            case DEATH_MESSAGES -> p.deathMessages();
            case TRADE_REQUESTS -> p.tradeRequests();
            case PARTICLES -> p.particles();
        };
    }

    public boolean flip(UUID uuid, Toggle toggle) {
        PlayerPrefs c = get(uuid);
        PlayerPrefs next = switch (toggle) {
            case SCOREBOARD -> new PlayerPrefs(!c.scoreboard(), c.sounds(), c.pms(), c.tpa(), c.auctionAlerts(), c.bossbars(), c.deathMessages(), c.tradeRequests(), c.particles(), c.uiMode());
            case SOUNDS -> new PlayerPrefs(c.scoreboard(), !c.sounds(), c.pms(), c.tpa(), c.auctionAlerts(), c.bossbars(), c.deathMessages(), c.tradeRequests(), c.particles(), c.uiMode());
            case PMS -> new PlayerPrefs(c.scoreboard(), c.sounds(), !c.pms(), c.tpa(), c.auctionAlerts(), c.bossbars(), c.deathMessages(), c.tradeRequests(), c.particles(), c.uiMode());
            case TPA -> new PlayerPrefs(c.scoreboard(), c.sounds(), c.pms(), !c.tpa(), c.auctionAlerts(), c.bossbars(), c.deathMessages(), c.tradeRequests(), c.particles(), c.uiMode());
            case AUCTION_ALERTS -> new PlayerPrefs(c.scoreboard(), c.sounds(), c.pms(), c.tpa(), !c.auctionAlerts(), c.bossbars(), c.deathMessages(), c.tradeRequests(), c.particles(), c.uiMode());
            case BOSSBARS -> new PlayerPrefs(c.scoreboard(), c.sounds(), c.pms(), c.tpa(), c.auctionAlerts(), !c.bossbars(), c.deathMessages(), c.tradeRequests(), c.particles(), c.uiMode());
            case DEATH_MESSAGES -> new PlayerPrefs(c.scoreboard(), c.sounds(), c.pms(), c.tpa(), c.auctionAlerts(), c.bossbars(), !c.deathMessages(), c.tradeRequests(), c.particles(), c.uiMode());
            case TRADE_REQUESTS -> new PlayerPrefs(c.scoreboard(), c.sounds(), c.pms(), c.tpa(), c.auctionAlerts(), c.bossbars(), c.deathMessages(), !c.tradeRequests(), c.particles(), c.uiMode());
            case PARTICLES -> new PlayerPrefs(c.scoreboard(), c.sounds(), c.pms(), c.tpa(), c.auctionAlerts(), c.bossbars(), c.deathMessages(), c.tradeRequests(), !c.particles(), c.uiMode());
        };
        cache.put(uuid, next);
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> saveToDb(uuid, next));
        return isEnabled(uuid, toggle);
    }

    public void sendPrivateMessage(Player sender, Player target, String msg) {
        if (sender.equals(target)) { sender.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "You cannot message yourself.")); return; }
        if (!vanish.canSee(sender, target)) { sender.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Player not online.")); return; }
        if (!isEnabled(target.getUniqueId(), Toggle.PMS) && !sender.hasPermission("fractured.staff")) {
            sender.sendMessage(GuiTheme.mm(GuiTheme.DANGER + target.getName() + " has private messages (/msg) disabled."));
            return;
        }
        lastReplyTarget.put(sender.getUniqueId(), target.getUniqueId());
        lastReplyTarget.put(target.getUniqueId(), sender.getUniqueId());
        sender.sendMessage(GuiTheme.mm(GuiTheme.DARK + "[" + GuiTheme.ACCENT + "You" + GuiTheme.DARK + " → <white>" + target.getName() + GuiTheme.DARK + "] <white>" + msg));
        target.sendMessage(GuiTheme.mm(GuiTheme.DARK + "[<white>" + sender.getName() + GuiTheme.DARK + " → " + GuiTheme.ACCENT + "You" + GuiTheme.DARK + "] <white>" + msg));
    }

    public void reply(Player sender, String msg) {
        UUID targetId = lastReplyTarget.get(sender.getUniqueId());
        if (targetId == null) { sender.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "You have nobody to reply to.")); return; }
        Player target = Bukkit.getPlayer(targetId);
        if (target == null || !vanish.canSee(sender, target)) {
            sender.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "That player is no longer online."));
            return;
        }
        sendPrivateMessage(sender, target, msg);
    }

    public void sendTpa(Player requester, Player target) {
        if (requester.equals(target)) { requester.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "You cannot TPA to yourself.")); return; }
        if (!vanish.canSee(requester, target)) { requester.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Player not online.")); return; }
        if (!isEnabled(target.getUniqueId(), Toggle.TPA) && !requester.hasPermission("fractured.staff")) {
            requester.sendMessage(GuiTheme.mm(GuiTheme.DANGER + target.getName() + " has teleport requests disabled."));
            return;
        }
        long expMs = plugin.getConfig().getLong("teleport.tpa-expire-seconds", 60) * 1000L;
        incomingTpa.put(target.getUniqueId(), new TpaRequest(requester.getUniqueId(), System.currentTimeMillis() + expMs));
        requester.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "Sent teleport request to <white>" + target.getName() + GuiTheme.SUCCESS + "."));
        target.sendMessage(GuiTheme.mm(
                GuiTheme.GOLD + requester.getName() + GuiTheme.MUTED + " wants to teleport to you! "
                + "<#4ade80><click:run_command:'/tpaccept'>[Accept]</click></#4ade80> "
                + "<#f87171><click:run_command:'/tpdeny'>[Deny]</click></#f87171>"
        ));
    }

    public void respondTpa(Player target, boolean accept) {
        TpaRequest req = incomingTpa.remove(target.getUniqueId());
        if (req == null || System.currentTimeMillis() > req.expiresAt()) {
            target.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "No active teleport request to respond to."));
            return;
        }
        Player requester = Bukkit.getPlayer(req.requester());
        if (requester == null) { target.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Requester is no longer online.")); return; }
        if (accept) {
            target.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "Accepted TPA from <white>" + requester.getName() + GuiTheme.SUCCESS + "."));
            requester.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + target.getName() + " accepted your TPA!"));
            teleports.teleport(requester, target.getLocation(), target.getName());
        } else {
            target.sendMessage(GuiTheme.mm(GuiTheme.GOLD + "Denied TPA from <white>" + requester.getName() + GuiTheme.GOLD + "."));
            requester.sendMessage(GuiTheme.mm(GuiTheme.DANGER + target.getName() + " denied your teleport request."));
        }
    }

    private PlayerPrefs loadFromDb(UUID uuid) {
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement(
                     "SELECT scoreboard, sounds, pms, tpa, auction_alerts, ui_mode, bossbars, death_messages, trade_requests, particles FROM player_settings WHERE uuid = ?")) {
            ps.setString(1, uuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    UiMode mode = "INVENTORY".equalsIgnoreCase(rs.getString(6)) ? UiMode.INVENTORY : UiMode.DIALOG;
                    return new PlayerPrefs(
                            rs.getBoolean(1), rs.getBoolean(2), rs.getBoolean(3), rs.getBoolean(4), rs.getBoolean(5),
                            rs.getBoolean(7), rs.getBoolean(8), rs.getBoolean(9), rs.getBoolean(10), mode
                    );
                }
            }
        } catch (SQLException ignored) {}
        return new PlayerPrefs(true, true, true, true, true, true, true, true, true, defaultUiMode());
    }

    private void saveToDb(UUID uuid, PlayerPrefs p) {
        String sql = db.isMysql()
                ? "INSERT INTO player_settings (uuid, scoreboard, sounds, pms, tpa, auction_alerts, ui_mode, bossbars, death_messages, trade_requests, particles) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) ON DUPLICATE KEY UPDATE scoreboard=VALUES(scoreboard), sounds=VALUES(sounds), pms=VALUES(pms), tpa=VALUES(tpa), auction_alerts=VALUES(auction_alerts), ui_mode=VALUES(ui_mode), bossbars=VALUES(bossbars), death_messages=VALUES(death_messages), trade_requests=VALUES(trade_requests), particles=VALUES(particles)"
                : "INSERT INTO player_settings (uuid, scoreboard, sounds, pms, tpa, auction_alerts, ui_mode, bossbars, death_messages, trade_requests, particles) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) ON CONFLICT(uuid) DO UPDATE SET scoreboard=excluded.scoreboard, sounds=excluded.sounds, pms=excluded.pms, tpa=excluded.tpa, auction_alerts=excluded.auction_alerts, ui_mode=excluded.ui_mode, bossbars=excluded.bossbars, death_messages=excluded.death_messages, trade_requests=excluded.trade_requests, particles=excluded.particles";
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, uuid.toString());
            ps.setBoolean(2, p.scoreboard());
            ps.setBoolean(3, p.sounds());
            ps.setBoolean(4, p.pms());
            ps.setBoolean(5, p.tpa());
            ps.setBoolean(6, p.auctionAlerts());
            ps.setString(7, p.uiMode().name());
            ps.setBoolean(8, p.bossbars());
            ps.setBoolean(9, p.deathMessages());
            ps.setBoolean(10, p.tradeRequests());
            ps.setBoolean(11, p.particles());
            ps.executeUpdate();
        } catch (SQLException ignored) {}
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> cache.put(e.getPlayer().getUniqueId(), loadFromDb(e.getPlayer().getUniqueId())));
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        UUID id = e.getPlayer().getUniqueId();
        incomingTpa.remove(id);
        lastReplyTarget.remove(id);
    }
}
