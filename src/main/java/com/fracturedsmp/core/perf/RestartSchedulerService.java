package com.fracturedsmp.core.perf;

import com.fracturedsmp.core.combat.CombatTagService;
import com.fracturedsmp.core.config.SoundProfile;
import com.fracturedsmp.core.ui.GuiTheme;
import net.kyori.adventure.bossbar.BossBar;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.time.LocalTime;

public final class RestartSchedulerService {
    private final Plugin plugin;
    private final CombatTagService combat;
    private final SoundProfile sounds;

    private BukkitTask dailyWatcher;
    private BukkitTask countdownTask;
    private BossBar restartBar;
    private volatile int remainingSeconds = -1;
    private volatile int initialSeconds = 300;
    private boolean triggeredToday = false;

    public RestartSchedulerService(Plugin plugin, CombatTagService combat, SoundProfile sounds) {
        this.plugin = plugin;
        this.combat = combat;
        this.sounds = sounds;
    }

    public void start() {
        stopDailyWatcher();
        if (!plugin.getConfig().getBoolean("scheduled-restart.enabled", true)) return;
        dailyWatcher = Bukkit.getScheduler().runTaskTimer(plugin, this::checkDailyClock, 200L, 400L);
    }

    public void shutdown() {
        stopDailyWatcher();
        cancelRestart(false);
    }

    private void stopDailyWatcher() {
        if (dailyWatcher != null) { dailyWatcher.cancel(); dailyWatcher = null; }
    }

    private void checkDailyClock() {
        if (remainingSeconds >= 0) return;
        String targetStr = plugin.getConfig().getString("scheduled-restart.daily-time", "04:00");
        LocalTime target;
        try {
            target = LocalTime.parse(targetStr.trim());
        } catch (Exception ex) {
            return;
        }
        LocalTime now = LocalTime.now();
        // Trigger 5 minutes before target restart time
        LocalTime warnTime = target.minusMinutes(5);
        if (now.getHour() == warnTime.getHour() && now.getMinute() == warnTime.getMinute()) {
            if (!triggeredToday) {
                triggeredToday = true;
                scheduleRestart(300, "Daily Scheduled Optimization Restart");
            }
        } else if (now.getHour() != warnTime.getHour()) {
            triggeredToday = false;
        }
    }

    public boolean isRestarting() { return remainingSeconds >= 0; }
    public int getRemainingSeconds() { return Math.max(0, remainingSeconds); }

    public void scheduleRestart(int seconds, String reason) {
        cancelRestart(false);
        this.initialSeconds = Math.max(10, seconds);
        this.remainingSeconds = this.initialSeconds;

        this.restartBar = BossBar.bossBar(
                GuiTheme.mm(buildBarText()),
                1.0f,
                BossBar.Color.YELLOW,
                BossBar.Overlay.NOTCHED_10
        );
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.showBossBar(restartBar);
            sounds.play(p, SoundProfile.Cue.BROADCAST);
        }
        Bukkit.broadcast(GuiTheme.mm(
                GuiTheme.GOLD + "<bold>⚠ SERVER RESTART SCHEDULED!</bold> "
                + GuiTheme.MUTED + "Rebooting in <white>" + formatTime(remainingSeconds)
                + GuiTheme.MUTED + " (" + reason + "). Combat-tagging disables automatically at 30s!"
        ));

        countdownTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickCountdown, 20L, 20L);
    }

    public boolean cancelRestart(boolean announce) {
        if (countdownTask != null) { countdownTask.cancel(); countdownTask = null; }
        boolean wasActive = remainingSeconds >= 0;
        remainingSeconds = -1;
        combat.setRestartSafeMode(false);
        if (restartBar != null) {
            for (Player p : Bukkit.getOnlinePlayers()) p.hideBossBar(restartBar);
            restartBar = null;
        }
        if (wasActive && announce) {
            Bukkit.broadcast(GuiTheme.mm(GuiTheme.SUCCESS + "✔ Scheduled server restart has been CANCELLED."));
        }
        return wasActive;
    }

    private void tickCountdown() {
        remainingSeconds--;
        int safeWindow = Math.max(10, plugin.getConfig().getInt("scheduled-restart.combat-safe-seconds", 30));

        if (remainingSeconds == safeWindow) {
            combat.setRestartSafeMode(true);
            combat.clearAllTagsForRestart();
            Bukkit.broadcast(GuiTheme.mm(GuiTheme.SUCCESS + "<bold>🛡 SAFE REBOOT SHIELD ACTIVE!</bold> "
                    + GuiTheme.MUTED + "All PvP combat tags cleared & disabled for the final " + safeWindow + "s — nobody loses gear!"));
        }

        if (remainingSeconds == 300 || remainingSeconds == 60 || remainingSeconds == 30 || remainingSeconds == 10 || (remainingSeconds > 0 && remainingSeconds <= 5)) {
            for (Player p : Bukkit.getOnlinePlayers()) {
                p.sendActionBar(GuiTheme.mm(GuiTheme.DANGER + "⚠ Server restarting in <white>" + formatTime(remainingSeconds) + GuiTheme.DANGER + "!"));
                sounds.play(p, remainingSeconds <= 5 ? SoundProfile.Cue.ERROR : SoundProfile.Cue.BROADCAST);
            }
            if (remainingSeconds == 60 || remainingSeconds == 10) {
                Bukkit.broadcast(GuiTheme.mm(GuiTheme.DANGER + "<bold>⚠ RESTARTING IN " + formatTime(remainingSeconds) + "!</bold>"));
            }
        }

        if (restartBar != null) {
            restartBar.name(GuiTheme.mm(buildBarText()));
            restartBar.progress(Math.clamp((float) remainingSeconds / Math.max(1, initialSeconds), 0f, 1f));
            restartBar.color(remainingSeconds <= 30 ? BossBar.Color.RED : BossBar.Color.YELLOW);
            for (Player p : Bukkit.getOnlinePlayers()) p.showBossBar(restartBar);
        }

        if (remainingSeconds <= 0) {
            cancelRestart(false);
            Bukkit.broadcast(GuiTheme.mm(GuiTheme.PRIMARY + "<bold>✦ FracturedSMP is restarting now — back in ~20 seconds!</bold>"));
            Bukkit.savePlayers();
            Bukkit.getServer().restart();
        }
    }

    private String buildBarText() {
        String shield = remainingSeconds <= 30 ? " <green>[Combat-Safe ✔]</green>" : "";
        return GuiTheme.DANGER + "<bold>⚠ SERVER RESTART:</bold> <white>" + formatTime(remainingSeconds) + shield;
    }

    private static String formatTime(int s) {
        if (s >= 60) return (s / 60) + "m " + (s % 60) + "s";
        return s + "s";
    }
}
