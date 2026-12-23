package com.fracturedsmp.core.integrations;

import com.fracturedsmp.core.compat.OptionalPluginBridge;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.data.BlockData;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;

/**
 * Reflection-safe CoreProtect bridge to log Orbital Strike / AirDrop block edits
 * so staff can inspect with /co i and rollback with /co rollback.
 */
public final class CoreProtectBridge {
    private final OptionalPluginBridge bridge;

    public CoreProtectBridge(OptionalPluginBridge bridge) {
        this.bridge = bridge;
    }

    public void logPlacement(String actor, Location loc, Material material, BlockData data) {
        invoke("logPlacement", actor, loc, material, data);
    }

    public void logRemoval(String actor, Location loc, Material material, BlockData data) {
        invoke("logRemoval", actor, loc, material, data);
    }

    private void invoke(String methodName, String actor, Location loc, Material material, BlockData data) {
        if (loc == null || !bridge.isHooked("CoreProtect")) return;
        try {
            Plugin cpPlugin = Bukkit.getPluginManager().getPlugin("CoreProtect");
            if (cpPlugin == null) return;
            Object api = cpPlugin.getClass().getMethod("getAPI").invoke(cpPlugin);
            if (api == null) return;
            Method m = api.getClass().getMethod(methodName, String.class, Location.class, Material.class, BlockData.class);
            m.invoke(api, actor, loc, material, data);
        } catch (Throwable ignored) {}
    }
}
