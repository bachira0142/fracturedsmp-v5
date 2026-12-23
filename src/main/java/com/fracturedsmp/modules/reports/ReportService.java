package com.fracturedsmp.modules.reports;

import com.fracturedsmp.core.config.SoundProfile;
import com.fracturedsmp.core.integrations.DiscordBridge;
import com.fracturedsmp.core.perf.PerformanceGuardrail;
import com.fracturedsmp.core.security.AuditService;
import com.fracturedsmp.core.ui.GuiTheme;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class ReportService {
    private final Plugin plugin;
    private final DiscordBridge discord;
    private final PerformanceGuardrail guardrail;
    private final AuditService audit;
    private final SoundProfile sounds;
    private final Map<UUID, Long> cooldowns = new ConcurrentHashMap<>();

    public ReportService(Plugin plugin, DiscordBridge discord, PerformanceGuardrail guardrail, AuditService audit, SoundProfile sounds) {
        this.plugin = plugin;
        this.discord = discord;
        this.guardrail = guardrail;
        this.audit = audit;
        this.sounds = sounds;
    }

    private long checkCooldown(UUID id) {
        long now = System.currentTimeMillis();
        long until = cooldowns.getOrDefault(id, 0L);
        if (now < until) return (until - now + 999L) / 1000L;
        cooldowns.put(id, now + 60_000L);
        return 0L;
    }

    public String submitPlayerReport(Player reporter, String targetName, String reason) {
        if (reporter.getName().equalsIgnoreCase(targetName)) return "You cannot report yourself.";
        long cd = checkCooldown(reporter.getUniqueId());
        if (cd > 0) return "Please wait " + cd + "s before submitting another report.";

        OfflinePlayer target = Bukkit.getOfflinePlayer(targetName);
        Location l = reporter.getLocation();
        String coords = l.getBlockX() + ", " + l.getBlockY() + ", " + l.getBlockZ() + " (" + l.getWorld().getName() + ")";
        String perf = String.format(Locale.US, "TPS %.1f | MSPT %.1fms", guardrail.getTps(), guardrail.getMspt());

        String embedBody = "**Reporter:** " + reporter.getName() + " (`" + reporter.getUniqueId() + "`)\n"
                + "**Reported Player:** " + targetName + " (`" + target.getUniqueId() + "`)\n"
                + "**Reason:** " + reason + "\n"
                + "**Location:** `" + coords + "`\n"
                + "**Server Health:** " + perf;

        discord.sendEmbed(DiscordBridge.Channel.STAFF, "🚨 Player Report: " + targetName, embedBody, 15158332);
        audit.log(reporter.getName(), "PLAYER_REPORT", targetName + " -> " + reason);

        String staffMsg = GuiTheme.DANGER + "<bold>🚨 REPORT:</bold> <white>" + reporter.getName()
                + GuiTheme.MUTED + " reported <white>" + targetName + GuiTheme.MUTED + " for: " + GuiTheme.GOLD + reason;
        for (Player s : Bukkit.getOnlinePlayers()) {
            if (s.hasPermission("fractured.staff.menu")) {
                s.sendMessage(GuiTheme.mm(staffMsg));
                sounds.play(s, SoundProfile.Cue.BROADCAST);
            }
        }
        sounds.play(reporter, SoundProfile.Cue.SUCCESS);
        reporter.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "✔ Report sent to Staff & Discord! Thank you for keeping FracturedSMP fair."));
        return null;
    }


    public String submitClip(Player player, String url, String caption) {
        if (!url.startsWith("https://") && !url.startsWith("http://")) {
            return "Please paste a valid YouTube Shorts, TikTok, or Instagram Reel link (starting with https://).";
        }
        long cd = checkCooldown(player.getUniqueId());
        if (cd > 0) return "Please wait " + cd + "s before submitting another clip.";

        String safeCap = (caption == null || caption.isBlank()) ? "Weekly #clip-of-the-week Entry!" : caption;
        String body = "**Creator:** " + player.getName() + "\n"
                + "**Caption:** " + safeCap + "\n"
                + "**Clip Link:** " + url + "\n"
                + "*React with 🔥 to vote for this week's Cosmetic Key winner!*";
        discord.sendEmbed(DiscordBridge.Channel.CLIPS, "🎬 #clip-of-the-week Submission", body, 10181046);
        sounds.play(player, SoundProfile.Cue.SUCCESS);
        player.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "🎬 Clip submitted to <white>#clip-of-the-week</white> in Discord! Good luck!"));
        return null;
    }

    public String submitBugReport(Player reporter, String details) {
        long cd = checkCooldown(reporter.getUniqueId());
        if (cd > 0) return "Please wait " + cd + "s before submitting another bug report.";

        Location l = reporter.getLocation();
        String coords = l.getBlockX() + ", " + l.getBlockY() + ", " + l.getBlockZ() + " (" + l.getWorld().getName() + ")";
        String perf = String.format(Locale.US, "TPS %.1f | MSPT %.1fms", guardrail.getTps(), guardrail.getMspt());

        String embedBody = "**Reporter:** " + reporter.getName() + " (`" + reporter.getUniqueId() + "`)\n"
                + "**Bug Details:** " + details + "\n"
                + "**Location:** `" + coords + "`\n"
                + "**Server Health:** " + perf;

        discord.sendEmbed(DiscordBridge.Channel.STAFF, "🐞 In-Game Bug Report", embedBody, 16753920);
        audit.log(reporter.getName(), "BUG_REPORT", details);

        for (Player s : Bukkit.getOnlinePlayers()) {
            if (s.hasPermission("fractured.staff.menu")) {
                s.sendMessage(GuiTheme.mm(GuiTheme.GOLD + "<bold>🐞 BUG REPORT:</bold> <white>" + reporter.getName() + GuiTheme.DARK + " » " + GuiTheme.MUTED + details));
            }
        }
        sounds.play(reporter, SoundProfile.Cue.SUCCESS);
        reporter.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "✔ Bug report sent straight to our Dev & Staff Discord channel!"));
        return null;
    }
}
