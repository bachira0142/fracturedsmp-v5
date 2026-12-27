package com.fracturedlobby.placeholder;

import com.fracturedlobby.db.SmpDatabaseService;
import com.fracturedlobby.proxy.ProxyService;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

/**
 * Classloading-safe guard for PlaceholderAPI.
 * Ensures missing PlaceholderAPI never throws NoClassDefFoundError.
 */
public final class PlaceholderHook {

    private static volatile boolean papiPresent = false;
    private static volatile Object expansionRef;

    private PlaceholderHook() {
    }

    public static void registerIfPresent(Plugin plugin, SmpDatabaseService db, ProxyService proxy) {
        Plugin papi = Bukkit.getPluginManager().getPlugin("PlaceholderAPI");
        if (papi == null || !papi.isEnabled()) {
            papiPresent = false;
            return;
        }
        try {
            Object exp = PapiBridge.register(plugin, db, proxy);
            if (exp != null) {
                expansionRef = exp;
                papiPresent = true;
                plugin.getLogger().info("Registered PlaceholderAPI expansion (%flobby_*%).");
            }
        } catch (Throwable ex) {
            papiPresent = false;
            plugin.getLogger().warning("Failed to register PlaceholderAPI expansion: " + ex.getMessage());
        }
    }

    public static void unregister() {
        Object exp = expansionRef;
        expansionRef = null;
        boolean wasPresent = papiPresent;
        papiPresent = false;
        if (wasPresent && exp != null) {
            try {
                PapiBridge.unregister(exp);
            } catch (Throwable ignored) {
            }
        }
    }

    public static String applyIfPresent(Player player, String text) {
        if (!papiPresent || text == null || text.isEmpty() || player == null) {
            return text;
        }
        try {
            return PapiBridge.apply(player, text);
        } catch (Throwable ignored) {
            return text;
        }
    }

    private static final class PapiBridge {
        static Object register(Plugin plugin, SmpDatabaseService db, ProxyService proxy) {
            FracturedPlaceholderExpansion exp = new FracturedPlaceholderExpansion(plugin, db, proxy);
            return exp.register() ? exp : null;
        }

        static void unregister(Object exp) {
            if (exp instanceof FracturedPlaceholderExpansion fpe) {
                fpe.unregister();
            }
        }

        static String apply(Player player, String text) {
            return FracturedPlaceholderExpansion.applyPlaceholders(player, text);
        }
    }
}
