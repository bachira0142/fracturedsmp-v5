package com.fracturedlobby.command;

import com.fracturedlobby.config.LobbyConfig;
import com.fracturedlobby.gui.ServerSelectorMenu;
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
import java.util.function.Supplier;

/**
 * /servers command — opens the Server Selector Chest GUI or Bedrock SimpleForm.
 */
public final class ServersCommand implements CommandExecutor, TabCompleter {

    private final Supplier<LobbyConfig> configSupplier;
    private final ServerSelectorMenu selectorMenu;

    public ServersCommand(Supplier<LobbyConfig> configSupplier, ServerSelectorMenu selectorMenu) {
        this.configSupplier = configSupplier;
        this.selectorMenu = selectorMenu;
    }

    @Override
    public boolean onCommand(
        @NotNull CommandSender sender,
        @NotNull Command command,
        @NotNull String label,
        @NotNull String[] args
    ) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(TextFormatter.mini(configSupplier.get().message("player-only")));
            return true;
        }
        selectorMenu.open(player);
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
