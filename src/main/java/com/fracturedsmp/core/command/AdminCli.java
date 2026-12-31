package com.fracturedsmp.core.command;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.module.ModuleManager;
import com.fracturedsmp.core.permission.PermissionNodes;
import com.fracturedsmp.core.role.Role;
import com.fracturedsmp.core.role.RoleConfig;
import com.fracturedsmp.modules.servercontrol.ServerControlModule;
import com.fracturedsmp.util.Text;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/**
 * /fs (alias /fractured): one console-friendly command line interface for the whole plugin. Works
 * from the server console and in game for leaders/admins.
 */
public final class AdminCli {
  private final FracturedSMPPlugin plugin;

  public AdminCli(FracturedSMPPlugin plugin) {
    this.plugin = plugin;
  }

  public void register() {
    plugin
        .commands()
        .register(
            CommandSpec.builder("fs")
                .permission(PermissionNodes.ADMIN)
                .consoleAllowed()
                .allowFrozen()
                .usage(
                    "fs <status|version|reload|modules|module|maintenance|roles|storage|broadcast>")
                .root(this::overview)
                .subcommand(
                    SubCommand.builder("help")
                        .usage("fs help")
                        .consoleAllowed()
                        .allowFrozen()
                        .action(this::overview)
                        .build())
                .subcommand(
                    SubCommand.builder("version")
                        .usage("fs version")
                        .consoleAllowed()
                        .allowFrozen()
                        .action(this::version)
                        .build())
                .subcommand(
                    SubCommand.builder("status")
                        .usage("fs status")
                        .consoleAllowed()
                        .allowFrozen()
                        .action(this::status)
                        .build())
                .subcommand(
                    SubCommand.builder("reload")
                        .usage("fs reload")
                        .consoleAllowed()
                        .allowFrozen()
                        .action(this::reload)
                        .build())
                .subcommand(
                    SubCommand.builder("modules")
                        .usage("fs modules")
                        .consoleAllowed()
                        .allowFrozen()
                        .action(this::modules)
                        .build())
                .subcommand(
                    SubCommand.builder("module")
                        .usage("fs module <enable|disable|list> [id]")
                        .consoleAllowed()
                        .allowFrozen()
                        .completer(this::completeModule)
                        .action(this::module)
                        .build())
                .subcommand(
                    SubCommand.builder("maintenance")
                        .usage("fs maintenance <on|off|status>")
                        .consoleAllowed()
                        .allowFrozen()
                        .completer(
                            (sender, args) ->
                                args.size() == 1 ? List.of("on", "off", "status") : List.of())
                        .action(this::maintenance)
                        .build())
                .subcommand(
                    SubCommand.builder("roles")
                        .usage("fs roles")
                        .consoleAllowed()
                        .allowFrozen()
                        .action(this::roles)
                        .build())
                .subcommand(
                    SubCommand.builder("storage")
                        .usage("fs storage")
                        .consoleAllowed()
                        .allowFrozen()
                        .action(this::storage)
                        .build())
                .subcommand(
                    SubCommand.builder("broadcast")
                        .usage("fs broadcast <message>")
                        .consoleAllowed()
                        .allowFrozen()
                        .action(this::broadcast)
                        .build())
                .build());
  }

  private void send(CommandSender sender, String mini) {
    sender.sendMessage(Text.parse(mini));
  }

  private void header(CommandSender sender, String title) {
    send(
        sender,
        "<dark_gray>━━━━ <gradient:#3fe0d0:#7c5cff><bold>"
            + title
            + "</bold></gradient> ━━━━</dark_gray>");
  }

  private void overview(CommandContext context) {
    CommandSender sender = context.sender();
    header(sender, "FracturedSMP CLI");
    send(
        sender,
        "<gray>Version: <white>" + plugin.getDescription().getVersion() + "</white></gray>");
    send(
        sender,
        "<white>/fs status</white> <dark_gray>·</dark_gray> <gray>Server and plugin health</gray>");
    send(
        sender,
        "<white>/fs version</white> <dark_gray>·</dark_gray> <gray>Plugin version and storage</gray>");
    send(
        sender,
        "<white>/fs reload</white> <dark_gray>·</dark_gray> <gray>Reload configs, roles and modules</gray>");
    send(
        sender,
        "<white>/fs modules</white> <dark_gray>·</dark_gray> <gray>List all modules</gray>");
    send(
        sender,
        "<white>/fs module &lt;enable|disable&gt; &lt;id&gt;</white> <dark_gray>·</dark_gray> <gray>Toggle a module</gray>");
    send(
        sender,
        "<white>/fs maintenance &lt;on|off|status&gt;</white> <dark_gray>·</dark_gray> <gray>Control maintenance mode</gray>");
    send(
        sender,
        "<white>/fs roles</white> <dark_gray>·</dark_gray> <gray>Show role lists from roles.yml</gray>");
    send(
        sender,
        "<white>/uuid &lt;player&gt;</white> <dark_gray>·</dark_gray> <gray>Look up a player UUID</gray>");
    send(
        sender,
        "<white>/fs storage</white> <dark_gray>·</dark_gray> <gray>Storage backend and health</gray>");
    send(
        sender,
        "<white>/fs broadcast &lt;message&gt;</white> <dark_gray>·</dark_gray> <gray>Broadcast to the server</gray>");
  }

  private void version(CommandContext context) {
    CommandSender sender = context.sender();
    header(sender, "Version");
    send(
        sender,
        "<gray>Plugin: <white>FracturedSMP "
            + plugin.getDescription().getVersion()
            + "</white></gray>");
    send(sender, "<gray>Server: <white>" + Bukkit.getVersion() + "</white></gray>");
    send(sender, "<gray>Storage: <white>" + plugin.storage().type().id() + "</white></gray>");
    send(
        sender,
        "<gray>Schema: <white>"
            + com.fracturedsmp.storage.SchemaInitializer.schemaVersion()
            + "</white></gray>");
    send(
        sender,
        "<gray>Modules registered: <white>"
            + plugin.moduleManager().modules().size()
            + "</white></gray>");
  }

  private void status(CommandContext context) {
    CommandSender sender = context.sender();
    double[] tps = Bukkit.getTPS();
    Runtime runtime = Runtime.getRuntime();
    long usedMb = (runtime.totalMemory() - runtime.freeMemory()) / (1024 * 1024);
    long maxMb = runtime.maxMemory() / (1024 * 1024);
    long enabled =
        plugin.moduleManager().statuses().stream()
            .filter(ModuleManager.ModuleStatus::enabled)
            .count();
    long failed =
        plugin.moduleManager().statuses().stream().filter(status -> status.error() != null).count();
    header(sender, "Server Status");
    send(
        sender,
        "<gray>TPS: <white>"
            + format(tps.length > 0 ? tps[0] : 20.0)
            + "</white> <dark_gray>|</dark_gray> <gray>1m <white>"
            + format(tps.length > 1 ? tps[1] : 20.0)
            + "</white> <dark_gray>|</dark_gray> <gray>5m <white>"
            + format(tps.length > 2 ? tps[2] : 20.0)
            + "</white> <dark_gray>|</dark_gray> <gray>15m <white>"
            + format(tps.length > 3 ? tps[3] : 20.0)
            + "</white></gray>");
    send(
        sender,
        "<gray>MSPT: <white>"
            + String.format(Locale.ROOT, "%.2f", Bukkit.getAverageTickTime())
            + "</white> <dark_gray>|</dark_gray> <gray>Memory: <white>"
            + usedMb
            + "/"
            + maxMb
            + " MB</white></gray>");
    send(
        sender,
        "<gray>Players: <white>"
            + Bukkit.getOnlinePlayers().size()
            + "/"
            + Bukkit.getMaxPlayers()
            + "</white> <dark_gray>|</dark_gray> <gray>Worlds: <white>"
            + Bukkit.getWorlds().size()
            + "</white></gray>");
    send(
        sender,
        "<gray>Storage: <white>"
            + plugin.storage().type().id()
            + "</white> <dark_gray>|</dark_gray> <gray>Healthy: <white>"
            + plugin.storage().isHealthy()
            + "</white></gray>");
    send(
        sender,
        "<gray>Modules: <green>"
            + enabled
            + " enabled</green>"
            + (failed > 0 ? " <red>" + failed + " failed</red>" : "")
            + "</gray>");
  }

  private String format(double value) {
    return String.format(Locale.ROOT, "%.2f", Math.min(20.0, value));
  }

  private void reload(CommandContext context) {
    CommandSender sender = context.sender();
    send(sender, "<yellow>Reloading configurations, roles and modules...</yellow>");
    try {
      plugin.config().reload();
      java.util.List<String> issues = plugin.config().validate();
      plugin.roles().syncFromConfig();
      plugin.permissions().refreshAll();
      plugin.moduleManager().reloadAll();
      plugin.refreshNametags();
      plugin.audit().record(sender, "core_reload", "plugin", "CLI reload");
      for (String issue : issues) {
        send(sender, "<yellow>[config] " + Text.escape(issue) + "</yellow>");
      }
      send(
          sender,
          issues.isEmpty()
              ? "<green>Reload complete.</green>"
              : "<yellow>Reload complete with "
                  + issues.size()
                  + " configuration warning(s).</yellow>");
    } catch (RuntimeException exception) {
      send(sender, "<red>Reload failed: " + Text.escape(exception.getMessage()) + "</red>");
      plugin.getLogger().severe("[ERROR] /fs reload failed: " + exception.getMessage());
    }
  }

  private void modules(CommandContext context) {
    CommandSender sender = context.sender();
    header(sender, "Modules");
    for (ModuleManager.ModuleStatus status : plugin.moduleManager().statuses()) {
      String state = status.enabled() ? "<green>enabled</green>" : "<red>disabled</red>";
      String error =
          status.error() == null ? "" : " <red>(" + Text.escape(status.error()) + ")</red>";
      send(
          sender,
          "<dark_gray>-</dark_gray> <white>"
              + status.info().id()
              + "</white> <gray>("
              + status.info().name()
              + ")</gray> "
              + state
              + error);
    }
  }

  private void module(CommandContext context) {
    CommandSender sender = context.sender();
    if (context.argCount() == 0 || context.arg(0).equalsIgnoreCase("list")) {
      modules(context);
      return;
    }
    String action = context.arg(0).toLowerCase(Locale.ROOT);
    if (action.equals("list")) {
      modules(context);
      return;
    }
    if (context.argCount() < 2) {
      context.usage("fs module <enable|disable|list> [id]");
      return;
    }
    String id = context.arg(1).toLowerCase(Locale.ROOT);
    if (plugin.moduleManager().module(id).isEmpty()) {
      send(sender, "<red>Unknown module: <white>" + Text.escape(id) + "</white></red>");
      return;
    }
    switch (action) {
      case "enable" -> {
        plugin.config().set("modules." + id + ".enabled", true);
        plugin.config().saveFile("modules." + id + ".enabled");
        boolean changed = plugin.moduleManager().enableModule(id);
        send(
            sender,
            changed
                ? "<green>Module <white>" + id + "</white> enabled.</green>"
                : "<gray>Module <white>"
                    + id
                    + "</white> was already enabled or failed to start.</gray>");
      }
      case "disable" -> {
        plugin.config().set("modules." + id + ".enabled", false);
        plugin.config().saveFile("modules." + id + ".enabled");
        boolean changed = plugin.moduleManager().disableModule(id);
        send(
            sender,
            changed
                ? "<green>Module <white>" + id + "</white> disabled.</green>"
                : "<gray>Module <white>" + id + "</white> was already disabled.</gray>");
      }
      default -> context.usage("fs module <enable|disable|list> [id]");
    }
  }

  private List<String> completeModule(CommandSender sender, List<String> args) {
    if (args.size() == 1) {
      return List.of("enable", "disable", "list");
    }
    if (args.size() == 2 && !args.get(0).equalsIgnoreCase("list")) {
      return new ArrayList<>(plugin.moduleManager().modules().keySet());
    }
    return List.of();
  }

  private ServerControlModule serverControl() {
    return plugin
        .moduleManager()
        .module("servercontrol")
        .filter(ServerControlModule.class::isInstance)
        .map(ServerControlModule.class::cast)
        .orElse(null);
  }

  private void maintenance(CommandContext context) {
    CommandSender sender = context.sender();
    if (context.argCount() == 0 || context.arg(0).equalsIgnoreCase("status")) {
      ServerControlModule module = serverControl();
      send(
          sender,
          "<gray>Maintenance mode: <white>"
              + (module == null || !module.maintenanceEnabled() ? "disabled" : "enabled")
              + "</white></gray>");
      return;
    }
    String action = context.arg(0).toLowerCase(Locale.ROOT);
    if (!action.equals("on") && !action.equals("off")) {
      context.usage("fs maintenance <on|off|status>");
      return;
    }
    ServerControlModule module = serverControl();
    if (module == null) {
      send(sender, "<red>Server control module is disabled.</red>");
      return;
    }
    module.setMaintenance(action.equals("on"), sender);
  }

  private void roles(CommandContext context) {
    CommandSender sender = context.sender();
    RoleConfig config = plugin.config().roles();
    header(sender, "Roles (roles.yml)");
    for (Role role : Role.values()) {
      List<String> players = config.players(role);
      List<java.util.UUID> uuids = config.uuids(role);
      send(
          sender,
          "<white>"
              + role.id()
              + "</white> <gray>· "
              + config.display(role)
              + " · uuids: <white>"
              + (uuids.isEmpty()
                  ? "none"
                  : Text.escape(
                      uuids.stream()
                          .map(java.util.UUID::toString)
                          .collect(java.util.stream.Collectors.joining(", "))))
              + "</white> · players: <white>"
              + (players.isEmpty() ? "none" : Text.escape(String.join(", ", players)))
              + "</white></gray>");
    }
    send(
        sender,
        "<gray>Add staff UUIDs with <white>/uuid &lt;player&gt;</white>, edit roles.yml, then run <white>/fs reload</white>.</gray>");
  }

  private void storage(CommandContext context) {
    CommandSender sender = context.sender();
    header(sender, "Storage");
    send(sender, "<gray>Type: <white>" + plugin.storage().type().id() + "</white></gray>");
    send(sender, "<gray>Healthy: <white>" + plugin.storage().isHealthy() + "</white></gray>");
    send(
        sender,
        "<gray>SQLite file: <white>"
            + Text.escape(
                plugin.config().getString("storage.sqlite.file", "fracturedsmp/fracturedsmp.db"))
            + "</white> (relative to the server folder)</gray>");
    send(
        sender,
        "<gray>Switch backend with <white>storage.type</white> in config.yml, then restart.</gray>");
  }

  private void broadcast(CommandContext context) {
    if (context.argCount() == 0) {
      context.usage("fs broadcast <message>");
      return;
    }
    String body = Text.sanitizePlain(context.joinArgs(0), 256);
    if (body.isEmpty()) {
      context.usage("fs broadcast <message>");
      return;
    }
    Component bodyComponent = plugin.messages().get("staff.broadcast", "message", body);
    Component message = plugin.messages().prefix().append(Component.space()).append(bodyComponent);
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
    }
    Bukkit.getConsoleSender().sendMessage(message);
    plugin.audit().record(context.sender(), "broadcast", "all", body);
  }
}
