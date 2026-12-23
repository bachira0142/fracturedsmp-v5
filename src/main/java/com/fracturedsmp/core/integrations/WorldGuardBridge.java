package com.fracturedsmp.core.integrations;

import com.fracturedsmp.core.compat.OptionalPluginBridge;
import org.bukkit.Location;

import java.lang.reflect.Method;

/**
 * Reflection-safe WorldGuard bridge that checks region PVP/BUILD flags before
 * Unstable Orbital Strikes or Supply AirDrops execute.
 */
public final class WorldGuardBridge {
    private final OptionalPluginBridge bridge;

    public WorldGuardBridge(OptionalPluginBridge bridge) {
        this.bridge = bridge;
    }

    public boolean isPvpAllowed(Location loc) {
        return checkStateFlag(loc, "PVP", true);
    }

    public boolean isBuildAllowed(Location loc) {
        return checkStateFlag(loc, "BUILD", true);
    }

    private boolean checkStateFlag(Location loc, String flagFieldName, boolean defaultAllow) {
        if (loc == null || loc.getWorld() == null || !bridge.isHooked("WorldGuard")) return defaultAllow;
        try {
            Class<?> wgClass = Class.forName("com.sk89q.worldguard.WorldGuard");
            Object wg = wgClass.getMethod("getInstance").invoke(null);
            Object platform = wgClass.getMethod("getPlatform").invoke(wg);
            Object container = platform.getClass().getMethod("getRegionContainer").invoke(platform);
            Object query = container.getClass().getMethod("createQuery").invoke(container);

            Class<?> bukkitAdapter = Class.forName("com.sk89q.worldedit.bukkit.BukkitAdapter");
            Object weLoc = bukkitAdapter.getMethod("adapt", Location.class).invoke(null, loc);

            Class<?> flagsClass = Class.forName("com.sk89q.worldguard.protection.flags.Flags");
            Object flag = flagsClass.getField(flagFieldName).get(null);

            Class<?> stateFlagClass = Class.forName("com.sk89q.worldguard.protection.flags.StateFlag");
            Class<?> stateFlagArray = java.lang.reflect.Array.newInstance(stateFlagClass, 1).getClass();
            Object flagArr = java.lang.reflect.Array.newInstance(stateFlagClass, 1);
            java.lang.reflect.Array.set(flagArr, 0, flag);

            Class<?> weLocClass = Class.forName("com.sk89q.worldedit.util.Location");
            Class<?> assocClass = Class.forName("com.sk89q.worldguard.protection.association.RegionAssociable");
            Method testState = query.getClass().getMethod("testState", weLocClass, assocClass, stateFlagArray);
            Object allowed = testState.invoke(query, weLoc, null, flagArr);
            return !(allowed instanceof Boolean b) || b;
        } catch (Throwable ignored) {
            return defaultAllow;
        }
    }
}
