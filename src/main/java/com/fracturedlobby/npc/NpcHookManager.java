package com.fracturedlobby.npc;

import com.fracturedlobby.config.LobbyConfig;
import com.fracturedlobby.proxy.ProxyService;
import com.fracturedlobby.util.CooldownMap;
import com.fracturedlobby.util.TextFormatter;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.server.PluginEnableEvent;
import org.bukkit.plugin.EventExecutor;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

/**
 * Reflection-safe Citizens NPC hook with npcs.yml persistence and 2-second click cooldown.
 */
public final class NpcHookManager implements Listener {

    private final Plugin plugin;
    private volatile LobbyConfig config;
    private final ProxyService proxyService;
    private final File storageFile;

    private final Map<Integer, NpcAction> bindings = new TreeMap<>();
    private final CooldownMap clickCooldown = new CooldownMap();
    private boolean citizensHooked = false;

    public NpcHookManager(Plugin plugin, LobbyConfig config, ProxyService proxyService) {
        this.plugin = plugin;
        this.config = config;
        this.proxyService = proxyService;
        this.storageFile = new File(plugin.getDataFolder(), "npcs.yml");
    }

    public void start() {
        load();
        Bukkit.getPluginManager().registerEvents(this, plugin);
        tryHookCitizens();
    }

    public void reload(LobbyConfig newConfig) {
        this.config = newConfig;
        load();
    }

    @EventHandler
    public void onPluginEnable(PluginEnableEvent event) {
        if ("Citizens".equalsIgnoreCase(event.getPlugin().getName()) && !citizensHooked) {
            tryHookCitizens();
        }
    }

    public synchronized void tryHookCitizens() {
        if (citizensHooked) {
            return;
        }
        Plugin citizens = Bukkit.getPluginManager().getPlugin("Citizens");
        if (citizens == null || !citizens.isEnabled()) {
            return;
        }
        try {
            Class<? extends Event> rightClickEvent = Class
                .forName("net.citizensnpcs.api.event.NPCRightClickEvent")
                .asSubclass(Event.class);
            Class<? extends Event> leftClickEvent = Class
                .forName("net.citizensnpcs.api.event.NPCLeftClickEvent")
                .asSubclass(Event.class);

            EventExecutor executor = (listener, event) -> handleReflectedNpcClick(event);
            Bukkit.getPluginManager().registerEvent(rightClickEvent, this, EventPriority.NORMAL, executor, plugin, true);
            Bukkit.getPluginManager().registerEvent(leftClickEvent, this, EventPriority.NORMAL, executor, plugin, true);

            citizensHooked = true;
            plugin.getLogger().info("Hooked Citizens NPCs via reflection.");
        } catch (Throwable ex) {
            plugin.getLogger().warning("Citizens detected but reflection hook failed: " + ex.getMessage());
        }
    }

    private void handleReflectedNpcClick(Event event) {
        try {
            Method getNpcMethod = event.getClass().getMethod("getNPC");
            Method getClickerMethod = event.getClass().getMethod("getClicker");
            Object npc = getNpcMethod.invoke(event);
            Object clickerObj = getClickerMethod.invoke(event);
            if (npc == null || !(clickerObj instanceof Player player)) {
                return;
            }
            int npcId = (int) npc.getClass().getMethod("getId").invoke(npc);
            NpcAction action = bindings.get(npcId);
            if (action == null) {
                return;
            }

            long cooldownMs = config.getNpcClickCooldownSeconds() * 1000L;
            if (!clickCooldown.tryAcquire(player.getUniqueId(), cooldownMs)) {
                player.sendMessage(TextFormatter.mini(config.message("npc-cooldown")));
                return;
            }
            executeAction(player, action);
        } catch (Throwable ex) {
            plugin.getLogger().warning("Error handling Citizens NPC click: " + ex.getMessage());
        }
    }

    private void executeAction(Player player, NpcAction action) {
        String resolved = action.value().replace("{player}", player.getName());
        switch (action.type()) {
            case SERVER -> proxyService.connect(player, resolved);
            case PLAYER -> player.performCommand(resolved);
            case CONSOLE -> Bukkit.dispatchCommand(Bukkit.getConsoleSender(), resolved);
        }
    }

    public synchronized void load() {
        bindings.clear();
        if (!storageFile.exists()) {
            save();
            return;
        }
        YamlConfiguration yml = YamlConfiguration.loadConfiguration(storageFile);
        ConfigurationSection sec = yml.getConfigurationSection("npcs");
        if (sec != null) {
            for (String key : sec.getKeys(false)) {
                try {
                    int id = Integer.parseInt(key);
                    String rawAction = sec.getString(key);
                    NpcAction action = NpcAction.parse(rawAction);
                    if (action != null) {
                        bindings.put(id, action);
                    }
                } catch (NumberFormatException ignored) {
                }
            }
        }
    }

    public synchronized void save() {
        if (!plugin.getDataFolder().exists()) {
            plugin.getDataFolder().mkdirs();
        }
        YamlConfiguration yml = new YamlConfiguration();
        for (Map.Entry<Integer, NpcAction> entry : bindings.entrySet()) {
            yml.set("npcs." + entry.getKey(), entry.getValue().raw());
        }
        try {
            yml.save(storageFile);
        } catch (IOException ex) {
            plugin.getLogger().warning("Failed to save npcs.yml: " + ex.getMessage());
        }
    }

    public synchronized void bind(int npcId, NpcAction action) {
        bindings.put(npcId, action);
        save();
    }

    public synchronized boolean unbind(int npcId) {
        NpcAction removed = bindings.remove(npcId);
        if (removed != null) {
            save();
            return true;
        }
        return false;
    }

    public synchronized Map<Integer, NpcAction> listBindings() {
        return Collections.unmodifiableMap(new TreeMap<>(bindings));
    }

    public String tryResolveNpcName(int npcId) {
        if (!citizensHooked) {
            return null;
        }
        try {
            Class<?> apiClass = Class.forName("net.citizensnpcs.api.CitizensAPI");
            Object registry = apiClass.getMethod("getNPCRegistry").invoke(null);
            if (registry == null) {
                return null;
            }
            Object npc = registry.getClass().getMethod("getById", int.class).invoke(registry, npcId);
            if (npc == null) {
                return null;
            }
            return String.valueOf(npc.getClass().getMethod("getName").invoke(npc));
        } catch (Throwable ignored) {
            return null;
        }
    }

    public boolean isCitizensHooked() {
        return citizensHooked;
    }

    public void evictPlayer(UUID uuid) {
        clickCooldown.clear(uuid);
    }
}
