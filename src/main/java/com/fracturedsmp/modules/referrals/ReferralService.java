package com.fracturedsmp.modules.referrals;

import com.fracturedsmp.core.security.AltProtectionService;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.economy.EconomyService;
import com.fracturedsmp.economy.MoneyUtil;
import com.fracturedsmp.modules.events.FractureDealerService;
import com.fracturedsmp.modules.mailbox.MailboxService;
import com.fracturedsmp.modules.scoreboard.ScoreboardModule;
import com.fracturedsmp.storage.DatabaseManager;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.UUID;

public final class ReferralService {
    private final Plugin plugin;
    private final DatabaseManager db;
    private final EconomyService economy;
    private final MailboxService mailbox;
    private final ScoreboardModule scoreboard;
    private final FractureDealerService dealer;
    private AltProtectionService altProtection;
    private BukkitTask checkTask;

    public ReferralService(
            Plugin plugin, DatabaseManager db, EconomyService economy,
            MailboxService mailbox, ScoreboardModule scoreboard, FractureDealerService dealer
    ) {
        this.plugin = plugin;
        this.db = db;
        this.economy = economy;
        this.mailbox = mailbox;
        this.scoreboard = scoreboard;
        this.dealer = dealer;
    }

    public void setAltProtection(AltProtectionService altProtection) { this.altProtection = altProtection; }

    public void start() {
        checkTask = Bukkit.getScheduler().runTaskTimer(plugin, this::checkEligibleReferrals, 600L, 600L);
    }

    public void shutdown() {
        if (checkTask != null) { checkTask.cancel(); checkTask = null; }
    }

    public String submitReferral(Player newcomer, String referrerName) {
        if (!plugin.getConfig().getBoolean("referrals.enabled", true)) {
            return "Referrals are currently disabled.";
        }
        if (newcomer.getName().equalsIgnoreCase(referrerName)) {
            return "You cannot refer yourself!";
        }
        OfflinePlayer referrer = Bukkit.getOfflinePlayer(referrerName);
        if (referrer.getUniqueId().equals(newcomer.getUniqueId())) {
            return "You cannot refer yourself!";
        }
        if (altProtection != null && altProtection.shareSameIp(newcomer.getUniqueId(), referrer.getUniqueId())) {
            return "Referral blocked: accounts sharing the same IP cannot refer each other!";
        }
        if (!referrer.hasPlayedBefore() && !referrer.isOnline()) {
            return "Player '" + referrerName + "' has never played on FracturedSMP.";
        }

        try (Connection c = db.getConnection()) {
            try (PreparedStatement check = c.prepareStatement("SELECT referrer_name, rewarded FROM referrals WHERE referred_uuid = ?")) {
                check.setString(1, newcomer.getUniqueId().toString());
                try (ResultSet rs = check.executeQuery()) {
                    if (rs.next()) {
                        return "You already referred " + rs.getString(1) + (rs.getBoolean(2) ? " (Reward claimed!)" : " (Playtime tracking in progress!)");
                    }
                }
            }
            try (PreparedStatement ins = c.prepareStatement(
                    "INSERT INTO referrals (referred_uuid, referred_name, referrer_uuid, referrer_name, rewarded, created_at) VALUES (?, ?, ?, ?, 0, ?)")) {
                ins.setString(1, newcomer.getUniqueId().toString());
                ins.setString(2, newcomer.getName());
                ins.setString(3, referrer.getUniqueId().toString());
                ins.setString(4, referrer.getName() == null ? referrerName : referrer.getName());
                ins.setLong(5, System.currentTimeMillis());
                ins.executeUpdate();
            }
        } catch (SQLException e) {
            return "Database error: " + e.getMessage();
        }

        long reqMins = Math.max(1L, plugin.getConfig().getLong("referrals.required-playtime-seconds", 3600L) / 60L);
        newcomer.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "<bold>✔ REFERRAL LINKED!</bold> "
                + GuiTheme.MUTED + "Reach <white>" + reqMins + " minutes</white> of active playtime and BOTH you and <white>" + referrerName
                + GuiTheme.MUTED + " will automatically get Cash + a Fracture Crate Key!"));
        if (referrer.isOnline() && referrer.getPlayer() != null) {
            referrer.getPlayer().sendMessage(GuiTheme.mm(GuiTheme.ACCENT + "✦ <white>" + newcomer.getName()
                    + GuiTheme.MUTED + " listed you as their referrer! Once they hit " + reqMins + "m playtime, you both get rewarded!"));
        }
        return null;
    }

    public String getStatus(Player player) {
        long reqSec = Math.max(60L, plugin.getConfig().getLong("referrals.required-playtime-seconds", 3600L));
        int count = 0;
        String myReferrer = null;
        boolean myRewarded = false;
        try (Connection c = db.getConnection()) {
            try (PreparedStatement ps = c.prepareStatement("SELECT COUNT(*) FROM referrals WHERE referrer_uuid = ? AND rewarded = 1")) {
                ps.setString(1, player.getUniqueId().toString());
                try (ResultSet rs = ps.executeQuery()) { if (rs.next()) count = rs.getInt(1); }
            }
            try (PreparedStatement ps = c.prepareStatement("SELECT referrer_name, rewarded FROM referrals WHERE referred_uuid = ?")) {
                ps.setString(1, player.getUniqueId().toString());
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) { myReferrer = rs.getString(1); myRewarded = rs.getBoolean(2); }
                }
            }
        } catch (SQLException ignored) {}

        long played = scoreboard.getPlaytimeSeconds(player.getUniqueId());
        String base = GuiTheme.ACCENT + "Your Completed Referrals: <white>" + count + GuiTheme.MUTED + " | Active Playtime: <white>" + (played / 60) + "m / " + (reqSec / 60) + "m";
        if (myReferrer != null) {
            base += "\n" + GuiTheme.MUTED + "Referred By: <white>" + myReferrer + " " + (myRewarded ? GuiTheme.SUCCESS + "(Rewarded ✔)" : GuiTheme.GOLD + "(In Progress)");
        }
        return base;
    }

    private void checkEligibleReferrals() {
        if (!plugin.getConfig().getBoolean("referrals.enabled", true)) return;
        long reqSec = Math.max(60L, plugin.getConfig().getLong("referrals.required-playtime-seconds", 3600L));
        long rewardCents = Math.max(0L, MoneyUtil.parseCents(plugin.getConfig().getString("referrals.reward-cash", "25000.00")));

        for (Player p : Bukkit.getOnlinePlayers()) {
            if (scoreboard.getPlaytimeSeconds(p.getUniqueId()) < reqSec) continue;
            UUID referrerId = null;
            String referrerName = null;
            try (Connection c = db.getConnection()) {
                try (PreparedStatement ps = c.prepareStatement("SELECT referrer_uuid, referrer_name FROM referrals WHERE referred_uuid = ? AND rewarded = 0")) {
                    ps.setString(1, p.getUniqueId().toString());
                    try (ResultSet rs = ps.executeQuery()) {
                        if (rs.next()) {
                            referrerId = UUID.fromString(rs.getString(1));
                            referrerName = rs.getString(2);
                        }
                    }
                }
                if (referrerId == null) continue;
                try (PreparedStatement upd = c.prepareStatement("UPDATE referrals SET rewarded = 1 WHERE referred_uuid = ?")) {
                    upd.setString(1, p.getUniqueId().toString());
                    upd.executeUpdate();
                }
            } catch (SQLException ignored) { continue; }

            if (rewardCents > 0) {
                economy.deposit(p.getUniqueId(), rewardCents, "referral:newcomer");
                economy.deposit(referrerId, rewardCents, "referral:friend:" + p.getName());
            }
            mailbox.deliverOrMail(p, dealer.createCrateKey(1), "Referral Reward");
            mailbox.addMail(referrerId, dealer.createCrateKey(1), "Referral Reward (" + p.getName() + ")");

            String fmt = MoneyUtil.format(economy.symbol(), rewardCents);
            p.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "<bold>🎁 REFERRAL COMPLETE!</bold> "
                    + GuiTheme.MUTED + "You & <white>" + referrerName + GuiTheme.MUTED + " each received " + GuiTheme.GOLD + fmt + GuiTheme.MUTED + " + 1x Fracture Crate Key!"));
            Player refOnline = Bukkit.getPlayer(referrerId);
            if (refOnline != null && refOnline.isOnline()) {
                refOnline.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "<bold>🎁 REFERRAL REWARD!</bold> <white>" + p.getName()
                        + GuiTheme.MUTED + " hit 1h playtime! You earned " + GuiTheme.GOLD + fmt + GuiTheme.MUTED + " + 1x Crate Key (/mailbox)!"));
            }
        }
    }
}
