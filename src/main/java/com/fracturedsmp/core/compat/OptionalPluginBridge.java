package com.fracturedsmp.core.compat;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

public final class OptionalPluginBridge {
    private final Plugin plugin;
    private final Map<String, Boolean> hooked = new LinkedHashMap<>();

    public OptionalPluginBridge(Plugin plugin) {
        this.plugin = plugin;
    }

    public void detect() {
        hooked.clear();
        check("LuckPerms", "optionalPlugins.luckPerms");
        check("PlaceholderAPI", "optionalPlugins.placeholderAPI");
        check("MiniPlaceholders", "optionalPlugins.miniPlaceholders");
        checkAny("Vault", "optionalPlugins.vault", "Vault", "VaultUnlocked");
        check("Citizens", "optionalPlugins.citizens");
        check("FancyNpcs", "optionalPlugins.fancyNpcs");
        check("UnstableCore", "optionalPlugins.unstableCore");
        check("ItemsAdder", "optionalPlugins.itemsAdder");
        check("Oraxen", "optionalPlugins.oraxen");
        check("Nexo", "optionalPlugins.nexo");
        check("DeluxeMenus", "optionalPlugins.deluxeMenus");
        check("FancyHolograms", "optionalPlugins.fancyHolograms");
        check("DecentHolograms", "optionalPlugins.decentHolograms");
        check("SimpleClans", "optionalPlugins.simpleClans");
        check("UltimateClans", "optionalPlugins.ultimateClans");
        check("ProtocolLib", "optionalPlugins.protocolLib");
        checkAny("Floodgate", "optionalPlugins.floodgate", "floodgate", "Geyser-Spigot");
        check("WorldGuard", "optionalPlugins.worldGuard");
        check("CoreProtect", "optionalPlugins.coreProtect");
        check("DiscordSRV", "optionalPlugins.discordSRV");
        check("TAB", "optionalPlugins.tab");
        check("voicechat", "optionalPlugins.simpleVoiceChat");
        checkAny("Votifier", "optionalPlugins.votifier", "Votifier", "NuVotifier", "VotifierPlus");
        check("VotingPlugin", "optionalPlugins.votingPlugin");
        check("ExcellentCrates", "optionalPlugins.excellentCrates");
        check("CrazyCrates", "optionalPlugins.crazyCrates");
        check("ModelEngine", "optionalPlugins.modelEngine");
        check("MythicMobs", "optionalPlugins.mythicMobs");
        check("ViaVersion", "optionalPlugins.viaVersion");
        check("ViaBackwards", "optionalPlugins.viaVersion");
        checkAny("PacketEvents", "optionalPlugins.packetEvents", "packetevents", "PacketEvents");
        check("GrimAC", "optionalPlugins.grimAC");
        check("Multiverse-Core", "optionalPlugins.multiverseCore");
        check("Chunky", "optionalPlugins.chunky");
        check("spark", "optionalPlugins.spark");
    }

    private void check(String pluginName, String configPath) {
        boolean allowed = plugin.getConfig().getBoolean(configPath, true);
        boolean present = allowed && Bukkit.getPluginManager().isPluginEnabled(pluginName);
        hooked.put(pluginName, present);
    }

    private void checkAny(String label, String configPath, String... names) {
        boolean allowed = plugin.getConfig().getBoolean(configPath, true);
        boolean present = false;
        if (allowed) {
            for (String n : names) {
                if (Bukkit.getPluginManager().isPluginEnabled(n)) {
                    present = true;
                    break;
                }
            }
        }
        hooked.put(label, present);
    }

    public boolean isHooked(String label) {
        return hooked.getOrDefault(label, false);
    }

    public int countHooked() {
        int c = 0;
        for (boolean b : hooked.values()) if (b) c++;
        return c;
    }

    public Map<String, Boolean> getSnapshot() {
        return Collections.unmodifiableMap(hooked);
    }
}
