package com.fracturedlobby.placeholder;

import com.fracturedlobby.db.PlayerStats;
import com.fracturedlobby.db.SmpDatabaseService;
import com.fracturedlobby.proxy.ProxyService;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * PlaceholderAPI expansion (%flobby_*%).
 * Only ever loaded by PlaceholderHook after verifying PlaceholderAPI is enabled.
 */
public final class FracturedPlaceholderExpansion extends PlaceholderExpansion {

    private final Plugin plugin;
    private final SmpDatabaseService databaseService;
    private final ProxyService proxyService;

    public FracturedPlaceholderExpansion(
        Plugin plugin,
        SmpDatabaseService databaseService,
        ProxyService proxyService
    ) {
        this.plugin = plugin;
        this.databaseService = databaseService;
        this.proxyService = proxyService;
    }

    @Override
    public @NotNull String getIdentifier() {
        return "flobby";
    }

    @Override
    public @NotNull String getAuthor() {
        return String.join(", ", plugin.getPluginMeta().getAuthors());
    }

    @Override
    public @NotNull String getVersion() {
        return plugin.getPluginMeta().getVersion();
    }

    @Override
    public boolean persist() {
        return true;
    }

    @Override
    public @Nullable String onRequest(OfflinePlayer player, @NotNull String params) {
        PlayerStats stats = player != null
            ? databaseService.getCachedPlayerStats(player.getUniqueId(), player.getName())
            : null;
        return PlaceholderResolver.resolve(
            params,
            stats,
            databaseService::getLeaderboardEntry,
            server -> ("all".equalsIgnoreCase(server) || "network".equalsIgnoreCase(server))
                ? proxyService.getNetworkOnline()
                : proxyService.getServerCount(server)
        );
    }

    public static String applyPlaceholders(org.bukkit.entity.Player player, String text) {
        return me.clip.placeholderapi.PlaceholderAPI.setPlaceholders(player, text);
    }
}
