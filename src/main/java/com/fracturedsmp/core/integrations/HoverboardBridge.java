package com.fracturedsmp.core.integrations;

import com.fracturedsmp.core.compat.OptionalPluginBridge;
import org.bukkit.Bukkit;
import org.bukkit.Location;

import java.lang.reflect.Method;
import java.util.List;

/**
 * Reflection-safe Hoverboard (Hologram) Bridge supporting FancyHolograms & DecentHolograms.
 * Falls back cleanly to native Paper 1.21.11 TextDisplay/ItemDisplay holograms when neither is installed.
 */
public final class HoverboardBridge {
    private final OptionalPluginBridge bridge;

    public HoverboardBridge(OptionalPluginBridge bridge) {
        this.bridge = bridge;
    }

    public String activeBackend() {
        if (bridge.isHooked("FancyHolograms")) return "FancyHolograms + Native 1.21.11";
        if (bridge.isHooked("DecentHolograms")) return "DecentHolograms + Native 1.21.11";
        return "Native Paper 1.21.11 TextDisplay";
    }

    public boolean hasExternalHologramPlugin() {
        return bridge.isHooked("FancyHolograms") || bridge.isHooked("DecentHolograms");
    }

    /**
     * Attempts to create or update a persistent hoverboard in DecentHolograms if installed.
     * Returns true if handled externally, false to use native Paper TextDisplay hoverboards.
     */
    public boolean tryCreateDecentHoverboard(String id, Location loc, List<String> lines) {
        if (!bridge.isHooked("DecentHolograms") || loc == null || lines == null || lines.isEmpty()) return false;
        try {
            Class<?> dhapi = Class.forName("eu.decentsoftware.holograms.api.DHAPI");
            Object existing = dhapi.getMethod("getHologram", String.class).invoke(null, id);
            if (existing != null) {
                Method setLines = dhapi.getMethod("setHologramLines", existing.getClass(), List.class);
                setLines.invoke(null, existing, lines);
                return true;
            }
            Method create = dhapi.getMethod("createHologram", String.class, Location.class, boolean.class, List.class);
            create.invoke(null, id, loc, true, lines);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** Dispatches a FancyHolograms creation command cleanly when FancyHolograms is active. */
    public boolean tryCreateFancyHoverboard(String id, Location loc, String titleLine) {
        if (!bridge.isHooked("FancyHolograms") || loc == null) return false;
        try {
            String safeId = id.replaceAll("[^a-zA-Z0-9_-]", "");
            return Bukkit.dispatchCommand(Bukkit.getConsoleSender(),
                    "holo create text " + safeId + " " + loc.getWorld().getName() + " "
                            + loc.getBlockX() + " " + loc.getBlockY() + " " + loc.getBlockZ());
        } catch (Throwable ignored) {
            return false;
        }
    }
}
