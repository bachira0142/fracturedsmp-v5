package com.fracturedsmp.core.command;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.permission.PermissionRegistry;
import com.fracturedsmp.core.player.PlayerData;
import com.fracturedsmp.core.player.PlayerService;
import com.fracturedsmp.util.PluginLog;
import com.fracturedsmp.util.RateLimiter;
import com.fracturedsmp.util.TimingRegistry;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/** Central dispatcher, permission gate, freeze gate, rate limiter and tab-completion filter. */
public final class CommandService {
  private final FracturedSMPPlugin plugin;
  private final PermissionRegistry permissions;
  private final PlayerService players;
  private final RateLimiter rateLimiter;
  private final TimingRegistry timings;
  private final Map<String, CommandSpec> specifications = new ConcurrentHashMap<>();

  public CommandService(
      FracturedSMPPlugin plugin,
      PermissionRegistry permissions,
      PlayerService players,
      RateLimiter rateLimiter,
      TimingRegistry timings) {
    this.plugin = plugin;
    this.permissions = permissions;
    this.players = players;
    this.rateLimiter = rateLimiter;
    this.timings = timings;
  }

  /** Command aliases, kept in code because commands are registered through Paper's API. */
  private static final Map<String, List<String>> ALIASES =
      Map.ofEntries(
          Map.entry("corereload", List.of("fsreload")),
          Map.entry("balance", List.of("bal", "money")),
          Map.entry("baltop", List.of("balancetop")),
          Map.entry("ah", List.of("auction", "auctionhouse")),
          Map.entry("orders", List.of("order")),
          Map.entry("warp", List.of("warps")),
          Map.entry("kit", List.of("kits")),
          Map.entry("staffmenu", List.of("sm")),
          Map.entry("clan", List.of("clans")),
          Map.entry("clanwars", List.of("clanwar")),
          Map.entry("vanish", List.of("v")),
          Map.entry("gm", List.of("gamemode")),
          Map.entry("broadcast", List.of("bc", "alert")),
          Map.entry("serverstatus", List.of("status")),
          Map.entry("tpaccept", List.of("tpyes")),
          Map.entry("tpdeny", List.of("tpno")),
          Map.entry("msg", List.of("tell", "whisper", "w")),
          Map.entry("reply", List.of("r")),
          Map.entry("mailbox", List.of("collect", "claims")),
          Map.entry("fs", List.of("fractured")));

  private boolean dispatchInstalled;

  /**
   * Registers every CommandSpec through Paper's Brigadier API. BasicCommand adds a greedy string
   * argument, so multi-token commands such as {@code /fs reload} work from the console. Commands
   * are not declared in plugin.yml to avoid a duplicate no-argument node.
   */
  public void installDispatch() {
    if (dispatchInstalled) {
      return;
    }
    dispatchInstalled = true;
    Map<String, CommandSpec> canonical = new java.util.LinkedHashMap<>();
    for (CommandSpec spec : specifications.values()) {
      canonical.putIfAbsent(spec.name().toLowerCase(Locale.ROOT), spec);
    }
    for (Map.Entry<String, CommandSpec> entry : canonical.entrySet()) {
      registerBrigadier(entry.getKey(), entry.getValue());
    }
  }

  private void registerBrigadier(String name, CommandSpec spec) {
    try {
      plugin.registerCommand(
          name,
          spec.usage(),
          ALIASES.getOrDefault(name, List.of()),
          new io.papermc.paper.command.brigadier.BasicCommand() {
            @Override
            public void execute(
                io.papermc.paper.command.brigadier.CommandSourceStack css, String[] args) {
              CommandService.this.execute(
                  css.getSender(),
                  spec,
                  name,
                  java.util.List.of(args == null ? new String[0] : args));
            }

            @Override
            public java.util.Collection<String> suggest(
                io.papermc.paper.command.brigadier.CommandSourceStack css, String[] args) {
              return complete(css.getSender(), spec, args == null ? new String[0] : args);
            }

            @Override
            public String permission() {
              // The framework owns permission checks (roles, public nodes and LuckPerms).
              return null;
            }
          });
    } catch (Throwable throwable) {
      plugin
          .getLogger()
          .warning("Could not register command /" + name + ": " + throwable.getMessage());
    }
  }

  public void register(CommandSpec spec) {
    String name = spec.name().toLowerCase(Locale.ROOT);
    boolean isNew = !specifications.containsKey(name);
    specifications.put(name, spec);
    for (String alias : ALIASES.getOrDefault(name, List.of())) {
      specifications.putIfAbsent(alias.toLowerCase(Locale.ROOT), spec);
    }
    if (dispatchInstalled && isNew) {
      registerBrigadier(name, spec);
    }
  }

  public CommandSpec spec(String name) {
    return specifications.get(name.toLowerCase(Locale.ROOT));
  }

  private record SubMatch(SubCommand sub, int consumed) {}

  /** Resolves multi-word subcommands such as "bank balance" by longest matching path. */
  private SubMatch findSubcommand(CommandSpec spec, List<String> args) {
    SubMatch best = null;
    for (SubCommand sub : spec.subcommands().values()) {
      String[] tokens = sub.name().toLowerCase(Locale.ROOT).split(" ");
      if (tokens.length > args.size()) {
        continue;
      }
      boolean matches = true;
      for (int index = 0; index < tokens.length; index++) {
        if (!args.get(index).equalsIgnoreCase(tokens[index])) {
          matches = false;
          break;
        }
      }
      if (matches && (best == null || tokens.length > best.consumed())) {
        best = new SubMatch(sub, tokens.length);
      }
    }
    return best;
  }

  public void execute(CommandSender sender, CommandSpec spec, String label, List<String> rawArgs) {
    Player player = sender instanceof Player ? (Player) sender : null;
    if (player != null
        && !plugin.isAuthenticated(player)
        && !spec.name().equalsIgnoreCase("login")
        && !spec.name().equalsIgnoreCase("register")) {
      plugin.messages().sendActionBar(player, "auth.login-prompt");
      return;
    }
    if (spec.moduleId() != null
        && plugin.moduleManager() != null
        && !plugin.moduleManager().isEnabled(spec.moduleId())) {
      plugin.messages().send(sender, "command.module-disabled", "module", spec.moduleId());
      return;
    }
    if (sender instanceof Player && !permissions.has(sender, spec.permission())) {
      plugin.messages().send(sender, "command.no-permission");
      return;
    }
    if (spec.playerOnly() && player == null) {
      plugin.messages().send(sender, "command.player-only");
      return;
    }
    if (isFrozen(player) && !spec.allowFrozen() && !isFreezeAllowed(spec.name())) {
      plugin.messages().send(sender, "freeze.command-blocked");
      return;
    }
    if (player != null && !applyCommandRateLimit(player)) {
      plugin.messages().send(sender, "command.rate-limited");
      return;
    }
    if (player != null && isCombatBlocked(spec.name()) && isInCombat(player)) {
      plugin.messages().send(sender, "command.combat-blocked");
      return;
    }
    if (player != null && isAdminCommandDisabledFor(player, spec.name())) {
      plugin.messages().send(sender, "command.admin-disabled");
      return;
    }

    long start = System.nanoTime();
    try {
      if (rawArgs.isEmpty()) {
        if (spec.rootAction() != null) {
          run(
              spec,
              spec.rootAction(),
              new CommandContext(plugin, sender, player, label, List.of()));
        } else {
          showHelp(sender, spec);
        }
      } else {
        SubMatch match = findSubcommand(spec, rawArgs);
        if (match != null) {
          SubCommand sub = match.sub();
          if (sub.permission() != null
              && sender instanceof Player
              && !permissions.has(sender, sub.permission())) {
            plugin.messages().send(sender, "command.no-permission");
            return;
          }
          if (sub.playerOnly() && player == null) {
            plugin.messages().send(sender, "command.player-only");
            return;
          }
          if (isFrozen(player)
              && !spec.allowFrozen()
              && !sub.allowFrozen()
              && !isFreezeAllowed(spec.name() + " " + sub.name())) {
            plugin.messages().send(sender, "freeze.command-blocked");
            return;
          }
          List<String> subArgs = rawArgs.subList(match.consumed(), rawArgs.size());
          run(
              spec,
              sub.action(),
              new CommandContext(plugin, sender, player, label + " " + sub.name(), subArgs));
        } else if (rawArgs.getFirst().equalsIgnoreCase("help")) {
          showHelp(sender, spec);
        } else if (spec.fallbackToRoot() && spec.rootAction() != null) {
          run(spec, spec.rootAction(), new CommandContext(plugin, sender, player, label, rawArgs));
        } else {
          plugin.messages().send(sender, "command.usage", "usage", "/" + spec.usage());
        }
      }
    } finally {
      timings.record("command." + spec.name(), System.nanoTime() - start);
    }
  }

  private void run(CommandSpec spec, CommandAction action, CommandContext context) {
    try {
      action.run(context);
    } catch (CommandFailure failure) {
      if (failure.component() != null) {
        context.sender().sendMessage(failure.component());
      } else {
        plugin.messages().send(context.sender(), failure.key(), failure.placeholders());
      }
    } catch (Exception exception) {
      PluginLog.error(
          plugin.getLogger(),
          "Command /" + spec.name() + " failed for " + context.sender().getName(),
          exception,
          plugin.config().debug());
      plugin.messages().send(context.sender(), "command.error");
    }
  }

  private boolean applyCommandRateLimit(Player player) {
    if (permissions.isStaff(player) && plugin.config().staffRateLimitBypass()) {
      return true;
    }
    return rateLimiter.tryAcquire(
        "command:" + player.getUniqueId(),
        plugin.config().commandRateLimit(),
        plugin.config().commandRateWindowMillis());
  }

  private boolean isFrozen(Player player) {
    return player != null && players.isFrozen(player.getUniqueId());
  }

  private boolean isInCombat(Player player) {
    if (player == null || plugin.moduleManager() == null) {
      return false;
    }
    return plugin
        .moduleManager()
        .module("clans")
        .filter(com.fracturedsmp.modules.clans.ClanModule.class::isInstance)
        .map(com.fracturedsmp.modules.clans.ClanModule.class::cast)
        .map(module -> module.isInCombat(player.getUniqueId()))
        .orElse(false);
  }

  private boolean isCombatBlocked(String command) {
    String name = command.toLowerCase(Locale.ROOT);
    return name.equals("ah")
        || name.equals("auction")
        || name.equals("auctionhouse")
        || name.equals("orders")
        || name.equals("order");
  }

  private boolean isAdminCommandDisabledFor(Player player, String command) {
    if (plugin.config().getBoolean("servercontrol.admin-commands.enabled", true)) {
      return false;
    }
    boolean privileged =
        plugin.roles().isLeader(player.getUniqueId())
            || plugin.roles().isCoOwner(player.getUniqueId())
            || plugin.roles().hasRole(player.getUniqueId(), com.fracturedsmp.core.role.Role.ADMIN);
    if (!privileged) {
      return false;
    }
    String name = command.toLowerCase(Locale.ROOT);
    if (name.equals("staffmenu") || name.equals("sm")) {
      return false;
    }
    return isAdminCommandName(name);
  }

  private boolean isAdminCommandName(String name) {
    return Set.of(
            "fs",
            "fractured",
            "corereload",
            "fsreload",
            "role",
            "freeze",
            "unfreeze",
            "vanish",
            "v",
            "gm",
            "gamemode",
            "broadcast",
            "bc",
            "alert",
            "tp",
            "tphere",
            "fly",
            "heal",
            "feed",
            "tps",
            "mspt",
            "lagreport",
            "serverstatus",
            "status",
            "maintenance",
            "setlobby",
            "border",
            "chatmute",
            "unmute",
            "give",
            "eco",
            "shards",
            "leader",
            "clanglobal",
            "tpend",
            "tpnether",
            "pvp",
            "invsee",
            "inventorysee",
            "enderchest")
        .contains(name);
  }

  private boolean isFreezeAllowed(String commandPath) {
    String normalized = commandPath.toLowerCase(Locale.ROOT);
    for (String allowed : plugin.config().freezeAllowedCommands()) {
      String candidate = allowed.toLowerCase(Locale.ROOT);
      if (normalized.equals(candidate) || normalized.startsWith(candidate + " ")) {
        return true;
      }
    }
    return false;
  }

  private void showHelp(CommandSender sender, CommandSpec spec) {
    plugin
        .messages()
        .sendRaw(
            sender, "command.help.header", "command", spec.name(), "usage", "/" + spec.usage());
    for (SubCommand sub :
        spec.visibleSubcommands(
            node -> !(sender instanceof Player) || permissions.has(sender, node))) {
      String description =
          sub.descriptionKey() == null ? sub.name() : plugin.messages().raw(sub.descriptionKey());
      plugin
          .messages()
          .sendRaw(
              sender, "command.help.entry", "usage", "/" + sub.usage(), "description", description);
    }
  }

  /** Shared tab completion for both Bukkit and Brigadier command bridges. */
  private List<String> complete(CommandSender sender, CommandSpec spec, String[] args) {
    if (spec == null) {
      return List.of();
    }
    if (spec.moduleId() != null
        && plugin.moduleManager() != null
        && !plugin.moduleManager().isEnabled(spec.moduleId())) {
      return List.of();
    }
    if (sender instanceof Player && !permissions.has(sender, spec.permission())) {
      return List.of();
    }
    if (sender instanceof Player player && isFrozen(player) && !spec.allowFrozen()) {
      return List.of();
    }
    List<String> arguments = List.of(args);
    String current = arguments.isEmpty() ? "" : arguments.getLast();
    List<String> suggestions = new ArrayList<>();
    if (arguments.isEmpty()) {
      for (SubCommand sub : spec.subcommands().values()) {
        if (!canUse(sender, sub)) {
          continue;
        }
        suggestions.add(sub.name().split(" ")[0]);
      }
      suggestions.add("help");
      if (spec.completer() != null) {
        suggestions.addAll(spec.completer().complete(sender, arguments));
      }
    } else {
      int position = arguments.size() - 1;
      SubCommand completionSub = null;
      int completionConsumed = 0;
      for (SubCommand sub : spec.subcommands().values()) {
        if (!canUse(sender, sub)) {
          continue;
        }
        String[] tokens = sub.name().toLowerCase(Locale.ROOT).split(" ");
        boolean prefixMatches = true;
        for (int index = 0; index < Math.min(position, tokens.length); index++) {
          if (!tokens[index].equalsIgnoreCase(arguments.get(index))) {
            prefixMatches = false;
            break;
          }
        }
        if (!prefixMatches) {
          continue;
        }
        if (position < tokens.length) {
          suggestions.add(tokens[position]);
        } else if (tokens.length > completionConsumed) {
          completionSub = sub;
          completionConsumed = tokens.length;
        }
      }
      if (arguments.size() == 1) {
        suggestions.add("help");
      }
      if (completionSub != null) {
        List<String> remaining = arguments.subList(completionConsumed, arguments.size());
        suggestions.addAll(completionSub.completer().complete(sender, remaining));
      } else if (spec.completer() != null) {
        SubMatch completed = findSubcommand(spec, arguments.subList(0, arguments.size() - 1));
        if (completed == null || spec.fallbackToRoot()) {
          suggestions.addAll(spec.completer().complete(sender, arguments));
        }
      }
    }
    return filter(current, suggestions);
  }

  private boolean canUse(CommandSender sender, SubCommand sub) {
    if (sub.playerOnly() && !(sender instanceof Player)) {
      return false;
    }
    return sub.permission() == null
        || !(sender instanceof Player)
        || permissions.has(sender, sub.permission());
  }

  private List<String> filter(String prefix, List<String> suggestions) {
    String normalized = prefix == null ? "" : prefix.toLowerCase(Locale.ROOT);
    Set<String> unique = new LinkedHashSet<>();
    for (String suggestion : suggestions) {
      if (suggestion == null || suggestion.isBlank()) {
        continue;
      }
      if (normalized.isEmpty() || suggestion.toLowerCase(Locale.ROOT).startsWith(normalized)) {
        unique.add(suggestion);
      }
    }
    return unique.stream().limit(50).toList();
  }

  public Set<String> registeredCommands() {
    return Set.copyOf(specifications.keySet());
  }

  public Map<String, CommandSpec> specs() {
    return Map.copyOf(specifications);
  }

  public PlayerData data(Player player) {
    return players.get(player.getUniqueId()).orElseThrow();
  }
}
