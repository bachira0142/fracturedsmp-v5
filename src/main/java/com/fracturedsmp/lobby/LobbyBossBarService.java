package com.fracturedsmp.lobby;

import java.util.List;
import java.util.Locale;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scheduler.BukkitTask;

/** Rotating Adventure BossBar announcements with live SMP online counts. */
public final class LobbyBossBarService implements Listener {
    private final FracturedLobbyPlugin plugin;
    private final LeaderboardService leaderboards;
    private final ProxyBridge proxy;
    private BossBar bossBar;
    private BukkitTask task;
    private int index;

    public LobbyBossBarService(
            FracturedLobbyPlugin plugin, LeaderboardService leaderboards, ProxyBridge proxy) {
        this.plugin = plugin;
        this.leaderboards = leaderboards;
        this.proxy = proxy;
    }

    public void start() {
        stop();
        if (!plugin.getConfig().getBoolean("bossbar.enabled", true)) {
            return;
        }
        BossBar.Color color = parseColor(plugin.getConfig().getString("bossbar.color", "BLUE"));
        BossBar.Overlay overlay = parseOverlay(plugin.getConfig().getString("bossbar.overlay", "PROGRESS"));
        bossBar = BossBar.bossBar(Component.empty(), 1.0f, color, overlay);
        index = 0;
        rotate();
        for (Player player : Bukkit.getOnlinePlayers()) {
            player.showBossBar(bossBar);
        }
        long ticks = Math.max(2L, plugin.getConfig().getLong("bossbar.interval-seconds", 8L)) * 20L;
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::rotate, ticks, ticks);
    }

    public void stop() {
        if (task != null) {
            task.cancel();
            task = null;
        }
        if (bossBar != null) {
            for (Player player : Bukkit.getOnlinePlayers()) {
                player.hideBossBar(bossBar);
            }
            bossBar = null;
        }
    }

    private void rotate() {
        if (bossBar == null) return;
        List<String> messages = plugin.getConfig().getStringList("bossbar.messages");
        if (messages.isEmpty()) return;
        String raw = messages.get(index % messages.size());
        index = (index + 1) % messages.size();

        String smpServer = plugin.getConfig().getString("proxy.default-smp-server", "smp");
        int smpRaw = proxy.onlineCount(smpServer);
        int smpVisible = LeaderboardService.visibleOnline(smpRaw, leaderboards.vanishedCount());
        int allOnline = proxy.onlineCount("all");

        String formatted = raw
                .replace("{online_smp}", String.valueOf(smpRaw))
                .replace("{online_smp_visible}", String.valueOf(smpVisible))
                .replace("{online_all}", String.valueOf(allOnline));
        bossBar.name(TextUtil.parse(formatted));
    }

    private static BossBar.Color parseColor(String raw) {
        if (raw == null) return BossBar.Color.BLUE;
        try {
            return BossBar.Color.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return BossBar.Color.BLUE;
        }
    }

    private static BossBar.Overlay parseOverlay(String raw) {
        if (raw == null) return BossBar.Overlay.PROGRESS;
        try {
            return BossBar.Overlay.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return BossBar.Overlay.PROGRESS;
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        if (bossBar != null) {
            event.getPlayer().showBossBar(bossBar);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        if (bossBar != null) {
            event.getPlayer().hideBossBar(bossBar);
        }
    }
}
