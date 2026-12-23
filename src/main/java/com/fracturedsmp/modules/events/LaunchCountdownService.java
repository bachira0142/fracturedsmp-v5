package com.fracturedsmp.modules.events;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.integrations.DiscordBridge;
import com.fracturedsmp.core.ui.GuiTheme;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.FireworkEffect;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.entity.Firework;
import org.bukkit.entity.Player;
import org.bukkit.inventory.meta.FireworkMeta;
import org.bukkit.scheduler.BukkitTask;

import java.time.Duration;

/**
 * Dramatic Hard Launch Countdown (/fs launch <seconds|cancel|status>):
 *  - Animated BossBar + Title countdown (60s, 30s, 10..1)
 *  - Automatically disables Maintenance Mode, ensures 5,000x5,000 border,
 *    fires celebration fireworks, and posts a "Season 1 Live!" Discord embed.
 */
public final class LaunchCountdownService {
    private final FracturedSMPPlugin plugin;
    private BukkitTask task;
    private BossBar bar;
    private int totalSeconds = 60;
    private int remaining = -1;

    public LaunchCountdownService(FracturedSMPPlugin plugin) {
        this.plugin = plugin;
    }

    public boolean isRunning() { return remaining >= 0; }
    public int getRemainingSeconds() { return Math.max(0, remaining); }

    public void shutdown() {
        cancel(false);
    }

    public void startCountdown(int seconds) {
        cancel(false);
        this.totalSeconds = Math.clamp(seconds, 5, 3600);
        this.remaining = this.totalSeconds;
        this.bar = BossBar.bossBar(
                GuiTheme.mm(GuiTheme.PRIMARY + "<bold>🚀 FRACTURED SMP LAUNCH IN " + format(remaining) + "!</bold>"),
                1.0f,
                BossBar.Color.PURPLE,
                BossBar.Overlay.NOTCHED_10
        );
        for (Player p : Bukkit.getOnlinePlayers()) p.showBossBar(bar);
        Bukkit.broadcast(GuiTheme.mm(
                GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━\n"
                + GuiTheme.PRIMARY + "<bold>🚀 HARD LAUNCH COUNTDOWN STARTED!</bold>\n"
                + GuiTheme.GOLD + "FracturedSMP v5.0 Season 1 launches in <white>" + format(remaining) + "</white>!\n"
                + GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"
        ));
        this.task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 20L, 20L);
    }

    public boolean cancel(boolean announce) {
        if (task != null) { task.cancel(); task = null; }
        boolean active = remaining >= 0;
        remaining = -1;
        if (bar != null) {
            for (Player p : Bukkit.getOnlinePlayers()) p.hideBossBar(bar);
            bar = null;
        }
        if (active && announce) {
            Bukkit.broadcast(GuiTheme.mm(GuiTheme.GOLD + "🚀 Hard Launch countdown cancelled."));
        }
        return active;
    }

    private void tick() {
        remaining--;
        if (bar != null) {
            bar.name(GuiTheme.mm(GuiTheme.PRIMARY + "<bold>🚀 FRACTURED SMP LAUNCH IN " + format(remaining) + "!</bold>"));
            bar.progress(Math.clamp((float) remaining / Math.max(1, totalSeconds), 0f, 1f));
            for (Player p : Bukkit.getOnlinePlayers()) p.showBossBar(bar);
        }

        if (remaining == 60 || remaining == 30 || remaining == 15 || (remaining <= 10 && remaining > 0)) {
            for (Player p : Bukkit.getOnlinePlayers()) {
                p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 1.0f, remaining <= 3 ? 1.8f : 1.2f);
                if (remaining <= 10) {
                    p.showTitle(Title.title(
                            GuiTheme.mm(GuiTheme.GOLD + "<bold>" + remaining + "</bold>"),
                            GuiTheme.mm(GuiTheme.PRIMARY + "Get ready for FracturedSMP Season 1!"),
                            Title.Times.times(Duration.ofMillis(100), Duration.ofMillis(800), Duration.ofMillis(100))
                    ));
                }
            }
        }

        if (remaining <= 0) {
            cancel(false);
            executeLaunch();
        }
    }

    private void executeLaunch() {
        if (plugin.isMaintenanceMode()) {
            plugin.toggleMaintenance();
        }
        if (plugin.getWorldBorder().getCurrentSize() > 100_000.0) {
            plugin.getWorldBorder().initTightBorder(0);
        }

        for (Player p : Bukkit.getOnlinePlayers()) {
            p.playSound(p.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 0.9f, 1.0f);
            p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 1.1f);
            p.showTitle(Title.title(
                    GuiTheme.mm(GuiTheme.PRIMARY + "<bold>✦ FRACTURED SMP IS LIVE! ✦</bold>"),
                    GuiTheme.mm(GuiTheme.SUCCESS + "Run /rtp, build your team & dominate Season 1!"),
                    Title.Times.times(Duration.ofMillis(250), Duration.ofSeconds(4), Duration.ofMillis(600))
            ));
            spawnLaunchFirework(p.getLocation());
        }

        Bukkit.broadcast(GuiTheme.mm(
                GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━\n"
                + GuiTheme.PRIMARY + "<bold>🚀 FRACTURED SMP v5.0 — SEASON 1 IS OFFICIALLY LIVE!</bold>\n"
                + GuiTheme.SUCCESS + "✔ Maintenance OFF · 5,000×5,000 Border Active · 100% Non-P2W\n"
                + GuiTheme.GOLD + "Type <white>/menu</white> or <white>/rtp</white> to begin your journey!\n"
                + GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"
        ));

        plugin.getDiscord().sendEmbed(
                DiscordBridge.Channel.EVENTS,
                "🚀 FRACTURED SMP SEASON 1 IS LIVE!",
                "Join right now on **`fracturedsmp.mcsh.gg`** (Java 1.20–1.21.11 + Bedrock)!\n"
                        + "• 5,000×5,000 Action-Packed World Border\n"
                        + "• Rotating Fracture Events, 1-of-1 Artifacts & Dimension Wars\n"
                        + "• 100% Non-P2W · Free `[Media]` Rank · Weekly Clip Contests!",
                3066993
        );
    }

    private void spawnLaunchFirework(Location loc) {
        if (loc.getWorld() == null) return;
        loc.getWorld().spawn(loc.clone().add(0, 1.5, 0), Firework.class, fw -> {
            FireworkMeta fm = fw.getFireworkMeta();
            fm.setPower(1);
            fm.addEffect(FireworkEffect.builder()
                    .with(FireworkEffect.Type.BALL_LARGE)
                    .withColor(Color.AQUA, Color.PURPLE)
                    .withFade(Color.YELLOW)
                    .trail(true)
                    .build());
            fw.setFireworkMeta(fm);
        });
    }

    private static String format(int s) {
        if (s >= 60) return (s / 60) + "m " + (s % 60) + "s";
        return s + "s";
    }
}
