package com.fracturedsmp.modules.boosters;

import com.fracturedsmp.core.config.SoundProfile;
import com.fracturedsmp.core.integrations.DiscordBridge;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.economy.DynamicMarketEngine;
import com.fracturedsmp.economy.EconomyService;
import com.fracturedsmp.storage.DatabaseManager;
import net.kyori.adventure.bossbar.BossBar;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerExpChangeEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class BoosterService implements Listener {
    public enum BoosterType {
        XP("2x Global XP", BossBar.Color.GREEN),
        SELL("1.5x Orders & 0% Tax", BossBar.Color.YELLOW);

        public final String display;
        public final BossBar.Color color;
        BoosterType(String display, BossBar.Color color) { this.display = display; this.color = color; }
    }

    private final Plugin plugin;
    private final DatabaseManager db;
    private final EconomyService economy;
    private final DynamicMarketEngine dynamicMarket;
    private final DiscordBridge discord;
    private final SoundProfile sounds;

    private volatile BoosterType activeType;
    private volatile UUID activatorUuid;
    private volatile String activatorName;
    private volatile long startedAt;
    private volatile long endsAt;
    private final Set<UUID> thanked = ConcurrentHashMap.newKeySet();
    private BossBar boosterBar;
    private BukkitTask ticker;

    public BoosterService(
            Plugin plugin, DatabaseManager db, EconomyService economy,
            DynamicMarketEngine dynamicMarket, DiscordBridge discord, SoundProfile sounds
    ) {
        this.plugin = plugin;
        this.db = db;
        this.economy = economy;
        this.dynamicMarket = dynamicMarket;
        this.discord = discord;
        this.sounds = sounds;
    }

    public void shutdown() {
        stopActive(false);
    }

    public BoosterType getActiveType() { return activeType; }

    public String getStatusLine() {
        if (activeType == null) return "None";
        long rem = Math.max(0L, (endsAt - System.currentTimeMillis()) / 1000L);
        return activeType.display + " by " + activatorName + " (" + (rem / 60) + "m " + (rem % 60) + "s)";
    }

    public boolean giveBooster(UUID uuid, BoosterType type, int durationMins) {
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("INSERT INTO player_boosters (uuid, booster_type, duration_mins, created_at) VALUES (?, ?, ?, ?)")) {
            ps.setString(1, uuid.toString());
            ps.setString(2, type.name());
            ps.setInt(3, Math.clamp(durationMins, 10, 360));
            ps.setLong(4, System.currentTimeMillis());
            ps.executeUpdate();
            return true;
        } catch (SQLException e) {
            return false;
        }
    }

    public int countOwned(UUID uuid, BoosterType type) {
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("SELECT COUNT(*) FROM player_boosters WHERE uuid = ? AND booster_type = ?")) {
            ps.setString(1, uuid.toString());
            ps.setString(2, type.name());
            try (ResultSet rs = ps.executeQuery()) { if (rs.next()) return rs.getInt(1); }
        } catch (SQLException ignored) {}
        return 0;
    }

    public String activateFromInventory(Player activator, BoosterType type) {
        if (activeType != null) return "A Global Booster (" + activeType.display + ") is already running!";
        long rowId = -1L;
        int mins = 60;
        try (Connection c = db.getConnection()) {
            try (PreparedStatement sel = c.prepareStatement("SELECT id, duration_mins FROM player_boosters WHERE uuid = ? AND booster_type = ? ORDER BY id ASC LIMIT 1")) {
                sel.setString(1, activator.getUniqueId().toString());
                sel.setString(2, type.name());
                try (ResultSet rs = sel.executeQuery()) {
                    if (rs.next()) {
                        rowId = rs.getLong(1);
                        mins = rs.getInt(2);
                    }
                }
            }
            if (rowId == -1L) return "You don't own any " + type.display + " Boosters! Support the server or win one in events.";
            try (PreparedStatement del = c.prepareStatement("DELETE FROM player_boosters WHERE id = ?")) {
                del.setLong(1, rowId);
                del.executeUpdate();
            }
        } catch (SQLException e) {
            return "Database error: " + e.getMessage();
        }

        startBooster(activator.getUniqueId(), activator.getName(), type, mins);
        return null;
    }

    public void startBooster(UUID ownerUuid, String ownerName, BoosterType type, int mins) {
        stopActive(false);
        this.activeType = type;
        this.activatorUuid = ownerUuid;
        this.activatorName = ownerName;
        this.startedAt = System.currentTimeMillis();
        this.endsAt = this.startedAt + (mins * 60_000L);
        this.thanked.clear();

        if (type == BoosterType.SELL) {
            dynamicMarket.setGlobalSellBoost(1.5, mins * 60_000L);
        }

        this.boosterBar = BossBar.bossBar(GuiTheme.mm(buildBarLabel()), 1.0f, type.color, BossBar.Overlay.PROGRESS);
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.showBossBar(boosterBar);
            sounds.play(p, SoundProfile.Cue.MAJOR_EVENT);
        }
        Bukkit.broadcast(GuiTheme.mm(
                GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━\n"
                + GuiTheme.GOLD + "<bold>★ GLOBAL BOOSTER ACTIVATED (100% NON-P2W)!</bold>\n"
                + "<white>" + ownerName + GuiTheme.MUTED + " activated " + GuiTheme.SUCCESS + "<bold>" + type.display + "</bold>"
                + GuiTheme.MUTED + " for the ENTIRE SERVER (<white>" + mins + "m" + GuiTheme.MUTED + ")!\n"
                + GuiTheme.ACCENT + "Type <#4ade80><click:run_command:'/thank'>[/thank]</click></#4ade80> to thank them & earn a bonus!\n"
                + GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"
        ));
        if (discord != null) {
            discord.sendEmbed(DiscordBridge.Channel.DONATIONS,
                    "★ Server-Wide " + type.display + " Booster!",
                    "**" + ownerName + "** just activated a **" + mins + "-minute " + type.display + " Booster** for everyone on `fracturedsmp.mcsh.gg`!",
                    16766720);
        }
        ticker = Bukkit.getScheduler().runTaskTimer(plugin, this::tickBooster, 20L, 40L);
    }

    public String thankSupporter(Player player) {
        if (activeType == null) return "No Server-Wide Booster is currently active.";
        if (player.getUniqueId().equals(activatorUuid)) return "Players are thanking YOU — enjoy the love!";
        if (!thanked.add(player.getUniqueId())) return "You already thanked " + activatorName + " for this booster!";

        economy.deposit(player.getUniqueId(), 50_000L, "booster:thank-bonus");
        if (activatorUuid != null) economy.deposit(activatorUuid, 100_000L, "booster:thanked-by:" + player.getName());
        sounds.play(player, SoundProfile.Cue.SUCCESS);
        player.sendActionBar(GuiTheme.mm(GuiTheme.SUCCESS + "❤ You thanked <white>" + activatorName + GuiTheme.SUCCESS + "! (+$500 bonus)"));
        Player owner = activatorUuid == null ? null : Bukkit.getPlayer(activatorUuid);
        if (owner != null && owner.isOnline()) {
            owner.sendActionBar(GuiTheme.mm(GuiTheme.GOLD + "❤ <white>" + player.getName() + GuiTheme.GOLD + " thanked you for the Booster! (+$1,000)"));
        }
        return null;
    }

    private void tickBooster() {
        if (activeType == null) return;
        long rem = endsAt - System.currentTimeMillis();
        if (rem <= 0) {
            stopActive(true);
            return;
        }
        if (boosterBar != null) {
            boosterBar.name(GuiTheme.mm(buildBarLabel()));
            boosterBar.progress(Math.clamp((float) rem / Math.max(1L, endsAt - startedAt), 0f, 1f));
        }
    }

    private void stopActive(boolean announce) {
        if (ticker != null) { ticker.cancel(); ticker = null; }
        BoosterType prev = activeType;
        activeType = null;
        if (boosterBar != null) {
            for (Player p : Bukkit.getOnlinePlayers()) p.hideBossBar(boosterBar);
            boosterBar = null;
        }
        if (announce && prev != null) {
            Bukkit.broadcast(GuiTheme.mm(GuiTheme.GOLD + "★ The Global " + prev.display + " Booster by <white>" + activatorName + GuiTheme.GOLD + " has ended!"));
        }
    }

    private String buildBarLabel() {
        long secs = Math.max(0L, (endsAt - System.currentTimeMillis()) / 1000L);
        return GuiTheme.GOLD + "<bold>★ " + activeType.display + "</bold> " + GuiTheme.MUTED + "by <white>" + activatorName
                + GuiTheme.DARK + " | <white>" + String.format(Locale.US, "%02d:%02d", secs / 60, secs % 60)
                + GuiTheme.ACCENT + " (/thank)";
    }

    @EventHandler
    public void onXpGain(PlayerExpChangeEvent event) {
        if (activeType == BoosterType.XP && event.getAmount() > 0) {
            event.setAmount(event.getAmount() * 2);
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        if (activeType != null && boosterBar != null) {
            event.getPlayer().showBossBar(boosterBar);
        }
    }
}
