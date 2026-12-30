package com.fracturedsmp.modules.servercontrol;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.command.CommandContext;
import com.fracturedsmp.core.command.CommandSpec;
import com.fracturedsmp.core.command.SubCommand;
import com.fracturedsmp.core.config.SoundProfile;
import com.fracturedsmp.core.module.AbstractModule;
import com.fracturedsmp.core.module.ModuleInfo;
import com.fracturedsmp.core.permission.PermissionNodes;
import com.fracturedsmp.util.Text;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerLoginEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scheduler.BukkitTask;

/** Staff controls: freeze, vanish, gamemode, broadcast, TPS/MSPT, lag report and maintenance. */
public final class ServerControlModule extends AbstractModule implements Listener {
  private volatile boolean maintenance;
  private final Set<UUID> godPlayers = ConcurrentHashMap.newKeySet();
  private final Path reportFolder;

  public ServerControlModule(FracturedSMPPlugin plugin) {
    super(
        plugin,
        new ModuleInfo("servercontrol", "Server Control", "Staff tools and maintenance", true));
    this.reportFolder = plugin.getDataFolder().toPath().resolve("lagreports");
  }

  @Override
  protected void onEnable() {
    listen(this);
    listen(new LagProtection(plugin));
    loadMaintenance();
    command(
        CommandSpec.builder("border")
            .permission(PermissionNodes.BORDER_ADMIN)
            .consoleAllowed()
            .allowFrozen()
            .usage("border <overworld|nether|end> <expand|decrease|reset> [blocks]")
            .fallbackToRoot()
            .root(this::border)
            .completer(
                (sender, args) -> {
                  if (args.size() == 1) {
                    return List.of("overworld", "nether", "end");
                  }
                  if (args.size() == 2) {
                    return List.of("expand", "decrease", "reset");
                  }
                  if (args.size() == 3
                      && (args.get(1).equalsIgnoreCase("expand")
                          || args.get(1).equalsIgnoreCase("decrease"))) {
                    return List.of("100", "500", "1000");
                  }
                  return List.of();
                })
            .build());
    command(
        CommandSpec.builder("staffmenu")
            .permission(PermissionNodes.STAFF_MENU)
            .usage("staffmenu")
            .root(context -> new StaffMenu(plugin, this).open(context.player()))
            .build());
    command(
        CommandSpec.builder("freeze")
            .permission(PermissionNodes.STAFF_FREEZE)
            .consoleAllowed()
            .usage("freeze <player> [reason]")
            .fallbackToRoot()
            .root(this::freeze)
            .completer((sender, args) -> args.size() == 1 ? onlineNames(sender) : List.of())
            .build());
    command(
        CommandSpec.builder("unfreeze")
            .permission(PermissionNodes.STAFF_FREEZE)
            .consoleAllowed()
            .usage("unfreeze <player>")
            .fallbackToRoot()
            .root(this::unfreeze)
            .completer((sender, args) -> args.size() == 1 ? onlineNames(sender) : List.of())
            .build());
    command(
        CommandSpec.builder("vanish")
            .permission(PermissionNodes.STAFF_VANISH)
            .usage("vanish [on|off]")
            .fallbackToRoot()
            .root(this::vanish)
            .completer((sender, args) -> args.size() == 1 ? List.of("on", "off") : List.of())
            .build());
    command(
        CommandSpec.builder("gm")
            .permission(PermissionNodes.STAFF_GAMEMODE)
            .consoleAllowed()
            .usage("gm <survival|creative|adventure|spectator> [player]")
            .fallbackToRoot()
            .root(this::gamemode)
            .completer(
                (sender, args) -> {
                  if (args.size() == 1) {
                    return List.of("survival", "creative", "adventure", "spectator");
                  }
                  if (args.size() == 2
                      && plugin.permissions().has(sender, PermissionNodes.STAFF_GAMEMODE_OTHERS)) {
                    return onlineNames(sender);
                  }
                  return List.of();
                })
            .build());
    command(
        CommandSpec.builder("tphere")
            .permission(PermissionNodes.STAFF_TELEPORT)
            .usage("tphere <player>")
            .fallbackToRoot()
            .root(this::teleportHere)
            .completer((sender, args) -> args.size() == 1 ? onlineNames(sender) : List.of())
            .build());
    command(
        CommandSpec.builder("fly")
            .permission(PermissionNodes.STAFF_FLY)
            .consoleAllowed()
            .usage("fly [player]")
            .allowFrozen()
            .fallbackToRoot()
            .root(this::fly)
            .completer((sender, args) -> args.size() == 1 ? onlineNames(sender) : List.of())
            .build());
    command(
        CommandSpec.builder("heal")
            .permission(PermissionNodes.STAFF_HEAL)
            .consoleAllowed()
            .usage("heal [player]")
            .allowFrozen()
            .fallbackToRoot()
            .root(this::heal)
            .completer((sender, args) -> args.size() == 1 ? onlineNames(sender) : List.of())
            .build());
    command(
        CommandSpec.builder("feed")
            .permission(PermissionNodes.STAFF_FEED)
            .consoleAllowed()
            .usage("feed [player]")
            .allowFrozen()
            .fallbackToRoot()
            .root(this::feed)
            .completer((sender, args) -> args.size() == 1 ? onlineNames(sender) : List.of())
            .build());
    command(
        CommandSpec.builder("invsee")
            .permission(PermissionNodes.STAFF_INVSEE)
            .usage("invsee <player>")
            .fallbackToRoot()
            .root(this::invsee)
            .completer((sender, args) -> args.size() == 1 ? onlineNames(sender) : List.of())
            .build());
    command(
        CommandSpec.builder("endersee")
            .permission(PermissionNodes.STAFF_ENDERSEE)
            .usage("endersee <player>")
            .fallbackToRoot()
            .root(this::endersee)
            .completer((sender, args) -> args.size() == 1 ? onlineNames(sender) : List.of())
            .build());
    command(
        CommandSpec.builder("stp")
            .permission(PermissionNodes.STAFF_TELEPORT)
            .consoleAllowed()
            .usage("stp <player> [target]")
            .fallbackToRoot()
            .root(this::teleport)
            .completer((sender, args) -> args.size() <= 2 ? onlineNames(sender) : List.of())
            .build());
    command(
        CommandSpec.builder("staffchat")
            .permission(PermissionNodes.STAFF_CHAT)
            .consoleAllowed()
            .usage("staffchat <message>")
            .allowFrozen()
            .fallbackToRoot()
            .root(this::staffChat)
            .build());
    command(
        CommandSpec.builder("clearchat")
            .permission(PermissionNodes.STAFF_CLEARCHAT)
            .consoleAllowed()
            .usage("clearchat")
            .root(this::clearChat)
            .build());
    command(
        CommandSpec.builder("god")
            .permission(PermissionNodes.STAFF_GOD)
            .consoleAllowed()
            .usage("god [player]")
            .allowFrozen()
            .fallbackToRoot()
            .root(this::god)
            .completer((sender, args) -> args.size() == 1 ? onlineNames(sender) : List.of())
            .build());
    command(
        CommandSpec.builder("kick")
            .permission(PermissionNodes.STAFF_KICK)
            .consoleAllowed()
            .usage("kick <player> [reason]")
            .fallbackToRoot()
            .root(this::kick)
            .completer((sender, args) -> args.size() == 1 ? onlineNames(sender) : List.of())
            .build());
    command(
        CommandSpec.builder("broadcast")
            .permission(PermissionNodes.STAFF_BROADCAST)
            .consoleAllowed()
            .usage("broadcast [-s] <message>")
            .fallbackToRoot()
            .root(this::broadcast)
            .build());
    command(
        CommandSpec.builder("tps")
            .permission(PermissionNodes.STAFF_TPS)
            .consoleAllowed()
            .usage("tps")
            .root(this::tps)
            .build());
    command(
        CommandSpec.builder("mspt")
            .permission(PermissionNodes.STAFF_MSPT)
            .consoleAllowed()
            .usage("mspt")
            .root(this::mspt)
            .build());
    command(
        CommandSpec.builder("lagreport")
            .permission(PermissionNodes.STAFF_LAGREPORT)
            .consoleAllowed()
            .usage("lagreport")
            .root(this::lagReport)
            .build());
    command(
        CommandSpec.builder("serverstatus")
            .permission(PermissionNodes.STAFF_STATUS)
            .consoleAllowed()
            .usage("serverstatus")
            .root(context -> new ServerStatusMenu(plugin).open(context.playerOrFail()))
            .build());
    command(
        CommandSpec.builder("maintenance")
            .permission(PermissionNodes.STAFF_MAINTENANCE)
            .consoleAllowed()
            .usage("maintenance <on|off|status>")
            .subcommand(
                SubCommand.builder("on")
                    .usage("maintenance on")
                    .consoleAllowed()
                    .action(context -> requestMaintenance(context, true))
                    .build())
            .subcommand(
                SubCommand.builder("off")
                    .usage("maintenance off")
                    .consoleAllowed()
                    .action(context -> requestMaintenance(context, false))
                    .build())
            .subcommand(
                SubCommand.builder("status")
                    .usage("maintenance status")
                    .consoleAllowed()
                    .action(
                        context ->
                            context.send(
                                "staff.maintenance-status",
                                "state",
                                maintenance ? "enabled" : "disabled"))
                    .build())
            .build());
  }

  private void loadMaintenance() {
    plugin
        .storage()
        .query(
            connection -> {
              try (var statement =
                  connection.prepareStatement(
                      "SELECT value FROM server_state WHERE `key` = 'maintenance'")) {
                try (var result = statement.executeQuery()) {
                  return result.next() && "true".equalsIgnoreCase(result.getString(1));
                }
              }
            })
        .whenComplete(
            (value, error) -> {
              if (error == null) {
                maintenance = Boolean.TRUE.equals(value);
              }
            });
  }

  private List<String> onlineNames(org.bukkit.command.CommandSender sender) {
    return plugin.vanish().visibleOnlineNames(sender);
  }

  private void freeze(CommandContext context) {
    context.requireArgs(1);
    Player target = Bukkit.getPlayerExact(context.arg(0));
    if (target == null) {
      context.send("general.offline-player", "player", context.arg(0));
      return;
    }
    if (plugin.freeze().isFrozen(target.getUniqueId())) {
      context.send("staff.already-frozen", "player", target.getName());
      return;
    }
    String reason =
        context.argCount() >= 2
            ? Text.sanitizePlain(context.joinArgs(1), 120)
            : "No reason supplied";
    toggleFreeze(context.sender(), target, reason);
  }

  private void unfreeze(CommandContext context) {
    context.requireArgs(1);
    Player target = Bukkit.getPlayerExact(context.arg(0));
    if (target == null) {
      context.send("general.offline-player", "player", context.arg(0));
      return;
    }
    if (!plugin.freeze().isFrozen(target.getUniqueId())) {
      context.send("staff.not-frozen", "player", target.getName());
      return;
    }
    plugin
        .freeze()
        .setFrozen(target, false, "Unfrozen by staff", context.sender())
        .whenComplete(
            (result, error) ->
                plugin
                    .scheduler()
                    .sync(
                        () -> {
                          if (error != null) {
                            plugin.messages().send(context.sender(), "general.error");
                            return;
                          }
                          plugin
                              .messages()
                              .send(context.sender(), "staff.unfrozen", "player", target.getName());
                        }));
  }

  public void toggleFreeze(org.bukkit.command.CommandSender actor, Player target, String reason) {
    boolean frozen = plugin.freeze().isFrozen(target.getUniqueId());
    plugin
        .freeze()
        .setFrozen(target, !frozen, reason, actor)
        .whenComplete(
            (result, error) ->
                plugin
                    .scheduler()
                    .sync(
                        () -> {
                          if (error != null) {
                            plugin.messages().send(actor, "general.error");
                            return;
                          }
                          plugin
                              .messages()
                              .send(
                                  actor,
                                  frozen ? "staff.unfrozen" : "staff.frozen",
                                  "player",
                                  target.getName());
                        }));
  }

  private void vanish(CommandContext context) {
    Player player = context.playerOrFail();
    Boolean desired = null;
    if (context.argCount() > 0) {
      String raw = context.arg(0).toLowerCase(Locale.ROOT);
      if (raw.equals("on") || raw.equals("true")) {
        desired = true;
      } else if (raw.equals("off") || raw.equals("false")) {
        desired = false;
      }
    }
    boolean current = plugin.vanish().isVanished(player);
    if (desired != null && desired == current) {
      plugin.messages().send(player, current ? "vanish.still-vanished" : "vanish.already-visible");
      return;
    }
    boolean next = desired != null ? desired : !current;
    plugin.vanish().setVanished(player, next, context.sender());
  }

  private void gamemode(CommandContext context) {
    context.requireArgs(1);
    GameMode mode = parseGameMode(context.arg(0));
    if (mode == null) {
      context.usage("gm <survival|creative|adventure|spectator> [player]");
      return;
    }
    Player target;
    if (context.argCount() >= 2) {
      if (!plugin.permissions().has(context.sender(), PermissionNodes.STAFF_GAMEMODE_OTHERS)) {
        context.fail("command.no-permission");
        return;
      }
      target = Bukkit.getPlayerExact(context.arg(1));
      if (target == null) {
        context.send("general.offline-player", "player", context.arg(1));
        return;
      }
    } else {
      target = context.playerOrFail();
    }
    target.setGameMode(mode);
    if (target.equals(context.player())) {
      context.send("staff.gamemode-self", "mode", mode.name().toLowerCase(Locale.ROOT));
    } else {
      context.send(
          "staff.gamemode",
          "player",
          target.getName(),
          "mode",
          mode.name().toLowerCase(Locale.ROOT));
    }
    plugin.audit().record(context.sender(), "gamemode", target.getName(), mode.name());
  }

  private void teleport(CommandContext context) {
    context.requireArgs(1);
    if (context.argCount() == 1) {
      if (!context.isPlayer()) {
        context.usage("tp <player> <target>");
        return;
      }
      Player target = Bukkit.getPlayerExact(context.arg(0));
      if (target == null) {
        context.send("general.offline-player", "player", context.arg(0));
        return;
      }
      if (target.equals(context.player())) {
        context.send("general.self-target");
        return;
      }
      context.player().teleport(target.getLocation());
      context.send("staff.tp-self", "player", target.getName());
      plugin.audit().record(context.sender(), "teleport_self", target.getName(), "");
      return;
    }
    Player who = Bukkit.getPlayerExact(context.arg(0));
    Player target = Bukkit.getPlayerExact(context.arg(1));
    if (who == null) {
      context.send("general.offline-player", "player", context.arg(0));
      return;
    }
    if (target == null) {
      context.send("general.offline-player", "player", context.arg(1));
      return;
    }
    if (who.equals(target)) {
      context.send("general.self-target");
      return;
    }
    who.teleport(target.getLocation());
    context.send("staff.tp", "player", who.getName(), "target", target.getName());
    plugin.audit().record(context.sender(), "teleport", who.getName(), target.getName());
  }

  private void teleportHere(CommandContext context) {
    context.requireArgs(1);
    Player player = context.playerOrFail();
    Player target = Bukkit.getPlayerExact(context.arg(0));
    if (target == null) {
      context.send("general.offline-player", "player", context.arg(0));
      return;
    }
    if (target.equals(player)) {
      context.send("general.self-target");
      return;
    }
    target.teleport(player.getLocation());
    context.send("staff.tphere", "player", target.getName());
    plugin.audit().record(player, "teleport_here", target.getName(), "");
  }

  private void fly(CommandContext context) {
    Player target;
    if (context.argCount() >= 1) {
      target = Bukkit.getPlayerExact(context.arg(0));
      if (target == null) {
        context.send("general.offline-player", "player", context.arg(0));
        return;
      }
    } else {
      target = context.playerOrFail();
    }
    boolean enable = !target.getAllowFlight();
    target.setAllowFlight(enable);
    target.setFlying(enable);
    if (target.equals(context.player())) {
      context.send(enable ? "staff.fly-on" : "staff.fly-off", "player", target.getName());
    } else {
      context.send(
          enable ? "staff.fly-on-other" : "staff.fly-off-other", "player", target.getName());
    }
    plugin.audit().record(context.sender(), enable ? "fly_on" : "fly_off", target.getName(), "");
  }

  private void heal(CommandContext context) {
    Player target = resolveTarget(context, "heal [player]");
    if (target == null) {
      return;
    }
    AttributeInstance maxHp = target.getAttribute(Attribute.MAX_HEALTH);
    target.setHealth(maxHp != null ? maxHp.getValue() : 20.0);
    target.setFireTicks(0);
    context.send("staff.healed", "player", target.getName());
    plugin.audit().record(context.sender(), "heal", target.getName(), "");
  }

  private void feed(CommandContext context) {
    Player target = resolveTarget(context, "feed [player]");
    if (target == null) {
      return;
    }
    target.setFoodLevel(20);
    target.setSaturation(20f);
    context.send("staff.fed", "player", target.getName());
    plugin.audit().record(context.sender(), "feed", target.getName(), "");
  }

  private Player resolveTarget(CommandContext context, String usage) {
    if (context.argCount() >= 1) {
      Player target = Bukkit.getPlayerExact(context.arg(0));
      if (target == null) {
        context.send("general.offline-player", "player", context.arg(0));
      }
      return target;
    }
    if (!context.isPlayer()) {
      context.usage(usage);
      return null;
    }
    return context.player();
  }

  private GameMode parseGameMode(String raw) {
    return switch (raw.toLowerCase(Locale.ROOT)) {
      case "s", "survival", "0" -> GameMode.SURVIVAL;
      case "c", "creative", "1" -> GameMode.CREATIVE;
      case "a", "adventure", "2" -> GameMode.ADVENTURE;
      case "sp", "spectator", "3" -> GameMode.SPECTATOR;
      default -> null;
    };
  }

  private void broadcast(CommandContext context) {
    boolean staffOnly = context.argCount() > 0 && context.arg(0).equalsIgnoreCase("-s");
    int start = staffOnly ? 1 : 0;
    String body = Text.sanitizePlain(context.joinArgs(start), 256);
    if (body.isEmpty()) {
      context.usage("broadcast [-s] <message>");
      return;
    }
    Component bodyComponent = plugin.messages().get("staff.broadcast", "message", body);
    Component message = plugin.messages().prefix().append(Component.space()).append(bodyComponent);
    if (staffOnly) {
      Bukkit.getConsoleSender().sendMessage(message);
      for (Player player : Bukkit.getOnlinePlayers()) {
        if (plugin.permissions().has(player, PermissionNodes.STAFF)) {
          player.sendMessage(message);
          player.showTitle(
              net.kyori.adventure.title.Title.title(
                  plugin.messages().get("staff.broadcast-title", "Broadcast"),
                  bodyComponent,
                  net.kyori.adventure.title.Title.Times.times(
                      java.time.Duration.ZERO,
                      java.time.Duration.ofSeconds(3),
                      java.time.Duration.ofMillis(500))));
        }
      }
      plugin.audit().record(context.sender(), "broadcast_staff", "all-staff", body);
      return;
    }
    for (Player player : Bukkit.getOnlinePlayers()) {
      player.sendMessage(message);
      player.showTitle(
          net.kyori.adventure.title.Title.title(
              plugin.messages().get("staff.broadcast-title", "Broadcast"),
              bodyComponent,
              net.kyori.adventure.title.Title.Times.times(
                  java.time.Duration.ZERO,
                  java.time.Duration.ofSeconds(3),
                  java.time.Duration.ofMillis(500))));
      plugin.feedback().sound(player, SoundProfile.Event.BROADCAST);
    }
    Bukkit.getConsoleSender().sendMessage(message);
    plugin.audit().record(context.sender(), "broadcast", "all", body);
  }

  private void tps(CommandContext context) {
    double[] tps = Bukkit.getTPS();
    context.send(
        "server.tps",
        "tps",
        format(tps.length > 0 ? tps[0] : 20.0),
        "tps1",
        format(tps.length > 0 ? tps[0] : 20.0),
        "tps5",
        format(tps.length > 1 ? tps[1] : 20.0),
        "tps15",
        format(tps.length > 2 ? tps[2] : 20.0));
  }

  private String format(double value) {
    return String.format(Locale.ROOT, "%.2f", Math.min(20.0, value));
  }

  private void mspt(CommandContext context) {
    context.send(
        "server.mspt", "mspt", String.format(Locale.ROOT, "%.2f", Bukkit.getAverageTickTime()));
  }

  private void border(CommandContext context) {
    if (context.argCount() < 2) {
      context.fail("border.usage");
      return;
    }
    String dimension = context.arg(0).toLowerCase(Locale.ROOT);
    if (dimension.equals("the_end") || dimension.equals("the-end")) {
      dimension = "end";
    }
    if (!dimension.equals("overworld") && !dimension.equals("nether") && !dimension.equals("end")) {
      context.fail("border.invalid-dimension", "dimension", context.arg(0));
      return;
    }
    World world = worldForDimension(dimension);
    if (world == null) {
      context.fail("border.world-missing", "dimension", dimension);
      return;
    }
    String action = context.arg(1).toLowerCase(Locale.ROOT);
    if (action.equals("reset")) {
      double size =
          plugin.config().getDouble("world-border." + dimension + ".default-size", 6000.0);
      if (size <= 0) {
        size = 6000.0;
      }
      size = Math.min(size, 5.9999968E7D);
      try {
        world.getWorldBorder().setSize(size);
      } catch (IllegalArgumentException exception) {
        context.fail("border.too-large", "max", (long) 5.9999968E7D);
        return;
      }
      context.send("border.reset", "dimension", dimension, "size", formatBorder(size));
      plugin.audit().record(context.sender(), "border_reset", dimension, formatBorder(size));
      return;
    }
    if (!action.equals("expand") && !action.equals("decrease")) {
      context.fail("border.usage");
      return;
    }
    if (context.argCount() < 3) {
      context.fail("border.usage");
      return;
    }
    int blocks;
    try {
      blocks = Integer.parseInt(context.arg(2));
    } catch (NumberFormatException exception) {
      context.fail("border.invalid-amount");
      return;
    }
    if (blocks <= 0) {
      context.fail("border.invalid-amount");
      return;
    }
    double current = world.getWorldBorder().getSize();
    double maxBorder = 5.9999968E7D;
    double size = action.equals("expand") ? current + blocks : Math.max(1.0, current - blocks);
    if (size > maxBorder) {
      context.fail("border.too-large", "max", (long) maxBorder);
      return;
    }
    try {
      world.getWorldBorder().setSize(size);
    } catch (IllegalArgumentException exception) {
      context.fail("border.too-large", "max", (long) maxBorder);
      return;
    }
    context.send(
        "border.updated",
        "dimension",
        dimension,
        "size",
        formatBorder(size),
        "action",
        action,
        "blocks",
        blocks);
    plugin
        .audit()
        .record(
            context.sender(), "border_" + action, dimension, blocks + " -> " + formatBorder(size));
  }

  private World worldForDimension(String dimension) {
    World.Environment environment =
        switch (dimension) {
          case "nether" -> World.Environment.NETHER;
          case "end" -> World.Environment.THE_END;
          default -> World.Environment.NORMAL;
        };
    for (World world : Bukkit.getWorlds()) {
      if (world.getEnvironment() == environment) {
        return world;
      }
    }
    return null;
  }

  private String formatBorder(double size) {
    if (size == Math.rint(size)) {
      return String.valueOf((long) size);
    }
    return String.format(Locale.ROOT, "%.1f", size);
  }

  private void lagReport(CommandContext context) {
    long now = System.currentTimeMillis();
    Runtime runtime = Runtime.getRuntime();
    long usedMb = (runtime.totalMemory() - runtime.freeMemory()) / (1024 * 1024);
    long maxMb = runtime.maxMemory() / (1024 * 1024);
    int chunks =
        Bukkit.getWorlds().stream().mapToInt(world -> world.getLoadedChunks().length).sum();
    Map<String, Integer> pending = new HashMap<>();
    for (BukkitTask task : Bukkit.getScheduler().getPendingTasks()) {
      pending.merge(task.getOwner().getName(), 1, Integer::sum);
    }
    StringBuilder report = new StringBuilder();
    report.append("FracturedSMP lag report\n");
    report
        .append("Generated: ")
        .append(
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
                .format(Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault())))
        .append('\n');
    report.append("Uptime: ").append(plugin.timings().uptimeMillis() / 1000).append("s\n");
    double[] tps = Bukkit.getTPS();
    report
        .append("TPS: ")
        .append(tps.length > 0 ? format(tps[0]) : "20.00")
        .append(", ")
        .append(tps.length > 1 ? format(tps[1]) : "20.00")
        .append(", ")
        .append(tps.length > 2 ? format(tps[2]) : "20.00")
        .append('\n');
    report
        .append("Average MSPT: ")
        .append(String.format(Locale.ROOT, "%.2f", Bukkit.getAverageTickTime()))
        .append('\n');
    report.append("Memory: ").append(usedMb).append("/").append(maxMb).append(" MB\n");
    report
        .append("Players: ")
        .append(Bukkit.getOnlinePlayers().size())
        .append('/')
        .append(Bukkit.getMaxPlayers())
        .append('\n');
    report.append("Worlds: ").append(Bukkit.getWorlds().size()).append('\n');
    report.append("Loaded chunks: ").append(chunks).append('\n');
    report
        .append("Storage: ")
        .append(plugin.storage().type().id())
        .append(" healthy=")
        .append(plugin.storage().isHealthy())
        .append('\n');
    report.append("Modules:\n");
    plugin
        .moduleManager()
        .statuses()
        .forEach(
            status ->
                report
                    .append("  ")
                    .append(status.info().id())
                    .append(" enabled=")
                    .append(status.enabled())
                    .append(status.error() == null ? "" : " error=" + status.error())
                    .append('\n'));
    report.append("Pending scheduler tasks by plugin:\n");
    List<Map.Entry<String, Integer>> tasks = new ArrayList<>(pending.entrySet());
    tasks.sort(Map.Entry.<String, Integer>comparingByValue().reversed());
    tasks.forEach(
        entry ->
            report
                .append("  ")
                .append(entry.getKey())
                .append(": ")
                .append(entry.getValue())
                .append('\n'));
    report.append("FracturedSMP timings:\n");
    plugin.timings().snapshots().stream()
        .limit(20)
        .forEach(
            snapshot ->
                report
                    .append("  ")
                    .append(snapshot.name())
                    .append(" count=")
                    .append(snapshot.count())
                    .append(" avg=")
                    .append(String.format(Locale.ROOT, "%.3f", snapshot.averageMillis()))
                    .append("ms max=")
                    .append(String.format(Locale.ROOT, "%.3f", snapshot.maxNanos() / 1_000_000.0))
                    .append("ms\n"));
    report.append(
        "\nPaper no longer ships /timings. Use spark (/spark profiler) for deep stacks.\n");
    String fileName =
        "lagreport-"
            + DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")
                .format(Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()))
            + ".txt";
    Path file = reportFolder.resolve(fileName);
    plugin
        .async()
        .run(
            () -> {
              try {
                Files.createDirectories(reportFolder);
                Files.writeString(
                    file,
                    report.toString(),
                    StandardOpenOption.CREATE,
                    StandardOpenOption.TRUNCATE_EXISTING);
              } catch (IOException exception) {
                plugin.getLogger().warning("Could not write lag report: " + exception.getMessage());
              }
            })
        .whenComplete(
            (ignored, error) ->
                plugin
                    .scheduler()
                    .sync(() -> context.send("staff.lagreport", "file", file.toString())));
  }

  private void requestMaintenance(CommandContext context, boolean enabled) {
    if (maintenance == enabled) {
      context.send("staff.maintenance-status", "state", enabled ? "enabled" : "disabled");
      return;
    }
    if (!context.isPlayer()) {
      setMaintenance(enabled, context.sender());
      return;
    }
    Component display =
        plugin
            .messages()
            .get("staff.maintenance-status", "state", enabled ? "enabled" : "disabled");
    plugin
        .confirmations()
        .confirm(
            context.player(),
            new com.fracturedsmp.util.ItemBuilder(
                    enabled ? org.bukkit.Material.RED_CONCRETE : org.bukkit.Material.LIME_CONCRETE)
                .name(display)
                .build(),
            () -> setMaintenance(enabled, context.sender()));
  }

  public void setMaintenance(boolean enabled, org.bukkit.command.CommandSender actor) {
    maintenance = enabled;
    plugin
        .storage()
        .execute(
            connection -> {
              int updated;
              try (var statement =
                  connection.prepareStatement(
                      "UPDATE server_state SET value = ? WHERE `key` = 'maintenance'")) {
                statement.setString(1, Boolean.toString(enabled));
                updated = statement.executeUpdate();
              }
              if (updated == 0) {
                try (var statement =
                    connection.prepareStatement(
                        "INSERT INTO server_state (`key`, value) VALUES ('maintenance', ?)")) {
                  statement.setString(1, Boolean.toString(enabled));
                  statement.executeUpdate();
                }
              }
            })
        .whenComplete(
            (ignored, error) ->
                plugin
                    .scheduler()
                    .sync(
                        () -> {
                          if (error != null) {
                            plugin.messages().send(actor, "general.error");
                            return;
                          }
                          plugin
                              .messages()
                              .send(
                                  actor,
                                  enabled ? "staff.maintenance-on" : "staff.maintenance-off");
                          plugin
                              .audit()
                              .record(
                                  actor,
                                  enabled ? "maintenance_on" : "maintenance_off",
                                  "server",
                                  "");
                          if (enabled) {
                            kickNonStaff();
                          }
                        }));
  }

  private void kickNonStaff() {
    for (Player player : List.copyOf(Bukkit.getOnlinePlayers())) {
      if (!canJoinDuringMaintenance(player)) {
        player.kick(plugin.messages().get("staff.maintenance-kick"));
      }
    }
  }

  private boolean canJoinDuringMaintenance(Player player) {
    if (plugin.permissions().has(player, PermissionNodes.STAFF_MAINTENANCE_BYPASS)) {
      return true;
    }
    return plugin.config().getBoolean("servercontrol.maintenance.allow-staff", true)
        && plugin.permissions().isStaff(player);
  }

  @EventHandler
  public void onLogin(PlayerLoginEvent event) {
    if (!maintenance) {
      return;
    }
    if (!canJoinDuringMaintenance(event.getPlayer())) {
      event.disallow(
          PlayerLoginEvent.Result.KICK_OTHER, plugin.messages().get("staff.maintenance-kick"));
    }
  }

  public boolean maintenanceEnabled() {
    return maintenance;
  }

  public void ensureReportFolder() {
    try {
      Files.createDirectories(reportFolder);
    } catch (IOException exception) {
      plugin.getLogger().warning("Could not create lag report folder: " + exception.getMessage());
    }
  }

  private void invsee(CommandContext context) {
    context.requireArgs(1);
    Player viewer = context.playerOrFail();
    Player target = Bukkit.getPlayerExact(context.arg(0));
    if (target == null) {
      context.send("general.offline-player", "player", context.arg(0));
      return;
    }
    viewer.openInventory(target.getInventory());
    plugin.audit().record(context.sender(), "invsee", target.getName(), "");
  }

  private void endersee(CommandContext context) {
    context.requireArgs(1);
    Player viewer = context.playerOrFail();
    Player target = Bukkit.getPlayerExact(context.arg(0));
    if (target == null) {
      context.send("general.offline-player", "player", context.arg(0));
      return;
    }
    viewer.openInventory(target.getEnderChest());
    plugin.audit().record(context.sender(), "endersee", target.getName(), "");
  }

  private void staffChat(CommandContext context) {
    String body = Text.sanitizePlain(context.joinArgs(0), 256);
    if (body.isBlank()) {
      context.usage("staffchat <message>");
      return;
    }
    String senderName = context.isPlayer() ? context.player().getName() : "Console";
    Component formatted =
        plugin
            .messages()
            .get(
                "staff.chat-format",
                "player",
                Text.escape(senderName),
                "message",
                Text.escape(body));
    for (Player online : Bukkit.getOnlinePlayers()) {
      if (plugin.permissions().has(online, PermissionNodes.STAFF_CHAT)
          || plugin.permissions().has(online, PermissionNodes.STAFF)) {
        online.sendMessage(formatted);
      }
    }
    Bukkit.getConsoleSender().sendMessage(formatted);
  }

  public void clearGlobalChat(org.bukkit.command.CommandSender actor) {
    String actorName = actor instanceof Player player ? player.getName() : "Console";
    Component blank = Component.empty();
    for (Player online : Bukkit.getOnlinePlayers()) {
      if (!plugin.permissions().has(online, PermissionNodes.STAFF)) {
        for (int i = 0; i < 80; i++) {
          online.sendMessage(blank);
        }
      }
      plugin.messages().send(online, "staff.chat-cleared", "player", Text.escape(actorName));
    }
    plugin.audit().record(actor, "clearchat", "ALL", "");
  }

  private void clearChat(CommandContext context) {
    clearGlobalChat(context.sender());
  }

  public boolean isGod(Player player) {
    return player != null && godPlayers.contains(player.getUniqueId());
  }

  public boolean toggleGod(Player target, org.bukkit.command.CommandSender actor) {
    boolean enabled;
    if (godPlayers.contains(target.getUniqueId())) {
      godPlayers.remove(target.getUniqueId());
      enabled = false;
    } else {
      godPlayers.add(target.getUniqueId());
      enabled = true;
    }
    plugin.audit().record(actor, enabled ? "god_on" : "god_off", target.getName(), "");
    return enabled;
  }

  private void god(CommandContext context) {
    Player target = resolveTarget(context, "god [player]");
    if (target == null) {
      return;
    }
    boolean enabled = toggleGod(target, context.sender());
    if (target.equals(context.player())) {
      context.send(enabled ? "staff.god-on" : "staff.god-off");
    } else {
      context.send(
          enabled ? "staff.god-on-other" : "staff.god-off-other", "player", target.getName());
    }
  }

  private void kick(CommandContext context) {
    context.requireArgs(1);
    Player target = Bukkit.getPlayerExact(context.arg(0));
    if (target == null) {
      context.send("general.offline-player", "player", context.arg(0));
      return;
    }
    String rawReason = Text.sanitizePlain(context.joinArgs(1), 160);
    String reason =
        rawReason.isBlank() ? plugin.messages().raw("staff.kick-default-reason") : rawReason;
    Component screen = plugin.messages().get("staff.kick-screen", "reason", Text.escape(reason));
    target.kick(screen);
    context.send("staff.kicked", "player", target.getName(), "reason", Text.escape(reason));
    plugin.audit().record(context.sender(), "kick", target.getName(), reason);
  }

  @EventHandler(ignoreCancelled = true)
  public void onGodDamage(EntityDamageEvent event) {
    if (event.getEntity() instanceof Player player && godPlayers.contains(player.getUniqueId())) {
      event.setCancelled(true);
    }
  }

  @EventHandler
  public void onGodQuit(PlayerQuitEvent event) {
    godPlayers.remove(event.getPlayer().getUniqueId());
  }
}
