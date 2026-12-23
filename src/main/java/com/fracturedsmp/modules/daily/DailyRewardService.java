package com.fracturedsmp.modules.daily;

import com.fracturedsmp.core.compat.OptionalPluginBridge;
import com.fracturedsmp.core.security.AltProtectionService;
import java.time.LocalDate;
import java.time.ZoneOffset;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.economy.EconomyService;
import com.fracturedsmp.economy.MoneyUtil;
import com.fracturedsmp.modules.cosmetics.CosmeticsService;
import com.fracturedsmp.modules.mailbox.MailboxService;
import com.fracturedsmp.storage.DatabaseManager;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.UUID;

public final class DailyRewardService {
    private static final long DAY_MS = 86_400_000L;

    private final Plugin plugin;
    private final DatabaseManager db;
    private final EconomyService economy;
    private final MailboxService mailbox;
    private final CosmeticsService cosmetics;
    private final OptionalPluginBridge bridge;
    private AltProtectionService altProtection;

    public DailyRewardService(
            Plugin plugin,
            DatabaseManager db,
            EconomyService economy,
            MailboxService mailbox,
            CosmeticsService cosmetics,
            OptionalPluginBridge bridge
    ) {
        this.plugin = plugin;
        this.db = db;
        this.economy = economy;
        this.mailbox = mailbox;
        this.cosmetics = cosmetics;
        this.bridge = bridge;
    }

    public void setAltProtection(AltProtectionService altProtection) { this.altProtection = altProtection; }

    public String claimDaily(Player player) {
        if (altProtection != null && !altProtection.canClaimIpLimitedReward(player, "daily:" + LocalDate.now(ZoneOffset.UTC))) {
            return "An account on your IP has already claimed today's Daily Reward!";
        }
        UUID id = player.getUniqueId();
        long now = System.currentTimeMillis();
        int streak = 0;
        long lastClaimed = 0L;

        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("SELECT streak, last_claimed FROM daily_rewards WHERE uuid = ?")) {
            ps.setString(1, id.toString());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    streak = rs.getInt(1);
                    lastClaimed = rs.getLong(2);
                }
            }
        } catch (SQLException e) {
            return "Database error: " + e.getMessage();
        }

        long elapsed = now - lastClaimed;
        if (lastClaimed > 0 && elapsed < DAY_MS) {
            long remHrs = (DAY_MS - elapsed) / 3_600_000L;
            long remMins = ((DAY_MS - elapsed) % 3_600_000L) / 60_000L;
            return "You already claimed today's reward! Come back in " + remHrs + "h " + remMins + "m.";
        }

        int nextStreak = (lastClaimed > 0 && elapsed <= DAY_MS * 2L) ? (streak % 7) + 1 : 1;
        String sql = db.isMysql()
                ? "INSERT INTO daily_rewards (uuid, streak, last_claimed) VALUES (?, ?, ?) ON DUPLICATE KEY UPDATE streak=VALUES(streak), last_claimed=VALUES(last_claimed)"
                : "INSERT INTO daily_rewards (uuid, streak, last_claimed) VALUES (?, ?, ?) ON CONFLICT(uuid) DO UPDATE SET streak=excluded.streak, last_claimed=excluded.last_claimed";
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, id.toString());
            ps.setInt(2, nextStreak);
            ps.setLong(3, now);
            ps.executeUpdate();
        } catch (SQLException e) {
            return "Database error: " + e.getMessage();
        }

        long base = MoneyUtil.parseCents(plugin.getConfig().getString("daily-rewards.base-cash", "2500.00"));
        long perDay = MoneyUtil.parseCents(plugin.getConfig().getString("daily-rewards.streak-bonus-per-day", "1000.00"));
        long payout = Math.max(100L, base + ((nextStreak - 1L) * perDay));
        economy.deposit(id, payout, "daily:day" + nextStreak);

        ItemStack bonusItem = switch (nextStreak) {
            case 1 -> new ItemStack(Material.COOKED_BEEF, 16);
            case 2 -> new ItemStack(Material.EXPERIENCE_BOTTLE, 16);
            case 3 -> new ItemStack(Material.GOLDEN_APPLE, 3);
            case 4 -> new ItemStack(Material.ENDER_PEARL, 8);
            case 5 -> new ItemStack(Material.DIAMOND, 4);
            case 6 -> new ItemStack(Material.WIND_CHARGE, 16);
            default -> new ItemStack(Material.TOTEM_OF_UNDYING, 1);
        };
        mailbox.deliverOrMail(player, bonusItem, "Daily Reward Day " + nextStreak);

        player.sendMessage(GuiTheme.mm(
                GuiTheme.SUCCESS + "<bold>🎁 DAILY REWARD (Day " + nextStreak + "/7)!</bold> "
                + GuiTheme.MUTED + "Received " + GuiTheme.GOLD + MoneyUtil.format(economy.symbol(), payout)
                + GuiTheme.MUTED + " + <white>" + bonusItem.getAmount() + "x " + bonusItem.getType().name().replace('_', ' ')
        ));
        return null;
    }

    public String claimDiscordReward(Player player) {
        UUID id = player.getUniqueId();
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("SELECT claimed_at FROM discord_rewards WHERE uuid = ?")) {
            ps.setString(1, id.toString());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return "You have already claimed your Discord Link Reward!";
            }
        } catch (SQLException e) {
            return "Database error: " + e.getMessage();
        }

        if (bridge.isHooked("DiscordSRV") && !isLinkedInDiscordSrv(id)) {
            return "Link your Discord account first by running /discord link in-game!";
        }

        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("INSERT INTO discord_rewards (uuid, claimed_at) VALUES (?, ?)")) {
            ps.setString(1, id.toString());
            ps.setLong(2, System.currentTimeMillis());
            ps.executeUpdate();
        } catch (SQLException e) {
            return "Database error: " + e.getMessage();
        }

        long bonus = MoneyUtil.parseCents(plugin.getConfig().getString("daily-rewards.discord-link-bonus", "10000.00"));
        if (bonus > 0) economy.deposit(id, bonus, "discord:link-reward");
        cosmetics.grantSpecialTag(id, "linked");
        mailbox.deliverOrMail(player, new ItemStack(Material.GOLDEN_APPLE, 4), "Discord Link Reward");

        player.sendMessage(GuiTheme.mm(
                GuiTheme.ACCENT + "<bold>✦ DISCORD REWARD CLAIMED!</bold> "
                + GuiTheme.MUTED + "Unlocked <gradient:#5865f2:#38bdf8>[✦ Linked]</gradient> tag + "
                + GuiTheme.GOLD + MoneyUtil.format(economy.symbol(), bonus) + GuiTheme.MUTED + " + 4x Golden Apples!"
        ));
        return null;
    }

    private boolean isLinkedInDiscordSrv(UUID uuid) {
        try {
            Class<?> srvClass = Class.forName("github.scarsz.discordsrv.DiscordSRV");
            Object srv = srvClass.getMethod("getPlugin").invoke(null);
            Object alm = srvClass.getMethod("getAccountLinkManager").invoke(srv);
            if (alm == null) return false;
            Method getDiscordId = alm.getClass().getMethod("getDiscordId", UUID.class);
            Object res = getDiscordId.invoke(alm, uuid);
            return res != null && !res.toString().isBlank();
        } catch (Throwable ignored) {
            return true; // If API differs, don't block player unfairly
        }
    }
}
