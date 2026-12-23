package com.fracturedsmp.modules.donations;

import com.fracturedsmp.core.bossbar.BossBarAnnouncer;
import com.fracturedsmp.core.integrations.DiscordBridge;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.modules.cosmetics.CosmeticsService;
import com.fracturedsmp.storage.DatabaseManager;
import net.kyori.adventure.bossbar.BossBar;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.io.IOException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class DonationGoalService {
    public record SupporterEntry(String name, double totalAmount) {}

    private final Plugin plugin;
    private final DatabaseManager db;
    private final CosmeticsService cosmetics;
    private final BossBarAnnouncer announcer;
    private DiscordBridge discord;

    private File file;
    private YamlConfiguration cfg;

    public DonationGoalService(Plugin plugin, DatabaseManager db, CosmeticsService cosmetics, BossBarAnnouncer announcer) {
        this.plugin = plugin;
        this.db = db;
        this.cosmetics = cosmetics;
        this.announcer = announcer;
    }

    public void setDiscord(DiscordBridge discord) { this.discord = discord; }

    public void reload() {
        this.file = new File(plugin.getDataFolder(), "donations.yml");
        if (!file.exists()) plugin.saveResource("donations.yml", false);
        this.cfg = YamlConfiguration.loadConfiguration(file);
    }

    public String getTitle() { return cfg.getString("goal.title", "Upgrade Server Slots & RAM"); }
    public String getCurrency() { return cfg.getString("goal.currency", "$"); }
    public double getTarget() { return Math.max(1.0, cfg.getDouble("goal.target", 25.0)); }
    public double getRaised() { return Math.max(0.0, cfg.getDouble("goal.raised", 0.0)); }
    public String getStoreUrl() { return cfg.getString("goal.store-url", "https://discord.gg/fracturedsmp"); }
    public String getMessage() { return cfg.getString("goal.message", "Support the server upgrade!"); }
    public List<String> getPerks() { return cfg.getStringList("goal.perks"); }

    public int getPercent() {
        return (int) Math.min(100L, Math.round((getRaised() / getTarget()) * 100.0));
    }

    public String buildProgressBar() {
        int pct = getPercent();
        int filled = pct / 10;
        StringBuilder sb = new StringBuilder("<#475569>[<#4ade80>");
        for (int i = 0; i < 10; i++) {
            if (i == filled) sb.append("<#475569>");
            sb.append("█");
        }
        sb.append("<#475569>] <white>").append(pct).append("%");
        return sb.toString();
    }

    public void recordDonation(String playerName, double amount) {
        if (amount <= 0) return;
        double newRaised = getRaised() + amount;
        cfg.set("goal.raised", newRaised);
        saveCfg();

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try (Connection c = db.getConnection();
                 PreparedStatement ps = c.prepareStatement("INSERT INTO donation_logs (player_name, amount, created_at) VALUES (?, ?, ?)")) {
                ps.setString(1, playerName);
                ps.setDouble(2, amount);
                ps.setLong(3, System.currentTimeMillis());
                ps.executeUpdate();
            } catch (SQLException ignored) {}
        });

        OfflinePlayer target = Bukkit.getOfflinePlayer(playerName);
        cosmetics.grantSpecialTag(target.getUniqueId(), "supporter");

        String amtStr = String.format(Locale.US, "%s%.2f", getCurrency(), amount);
        Bukkit.broadcast(GuiTheme.mm(
                GuiTheme.GOLD + "<bold>❤ SERVER SUPPORTER!</bold> <white>" + playerName
                + GuiTheme.MUTED + " donated " + GuiTheme.SUCCESS + amtStr
                + GuiTheme.MUTED + " toward <white>" + getTitle() + GuiTheme.MUTED + "! (" + getPercent() + "% funded)"
        ));
        announcer.broadcastTimed(GuiTheme.GOLD + "❤ Thank you " + playerName + " (" + amtStr + ")! Goal: " + getPercent() + "%", BossBar.Color.PINK, 12);
        if (discord != null) discord.sendEmbed(DiscordBridge.Channel.DONATIONS, "❤ New Server Supporter!", "**" + playerName + "** donated **" + amtStr + "** toward **" + getTitle() + "**!\nProgress: **" + getPercent() + "%**", 15277667);
    }

    public void setGoal(double target, String title) {
        cfg.set("goal.target", Math.max(1.0, target));
        if (title != null && !title.isBlank()) cfg.set("goal.title", title.trim());
        saveCfg();
    }

    public void resetProgress() {
        cfg.set("goal.raised", 0.0);
        saveCfg();
    }

    public List<SupporterEntry> getTopSupporters(int limit) {
        List<SupporterEntry> out = new ArrayList<>();
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("SELECT player_name, SUM(amount) AS total FROM donation_logs GROUP BY player_name ORDER BY total DESC LIMIT ?")) {
            ps.setInt(1, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) out.add(new SupporterEntry(rs.getString(1), rs.getDouble(2)));
            }
        } catch (SQLException ignored) {}
        return out;
    }

    private void saveCfg() {
        try { cfg.save(file); } catch (IOException ignored) {}
    }
}
