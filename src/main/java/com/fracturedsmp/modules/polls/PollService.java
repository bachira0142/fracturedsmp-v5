package com.fracturedsmp.modules.polls;

import com.fracturedsmp.core.config.SoundProfile;
import com.fracturedsmp.core.integrations.DiscordBridge;
import com.fracturedsmp.core.ui.GuiTheme;
import net.kyori.adventure.bossbar.BossBar;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class PollService implements Listener {
    private final Plugin plugin;
    private final DiscordBridge discord;
    private final SoundProfile sounds;

    private volatile String activeQuestion;
    private volatile List<String> activeOptions = List.of();
    private volatile long startedAt;
    private volatile long endsAt;
    private final Map<UUID, Integer> votes = new ConcurrentHashMap<>();
    private BossBar pollBar;
    private BukkitTask ticker;

    public PollService(Plugin plugin, DiscordBridge discord, SoundProfile sounds) {
        this.plugin = plugin;
        this.discord = discord;
        this.sounds = sounds;
    }

    public void shutdown() {
        endPoll(false);
    }

    public boolean isPollActive() { return activeQuestion != null; }

    public String startPoll(int durationSec, String question, List<String> options) {
        if (isPollActive()) return "A poll is already running! End it with /poll end first.";
        if (question == null || question.isBlank()) return "Poll question cannot be empty.";
        if (options.size() < 2 || options.size() > 4) return "Provide between 2 and 4 options separated by '|'.";

        int secs = Math.clamp(durationSec, 20, 600);
        this.activeQuestion = question.trim();
        this.activeOptions = new ArrayList<>(options);
        this.votes.clear();
        this.startedAt = System.currentTimeMillis();
        this.endsAt = this.startedAt + (secs * 1000L);

        this.pollBar = BossBar.bossBar(GuiTheme.mm(buildBarText()), 1.0f, BossBar.Color.BLUE, BossBar.Overlay.PROGRESS);
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.showBossBar(pollBar);
            sounds.play(p, SoundProfile.Cue.BROADCAST);
        }

        broadcastPollPrompt(secs);
        ticker = Bukkit.getScheduler().runTaskTimer(plugin, this::tickPoll, 20L, 20L);
        return null;
    }

    public String castVote(Player voter, int optionOneBased) {
        if (!isPollActive()) return "There is no active poll right now.";
        int idx = optionOneBased - 1;
        if (idx < 0 || idx >= activeOptions.size()) {
            return "Invalid option! Choose 1 to " + activeOptions.size() + ".";
        }
        votes.put(voter.getUniqueId(), idx);
        sounds.play(voter, SoundProfile.Cue.CLICK);
        voter.sendActionBar(GuiTheme.mm(GuiTheme.SUCCESS + "✔ Voted for <white>" + activeOptions.get(idx) + GuiTheme.MUTED + " (" + votes.size() + " total votes)"));
        return null;
    }

    public void sendStatus(Player p) {
        if (!isPollActive()) {
            p.sendMessage(GuiTheme.mm(GuiTheme.MUTED + "No active server poll right now."));
            return;
        }
        int rem = (int) Math.max(0L, (endsAt - System.currentTimeMillis()) / 1000L);
        p.sendMessage(GuiTheme.mm(GuiTheme.PRIMARY + "<bold>📊 LIVE POLL (" + rem + "s left):</bold> <white>" + activeQuestion));
        for (int i = 0; i < activeOptions.size(); i++) {
            int num = i + 1;
            p.sendMessage(GuiTheme.mm(" <#4ade80><click:run_command:'/poll vote " + num + "'>[Vote #" + num + "]</click></#4ade80> <white>" + activeOptions.get(i)));
        }
    }

    public String endPoll(boolean announce) {
        if (!isPollActive()) return "No poll is currently running.";
        String q = activeQuestion;
        List<String> opts = List.copyOf(activeOptions);
        int[] counts = new int[opts.size()];
        for (int v : votes.values()) if (v >= 0 && v < counts.length) counts[v]++;
        int total = votes.size();

        activeQuestion = null;
        activeOptions = List.of();
        votes.clear();
        if (ticker != null) { ticker.cancel(); ticker = null; }
        if (pollBar != null) {
            for (Player p : Bukkit.getOnlinePlayers()) p.hideBossBar(pollBar);
            pollBar = null;
        }

        if (announce) {
            StringBuilder chat = new StringBuilder();
            StringBuilder disc = new StringBuilder("**Question:** " + q + "\n**Total Votes:** " + total + "\n");
            chat.append(GuiTheme.DARK).append("━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━\n");
            chat.append(GuiTheme.PRIMARY).append("<bold>📊 POLL RESULTS:</bold> <white>").append(q).append(" ").append(GuiTheme.MUTED).append("(").append(total).append(" votes)\n");
            for (int i = 0; i < opts.size(); i++) {
                int pct = total == 0 ? 0 : (int) Math.round((counts[i] * 100.0) / total);
                chat.append(" ").append(GuiTheme.GOLD).append("#").append(i + 1).append(" <white>").append(opts.get(i))
                    .append(" ").append(GuiTheme.DARK).append("— ").append(GuiTheme.SUCCESS).append(counts[i]).append(" votes (").append(pct).append("%)\n");
                disc.append("• **").append(opts.get(i)).append(":** ").append(counts[i]).append(" votes (").append(pct).append("%)\n");
            }
            chat.append(GuiTheme.DARK).append("━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━");
            Bukkit.broadcast(GuiTheme.mm(chat.toString()));
            if (discord != null) {
                discord.sendEmbed(DiscordBridge.Channel.EVENTS, "📊 In-Game Poll Results", disc.toString(), 3447003);
            }
        }
        return null;
    }

    private void broadcastPollPrompt(int secs) {
        StringBuilder sb = new StringBuilder();
        sb.append(GuiTheme.DARK).append("━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━\n");
        sb.append(GuiTheme.PRIMARY).append("<bold>📊 SERVER POLL (").append(secs).append("s):</bold> <white>").append(activeQuestion).append("\n");
        for (int i = 0; i < activeOptions.size(); i++) {
            int num = i + 1;
            sb.append(" <#4ade80><bold><click:run_command:'/poll vote ").append(num).append("'>[Vote #").append(num).append("]</click></bold></#4ade80> <white>")
              .append(activeOptions.get(i)).append("\n");
        }
        sb.append(GuiTheme.MUTED).append("Click an option above to shape FracturedSMP!\n");
        sb.append(GuiTheme.DARK).append("━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━");
        Bukkit.broadcast(GuiTheme.mm(sb.toString()));
    }

    private void tickPoll() {
        if (!isPollActive()) return;
        long rem = endsAt - System.currentTimeMillis();
        if (rem <= 0) {
            endPoll(true);
            return;
        }
        if (pollBar != null) {
            pollBar.name(GuiTheme.mm(buildBarText()));
            pollBar.progress(Math.clamp((float) rem / Math.max(1L, endsAt - startedAt), 0f, 1f));
        }
    }

    private String buildBarText() {
        long s = Math.max(0L, (endsAt - System.currentTimeMillis()) / 1000L);
        return GuiTheme.PRIMARY + "<bold>📊 POLL:</bold> <white>" + activeQuestion
                + GuiTheme.DARK + " | " + GuiTheme.GOLD + String.format(Locale.US, "%02d:%02d", s / 60, s % 60)
                + GuiTheme.MUTED + " (" + votes.size() + " votes)";
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        if (isPollActive() && pollBar != null) event.getPlayer().showBossBar(pollBar);
    }
}
