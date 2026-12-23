package com.fracturedsmp.modules.votes;

import com.fracturedsmp.core.bossbar.BossBarAnnouncer;
import com.fracturedsmp.core.integrations.DiscordBridge;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.economy.EconomyService;
import com.fracturedsmp.economy.MoneyUtil;
import com.fracturedsmp.modules.events.FractureDealerService;
import com.fracturedsmp.modules.mailbox.MailboxService;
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
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

public final class VotePartyService implements Listener {
    public record VoteSite(String id, String name, String url) {}

    private final Plugin plugin;
    private final EconomyService economy;
    private final MailboxService mailbox;
    private final FractureDealerService dealer;
    private final BossBarAnnouncer announcer;
    private final DiscordBridge discord;

    private File file;
    private YamlConfiguration cfg;
    private final List<VoteSite> sites = new ArrayList<>();
    private boolean votifierHooked = false;

    public VotePartyService(
            Plugin plugin, EconomyService economy, MailboxService mailbox,
            FractureDealerService dealer, BossBarAnnouncer announcer, DiscordBridge discord
    ) {
        this.plugin = plugin;
        this.economy = economy;
        this.mailbox = mailbox;
        this.dealer = dealer;
        this.announcer = announcer;
        this.discord = discord;
    }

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
                    sites.add(new VoteSite(k, sub.getString("name", k), sub.getString("url", "https://fracturedsmp.mcsh.gg")));
                }
            }
        }
    }

    @SuppressWarnings("unchecked")
    public void hookVotifierIfPresent() {
        if (votifierHooked) return;
        if (!Bukkit.getPluginManager().isPluginEnabled("Votifier")) return;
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
            plugin.getLogger().info("Hooked into NuVotifier for automatic VoteParty tracking!");
        } catch (Throwable ignored) {}
    }

    public List<VoteSite> getSites() { return new ArrayList<>(sites); }
    public int getCurrentVotes() { return cfg == null ? 0 : Math.max(0, cfg.getInt("voteparty.current-votes", 0)); }
    public int getVotesRequired() { return cfg == null ? 50 : Math.max(1, cfg.getInt("voteparty.votes-required", 50)); }
    public int getVotesRemaining() { return Math.max(0, getVotesRequired() - getCurrentVotes()); }

    public void sendVoteLinks(Player p) {
        p.sendMessage(GuiTheme.mm(GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"));
        p.sendMessage(GuiTheme.mm(GuiTheme.PRIMARY + "<bold>🗳 VOTE FOR FRACTURED SMP</bold> " + GuiTheme.MUTED + "(VoteParty: <white>" + getCurrentVotes() + "/" + getVotesRequired() + GuiTheme.MUTED + ")"));
        for (VoteSite site : sites) {
            p.sendMessage(GuiTheme.mm(" " + GuiTheme.GOLD + "▸ <click:open_url:'" + site.url() + "'><underlined>" + site.name() + "</underlined></click> " + GuiTheme.DARK + "— " + GuiTheme.SUCCESS + "+$2,500"));
        }
        p.sendMessage(GuiTheme.mm(GuiTheme.MUTED + "Every <white>" + getVotesRequired() + " votes</white> drops a free Crate Key & Cash to everyone online!"));
        p.sendMessage(GuiTheme.mm(GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"));
    }

    public void recordVote(String playerName, String siteName) {
        if (cfg == null || !cfg.getBoolean("voteparty.enabled", true)) return;
        OfflinePlayer voter = Bukkit.getOfflinePlayer(playerName);
        long perVote = Math.max(0L, MoneyUtil.parseCents(cfg.getString("voteparty.per-vote-cash", "2500.00")));
        if (perVote > 0) {
            economy.deposit(voter.getUniqueId(), perVote, "vote:" + siteName);
        }

        int next = getCurrentVotes() + 1;
        int req = getVotesRequired();
        cfg.set("voteparty.current-votes", next);
        saveCfg();

        Bukkit.broadcast(GuiTheme.mm(GuiTheme.ACCENT + "🗳 <white>" + playerName + GuiTheme.MUTED + " voted on <white>" + siteName
                + GuiTheme.MUTED + "! VoteParty: " + GuiTheme.GOLD + next + "/" + req));

        if (next >= req) {
            triggerVoteParty();
        }
    }

    public void triggerVoteParty() {
        cfg.set("voteparty.current-votes", 0);
        saveCfg();

        long partyCash = Math.max(0L, MoneyUtil.parseCents(cfg.getString("voteparty.party-cash-reward", "15000.00")));
        boolean giveKey = cfg.getBoolean("voteparty.party-give-crate-key", true);
        int onlineCount = Bukkit.getOnlinePlayers().size();

        for (Player p : Bukkit.getOnlinePlayers()) {
            if (partyCash > 0) economy.deposit(p.getUniqueId(), partyCash, "voteparty:reward");
            if (giveKey) mailbox.deliverOrMail(p, dealer.createCrateKey(1), "VoteParty Reward");
            p.getWorld().spawnParticle(Particle.FIREWORK, p.getLocation().add(0, 1.5, 0), 25, 0.7, 0.7, 0.7, 0.12);
            p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 1.15f);
            p.showTitle(Title.title(
                    GuiTheme.mm(GuiTheme.GOLD + "<bold>🎉 VOTEPARTY! 🎉</bold>"),
                    GuiTheme.mm(GuiTheme.SUCCESS + "+" + MoneyUtil.format(economy.symbol(), partyCash) + (giveKey ? " + 1x Crate Key!" : "!")),
                    Title.Times.times(Duration.ofMillis(200), Duration.ofSeconds(3), Duration.ofMillis(400))
            ));
        }

        Bukkit.broadcast(GuiTheme.mm(GuiTheme.GOLD + "<bold>🎉 SERVER VOTEPARTY TRIGGERED!</bold> "
                + GuiTheme.MUTED + "Every online player (<white>" + onlineCount + "</white>) received "
                + GuiTheme.SUCCESS + MoneyUtil.format(economy.symbol(), partyCash) + (giveKey ? " + 1x Fracture Relic Crate Key" : "") + GuiTheme.MUTED + "!"));
        announcer.broadcastTimed(GuiTheme.GOLD + "<bold>🎉 VOTEPARTY REWARDS DELIVERED TO ALL PLAYERS!</bold>", BossBar.Color.YELLOW, 12);
        if (discord != null) {
            discord.sendEmbed(DiscordBridge.Channel.EVENTS,
                    "🎉 Server VoteParty Triggered!",
                    "**" + onlineCount + " online players** just received free Cash & Fracture Crate Keys! Keep voting on `fracturedsmp.mcsh.gg`!",
                    16776960);
        }
    }

    private void saveCfg() {
        try { cfg.save(file); } catch (IOException ignored) {}
    }
}
