package com.fracturedbot;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

public final class BotCommand implements CommandExecutor, TabCompleter {
  private static final List<String> SUBS =
      List.of(
          "gui",
          "spawn",
          "remove",
          "list",
          "follow",
          "hold",
          "guard",
          "charge",
          "patrol",
          "assist",
          "retreat",
          "formation",
          "gear",
          "glow",
          "skin",
          "rename",
          "tp",
          "heal",
          "info",
          "admin");

  private final FracturedBotPlugin plugin;
  private final BotManager manager;
  private final BotGui gui;

  public BotCommand(FracturedBotPlugin plugin, BotManager manager, BotGui gui) {
    this.plugin = plugin;
    this.manager = manager;
    this.gui = gui;
  }

  @Override
  public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
    if (args.length >= 1 && args[0].equalsIgnoreCase("admin")) {
      return handleAdmin(sender, args);
    }
    if (!(sender instanceof Player player)) {
      sender.sendMessage(Component.text("Only players can use this command.", NamedTextColor.RED));
      return true;
    }
    if (!player.hasPermission("fracturedbot.use")) {
      player.sendMessage(Component.text("You don't have permission to use FracturedBot.", NamedTextColor.RED));
      return true;
    }
    if (args.length == 0 || args[0].equalsIgnoreCase("gui") || args[0].equalsIgnoreCase("menu")) {
      gui.open(player);
      return true;
    }

    String sub = args[0].toLowerCase(Locale.ROOT);
    switch (sub) {
      case "spawn" -> {
        if (!player.hasPermission("fracturedbot.spawn")) {
          player.sendMessage(Component.text("No permission to spawn bots.", NamedTextColor.RED));
          return true;
        }
        int count = 1;
        String name = null;
        String skin = null;
        if (args.length >= 2) {
          try {
            count = Math.max(1, Integer.parseInt(args[1]));
            if (args.length >= 3) {
              name = args[2];
            }
            if (args.length >= 4) {
              skin = args[3];
            }
          } catch (NumberFormatException ignored) {
            name = args[1];
            if (args.length >= 3) {
              skin = args[2];
            }
          }
        }
        int spawned = manager.spawnBots(player, count, name, skin);
        if (spawned < 0) {
          player.sendMessage(Component.text("FracturedBot cannot be spawned in this world.", NamedTextColor.RED));
        } else if (spawned > 0) {
          player.sendMessage(Component.text("Spawned " + spawned + " glowing FracturedBot(s).", NamedTextColor.GREEN));
        } else {
          player.sendMessage(Component.text("Could not spawn bots (limit reached).", NamedTextColor.RED));
        }
      }
      case "remove" -> {
        String selector = args.length >= 2 ? args[1] : "all";
        int removed = manager.removeBots(player, selector);
        player.sendMessage(Component.text("Removed " + removed + " bot(s).", NamedTextColor.YELLOW));
      }
      case "list" -> {
        List<Bot> bots = manager.getBotsOf(player.getUniqueId());
        if (bots.isEmpty()) {
          player.sendMessage(Component.text("You have no active bots.", NamedTextColor.GRAY));
          return true;
        }
        player.sendMessage(Component.text("Your FracturedBots (" + bots.size() + "):", NamedTextColor.AQUA));
        for (Bot bot : bots) {
          player.sendMessage(
              Component.text(
                  " - "
                      + bot.getName()
                      + " ["
                      + bot.getMode().name()
                      + ", skin="
                      + bot.getSkinName()
                      + ", glow="
                      + (bot.isGlowing() ? "on" : "off")
                      + "]",
                  NamedTextColor.WHITE));
        }
      }
      case "follow", "hold", "guard", "patrol", "assist", "retreat" -> {
        BotMode mode = BotMode.parse(sub);
        manager.setMode(player, mode, null);
        player.sendMessage(Component.text("All bots set to " + mode.name() + ".", NamedTextColor.GOLD));
      }
      case "charge" -> {
        Player target = args.length >= 2 ? Bukkit.getPlayerExact(args[1]) : null;
        if (args.length >= 2 && target == null) {
          player.sendMessage(Component.text("Player not found: " + args[1], NamedTextColor.RED));
          return true;
        }
        manager.setMode(player, BotMode.CHARGE, target);
        player.sendMessage(
            Component.text(
                target != null ? "Charging " + target.getName() + "!" : "Charging nearest hostile!",
                NamedTextColor.RED));
      }
      case "formation" -> {
        if (args.length < 2) {
          player.sendMessage(
              Component.text(
                  "Usage: /fbot formation <none|line|column|wedge|circle|phalanx|scatter>",
                  NamedTextColor.YELLOW));
          return true;
        }
        FormationType formation = FormationType.parse(args[1]);
        if (formation == null) {
          player.sendMessage(Component.text("Unknown formation: " + args[1], NamedTextColor.RED));
          return true;
        }
        manager.setFormation(player.getUniqueId(), formation);
        player.sendMessage(Component.text("Formation set to " + formation.name() + ".", NamedTextColor.AQUA));
      }
      case "gear" -> {
        if (args.length < 2) {
          player.sendMessage(
              Component.text("Usage: /fbot gear <hand|offhand|armor|all|clear>", NamedTextColor.YELLOW));
          return true;
        }
        int updated = manager.syncGear(player, args[1]);
        player.sendMessage(Component.text("Updated gear on " + updated + " bot(s).", NamedTextColor.LIGHT_PURPLE));
      }
      case "glow" -> {
        boolean next =
            args.length >= 2
                ? args[1].equalsIgnoreCase("on") || args[1].equalsIgnoreCase("true")
                : !manager.isSquadGlowing(player.getUniqueId());
        int count = manager.setGlow(player, next);
        player.sendMessage(
            Component.text(
                "Set glow " + (next ? "ON" : "OFF") + " for " + count + " bot(s).",
                NamedTextColor.YELLOW));
      }
      case "skin" -> {
        if (args.length < 2) {
          player.sendMessage(
              Component.text("Usage: /fbot skin <playerName|owner>", NamedTextColor.YELLOW));
          return true;
        }
        int count = manager.setSkinForSquad(player, args[1]);
        player.sendMessage(
            Component.text(
                "Applying skin '" + args[1] + "' to " + count + " bot(s)...",
                NamedTextColor.AQUA));
      }
      case "rename" -> {
        if (args.length < 3) {
          player.sendMessage(
              Component.text("Usage: /fbot rename <botName|all> <newName>", NamedTextColor.YELLOW));
          return true;
        }
        int count = manager.renameBots(player, args[1], args[2]);
        player.sendMessage(
            Component.text("Renamed " + count + " bot(s) to " + args[2] + ".", NamedTextColor.GREEN));
      }
      case "tp" -> {
        int count = manager.teleportBots(player);
        if (count < 0) {
          player.sendMessage(Component.text("Cannot teleport bots into this world.", NamedTextColor.RED));
        } else {
          player.sendMessage(Component.text("Teleported " + count + " bot(s) to you.", NamedTextColor.BLUE));
        }
      }
      case "heal" -> {
        int count = manager.healBots(player);
        player.sendMessage(Component.text("Healed " + count + " bot(s).", NamedTextColor.GREEN));
      }
      case "info" -> {
        int owned = manager.getBotsOf(player.getUniqueId()).size();
        int max = plugin.getConfig().getInt("max-bots-per-player", 8);
        player.sendMessage(
            Component.text(
                "FracturedBot v2.1.0 | Yours: "
                    + owned
                    + "/"
                    + max
                    + " | Mode: "
                    + manager.getPrimaryMode(player.getUniqueId()).name()
                    + " | Formation: "
                    + manager.getFormation(player.getUniqueId()).name()
                    + " | Glow: "
                    + (manager.isSquadGlowing(player.getUniqueId()) ? "ON" : "OFF"),
                NamedTextColor.AQUA));
      }
      default -> sendHelp(player);
    }
    return true;
  }

  private boolean handleAdmin(CommandSender sender, String[] args) {
    if (!sender.hasPermission("fracturedbot.admin")) {
      sender.sendMessage(Component.text("No permission.", NamedTextColor.RED));
      return true;
    }
    if (args.length < 2) {
      sender.sendMessage(Component.text("Usage: /fbot admin <reload|clearall|stats>", NamedTextColor.YELLOW));
      return true;
    }
    switch (args[1].toLowerCase(Locale.ROOT)) {
      case "reload" -> {
        manager.reload();
        sender.sendMessage(Component.text("FracturedBot configuration reloaded.", NamedTextColor.GREEN));
      }
      case "clearall" -> {
        int removed = manager.removeAllBots();
        sender.sendMessage(Component.text("Cleared " + removed + " bot(s) server-wide.", NamedTextColor.RED));
      }
      case "stats" -> {
        int total = manager.totalBotCount();
        int cap = plugin.getConfig().getInt("max-server-bots", 64);
        sender.sendMessage(Component.text("Active FracturedBots: " + total + "/" + cap, NamedTextColor.AQUA));
      }
      default -> sender.sendMessage(Component.text("Usage: /fbot admin <reload|clearall|stats>", NamedTextColor.YELLOW));
    }
    return true;
  }

  private void sendHelp(Player player) {
    player.sendMessage(Component.text("FracturedBot v2.1.0 Commands:", NamedTextColor.AQUA));
    player.sendMessage(Component.text("/fbot gui - Open control panel", NamedTextColor.GRAY));
    player.sendMessage(Component.text("/fbot spawn [count] [name] [skinPlayer] - Spawn glowing bots", NamedTextColor.GRAY));
    player.sendMessage(Component.text("/fbot glow [on|off] | skin <player|owner> | rename <bot|all> <name>", NamedTextColor.GRAY));
    player.sendMessage(Component.text("/fbot follow|hold|guard|patrol|assist|retreat|charge [player]", NamedTextColor.GRAY));
    player.sendMessage(Component.text("/fbot formation <none|line|column|wedge|circle|phalanx|scatter>", NamedTextColor.GRAY));
    player.sendMessage(Component.text("/fbot gear <hand|offhand|armor|all|clear> | tp | heal | remove", NamedTextColor.GRAY));
  }

  @Override
  public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
    if (args.length == 1) {
      return filter(SUBS, args[0]);
    }
    if (args.length == 2) {
      return switch (args[0].toLowerCase(Locale.ROOT)) {
        case "formation" ->
            filter(
                Arrays.stream(FormationType.values())
                    .map(f -> f.name().toLowerCase(Locale.ROOT))
                    .toList(),
                args[1]);
        case "gear" -> filter(List.of("hand", "offhand", "armor", "all", "clear"), args[1]);
        case "glow" -> filter(List.of("on", "off"), args[1]);
        case "skin" -> {
          List<String> opts = new ArrayList<>();
          opts.add("owner");
          opts.addAll(plugin.getConfig().getStringList("skin-presets"));
          Bukkit.getOnlinePlayers().forEach(p -> opts.add(p.getName()));
          yield filter(opts, args[1]);
        }
        case "admin" -> filter(List.of("reload", "clearall", "stats"), args[1]);
        case "charge" ->
            filter(Bukkit.getOnlinePlayers().stream().map(Player::getName).toList(), args[1]);
        case "remove", "rename" -> {
          List<String> opts = new ArrayList<>();
          opts.add("all");
          if (sender instanceof Player player) {
            manager.getBotsOf(player.getUniqueId()).forEach(b -> opts.add(b.getName()));
          }
          yield filter(opts, args[1]);
        }
        default -> List.of();
      };
    }
    return List.of();
  }

  private List<String> filter(List<String> options, String prefix) {
    String lower = prefix.toLowerCase(Locale.ROOT);
    return options.stream().filter(opt -> opt.toLowerCase(Locale.ROOT).startsWith(lower)).toList();
  }
}
