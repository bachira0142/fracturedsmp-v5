package com.fracturedsmp.modules.warps;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.command.CommandContext;
import com.fracturedsmp.core.command.CommandSpec;
import com.fracturedsmp.core.command.SubCommand;
import com.fracturedsmp.core.module.AbstractModule;
import com.fracturedsmp.core.module.ModuleInfo;
import com.fracturedsmp.core.permission.PermissionNodes;
import com.fracturedsmp.storage.LedgerService;
import com.fracturedsmp.util.Money;
import com.fracturedsmp.util.TeleportWarmup;
import com.fracturedsmp.util.Text;
import com.fracturedsmp.util.TimeUtil;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/** Warp creation, deletion and paid teleportation. */
public final class WarpsModule extends AbstractModule {
  private final WarpService warps;
  private final Map<UUID, Map<String, Long>> cooldowns = new ConcurrentHashMap<>();
  private final java.util.Set<String> warpNames = ConcurrentHashMap.newKeySet();

  public WarpsModule(FracturedSMPPlugin plugin) {
    super(plugin, new ModuleInfo("warps", "Warps", "Public teleport points", true));
    this.warps = new WarpService(plugin, plugin.storage());
  }

  @Override
  protected void onEnable() {
    command(
        CommandSpec.builder("warp")
            .permission(PermissionNodes.WARPS_USE)
            .usage("warp [name|create <name> [cost]|delete <name>|list]")
            .fallbackToRoot()
            .root(this::root)
            .completer((sender, args) -> args.size() == 1 ? warpNames() : List.of())
            .subcommand(
                SubCommand.builder("create")
                    .permission(PermissionNodes.WARPS_CREATE)
                    .usage("warp create <name> [cost]")
                    .action(this::create)
                    .completer(
                        (sender, args) -> args.size() == 2 ? List.of("0", "100", "500") : List.of())
                    .build())
            .subcommand(
                SubCommand.builder("delete")
                    .permission(PermissionNodes.WARPS_DELETE)
                    .usage("warp delete <name>")
                    .action(this::delete)
                    .completer((sender, args) -> args.size() == 1 ? warpNames() : List.of())
                    .build())
            .subcommand(
                SubCommand.builder("list")
                    .usage("warp list")
                    .allowFrozen()
                    .action(context -> new WarpsMenu(plugin, this).open(context.player()))
                    .build())
            .build());
    refreshWarpNames();
  }

  @Override
  protected void onDisable() {
    cooldowns.clear();
    warpNames.clear();
  }

  @Override
  protected void onReload() {
    refreshWarpNames();
  }

  private void refreshWarpNames() {
    warps
        .list()
        .thenAccept(
            list -> {
              warpNames.clear();
              for (WarpService.Warp warp : list) {
                warpNames.add(warp.name());
              }
            })
        .exceptionally(
            error -> {
              plugin.getLogger().warning("Could not load warp names for tab completion: " + error);
              return null;
            });
  }

  private List<String> warpNames() {
    return new java.util.ArrayList<>(warpNames);
  }

  private void root(CommandContext context) {
    if (context.argCount() == 0) {
      new WarpsMenu(plugin, this).open(context.player());
      return;
    }
    String name = Text.sanitizeIdentifier(context.arg(0), 24);
    if (name.isEmpty()) {
      context.fail("warps.invalid-name");
      return;
    }
    warps
        .find(name)
        .whenComplete(
            (found, error) ->
                plugin
                    .scheduler()
                    .sync(
                        () -> {
                          if (error != null) {
                            context.send("general.error");
                            return;
                          }
                          if (found.isEmpty()) {
                            context.send("warps.not-found", "name", name);
                            return;
                          }
                          teleport(context.player(), found.get());
                        }));
  }

  private void create(CommandContext context) {
    context.requireArgs(1);
    String name = context.arg(0).toLowerCase(Locale.ROOT);
    int maxLength = plugin.config().getInt("security.sanitize.max-identifier-length", 24);
    if (!Text.isValidIdentifier(name, maxLength)
        || List.of("create", "delete", "list", "help").contains(name)) {
      context.fail("warps.invalid-name");
      return;
    }
    long cost = 0;
    if (context.argCount() >= 2) {
      try {
        cost = Money.requireNonNegativeCents(context.arg(1));
      } catch (IllegalArgumentException exception) {
        context.fail("general.invalid-amount", "amount", context.arg(1));
        return;
      }
    } else {
      try {
        cost = Money.requireNonNegativeCents(plugin.config().getString("warps.default-cost", "0"));
      } catch (IllegalArgumentException e) {
        plugin
            .getLogger()
            .warning("Failed to parse warps default cost, using 0: " + e.getMessage());
        cost = 0;
      }
    }
    Location location = context.player().getLocation();
    int cooldownSeconds = Math.max(0, plugin.config().getInt("warps.default-cooldown-seconds", 30));
    long finalCost = cost;
    warps
        .create(name, location, cost, cooldownSeconds, name, context.player().getName())
        .whenComplete(
            (created, error) ->
                plugin
                    .scheduler()
                    .sync(
                        () -> {
                          if (error != null) {
                            context.send("general.error");
                            return;
                          }
                          if (!Boolean.TRUE.equals(created)) {
                            context.send("warps.exists", "name", name);
                            return;
                          }
                          warpNames.add(name);
                          context.send(
                              "warps.created",
                              "name",
                              name,
                              "cost",
                              plugin.config().formatMoney(finalCost));
                          plugin
                              .audit()
                              .record(
                                  context.sender(),
                                  "warp_create",
                                  name,
                                  location.getWorld() == null
                                      ? "unknown"
                                      : location.getWorld().getName());
                        }));
  }

  private void delete(CommandContext context) {
    context.requireArgs(1);
    String name = Text.sanitizeIdentifier(context.arg(0), 24);
    if (name.isEmpty()) {
      context.fail("warps.invalid-name");
      return;
    }
    var display =
        new com.fracturedsmp.util.ItemBuilder(Material.COMPASS)
            .name(plugin.messages().get("warps.entry-name", "name", name))
            .hideAll()
            .build();
    plugin
        .confirmations()
        .confirm(
            context.player(),
            display,
            () ->
                warps
                    .delete(name)
                    .whenComplete(
                        (deleted, error) ->
                            plugin
                                .scheduler()
                                .sync(
                                    () -> {
                                      if (error != null) {
                                        context.send("general.error");
                                        return;
                                      }
                                      if (!Boolean.TRUE.equals(deleted)) {
                                        context.send("warps.not-found", "name", name);
                                        return;
                                      }
                                      warpNames.remove(name);
                                      context.send("warps.deleted", "name", name);
                                      plugin
                                          .audit()
                                          .record(context.sender(), "warp_delete", name, "");
                                    })));
  }

  public void teleport(Player player, WarpService.Warp warp) {
    long remaining = remainingCooldown(player.getUniqueId(), warp.name(), warp.cooldownSeconds());
    if (remaining > 0) {
      plugin.messages().send(player, "warps.cooldown", "time", TimeUtil.formatDuration(remaining));
      return;
    }
    Location destination = warps.location(warp);
    if (destination == null) {
      plugin.messages().send(player, "teleport.invalid-world");
      return;
    }
    if (warp.costCents() <= 0) {
      startTeleport(player, warp, destination, false);
      return;
    }
    UUID correlation = UUID.randomUUID();
    plugin
        .storage()
        .transaction(
            connection ->
                plugin
                    .ledger()
                    .debit(
                        connection,
                        LedgerService.Currency.MONEY,
                        player.getUniqueId(),
                        warp.costCents(),
                        "warp",
                        correlation,
                        null,
                        "Warp " + warp.name()))
        .whenComplete(
            (change, error) ->
                plugin
                    .scheduler()
                    .sync(
                        () -> {
                          if (error != null) {
                            plugin.messages().send(player, "general.error");
                            return;
                          }
                          if (change.isEmpty()) {
                            plugin
                                .economy()
                                .balance(player.getUniqueId())
                                .thenAccept(
                                    balance ->
                                        plugin
                                            .scheduler()
                                            .sync(
                                                () ->
                                                    plugin
                                                        .messages()
                                                        .send(
                                                            player,
                                                            "general.not-enough-money",
                                                            "amount",
                                                            plugin
                                                                .config()
                                                                .formatMoney(warp.costCents()),
                                                            "balance",
                                                            plugin.config().formatMoney(balance))));
                            return;
                          }
                          plugin.economy().applyChange(LedgerService.Currency.MONEY, change.get());
                          plugin
                              .economy()
                              .publishChange(
                                  LedgerService.Currency.MONEY,
                                  change.get(),
                                  "warp",
                                  player.getUniqueId(),
                                  null,
                                  false);
                          if (!player.isOnline()) {
                            refund(player.getUniqueId(), warp.costCents());
                            return;
                          }
                          startTeleport(player, warp, destination, true);
                        }));
  }

  private void startTeleport(
      Player player, WarpService.Warp warp, Location destination, boolean charged) {
    plugin
        .messages()
        .send(
            player,
            "warps.teleporting",
            "name",
            warp.displayName() == null ? warp.name() : warp.displayName());
    if (warp.costCents() > 0) {
      plugin
          .messages()
          .send(player, "warps.cost", "cost", plugin.config().formatMoney(warp.costCents()));
    }
    plugin
        .teleport()
        .start(
            player,
            destination,
            TeleportWarmup.getDelay(plugin, "warps.teleport-warmup-seconds"),
            () -> {
              cooldowns
                  .computeIfAbsent(player.getUniqueId(), ignored -> new ConcurrentHashMap<>())
                  .put(warp.name().toLowerCase(Locale.ROOT), System.currentTimeMillis());
              plugin
                  .audit()
                  .record(
                      player.getUniqueId(),
                      player.getName(),
                      "warp_use",
                      warp.name(),
                      "cost " + warp.costCents());
            },
            reason -> {
              if (charged) {
                refund(player.getUniqueId(), warp.costCents());
              }
            });
  }

  private void refund(UUID player, long amount) {
    plugin
        .economy()
        .give(LedgerService.Currency.MONEY, player, amount, null, "warp_refund")
        .whenComplete(
            (result, error) ->
                plugin
                    .scheduler()
                    .sync(
                        () -> {
                          if (error != null
                              || result == null
                              || result.status()
                                  != com.fracturedsmp.economy.EconomyService.Status.SUCCESS) {
                            plugin
                                .getLogger()
                                .warning(
                                    "Warp refund for "
                                        + player
                                        + " failed: "
                                        + (error == null ? "unknown" : error.getMessage()));
                            return;
                          }
                          Player online = org.bukkit.Bukkit.getPlayer(player);
                          if (online != null) {
                            plugin
                                .messages()
                                .send(
                                    online,
                                    "warps.refunded",
                                    "amount",
                                    plugin.config().formatMoney(amount));
                          }
                        }));
  }

  private long remainingCooldown(UUID player, String warp, int cooldownSeconds) {
    if (cooldownSeconds <= 0) {
      return 0;
    }
    Map<String, Long> perWarp = cooldowns.get(player);
    if (perWarp == null) {
      return 0;
    }
    Long last = perWarp.get(warp.toLowerCase(Locale.ROOT));
    if (last == null) {
      return 0;
    }
    long expireAt = last + cooldownSeconds * 1000L;
    return Math.max(0, expireAt - System.currentTimeMillis());
  }

  public WarpService service() {
    return warps;
  }

  public CompletableFuture<List<WarpService.Warp>> list() {
    return warps.list();
  }
}
