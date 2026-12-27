package com.fracturedlobby.gui;

import com.fracturedlobby.config.LobbyConfig;
import com.fracturedlobby.proxy.ProxyService;
import com.fracturedlobby.util.TextFormatter;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Reflection-safe Floodgate + Cumulus bridge for native Bedrock SimpleForm server selectors.
 * Automatically falls back to the Java Chest GUI if Floodgate or Cumulus is absent.
 */
public final class BedrockFormBridge {

    private final Plugin plugin;
    private final ProxyService proxyService;

    public BedrockFormBridge(Plugin plugin, ProxyService proxyService) {
        this.plugin = plugin;
        this.proxyService = proxyService;
    }

    public boolean isAvailable() {
        Plugin fg = Bukkit.getPluginManager().getPlugin("floodgate");
        if (fg == null) {
            fg = Bukkit.getPluginManager().getPlugin("Floodgate");
        }
        return fg != null && fg.isEnabled();
    }

    public boolean tryOpenServerForm(Player player, LobbyConfig config) {
        if (!isAvailable() || player == null || !player.isOnline()) {
            return false;
        }
        try {
            Class<?> floodgateApiClass = Class.forName("org.geysermc.floodgate.api.FloodgateApi");
            Object floodgateApi = floodgateApiClass.getMethod("getInstance").invoke(null);
            if (floodgateApi == null) {
                return false;
            }
            boolean isBedrock = (boolean) floodgateApiClass
                .getMethod("isFloodgatePlayer", UUID.class)
                .invoke(floodgateApi, player.getUniqueId());
            if (!isBedrock) {
                return false;
            }

            Class<?> simpleFormClass = Class.forName("org.geysermc.cumulus.form.SimpleForm");
            Object builder = simpleFormClass.getMethod("builder").invoke(null);
            Class<?> builderClass = builder.getClass();

            String title = TextFormatter.plain(config.getBedrockSelectorTitle());
            String content = TextFormatter.plain(TextFormatter.applyPlaceholders(
                config.getBedrockSelectorContent(),
                Map.of(
                    "{network_online}", String.valueOf(proxyService.getNetworkOnline()),
                    "{smp_online}", String.valueOf(proxyService.getSmpOnline())
                )
            ));

            builderClass.getMethod("title", String.class).invoke(builder, title);
            builderClass.getMethod("content", String.class).invoke(builder, content);

            Class<?> formImageTypeClass = resolveFormImageTypeClass();
            Method buttonPlainMethod = builderClass.getMethod("button", String.class);
            Method buttonImageMethod = formImageTypeClass != null
                ? findButtonImageMethod(builderClass, formImageTypeClass)
                : null;

            List<String> orderedProxyTargets = new ArrayList<>();
            for (LobbyConfig.ServerItemConfig srv : config.getServers().values()) {
                int online = proxyService.getServerCount(srv.proxyName());
                String btnText = TextFormatter.plain(TextFormatter.applyPlaceholders(
                    srv.bedrockButton(),
                    Map.of(
                        "{online}", String.valueOf(online),
                        "{network_online}", String.valueOf(proxyService.getNetworkOnline()),
                        "{smp_online}", String.valueOf(proxyService.getSmpOnline())
                    )
                ));

                boolean addedWithImage = false;
                if (buttonImageMethod != null
                    && srv.bedrockIcon() != null && !srv.bedrockIcon().isBlank()
                    && ("PATH".equalsIgnoreCase(srv.bedrockIconType()) || "URL".equalsIgnoreCase(srv.bedrockIconType()))) {
                    try {
                        @SuppressWarnings({"unchecked", "rawtypes"})
                        Object enumConst = Enum.valueOf((Class<Enum>) formImageTypeClass, srv.bedrockIconType().trim().toUpperCase());
                        buttonImageMethod.invoke(builder, btnText, enumConst, srv.bedrockIcon());
                        addedWithImage = true;
                    } catch (Throwable ignored) {
                    }
                }
                if (!addedWithImage) {
                    buttonPlainMethod.invoke(builder, btnText);
                }
                orderedProxyTargets.add(srv.proxyName());
            }

            if (orderedProxyTargets.isEmpty()) {
                return false;
            }

            Consumer<Object> responseConsumer = response -> {
                try {
                    int clickedId = (int) response.getClass().getMethod("clickedButtonId").invoke(response);
                    if (clickedId >= 0 && clickedId < orderedProxyTargets.size()) {
                        String target = orderedProxyTargets.get(clickedId);
                        Bukkit.getScheduler().runTask(plugin, () -> {
                            if (player.isOnline()) {
                                proxyService.connect(player, target);
                            }
                        });
                    }
                } catch (Throwable ex) {
                    plugin.getLogger().warning("Failed to handle Bedrock SimpleForm response: " + ex.getMessage());
                }
            };

            builderClass.getMethod("validResultHandler", Consumer.class).invoke(builder, responseConsumer);
            Object builtForm = builderClass.getMethod("build").invoke(builder);

            Method sendFormMethod = findSendFormMethod(floodgateApiClass, builtForm.getClass());
            if (sendFormMethod == null) {
                return false;
            }
            sendFormMethod.invoke(floodgateApi, player.getUniqueId(), builtForm);
            return true;
        } catch (Throwable ex) {
            plugin.getLogger().warning("Bedrock form fallback to Chest GUI (" + ex.getClass().getSimpleName() + "): " + ex.getMessage());
            return false;
        }
    }

    private static Class<?> resolveFormImageTypeClass() {
        String[] candidates = {
            "org.geysermc.cumulus.util.FormImage$Type",
            "org.geysermc.cumulus.form.util.FormImage$Type"
        };
        for (String name : candidates) {
            try {
                return Class.forName(name);
            } catch (ClassNotFoundException ignored) {
            }
        }
        return null;
    }

    private static Method findButtonImageMethod(Class<?> builderClass, Class<?> formImageTypeClass) {
        try {
            return builderClass.getMethod("button", String.class, formImageTypeClass, String.class);
        } catch (NoSuchMethodException ignored) {
            return null;
        }
    }

    private static Method findSendFormMethod(Class<?> floodgateApiClass, Class<?> formClass) {
        for (Method m : floodgateApiClass.getMethods()) {
            if ("sendForm".equals(m.getName()) && m.getParameterCount() == 2) {
                Class<?>[] params = m.getParameterTypes();
                if (params[0] == UUID.class && params[1].isAssignableFrom(formClass)) {
                    return m;
                }
            }
        }
        return null;
    }
}
