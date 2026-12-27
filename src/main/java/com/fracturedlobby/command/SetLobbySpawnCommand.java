package com.fracturedlobby.command;

import com.fracturedlobby.FracturedLobbyPlugin;
import com.fracturedlobby.util.TextFormatter;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.List;

/**
 * /setlobbyspawn command — persists the lobby spawn point to config.yml.
 */
public final class SetLobbySpawnCommand implements CommandExecutor, TabCompleter {

    private final FracturedLobbyPlugin plugin;

    public SetLobbySpawnCommand(FracturedLobbyPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(
        @NotNull CommandSender sender,
        @NotNull Command command,
        @NotNull String label,
        @NotNull String[] args
    ) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(TextFormatter.mini(plugin.getLobbyConfig().message("player-only")));
            return true;
        }
        if (!player.hasPermission("fracturedlobby.setspawn")) {
            player.sendMessage(TextFormatter.mini(plugin.getLobbyConfig().message("no-permission")));
            return true;
        }
        plugin.updateSpawnLocation(player.getLocation());
        player.sendMessage(TextFormatter.mini(plugin.getLobbyConfig().message("spawn-set")));
        return true;
    }

    @Override
    public @Nullable List<String> onTabComplete(
        @NotNull CommandSender sender,
        @NotNull Command command,
        @NotNull String alias,
        @NotNull String[] args
    ) {
        return Collections.emptyList();
    }
}
