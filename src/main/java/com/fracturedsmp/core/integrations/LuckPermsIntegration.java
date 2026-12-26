package com.fracturedsmp.core.integrations;

import net.luckperms.api.LuckPerms;
import net.luckperms.api.cacheddata.CachedMetaData;
import net.luckperms.api.model.user.User;
import net.luckperms.api.node.types.InheritanceNode;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.RegisteredServiceProvider;

import java.util.Collection;
import java.util.UUID;

public final class LuckPermsIntegration {
    private final Plugin plugin;
    private LuckPerms api;

    public LuckPermsIntegration(Plugin plugin) {
        this.plugin = plugin;
    }

    public boolean hook() {
        this.api = null;
        if (!plugin.getConfig().getBoolean("optionalPlugins.luckPerms", true)) return false;
        if (!Bukkit.getPluginManager().isPluginEnabled("LuckPerms")) return false;
        try {
            RegisteredServiceProvider<LuckPerms> provider = Bukkit.getServicesManager().getRegistration(LuckPerms.class);
            if (provider != null) {
                this.api = provider.getProvider();
                plugin.getLogger().info("Hooked into LuckPerms v5 API (live prefix & group sync enabled).");
                return true;
            }
        } catch (Throwable t) {
            plugin.getLogger().warning("LuckPerms hook skipped: " + t.getMessage());
        }
        return false;
    }

    public boolean isActive() {
        return api != null;
    }

    public String getPrefix(Player player) {
        if (api == null || player == null) return null;
        try {
            User user = api.getPlayerAdapter(Player.class).getUser(player);
            CachedMetaData meta = user.getCachedData().getMetaData();
            String prefix = meta.getPrefix();
            return (prefix == null || prefix.isBlank()) ? null : convertLegacyToMiniMessage(prefix);
        } catch (Throwable ignored) {
            return null;
        }
    }

    public String getPrimaryGroup(UUID uuid) {
        if (api == null || uuid == null) return null;
        try {
            User user = api.getUserManager().getUser(uuid);
            return user != null ? user.getPrimaryGroup() : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** Enforces Max 1 Clan Role in LuckPerms (synced automatically to Discord via DiscordSRV). */
    public void syncExclusiveClanGroupAsync(UUID uuid, String activeGroup, Collection<String> allClanGroups) {
        if (api == null || uuid == null || allClanGroups == null || allClanGroups.isEmpty()) return;
        try {
            api.getUserManager().modifyUser(uuid, user -> {
                for (String g : allClanGroups) {
                    if (g != null && !g.isBlank()) {
                        user.data().remove(InheritanceNode.builder(g).build());
                    }
                }
                if (activeGroup != null && !activeGroup.isBlank() && api.getGroupManager().getGroup(activeGroup) != null) {
                    user.data().add(InheritanceNode.builder(activeGroup).build());
                }
            });
        } catch (Throwable ignored) {}
    }

    public void syncGroupAsync(UUID uuid, String groupName) {
        if (api == null || uuid == null || groupName == null || groupName.isBlank()) return;
        if (!plugin.getConfig().getBoolean("optionalPlugins.luckPermsSyncRoles", true)) return;
        try {
            if (api.getGroupManager().getGroup(groupName) == null) return;
            api.getUserManager().modifyUser(uuid, user -> {
                user.data().add(InheritanceNode.builder(groupName).build());
                user.setPrimaryGroup(groupName);
            });
        } catch (Throwable ignored) {}
    }

    private static String convertLegacyToMiniMessage(String raw) {
        if (raw.contains("<") && raw.contains(">")) return raw;
        return raw.replace('§', '&')
                .replace("&0", "<black>").replace("&1", "<dark_blue>").replace("&2", "<dark_green>")
                .replace("&3", "<dark_aqua>").replace("&4", "<dark_red>").replace("&5", "<dark_purple>")
                .replace("&6", "<gold>").replace("&7", "<gray>").replace("&8", "<dark_gray>")
                .replace("&9", "<blue>").replace("&a", "<green>").replace("&b", "<aqua>")
                .replace("&c", "<red>").replace("&d", "<light_purple>").replace("&e", "<yellow>")
                .replace("&f", "<white>").replace("&l", "<bold>").replace("&o", "<italic>")
                .replace("&n", "<underlined>").replace("&m", "<strikethrough>").replace("&r", "<reset>");
    }
}
