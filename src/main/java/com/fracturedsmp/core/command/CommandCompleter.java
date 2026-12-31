package com.fracturedsmp.core.command;

import java.util.List;
import org.bukkit.command.CommandSender;

@FunctionalInterface
public interface CommandCompleter {
  List<String> complete(CommandSender sender, List<String> args);
}
