package com.fracturedsmp.core.integrations;

import com.fracturedsmp.core.compat.OptionalPluginBridge;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

/**
 * Optional DeluxeMenus handoff bridge.
 * If DeluxeMenus is installed and an admin sets external-guis.<key> in config.yml,
 * FracturedSMP cleanly delegates that menu to DeluxeMenus for custom textured layouts.
 */
public final class ExternalGuiBridge {
    private final Plugin plugin;
    private final OptionalPluginBridge bridge;

    public ExternalGuiBridge(Plugin plugin, OptionalPluginBridge bridge) {
        this.plugin = plugin;
        this.bridge = bridge;
    }

    public boolean tryOpenDeluxeMenu(Player player, String configKey) {
        if (player == null || !bridge.isHooked("DeluxeMenus")) return false;
        String menuName = plugin.getConfig().getString("external-guis." + configKey, "").trim();
        if (menuName.isEmpty()) return false;
        return Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "dm open " + menuName + " " + player.getName());
    }
}
