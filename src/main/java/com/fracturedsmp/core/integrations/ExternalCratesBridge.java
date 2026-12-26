package com.fracturedsmp.core.integrations;

import com.fracturedsmp.core.compat.OptionalPluginBridge;
import org.bukkit.Bukkit;

/**
 * Optional detection & command sync bridge for ExcellentCrates, CrazyCrates,
 * ModelEngine & MythicMobs (custom 3D crate/orbital animations).
 */
public final class ExternalCratesBridge {
    private final OptionalPluginBridge bridge;

    public ExternalCratesBridge(OptionalPluginBridge bridge) {
        this.bridge = bridge;
    }

    public String activeCrateBackend() {
        if (bridge.isHooked("ExcellentCrates")) return "FracturedCrates + ExcellentCrates";
        if (bridge.isHooked("CrazyCrates")) return "FracturedCrates + CrazyCrates";
        return "FracturedCrates (Native Roulette + 3D Hoverboards)";
    }

    public boolean has3dModelEngine() {
        return bridge.isHooked("ModelEngine") || bridge.isHooked("ItemsAdder") || bridge.isHooked("Nexo");
    }

    /** Optional hook to mirror a key grant into ExcellentCrates/CrazyCrates if configured. */
    public boolean dispatchExternalKey(String pluginType, String playerName, String keyId, int amount) {
        if ("excellentcrates".equalsIgnoreCase(pluginType) && bridge.isHooked("ExcellentCrates")) {
            return Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "crates key give " + playerName + " " + keyId + " " + amount);
        }
        if ("crazycrates".equalsIgnoreCase(pluginType) && bridge.isHooked("CrazyCrates")) {
            return Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "crazycrates give physical " + keyId + " " + amount + " " + playerName);
        }
        return false;
    }
}
