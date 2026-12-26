package com.fracturedsmp.core.integrations;

import com.fracturedsmp.core.compat.OptionalPluginBridge;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.util.UUID;

/**
 * Optional read-only bridge for SimpleClans / UltimateClans.
 * Lets placeholders and chat formatting fall back to external clan plugins if installed,
 * while FracturedSMP's built-in /clan system stays primary and self-contained.
 */
public final class ExternalClanBridge {
    private final OptionalPluginBridge bridge;

    public ExternalClanBridge(OptionalPluginBridge bridge) {
        this.bridge = bridge;
    }

    public String getExternalClanTag(UUID uuid) {
        if (uuid == null) return null;
        if (bridge.isHooked("SimpleClans")) {
            try {
                Plugin sc = Bukkit.getPluginManager().getPlugin("SimpleClans");
                if (sc != null) {
                    Object cm = sc.getClass().getMethod("getClanManager").invoke(sc);
                    Object cp = cm.getClass().getMethod("getClanPlayer", UUID.class).invoke(cm, uuid);
                    if (cp != null) {
                        Object clan = cp.getClass().getMethod("getClan").invoke(cp);
                        if (clan != null) {
                            Object tag = clan.getClass().getMethod("getColorTag").invoke(clan);
                            if (tag != null && !tag.toString().isBlank()) return tag.toString();
                        }
                    }
                }
            } catch (Throwable ignored) {}
        }
        return null;
    }
}
