package com.fracturedsmp.core.integrations;

import com.fracturedsmp.core.compat.OptionalPluginBridge;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.UUID;
import java.util.function.BiConsumer;

/**
 * Reflection-safe Floodgate + Cumulus bridge:
 *  - Detects Bedrock (mobile/console) players reliably
 *  - Serves native touch-friendly Bedrock SimpleForm menus via Cumulus when installed
 *  - Zero runtime crash or compile dependency if Floodgate/Geyser is absent
 */
public final class BedrockBridge {
    private final OptionalPluginBridge bridge;

    public BedrockBridge(OptionalPluginBridge bridge) {
        this.bridge = bridge;
    }

    public boolean isBedrockPlayer(Player player) {
        if (player == null) return false;
        return isBedrockPlayer(player.getUniqueId());
    }

    public boolean isBedrockPlayer(UUID uuid) {
        if (uuid == null || !bridge.isHooked("Floodgate")) return false;
        try {
            Class<?> apiClass = Class.forName("org.geysermc.floodgate.api.FloodgateApi");
            Object instance = apiClass.getMethod("getInstance").invoke(null);
            if (instance != null) {
                Method m = apiClass.getMethod("isFloodgatePlayer", UUID.class);
                Object res = m.invoke(instance, uuid);
                if (res instanceof Boolean b && b) return true;
            }
        } catch (Throwable ignored) {}

        try {
            Class<?> gClass = Class.forName("org.geysermc.geyser.api.GeyserApi");
            Object instance = gClass.getMethod("api").invoke(null);
            if (instance != null) {
                Method m = gClass.getMethod("isBedrockPlayer", UUID.class);
                Object res = m.invoke(instance, uuid);
                if (res instanceof Boolean b) return b;
            }
        } catch (Throwable ignored) {}
        return false;
    }

    /**
     * Opens a native touch-friendly Bedrock SimpleForm menu via Cumulus + FloodgateApi.
     * Returns true if the native form was dispatched, false to fall back to Chest GUI.
     */
    public boolean openBedrockQuickMenu(Plugin plugin, Player player) {
        if (!isBedrockPlayer(player)) return false;
        String[][] buttons = {
                {"Wilderness RTP (Explore Wild)", "rtp"},
                {"Server Market & Shop", "market inv"},
                {"Player Buy Orders (Fast Cash!)", "orders inv"},
                {"Dimension Armies & Wars", "faction"},
                {"Team Management", "team"},
                {"Active PvP Bounties", "bounty"},
                {"Claim Daily Reward", "daily"},
                {"QoL Custom Enchants", "enchants"},
                {"Public Player Warps", "pwarp"},
                {"Server Rules & Patch Notes", "rules"}
        };

        try {
            Class<?> simpleFormClass = Class.forName("org.geysermc.cumulus.form.SimpleForm");
            Object builder = simpleFormClass.getMethod("builder").invoke(null);
            Class<?> builderClass = builder.getClass();

            builderClass.getMethod("title", String.class).invoke(builder, "§b§l✦ FRACTURED SMP ✦");
            builderClass.getMethod("content", String.class).invoke(builder, "§7Tap any button below for quick mobile navigation:");
            Method addBtn = builderClass.getMethod("button", String.class);
            for (String[] b : buttons) {
                addBtn.invoke(builder, b[0]);
            }

            // Attach validResultHandler(BiConsumer<SimpleForm, SimpleFormResponse>)
            BiConsumer<Object, Object> handler = (form, response) -> {
                try {
                    int clickedId = (Integer) response.getClass().getMethod("clickedButtonId").invoke(response);
                    if (clickedId >= 0 && clickedId < buttons.length) {
                        String cmd = buttons[clickedId][1];
                        Bukkit.getScheduler().runTask(plugin, () -> {
                            if (player.isOnline()) player.performCommand(cmd);
                        });
                    }
                } catch (Throwable ignored) {}
            };

            for (Method m : builderClass.getMethods()) {
                if (m.getName().equals("validResultHandler") && m.getParameterCount() == 1
                        && BiConsumer.class.isAssignableFrom(m.getParameterTypes()[0])) {
                    m.invoke(builder, handler);
                    break;
                }
            }

            Object form = builderClass.getMethod("build").invoke(builder);
            Class<?> apiClass = Class.forName("org.geysermc.floodgate.api.FloodgateApi");
            Object api = apiClass.getMethod("getInstance").invoke(null);
            for (Method m : apiClass.getMethods()) {
                if (m.getName().equals("sendForm") && m.getParameterCount() == 2
                        && m.getParameterTypes()[0] == UUID.class) {
                    m.invoke(api, player.getUniqueId(), form);
                    return true;
                }
            }
        } catch (Throwable ignored) {}
        return false;
    }
}
