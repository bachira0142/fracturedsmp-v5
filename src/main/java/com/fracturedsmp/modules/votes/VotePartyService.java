package com.fracturedsmp.modules.votes;

import com.fracturedsmp.core.bossbar.BossBarAnnouncer;
import com.fracturedsmp.core.integrations.DiscordBridge;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.economy.EconomyService;
import com.fracturedsmp.economy.MoneyUtil;
import com.fracturedsmp.modules.crates.CratesService;
import com.fracturedsmp.modules.events.FractureDealerService;
import com.fracturedsmp.modules.mailbox.MailboxService;
import com.fracturedsmp.modules.shards.ShardsService;
import com.fracturedsmp.storage.DatabaseManager;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.io.IOException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Full Voting System & VoteParty Engine:
 *  - /vote shows clickable Vote GUI + clickable chat links
 *  - Admins can add/update/remove links LIVE after server start (/vote addlink, /vote removelink)
 *  - Per-vote rewards: Cash + Shards + Vote Crate Key + Streak Milestones (5x Relic Key, 25x Unstable Orbital Key!)
 *  - Hooks NuVotifier / VotifierPlus / VotingPlugin via reflection
 */
public final class VotePartyService implements Listener {
    public record VoteSite(String id, String name, String url) {}
    public record VoterTopEntry(UUID uuid, String name, int totalVotes, int streak) {}

    private final Plugin plugin;
    private final DatabaseManager db;
    private final EconomyService economy;
    private final ShardsService shards;
    private final MailboxService mailbox;
    private final FractureDealerService dealer;
    private final BossBarAnnouncer announcer;
    private final DiscordBridge discord;
    private CratesService crates;

    private File file;
    private YamlConfiguration cfg;
    private final List<VoteSite> sites = new ArrayList<>();
    private boolean votifierHooked = false;

    public VotePartyService(
            Plugin plugin, DatabaseManager db, EconomyService economy, ShardsService shards,
            MailboxService mailbox, FractureDealerService dealer, BossBarAnnouncer announcer, DiscordBridge discord
    ) {
        this.plugin = plugin;
        this.db = db;
        this.economy = economy;
        this.shards = shards;
        this.mailbox = mailbox;
        this.dealer = dealer;
        this.announcer = announcer;
        this.discord = discord;
    }

    public void setCrates(CratesService crates) { this.crates = crates; }

    public void reload() {
        this.file = new File(plugin.getDataFolder(), "votes.yml");
        if (!file.exists()) plugin.saveResource("votes.yml", false);
        this.cfg = YamlConfiguration.loadConfiguration(file);
        sites.clear();
        ConfigurationSection s = cfg.getConfigurationSection("sites");
        if (s != null) {
            for (String k : s.getKeys(false)) {
                ConfigurationSection sub = s.getConfigurationSection(k);
                if (sub != null) {
                    sites.add(new VoteSite(k.toLowerCase(Locale.ROOT),
                            sub.getString("name", k),
                            sub.getString("url", "https://fracturedsmp.mcsh.gg")));
                }
            }
        }
    }

    public static boolean isValidVoteUrl(String url) {
        if (url == null) return false;
        String u = url.trim().toLowerCase(Locale.ROOT);
        return (u.startsWith("https://") || u.startsWith("http://")) && u.length() >= 10 && !u.contains(" ");
    }

    /** Live admin command to add or update a vote site URL after server startup (zero restart!). */
    public String addOrUpdateSite(String rawId, String url, String displayName) {
        if (rawId == null || !rawId.matches("[A-Za-z0-9_-]{2,24}")) {
            return "Site ID must be 2-24 letters, numbers, underscores, or hyphens (e.g. site1, namemc).";
        }
        if (!isValidVoteUrl(url)) {
            return "URL must start with https:// or http:// (no spaces).";
        }
        String id = rawId.toLowerCase(Locale.ROOT);
        String name = (displayName == null || displayName.isBlank()) ? rawId : displayName.trim();
        cfg.set("sites." + id + ".name", name);
        cfg.set("sites." + id + ".url", url.trim());
        saveCfg();
        reload();
        return null;
    }

    public boolean removeSite(String rawId) {
        if (rawId == null) return false;
        String id = rawId.toLowerCase(Locale.ROOT);
        if (!cfg.contains("sites." + id)) return false;
        cfg.set("sites." + id, null);
        saveCfg();
        reload();
        return true;
    }

    @SuppressWarnings("unchecked")
    public void hookVotifierIfPresent() {
        if (votifierHooked) return;
        boolean hasVotifier = Bukkit.getPluginManager().isPluginEnabled("Votifier")
                || Bukkit.getPluginManager().isPluginEnabled("NuVotifier")
                || Bukkit.getPluginManager().isPluginEnabled("VotifierPlus");
        if (!hasVotifier) return;
        try {
            Class<? extends Event> eventClass = (Class<? extends Event>) Class.forName("com.vexsoftware.votifier.model.VotifierEvent");
            Bukkit.getPluginManager().registerEvent(eventClass, this, EventPriority.MONITOR, (listener, event) -> {
                try {
                    Object vote = eventClass.getMethod("getVote").invoke(event);
                    String username = (String) vote.getClass().getMethod("getUsername").invoke(vote);
                    String service = (String) vote.getClass().getMethod("getServiceName").invoke(vote);
                    if (username != null && !username.isBlank()) {
                        Bukkit.getScheduler().runTask(plugin, () -> recordVote(username, service == null ? "ServerList" : service));
                    }
                } catch (Throwable ignored) {}
            }, plugin, true);
            votifierHooked = true;
            plugin.getLogger().info("Hooked into Votifier/NuVotifier for automatic Vote Crate Keys & VoteParty!");
        } catch (Throwable ignored) {}
    }

    public List<VoteSite> getSites() { return new ArrayList<>(sites); }
    public int getCurrentVotes() { return cfg == null ? 0 : Math.max(0, cfg.getInt("voteparty.current-votes", 0)); }
    public int getVotesRequired() { return cfg == null ? 50 : Math.max(1, cfg.getInt("voteparty.votes-required", 50)); }
    public int getVotesRemaining() { return Math.max(0, getVotesRequired() - getCurrentVotes()); }

    public int getPlayerVotes(UUID uuid) {
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("SELECT total_votes FROM player_votes WHERE uuid = ?")) {
            ps.setString(1, uuid.toString());
            try (ResultSet rs = ps.executeQuery()) { if (rs.next()) return rs.getInt(1); }
        } catch (SQLException ignored) {}
        return 0;
    }

    public int getPlayerStreak(UUID uuid) {
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("SELECT streak FROM player_votes WHERE uuid = ?")) {
            ps.setString(1, uuid.toString());
            try (ResultSet rs = ps.executeQuery()) { if (rs.next()) return rs.getInt(1); }
        } catch (SQLException ignored) {}
        return 0;
    }

    public List<VoterTopEntry> getTopVoters(int limit) {
        List<VoterTopEntry> out = new ArrayList<>();
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement(
                     "SELECT uuid, player_name, total_votes, streak FROM player_votes WHERE total_votes > 0 ORDER BY total_votes DESC LIMIT ?")) {
            ps.setInt(1, Math.clamp(limit, 1, 20));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(new VoterTopEntry(
                            UUID.fromString(rs.getString(1)),
                            rs.getString(2) != null ? rs.getString(2) : "Voter",
                            rs.getInt(3), rs.getInt(4)));
                }
            }
        } catch (SQLException ignored) {}
        return out;
    }

    public void sendVoteLinks(Player p) {
        long cash = Math.max(0L, MoneyUtil.parseCents(cfg.getString("voteparty.per-vote-cash", "2500.00")));
        long sh = Math.max(0L, cfg.getLong("voteparty.per-vote-shards", 3L));
        p.sendMessage(GuiTheme.mm(GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"));
        p.sendMessage(GuiTheme.mm(GuiTheme.PRIMARY + "<bold>🗳 VOTE FOR FRACTURED SMP</bold> "
                + GuiTheme.MUTED + "(VoteParty: <white>" + getCurrentVotes() + "/" + getVotesRequired() + GuiTheme.MUTED + ")"));
        if (sites.isEmpty()) {
            p.sendMessage(GuiTheme.mm(GuiTheme.GOLD + "No vote links added yet! Admins: run <white>/vote addlink site1 https://... Name"));
        } else {
            int i = 1;
            for (VoteSite site : sites) {
                p.sendMessage(GuiTheme.mm(" " + GuiTheme.GOLD + "#" + (i++) + " ▸ <#38bdf8><click:open_url:'" + site.url() + "'><underlined>" + site.name()
                        + "</underlined></click></#38bdf8> " + GuiTheme.DARK + "— " + GuiTheme.SUCCESS + "+" + MoneyUtil.format(economy.symbol(), cash)
                        + " + " + sh + " Shards + 1x Vote Key"));
            }
        }
        p.sendMessage(GuiTheme.mm(GuiTheme.MUTED + "Your Votes: <white>" + getPlayerVotes(p.getUniqueId())
                + GuiTheme.DARK + " | " + GuiTheme.MUTED + "Streak: " + GuiTheme.GOLD + getPlayerStreak(p.getUniqueId()) + "x"));
        p.sendMessage(GuiTheme.mm(GuiTheme.ACCENT + "Milestones: <white>5 votes</white> → Relic Key | <white>25 votes</white> → Unstable Orbital Key!"));
        p.sendMessage(GuiTheme.mm(GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"));
    }

    public void recordVote(String playerName, String siteName) {
        if (cfg == null || !cfg.getBoolean("voteparty.enabled", true)) return;
        OfflinePlayer voter = Bukkit.getOfflinePlayer(playerName);
        UUID id = voter.getUniqueId();

        long perVoteCash = Math.max(0L, MoneyUtil.parseCents(cfg.getString("voteparty.per-vote-cash", "2500.00")));
        long perVoteShards = Math.max(0L, cfg.getLong("voteparty.per-vote-shards", 3L));
        String voteCrateId = cfg.getString("voteparty.per-vote-crate-id", "vote");

        if (perVoteCash > 0) economy.deposit(id, perVoteCash, "vote:" + siteName);
        if (perVoteShards > 0 && shards != null) shards.addShards(id, playerName, perVoteShards, "vote:" + siteName);

        // Give Vote Crate Key (via CratesService, or online/mailbox)
        if (crates != null) {
            Player online = voter.getPlayer();
            if (online != null && online.isOnline()) crates.giveKey(online, voteCrateId, 1);
            else mailbox.store(id, crates.createKey(voteCrateId, 1), "Vote Reward (" + siteName + ")");
        }

        // Persist player vote total & streak + check 5/25 vote bonus keys
        int[] updated = incrementPlayerVote(id, playerName);
        int totalVotes = updated[0];
        if (crates != null && totalVotes > 0) {
            if (totalVotes % 25 == 0) {
                Player online = voter.getPlayer();
                if (online != null && online.isOnline()) crates.giveKey(online, "unstable", 1);
                else mailbox.store(id, crates.createKey("unstable", 1), "25-Vote Milestone Key");
                Bukkit.broadcast(GuiTheme.mm(GuiTheme.UNSTABLE + "<bold>☢ 25-VOTE MILESTONE!</bold> <white>" + playerName
                        + GuiTheme.MUTED + " hit <white>" + totalVotes + " votes</white> and won an <white>Unstable Orbital Crate Key</white>!"));
            } else if (totalVotes % 5 == 0) {
                Player online = voter.getPlayer();
                if (online != null && online.isOnline()) crates.giveKey(online, "relic", 1);
                else mailbox.store(id, crates.createKey("relic", 1), "5-Vote Milestone Key");
            }
        }

        int next = getCurrentVotes() + 1;
        int req = getVotesRequired();
        cfg.set("voteparty.current-votes", next);
        saveCfg();

        Bukkit.broadcast(GuiTheme.mm(GuiTheme.ACCENT + "🗳 <white>" + playerName + GuiTheme.MUTED + " voted on <white>" + siteName
                + GuiTheme.MUTED + " (+1x Vote Key)! VoteParty: " + GuiTheme.GOLD + next + "/" + req));

        if (next >= req) {
            triggerVoteParty();
        }
    }

    private int[] incrementPlayerVote(UUID uuid, String name) {
        long now = System.currentTimeMillis();
        int total = 1;
        int streak = 1;
        try (Connection c = db.getConnection()) {
            try (PreparedStatement sel = c.prepareStatement("SELECT total_votes, streak, last_voted FROM player_votes WHERE uuid = ?")) {
                sel.setString(1, uuid.toString());
                try (ResultSet rs = sel.executeQuery()) {
                    if (rs.next()) {
                        total = rs.getInt(1) + 1;
                        long last = rs.getLong(3);
                        streak = (now - last <= 172_800_000L) ? rs.getInt(2) + 1 : 1;
                    }
                }
            }
            String sql = db.isMysql()
                    ? "INSERT INTO player_votes (uuid, player_name, total_votes, streak, last_voted) VALUES (?, ?, ?, ?, ?) ON DUPLICATE KEY UPDATE player_name=VALUES(player_name), total_votes=VALUES(total_votes), streak=VALUES(streak), last_voted=VALUES(last_voted)"
                    : "INSERT INTO player_votes (uuid, player_name, total_votes, streak, last_voted) VALUES (?, ?, ?, ?, ?) ON CONFLICT(uuid) DO UPDATE SET player_name=excluded.player_name, total_votes=excluded.total_votes, streak=excluded.streak, last_voted=excluded.last_voted";
            try (PreparedStatement ps = c.prepareStatement(sql)) {
                ps.setString(1, uuid.toString());
                ps.setString(2, name);
                ps.setInt(3, total);
                ps.setInt(4, streak);
                ps.setLong(5, now);
                ps.executeUpdate();
            }
        } catch (SQLException ignored) {}
        return new int[]{total, streak};
    }

    public void triggerVoteParty() {
        cfg.set("voteparty.current-votes", 0);
        saveCfg();

        long partyCash = Math.max(0L, MoneyUtil.parseCents(cfg.getString("voteparty.party-cash-reward", "15000.00")));
        boolean giveKey = cfg.getBoolean("voteparty.party-give-crate-key", true);
        String partyCrateId = cfg.getString("voteparty.party-crate-id", "unstable");
        int onlineCount = Bukkit.getOnlinePlayers().size();

        for (Player p : Bukkit.getOnlinePlayers()) {
            if (partyCash > 0) economy.deposit(p.getUniqueId(), partyCash, "voteparty:reward");
            if (giveKey) {
                if (crates != null) {
                    crates.giveKey(p, partyCrateId, 1);
                    crates.giveKey(p, "relic", 1);
                } else {
                    mailbox.deliverOrMail(p, dealer.createCrateKey(1), "VoteParty Reward");
                }
            }
            p.getWorld().spawnParticle(Particle.FIREWORK, p.getLocation().add(0, 1.5, 0), 25, 0.7, 0.7, 0.7, 0.12);
            p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 1.15f);
            p.showTitle(Title.title(
                    GuiTheme.mm(GuiTheme.GOLD + "<bold>🎉 VOTEPARTY! 🎉</bold>"),
                    GuiTheme.mm(GuiTheme.SUCCESS + "+" + MoneyUtil.format(economy.symbol(), partyCash) + (giveKey ? " + Orbital & Relic Keys!" : "!")),
                    Title.Times.times(Duration.ofMillis(200), Duration.ofSeconds(3), Duration.ofMillis(400))
            ));
        }

        Bukkit.broadcast(GuiTheme.mm(GuiTheme.GOLD + "<bold>🎉 SERVER VOTEPARTY TRIGGERED!</bold> "
                + GuiTheme.MUTED + "Every online player (<white>" + onlineCount + "</white>) received "
                + GuiTheme.SUCCESS + MoneyUtil.format(economy.symbol(), partyCash)
                + (giveKey ? " + 1x Unstable Orbital Key & 1x Relic Key" : "") + GuiTheme.MUTED + "!"));
        announcer.broadcastTimed(GuiTheme.GOLD + "<bold>🎉 VOTEPARTY REWARDS DELIVERED TO ALL PLAYERS!</bold>", BossBar.Color.YELLOW, 12);
        if (discord != null) {
            discord.sendEmbed(DiscordBridge.Channel.EVENTS,
                    "🎉 Server VoteParty Triggered!",
                    "**" + onlineCount + " online players** just received free Cash, Relic Keys & Unstable Orbital Keys! Keep voting on `fracturedsmp.mcsh.gg`!",
                    16776960);
        }
    }

    private void saveCfg() {
        try { cfg.save(file); } catch (IOException ignored) {}
    }
}
