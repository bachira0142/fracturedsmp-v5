package com.fracturedsmp.core.perf;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.integrations.DiscordBridge;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.storage.DatabaseManager;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class PerformanceGuardrail {
    public enum State { NORMAL, ELEVATED, CRITICAL }

    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").withZone(ZoneId.systemDefault());
    private final Plugin plugin;
    private final Map<String, Integer> originalSimDistances = new ConcurrentHashMap<>();
    private volatile boolean mitigationActive = false;
    private int recoveryStreak = 0;
    private int sustainedHighMsptTicks = 0;
    private long lastDiscordAlertAt = 0L;
    private int healthEmbedCounter = 0;
    private DiscordBridge discord;
    private TimingRegistry timings;
    private com.fracturedsmp.core.security.SecurityMonitor securityMonitor;
    private BukkitTask monitorTask;

    public PerformanceGuardrail(Plugin plugin) {
        this.plugin = plugin;
    }

    public void setDiscord(DiscordBridge discord) { this.discord = discord; }
    public void setDiagnostics(TimingRegistry timings, com.fracturedsmp.core.security.SecurityMonitor securityMonitor) { this.timings = timings; this.securityMonitor = securityMonitor; }

    public void start() {
        monitorTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickGuardrail, 100L, 100L);
    }

    public void shutdown() {
        if (monitorTask != null) { monitorTask.cancel(); monitorTask = null; }
        restoreWorldSettings(false);
    }

    public double getMspt() {
        return Bukkit.getAverageTickTime();
    }

    public double getTps() {
        double[] tps = Bukkit.getTPS();
        return tps.length > 0 ? Math.min(20.0, tps[0]) : 20.0;
    }

    public double[] getAllTps() {
        return Bukkit.getTPS();
    }

    public State getState() {
        double mspt = getMspt();
        double critical = plugin.getConfig().getDouble("performance.mspt-critical-threshold", 40.0);
        double elevated = plugin.getConfig().getDouble("performance.mspt-elevated-threshold", 35.0);
        if (mspt >= critical) return State.CRITICAL;
        if (mspt >= elevated) return State.ELEVATED;
        return State.NORMAL;
    }

    public boolean isMitigationActive() {
        return mitigationActive;
    }

    public boolean isThrottled() {
        return getState() != State.NORMAL || mitigationActive;
    }

    public boolean allowAnimations() {
        return plugin.getConfig().getBoolean("performance.gui-animations", true) && !isThrottled();
    }

    private void tickGuardrail() {
        if (!plugin.getConfig().getBoolean("performance.auto-mitigate-on-critical", true)) return;
        double mspt = getMspt();
        double critical = plugin.getConfig().getDouble("performance.mspt-critical-threshold", 40.0);
        double recover = plugin.getConfig().getDouble("performance.mspt-recovery-threshold", 30.0);

        // Sustained MSPT > 45ms for > 30 seconds (6 x 5s ticks) -> @Staff Discord Alert!
        if (mspt >= 45.0) {
            sustainedHighMsptTicks++;
            long now = System.currentTimeMillis();
            if (sustainedHighMsptTicks >= 6 && discord != null && (now - lastDiscordAlertAt) > 600_000L) {
                lastDiscordAlertAt = now;
                discord.sendStaffAlertWithPing("🚨 High MSPT Spike (>45ms for 30s)",
                        String.format("**MSPT:** %.2fms | **TPS:** %.2f\n**Online:** %d | **Entities:** %d | **Chunks:** %d",
                                mspt, getTps(), Bukkit.getOnlinePlayers().size(), totalEntities(), totalLoadedChunks()), 15158332);
            }
        } else {
            sustainedHighMsptTicks = 0;
        }

        // Update Live Server Health Discord Embed every 60 seconds (12 x 5s ticks)
        if (++healthEmbedCounter >= 12) {
            healthEmbedCounter = 0;
            pushLiveHealthEmbed();
        }

        if (mspt >= critical) {
            recoveryStreak = 0;
            if (!mitigationActive) engageMitigation(mspt);
        } else if (mitigationActive && mspt <= recover) {
            recoveryStreak++;
            if (recoveryStreak >= 3) {
                restoreWorldSettings(true);
            }
        }
    }


    private void pushLiveHealthEmbed() {
        if (discord == null || !(plugin instanceof FracturedSMPPlugin fs)) return;
        double tps = getTps();
        double mspt = getMspt();
        String eventLine = fs.getFractureEvents().getStatusLine();
        String restartLine = fs.getRestarts().isRestarting()
                ? fs.getRestarts().getRemainingSeconds() + "s"
                : fs.getConfig().getString("scheduled-restart.daily-time", "04:00") + " Daily";
        int color = mspt >= 40.0 ? 15158332 : (mspt >= 30.0 ? 16753920 : 3066993);
        String body = "**Status:** 🟢 ONLINE (`fracturedsmp.mcsh.gg`)\n"
                + "**Players:** " + Bukkit.getOnlinePlayers().size() + " / " + Bukkit.getMaxPlayers() + "\n"
                + String.format("**Performance:** %.2f TPS · %.2fms MSPT (%s)\n", tps, mspt, getState().name())
                + "**Active Fracture Event:** " + eventLine + "\n"
                + "**Global Booster:** " + fs.getBoosters().getStatusLine() + "\n"
                + "**Next Scheduled Restart:** " + restartLine;
        discord.upsertLiveHealthEmbed("✦ FracturedSMP Live Server Health", body, color);
    }

    private void engageMitigation(double mspt) {
        mitigationActive = true;
        int tightSim = Math.clamp(plugin.getConfig().getInt("performance.mitigated-simulation-distance", 5), 3, 10);
        for (World w : Bukkit.getWorlds()) {
            int cur = w.getSimulationDistance();
            originalSimDistances.putIfAbsent(w.getName(), cur);
            if (cur > tightSim) {
                try { w.setSimulationDistance(tightSim); } catch (Throwable ignored) {}
            }
        }
        String alert = GuiTheme.DANGER + "<bold>⚠ MSPT GUARDRAIL TRIGGERED</bold> "
                + GuiTheme.MUTED + String.format("(%.1fms) — Tightened simulation distance to %d & paused non-essential animations.", mspt, tightSim);
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.hasPermission("fractured.staff.status")) p.sendMessage(GuiTheme.mm(alert));
        }
    }

    private void restoreWorldSettings(boolean notify) {
        if (!mitigationActive) return;
        mitigationActive = false;
        recoveryStreak = 0;
        for (Map.Entry<String, Integer> e : originalSimDistances.entrySet()) {
            World w = Bukkit.getWorld(e.getKey());
            if (w != null) {
                try { w.setSimulationDistance(e.getValue()); } catch (Throwable ignored) {}
            }
        }
        originalSimDistances.clear();
        if (notify) {
            String msg = GuiTheme.SUCCESS + "<bold>✔ MSPT GUARDRAIL RECOVERED</bold> " + GuiTheme.MUTED + "— Restored normal simulation distances & animations.";
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (p.hasPermission("fractured.staff.status")) p.sendMessage(GuiTheme.mm(msg));
            }
        }
    }

    public long usedMemoryMb() {
        Runtime r = Runtime.getRuntime();
        return (r.totalMemory() - r.freeMemory()) / (1024L * 1024L);
    }

    public long maxMemoryMb() {
        return Runtime.getRuntime().maxMemory() / (1024L * 1024L);
    }

    public int totalLoadedChunks() {
        int sum = 0;
        for (World w : Bukkit.getWorlds()) sum += w.getLoadedChunks().length;
        return sum;
    }

    public int totalEntities() {
        int sum = 0;
        for (World w : Bukkit.getWorlds()) sum += w.getEntityCount();
        return sum;
    }

    public String writeLagReportToDisk(DatabaseManager db, int enabledModules, int totalModules) {
        File dir = new File(plugin.getDataFolder(), "lagreports");
        if (!dir.exists()) dir.mkdirs();
        File out = new File(dir, "lagreport-" + FMT.format(Instant.now()) + ".txt");

        StringBuilder sb = new StringBuilder();
        sb.append("=== FracturedSMP v6.0.0 Unified Lag & Profiler Report ===\n");
        sb.append("Timestamp: ").append(Instant.now()).append("\n");
        sb.append("TPS (1m/5m/15m): ");
        double[] tps = getAllTps();
        for (int i = 0; i < tps.length; i++) {
            sb.append(String.format("%.2f", Math.min(20.0, tps[i]))).append(i < tps.length - 1 ? " / " : "\n");
        }
        sb.append(String.format("Average MSPT: %.2f ms (State: %s | Auto-Mitigation: %s)\n", getMspt(), getState(), mitigationActive ? "ACTIVE" : "IDLE"));
        sb.append("Memory: ").append(usedMemoryMb()).append(" MB / ").append(maxMemoryMb()).append(" MB\n");
        sb.append("Online Players: ").append(Bukkit.getOnlinePlayers().size()).append("\n");
        sb.append("Loaded Chunks: ").append(totalLoadedChunks()).append(" | Entities: ").append(totalEntities()).append("\n");
        sb.append("Storage: ").append(db.storageLabel()).append(" | Healthy: ").append(db.isHealthy()).append("\n");
        sb.append("Modules Enabled: ").append(enabledModules).append(" / ").append(totalModules).append("\n\n");
        if (securityMonitor != null) {
            sb.append("SecurityMonitor Flags: ").append(securityMonitor.getFlaggedStacks()).append(" stacks | ").append(securityMonitor.getFlaggedSpikes()).append(" velocity spikes\n");
        }
        if (timings != null) {
            sb.append("\n--- Plugin Hot-Path Timings ---\n");
            for (TimingRegistry.Snapshot s : timings.snapshots().stream().limit(10).toList()) {
                sb.append(String.format(" - %s: %d calls, avg=%.2fms, max=%.2fms, total=%.1fms\n", s.name(), s.count(), s.averageMillis(), s.maxMillis(), s.totalMillis()));
            }
        }
        sb.append("\n--- Per-World Breakdown ---\n");
        for (World w : Bukkit.getWorlds()) {
            sb.append(String.format(" - %s: %d chunks, %d entities, %d players, simDist=%d\n",
                    w.getName(), w.getLoadedChunks().length, w.getEntityCount(), w.getPlayers().size(), w.getSimulationDistance()));
        }

        try {
            Files.writeString(out.toPath(), sb.toString(), StandardCharsets.UTF_8);
            return out.getPath();
        } catch (IOException e) {
            return "Failed to write report: " + e.getMessage();
        }
    }
}
