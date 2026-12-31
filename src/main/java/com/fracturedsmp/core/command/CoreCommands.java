package com.fracturedsmp.core.command;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.mailbox.MailboxMenu;
import com.fracturedsmp.core.permission.PermissionNodes;
import com.fracturedsmp.core.permission.PermissionRegistry;
import com.fracturedsmp.core.role.Role;
import com.fracturedsmp.core.role.RoleService;
import com.fracturedsmp.core.security.AuditService;
import com.fracturedsmp.core.security.PlayerUuid;
import com.fracturedsmp.util.Text;
import com.fracturedsmp.util.TimeUtil;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/** Core commands: /role, /audit, /corereload, /mailbox. */
public final class CoreCommands {
  private final FracturedSMPPlugin plugin;
  private final RoleService roles;
  private final PermissionRegistry permissions;
  private final AuditService audit;

  public CoreCommands(
      FracturedSMPPlugin plugin,
      RoleService roles,
      PermissionRegistry permissions,
      AuditService audit) {
    this.plugin = plugin;
    this.roles = roles;
    this.permissions = permissions;
    this.audit = audit;
  }

  public void register() {
    plugin
        .commands()
        .register(
            CommandSpec.builder("corereload")
                .permission(PermissionNodes.CORE_RELOAD)
                .module(null)
                .consoleAllowed()
                .usage("corereload")
                .root(this::reload)
                .subcommand(
                    SubCommand.builder("modules")
                        .usage("corereload modules")
                        .description("command.corereload.modules")
                        .consoleAllowed()
                        .action(this::listModules)
                        .build())
                .build());
    plugin
        .commands()
        .register(
            CommandSpec.builder("role")
                .permission(PermissionNodes.ROLE_MANAGE)
                .consoleAllowed()
                .usage("role <add|remove|list>")
                .subcommand(
                    SubCommand.builder("add")
                        .usage("role add <player> <role>")
                        .description("command.role.add")
                        .consoleAllowed()
                        .action(this::addRole)
                        .completer(this::completeRoleChange)
                        .build())
                .subcommand(
                    SubCommand.builder("remove")
                        .usage("role remove <player> <role>")
                        .description("command.role.remove")
                        .consoleAllowed()
                        .action(this::removeRole)
                        .completer(this::completeRoleChange)
                        .build())
                .subcommand(
                    SubCommand.builder("list")
                        .usage("role list <player|all>")
                        .description("command.role.list")
                        .consoleAllowed()
                        .action(this::listRoles)
                        .completer(this::completeList)
                        .build())
                .build());
    plugin
        .commands()
        .register(
            CommandSpec.builder("rolelist")
                .permission(PermissionNodes.ROLE_LIST)
                .consoleAllowed()
                .usage("rolelist [player|all]")
                .fallbackToRoot()
                .root(this::listRolesPublic)
                .completer(this::completeList)
                .build());
    plugin
        .commands()
        .register(
            CommandSpec.builder("uuid")
                .permission(PermissionNodes.UUID_LOOKUP)
                .consoleAllowed()
                .fallbackToRoot()
                .usage("uuid <player>")
                .root(this::lookupUuid)
                .completer((sender, args) -> args.size() == 1 ? onlineNames() : List.of())
                .build());
    plugin
        .commands()
        .register(
            CommandSpec.builder("modules")
                .permission(PermissionNodes.CORE_RELOAD)
                .consoleAllowed()
                .usage("modules")
                .root(this::listModules)
                .build());
    plugin
        .commands()
        .register(
            CommandSpec.builder("audit")
                .permission(PermissionNodes.AUDIT_VIEW)
                .consoleAllowed()
                .usage("audit [page|player <name> [page]]")
                .fallbackToRoot()
                .root(this::audit)
                .completer(this::completeAudit)
                .build());
    plugin
        .commands()
        .register(
            CommandSpec.builder("mailbox")
                .permission(PermissionNodes.MAILBOX_USE)
                .usage("mailbox")
                .root(context -> new MailboxMenu(plugin).open(context.player()))
                .build());
    new AdminCli(plugin).register();
  }

  private void reload(CommandContext context) {
    context.send("reload.starting");
    try {
      plugin.config().reload();
      java.util.List<String> issues = plugin.config().validate();
      roles.syncFromConfig();
      permissions.refreshAll();
      plugin.moduleManager().reloadAll();
      plugin.refreshNametags();
      audit.record(context.sender(), "core_reload", "plugin", "Manual configuration reload");
      for (String issue : issues) {
        context
            .sender()
            .sendMessage(Text.parse("<yellow>[config] " + Text.escape(issue) + "</yellow>"));
      }
      if (issues.isEmpty()) {
        context.send("reload.complete");
      } else {
        context
            .sender()
            .sendMessage(
                Text.parse(
                    "<yellow>Reload complete with "
                        + issues.size()
                        + " configuration warning(s).</yellow>"));
      }
    } catch (RuntimeException exception) {
      plugin.getLogger().severe("Reload failed: " + exception);
      if (plugin.config().debug()) {
        exception.printStackTrace();
      }
      context.fail("reload.failed");
    }
  }

  private void listModules(CommandContext context) {
    var statuses = plugin.moduleManager().statuses();
    if (statuses.isEmpty()) {
      context.send("module.list-empty");
      return;
    }
    context.send("module.list-header", "count", statuses.size());
    for (var status : statuses) {
      String state = status.enabled() ? "<green>enabled</green>" : "<red>disabled</red>";
      String error =
          status.error() == null ? "" : " <gray>(<red>" + status.error() + "</red>)</gray>";
      context.send(
          "module.list-entry",
          "id",
          status.info().id(),
          "name",
          status.info().name(),
          "state",
          state,
          "error",
          error);
    }
  }

  private void addRole(CommandContext context) {
    requireRoleManager(context);
    context.requireArgs(2);
    String targetName = Text.sanitizePlain(context.arg(0), 16);
    Role role = role(context.arg(1));
    requireCanModifyRole(context, role);
    java.util.concurrent.atomic.AtomicReference<String> spelling =
        new java.util.concurrent.atomic.AtomicReference<>(targetName);
    java.util.concurrent.atomic.AtomicReference<UUID> resolvedId =
        new java.util.concurrent.atomic.AtomicReference<>();
    roles
        .resolveTarget(targetName)
        .thenCompose(
            optional ->
                optional
                    .map(
                        uuid -> {
                          resolvedId.set(uuid);
                          if (role == Role.LEADER
                              && plugin.config().roles().hasOtherLeader(uuid, targetName)) {
                            return CompletableFuture.<RoleService.RoleChangeResult>failedFuture(
                                new CommandFailure(
                                    "role.leader-exists",
                                    "leader",
                                    plugin.config().roles().leaderName().orElse("another player")));
                          }
                          return roles
                              .addRole(uuid, role, actorId(context))
                              .thenCombine(
                                  plugin.playerService().findName(uuid),
                                  (result, name) -> {
                                    spelling.set(name.orElse(targetName));
                                    return result;
                                  });
                        })
                    .orElseGet(
                        () ->
                            CompletableFuture.failedFuture(
                                new CommandFailure(
                                    "general.unknown-player", "player", targetName))))
        .whenComplete(
            (result, error) ->
                plugin
                    .scheduler()
                    .sync(
                        () -> {
                          if (error != null) {
                            sendFailure(context, error);
                            return;
                          }
                          if (!result.changed()) {
                            context.send(
                                "role.already-has",
                                "player",
                                targetName,
                                "role",
                                plugin.config().roles().display(role));
                            return;
                          }
                          roles.config().assignPlayer(resolvedId.get(), spelling.get(), role);
                          context.send(
                              "role.added",
                              "player",
                              targetName,
                              "role",
                              plugin.config().roles().display(role));
                          notifyTarget(
                              targetName,
                              "role.notify-added",
                              plugin.config().roles().display(role));
                          audit.record(context.sender(), "role_add", targetName, role.id());
                        }));
  }

  private void removeRole(CommandContext context) {
    requireRoleManager(context);
    context.requireArgs(2);
    String targetName = Text.sanitizePlain(context.arg(0), 16);
    Role role = role(context.arg(1));
    requireCanModifyRole(context, role);
    java.util.concurrent.atomic.AtomicReference<UUID> resolvedId =
        new java.util.concurrent.atomic.AtomicReference<>();
    roles
        .resolveTarget(targetName)
        .thenCompose(
            optional ->
                optional
                    .map(
                        uuid -> {
                          resolvedId.set(uuid);
                          return roles.removeRole(uuid, role, actorId(context));
                        })
                    .orElseGet(
                        () ->
                            CompletableFuture.failedFuture(
                                new CommandFailure(
                                    "general.unknown-player", "player", targetName))))
        .whenComplete(
            (result, error) ->
                plugin
                    .scheduler()
                    .sync(
                        () -> {
                          if (error != null) {
                            sendFailure(context, error);
                            return;
                          }
                          if (!result.changed()) {
                            context.send(
                                "role.does-not-have",
                                "player",
                                targetName,
                                "role",
                                plugin.config().roles().display(role));
                            return;
                          }
                          roles.config().assignPlayer(resolvedId.get(), targetName, Role.MEMBER);
                          plugin.refreshNametags();
                          context.send(
                              "role.removed",
                              "player",
                              targetName,
                              "role",
                              plugin.config().roles().display(role));
                          notifyTarget(
                              targetName,
                              "role.notify-removed",
                              plugin.config().roles().display(role));
                          audit.record(context.sender(), "role_remove", targetName, role.id());
                        }));
  }

  private void listRoles(CommandContext context) {
    requireRoleManager(context);
    context.requireArgs(1);
    String target = context.arg(0);
    if (target.equalsIgnoreCase("all")) {
      listAllRoles(context);
    } else {
      listPlayerRoles(context, Text.sanitizePlain(target, 16));
    }
  }

  /** Public /rolelist: yourself with no argument, or any player / everyone. */
  private void listRolesPublic(CommandContext context) {
    if (context.argCount() == 0) {
      if (!context.isPlayer()) {
        context.usage("rolelist <player|all>");
        return;
      }
      listPlayerRoles(context, context.player().getName());
      return;
    }
    String target = context.arg(0);
    if (target.equalsIgnoreCase("all")) {
      listAllRoles(context);
    } else {
      listPlayerRoles(context, Text.sanitizePlain(target, 16));
    }
  }

  private void listAllRoles(CommandContext context) {
    roles
        .listAssignments()
        .whenComplete(
            (assignments, error) ->
                plugin
                    .scheduler()
                    .sync(
                        () -> {
                          if (error != null) {
                            context.fail("general.error");
                            return;
                          }
                          Map<UUID, List<RoleService.RoleAssignment>> grouped =
                              new LinkedHashMap<>();
                          for (RoleService.RoleAssignment assignment : assignments) {
                            grouped
                                .computeIfAbsent(
                                    assignment.playerId(), ignored -> new ArrayList<>())
                                .add(assignment);
                          }
                          context.send("role.list-all-header", "players", grouped.size());
                          grouped.values().stream()
                              .sorted(Comparator.comparing(list -> list.getFirst().playerName()))
                              .forEach(
                                  list ->
                                      context.send(
                                          "role.list-all-entry",
                                          "player",
                                          list.getFirst().playerName(),
                                          "roles",
                                          displayRoles(
                                              list.stream()
                                                  .map(RoleService.RoleAssignment::role)
                                                  .collect(Collectors.toSet()))));
                          if (grouped.isEmpty()) {
                            context.send("role.list-all-empty");
                          }
                        }));
  }

  private void listPlayerRoles(CommandContext context, String targetName) {
    roles
        .resolveTarget(targetName)
        .thenCompose(
            optional ->
                optional
                    .map(roles::loadAssignments)
                    .orElseGet(
                        () ->
                            CompletableFuture.failedFuture(
                                new CommandFailure(
                                    "general.unknown-player", "player", targetName))))
        .whenComplete(
            (roleSet, error) ->
                plugin
                    .scheduler()
                    .sync(
                        () -> {
                          if (error != null) {
                            sendFailure(context, error);
                            return;
                          }
                          context.send(
                              "role.list-header",
                              "player",
                              targetName,
                              "roles",
                              displayRoles(roleSet.isEmpty() ? Set.of(Role.MEMBER) : roleSet));
                        }));
  }

  private String displayRoles(Set<Role> roleSet) {
    Role primary = Role.highest(roleSet);
    return plugin.config().roles().display(primary);
  }

  private void notifyTarget(String targetName, String key, String roleDisplay) {
    Player online = Bukkit.getPlayerExact(targetName);
    if (online != null) {
      plugin.messages().send(online, key, "role", roleDisplay);
      plugin.feedback().notify(online, "notification.role-changed");
    }
  }

  private UUID actorId(CommandContext context) {
    return context.isPlayer() ? context.player().getUniqueId() : null;
  }

  private void requireRoleManager(CommandContext context) {
    if (!context.isPlayer()) {
      return;
    }
    Player actor = context.player();
    if (!permissions.isLeader(actor)
        && !roles.isCoOwner(actor.getUniqueId())
        && !permissions.has(actor, PermissionNodes.ROLE_MANAGE)) {
      context.fail("command.no-permission");
    }
  }

  private void requireCanModifyRole(CommandContext context, Role targetRole) {
    if (!context.isPlayer() || permissions.isLeader(context.player())) {
      return;
    }
    Role actorRole = roles.primaryRole(context.player().getUniqueId());
    if (roles.config().priority(targetRole) >= roles.config().priority(actorRole)) {
      context.fail("command.no-permission");
    }
  }

  private Role role(String raw) {
    return Role.fromId(raw)
        .orElseThrow(
            () ->
                new CommandFailure(
                    "role.invalid",
                    "role",
                    raw,
                    "roles",
                    java.util.Arrays.stream(Role.values())
                        .map(Role::id)
                        .collect(Collectors.joining(", "))));
  }

  private List<String> completeRoleChange(
      org.bukkit.command.CommandSender sender, List<String> args) {
    if (args.size() == 1) {
      return onlineNames();
    }
    if (args.size() == 2) {
      if (!(sender instanceof Player actor) || permissions.isLeader(actor)) {
        return java.util.Arrays.stream(Role.values()).map(Role::id).toList();
      }
      Role actorRole = roles.primaryRole(actor.getUniqueId());
      int actorPriority = roles.config().priority(actorRole);
      return java.util.Arrays.stream(Role.values())
          .filter(candidate -> roles.config().priority(candidate) < actorPriority)
          .map(Role::id)
          .toList();
    }
    return List.of();
  }

  private List<String> completeList(org.bukkit.command.CommandSender sender, List<String> args) {
    if (args.size() == 1) {
      List<String> suggestions = new ArrayList<>();
      suggestions.add("all");
      suggestions.addAll(onlineNames());
      return suggestions;
    }
    return List.of();
  }

  private List<String> onlineNames() {
    return Bukkit.getOnlinePlayers().stream().map(Player::getName).toList();
  }

  private void audit(CommandContext context) {
    int page = 1;
    String targetName = null;
    if (context.argCount() >= 1) {
      if (context.arg(0).equalsIgnoreCase("player")) {
        if (context.argCount() < 2) {
          context.usage("audit player <name> [page]");
        }
        targetName = Text.sanitizePlain(context.arg(1), 16);
        if (context.argCount() >= 3) {
          page = parsePage(context.arg(2));
        }
      } else {
        page = parsePage(context.arg(0));
      }
    }
    int requestedPage = page;
    String requestedTarget = targetName;
    CompletableFuture<List<AuditService.AuditEntry>> future =
        requestedTarget == null
            ? audit.page(requestedPage, 10)
            : audit.pageFor(requestedTarget, requestedPage, 10);
    future.whenComplete(
        (entries, error) ->
            plugin
                .scheduler()
                .sync(
                    () -> {
                      if (error != null) {
                        context.fail("general.error");
                        return;
                      }
                      context.send(
                          "audit.header",
                          "page",
                          requestedPage,
                          "filter",
                          requestedTarget == null ? "all" : requestedTarget);
                      if (entries.isEmpty()) {
                        context.send("audit.empty");
                        return;
                      }
                      for (AuditService.AuditEntry entry : entries) {
                        context.send(
                            "audit.entry",
                            "time",
                            TimeUtil.formatTimestamp(entry.createdAt()),
                            "actor",
                            entry.actorName(),
                            "action",
                            entry.action(),
                            "target",
                            entry.target(),
                            "details",
                            entry.details());
                      }
                    }));
  }

  private int parsePage(String raw) {
    try {
      return Math.max(1, Integer.parseInt(raw));
    } catch (NumberFormatException exception) {
      throw new CommandFailure("command.usage", "usage", "/audit [page|player <name> [page]]");
    }
  }

  private List<String> completeAudit(org.bukkit.command.CommandSender sender, List<String> args) {
    if (args.size() == 1) {
      List<String> suggestions = new ArrayList<>();
      suggestions.add("player");
      suggestions.add("1");
      suggestions.add("2");
      suggestions.add("3");
      suggestions.addAll(onlineNames());
      return suggestions;
    }
    if (args.size() == 2 && args.getFirst().equalsIgnoreCase("player")) {
      return onlineNames();
    }
    return List.of();
  }

  /** /uuid &lt;player&gt;: safe UUID lookup for in-game and console use. */
  private void lookupUuid(CommandContext context) {
    context.requireArgs(1);
    String requested = Text.sanitizePlain(context.arg(0), 16);
    if (!PlayerUuid.validPlayerName(requested)) {
      context.send("uuid.invalid-name");
      return;
    }
    Player online = Bukkit.getPlayerExact(requested);
    if (online != null) {
      reportUuid(context, online.getName(), online.getUniqueId(), false);
      return;
    }
    Optional<UUID> resolved = Optional.empty();
    try {
      resolved = roles.resolveTarget(requested).get(5, TimeUnit.SECONDS);
    } catch (Exception ignored) {
      resolved = Optional.empty();
    }
    if (resolved.isPresent()) {
      UUID uuid = resolved.get();
      String name = requested;
      try {
        name = plugin.playerService().findName(uuid).get(5, TimeUnit.SECONDS).orElse(requested);
      } catch (Exception ignored) {
        name = requested;
      }
      final String finalName = name;
      Runnable action = () -> reportUuid(context, finalName, uuid, false);
      if (Bukkit.isPrimaryThread()) {
        action.run();
      } else {
        try {
          Bukkit.getScheduler()
              .callSyncMethod(
                  plugin,
                  () -> {
                    action.run();
                    return null;
                  })
              .get(5, TimeUnit.SECONDS);
        } catch (Exception ignored) {
          action.run();
        }
      }
      return;
    }
    Runnable action =
        () -> {
          if (!Bukkit.getOnlineMode()) {
            reportUuid(context, requested, PlayerUuid.offlineUuid(requested), true);
          } else {
            context.send("uuid.unknown-online-mode", "player", requested);
          }
        };
    if (Bukkit.isPrimaryThread()) {
      action.run();
    } else {
      try {
        Bukkit.getScheduler()
            .callSyncMethod(
                plugin,
                () -> {
                  action.run();
                  return null;
                })
            .get(5, TimeUnit.SECONDS);
      } catch (Exception ignored) {
        action.run();
      }
    }
  }

  private void reportUuid(
      CommandContext context, String playerName, UUID uuid, boolean offlineDerived) {
    String key = offlineDerived ? "uuid.offline-derived" : "uuid.result";
    context.send(key, "player", playerName, "uuid", uuid.toString());
    audit.record(context.sender(), "uuid_lookup", playerName, uuid.toString());
  }

  private void sendFailure(CommandContext context, Throwable error) {
    Throwable cause = error;
    while (cause.getCause() != null && !(cause instanceof CommandFailure)) {
      cause = cause.getCause();
    }
    if (cause instanceof CommandFailure failure) {
      if (failure.component() != null) {
        context.sender().sendMessage(failure.component());
      } else {
        plugin.messages().send(context.sender(), failure.key(), failure.placeholders());
      }
    } else {
      plugin.getLogger().warning("Core command failed: " + error);
      context.send("general.error");
    }
  }

  /** Exposes assignment helpers for tab completion and future commands. */
  public CompletableFuture<Optional<UUID>> resolve(String name) {
    return roles.resolveTarget(name);
  }

  /** Reads the permission registry (used only by core commands). */
  public PermissionRegistry permissions() {
    return permissions;
  }
}
