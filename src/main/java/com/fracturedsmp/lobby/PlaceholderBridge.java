package com.fracturedsmp.lobby;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

/**
 * Classloading-safe guard for PlaceholderAPI so missing PAPI never throws NoClassDefFoundError.
 */
public final class PlaceholderBridge {
    private static Object registeredExpansion;

    private PlaceholderBridge() {}

    public static void registerIfPresent(
            FracturedLobbyPlugin plugin,
            LeaderboardService leaderboards,
            ProxyBridge proxy) {
        Plugin papi = Bukkit.getPluginManager().getPlugin("PlaceholderAPI");
        if (papi == null || !papi.isEnabled()) {
            plugin.getLogger().info("PlaceholderAPI not installed; skipping %fracturedlobby_*% registration.");
            return;
        }
        try {
            registeredExpansion = Registrar.register(plugin, leaderboards, proxy);
            plugin.getLogger().info("Registered PlaceholderAPI expansion (%fracturedlobby_*%).");
        } catch (Throwable t) {
            plugin.getLogger().warning("Could not register PlaceholderAPI expansion: " + t.getMessage());
        }
    }

    public static void unregister() {
        Object exp = registeredExpansion;
        registeredExpansion = null;
        if (exp != null) {
            try {
                Registrar.unregister(exp);
            } catch (Throwable ignored) {
                // Ignore unload errors.
            }
        }
    }

    private static final class Registrar {
        private static Object register(
                FracturedLobbyPlugin plugin,
                LeaderboardService leaderboards,
                ProxyBridge proxy) {
            LobbyExpansion expansion = new LobbyExpansion(plugin, leaderboards, proxy);
            expansion.register();
            return expansion;
        }

        private static void unregister(Object exp) {
            if (exp instanceof LobbyExpansion expansion) {
                expansion.unregister();
            }
        }
    }
}
