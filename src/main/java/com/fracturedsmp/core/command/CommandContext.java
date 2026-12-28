package com.fracturedsmp.core.command;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.player.PlayerData;
import java.util.List;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public final class CommandContext {
  private final FracturedSMPPlugin plugin;
  private final CommandSender sender;
  private final Player player;
  private final String label;
  private final List<String> args;

  public CommandContext(
      FracturedSMPPlugin plugin,
      CommandSender sender,
      Player player,
      String label,
      List<String> args) {
    this.plugin = plugin;
    this.sender = sender;
    this.player = player;
    this.label = label;
    this.args = List.copyOf(args);
  }

  public FracturedSMPPlugin plugin() {
    return plugin;
  }

  public CommandSender sender() {
    return sender;
  }

  public Player player() {
    return player;
  }

  public boolean isPlayer() {
    return player != null;
  }

  public String label() {
    return label;
  }

  public List<String> args() {
    return args;
  }

  public int argCount() {
    return args.size();
  }

  public String arg(int index) {
    if (index < 0 || index >= args.size()) {
      throw new CommandFailure("command.usage", "usage", "/" + label);
    }
    return args.get(index);
  }

  public void requireArgs(int count) {
    if (args.size() < count) {
      throw new CommandFailure("command.usage", "usage", "/" + label);
    }
  }

  public Player playerOrFail() {
    if (player == null) {
      throw new CommandFailure("command.player-only");
    }
    return player;
  }

  public PlayerData data() {
    Player target = playerOrFail();
    return plugin
        .playerService()
        .get(target.getUniqueId())
        .orElseThrow(() -> new CommandFailure("general.data-loading"));
  }

  public void send(String key, Object... placeholders) {
    plugin.messages().send(sender, key, placeholders);
  }

  public void sendRaw(String key, Object... placeholders) {
    plugin.messages().sendRaw(sender, key, placeholders);
  }

  public void fail(String key, Object... placeholders) {
    throw new CommandFailure(key, placeholders);
  }

  public void usage(String usage) {
    throw new CommandFailure("command.usage", "usage", usage);
  }

  public String joinArgs(int start) {
    if (start >= args.size()) {
      return "";
    }
    return String.join(" ", args.subList(start, args.size()));
  }
}
