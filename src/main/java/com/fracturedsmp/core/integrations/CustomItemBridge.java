package com.fracturedsmp.core.integrations;

import com.fracturedsmp.core.compat.OptionalPluginBridge;
import org.bukkit.inventory.ItemStack;

import java.lang.reflect.Method;

/**
 * Reflection-safe Custom Item Bridge for ItemsAdder, Oraxen, and Nexo.
 * Lets Black Market (/bm) & GUI icons automatically pull custom-textured 3D/16x16 items
 * when configured (e.g. "itemsadder:fractured:orbital_beacon", "oraxen:void_totem", "nexo:tracker").
 */
public final class CustomItemBridge {
    private final OptionalPluginBridge bridge;

    public CustomItemBridge(OptionalPluginBridge bridge) {
        this.bridge = bridge;
    }

    public String activeProviderLabel() {
        if (bridge.isHooked("ItemsAdder")) return "ItemsAdder";
        if (bridge.isHooked("Nexo")) return "Nexo";
        if (bridge.isHooked("Oraxen")) return "Oraxen";
        return "Native Paper PDC";
    }

    public ItemStack resolve(String spec) {
        if (spec == null || spec.isBlank()) return null;
        String clean = spec.trim();

        if (clean.startsWith("itemsadder:")) {
            return resolveItemsAdder(clean.substring("itemsadder:".length()));
        }
        if (clean.startsWith("nexo:")) {
            return resolveNexo(clean.substring("nexo:".length()));
        }
        if (clean.startsWith("oraxen:")) {
            return resolveOraxen(clean.substring("oraxen:".length()));
        }

        // Auto-detect provider if no prefix was provided
        ItemStack stack = resolveItemsAdder(clean);
        if (stack != null) return stack;
        stack = resolveNexo(clean);
        if (stack != null) return stack;
        return resolveOraxen(clean);
    }

    private ItemStack resolveItemsAdder(String namespacedId) {
        if (!bridge.isHooked("ItemsAdder")) return null;
        try {
            Class<?> csClass = Class.forName("dev.lone.itemsadder.api.CustomStack");
            Method getInstance = csClass.getMethod("getInstance", String.class);
            Object custom = getInstance.invoke(null, namespacedId);
            if (custom == null) return null;
            Object item = csClass.getMethod("getItemStack").invoke(custom);
            return item instanceof ItemStack is ? is.clone() : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private ItemStack resolveNexo(String itemId) {
        if (!bridge.isHooked("Nexo")) return null;
        try {
            Class<?> api = Class.forName("com.nexomc.nexo.api.NexoItems");
            Object builder = api.getMethod("itemFromId", String.class).invoke(null, itemId);
            if (builder == null) return null;
            Object built = builder.getClass().getMethod("build").invoke(builder);
            return built instanceof ItemStack is ? is.clone() : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private ItemStack resolveOraxen(String itemId) {
        if (!bridge.isHooked("Oraxen")) return null;
        try {
            Class<?> api = Class.forName("io.th0rgal.oraxen.api.OraxenItems");
            Object builder = api.getMethod("getItemById", String.class).invoke(null, itemId);
            if (builder == null) return null;
            Object built = builder.getClass().getMethod("build").invoke(builder);
            return built instanceof ItemStack is ? is.clone() : null;
        } catch (Throwable ignored) {
            return null;
        }
    }
}
