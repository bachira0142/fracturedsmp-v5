package com.fracturedlobby.display;

import com.fracturedlobby.config.LobbyConfig;
import com.fracturedlobby.db.SmpDatabaseService;
import com.fracturedlobby.placeholder.PlaceholderHook;
import com.fracturedlobby.proxy.ProxyService;
import com.fracturedlobby.util.TextFormatter;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.List;
import java.util.Map;

/**
 * Adventure/MiniMessage Tablist header and footer updater.
 */
public final class TablistManager {

    private final Plugin plugin;
    private volatile LobbyConfig config;
    private final SmpDatabaseService databaseService;
    private final ProxyService proxyService;
    private BukkitTask updateTask;

    public TablistManager(
        Plugin plugin,
        LobbyConfig config,
        SmpDatabaseService databaseService,
        ProxyService proxyService
    ) {
        this.plugin = plugin;
        this.config = config;
        this.databaseService = databaseService;
        this.proxyService = proxyService;
    }

    public void start() {
        scheduleTask();
        updateAll();
    }

    public void reload(LobbyConfig newConfig) {
        this.config = newConfig;
        if (updateTask != null) {
            updateTask.cancel();
            updateTask = null;
        }
        if (!newConfig.isTablistEnabled()) {
            for (Player player : Bukkit.getOnlinePlayers()) {
                player.sendPlayerListHeaderAndFooter(Component.empty(), Component.empty());
            }
            return;
        }
        scheduleTask();
        updateAll();
    }

    private void scheduleTask() {
        if (!config.isTablistEnabled()) {
            return;
        }
        long period = Math.max(10, config.getTablistUpdateTicks());
        updateTask = Bukkit.getScheduler().runTaskTimer(plugin, this::updateAll, 15L, period);
    }

    public void updateAll() {
        if (!config.isTablistEnabled()) {
            return;
        }
        for (Player player : Bukkit.getOnlinePlayers()) {
            updatePlayer(player);
        }
    }

    public void updatePlayer(Player player) {
        LobbyConfig cfg = this.config;
        if (!cfg.isTablistEnabled() || player == null || !player.isOnline() || Bukkit.getPluginManager().isPluginEnabled("TAB")) {
            return;
        }
        Map<String, String> placeholders = ScoreboardManager.buildPlaceholders(player, cfg, databaseService, proxyService);
        Component header = buildBlock(player, cfg.getTablistHeader(), placeholders);
        Component footer = buildBlock(player, cfg.getTablistFooter(), placeholders);
        player.sendPlayerListHeaderAndFooter(header, footer);
    }

    private static Component buildBlock(Player player, List<String> lines, Map<String, String> placeholders) {
        if (lines == null || lines.isEmpty()) {
            return Component.empty();
        }
        String joined = String.join("\n", lines);
        String applied = TextFormatter.applyPlaceholders(joined, placeholders);
        applied = PlaceholderHook.applyIfPresent(player, applied);
        return TextFormatter.mini(applied);
    }

    public void shutdown() {
        if (updateTask != null) {
            updateTask.cancel();
            updateTask = null;
        }
    }
}
