package com.fracturedsmp.modules.economy;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.command.CommandContext;
import com.fracturedsmp.core.command.CommandSpec;
import com.fracturedsmp.core.command.SubCommand;
import com.fracturedsmp.core.module.AbstractModule;
import com.fracturedsmp.core.module.ModuleInfo;
import com.fracturedsmp.core.permission.PermissionNodes;
import com.fracturedsmp.core.permission.PermissionRegistry;
import com.fracturedsmp.core.player.PlayerData;
import com.fracturedsmp.economy.EconomyService;
import com.fracturedsmp.storage.LedgerService;
import com.fracturedsmp.util.Money;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/** Economy commands. Balances and transfers are ledger-backed; /eco is audited. */
public final class EconomyModule extends AbstractModule {
  public EconomyModule(FracturedSMPPlugin plugin) {
    super(
        plugin,
        new ModuleInfo("economy", "Economy", "Balances, payments and administration", true));
  }

  @Override
  protected void onEnable() {
    command(
        CommandSpec.builder("balance")
            .permission(PermissionNodes.ECONOMY_BALANCE)
            .usage("balance [player]")
            .fallbackToRoot()
            .root(this::balance)
            .completer((sender, args) -> args.size() == 1 ? onlineNames() : List.of())
            .build());
    command(
        CommandSpec.builder("pay")
            .permission(PermissionNodes.ECONOMY_PAY)
            .usage("pay <player> <amount>")
            .fallbackToRoot()
            .root(this::pay)
            .completer(
                (sender, args) -> {
                  if (args.size() == 1) {
                    return onlineNames();
                  }
                  if (args.size() == 2) {
                    return List.of("10", "100", "1000");
                  }
                  return List.of();
                })
            .build());
    command(
        CommandSpec.builder("baltop")
            .permission(PermissionNodes.ECONOMY_BALTOP)
            .consoleAllowed()
            .usage("baltop [page]")
            .fallbackToRoot()
            .root(this::baltop)
            .build());
    command(
        CommandSpec.builder("eco")
            .permission(PermissionNodes.ECONOMY_ADMIN)
            .consoleAllowed()
            .usage("eco <give|take|set|balance> <player> [amount]")
            .subcommand(
                SubCommand.builder("balance")
                    .usage("eco balance <player>")
                    .consoleAllowed()
                    .action(this::adminBalance)
                    .completer((sender, args) -> args.size() == 1 ? onlineNames() : List.of())
                    .build())
            .subcommand(
                SubCommand.builder("give")
                    .usage("eco give <player> <amount>")
                    .consoleAllowed()
                    .action(context -> change(context, "give"))
                    .completer(this::completeChange)
                    .build())
            .subcommand(
                SubCommand.builder("take")
                    .usage("eco take <player> <amount>")
                    .consoleAllowed()
                    .action(context -> change(context, "take"))
                    .completer(this::completeChange)
                    .build())
            .subcommand(
                SubCommand.builder("set")
                    .usage("eco set <player> <amount>")
                    .consoleAllowed()
                    .action(context -> change(context, "set"))
                    .completer(this::completeChange)
                    .build())
            .subcommand(
                SubCommand.builder("clear")
                    .usage("eco clear <player|all>")
                    .consoleAllowed()
                    .action(this::clear)
                    .completer(this::completeClear)
                    .build())
            .build());
  }

  private void balance(CommandContext context) {
    PermissionRegistry permissions = plugin.permissions();
    if (context.argCount() == 0) {
      context.send(
          "economy.balance", "balance", plugin.config().formatMoney(context.data().balanceCents()));
      return;
    }
    if (!permissions.has(context.sender(), PermissionNodes.ECONOMY_BALANCE_OTHERS)) {
      context.fail("command.no-permission");
    }
    showBalanceOf(context, context.arg(0));
  }

  private void adminBalance(CommandContext context) {
    context.requireArgs(1);
    showBalanceOf(context, context.arg(0));
  }

  private void showBalanceOf(CommandContext context, String name) {
    plugin
        .playerService()
        .findByName(name)
        .thenCompose(
            optional ->
                optional
                    .map(plugin.economy()::balance)
                    .orElseGet(
                        () -> CompletableFuture.failedFuture(new IllegalStateException("unknown"))))
        .whenComplete(
            (balance, error) ->
                plugin
                    .scheduler()
                    .sync(
                        () -> {
                          if (error != null) {
                            context.send("general.unknown-player", "player", name);
                            return;
                          }
                          context.send(
                              "economy.balance-others",
                              "player",
                              name,
                              "balance",
                              plugin.config().formatMoney(balance));
                        }));
  }

  private void pay(CommandContext context) {
    context.requireArgs(2);
    Player player = context.playerOrFail();
    String name = context.arg(0);
    long amount;
    try {
      amount = Money.requirePositiveCents(context.arg(1));
    } catch (IllegalArgumentException exception) {
      context.fail("general.invalid-amount", "amount", context.arg(1));
      return;
    }
    if (belowPlaytime(context, player)) {
      return;
    }
    if (!(plugin.permissions().isStaff(player) && plugin.config().staffRateLimitBypass())
        && !plugin
            .rateLimiter()
            .tryAcquire(
                "pay:" + player.getUniqueId(),
                plugin.config().getInt("security.rate-limit.pay.limit", 5),
                Math.max(1, plugin.config().getLong("security.rate-limit.pay.window-seconds", 10))
                    * 1000L)) {
      context.fail("command.rate-limited");
      return;
    }
    plugin
        .economy()
        .pay(player, name, amount)
        .whenComplete(
            (outcome, error) ->
                plugin
                    .scheduler()
                    .sync(
                        () -> {
                          if (error != null) {
                            plugin.getLogger().warning("Payment failed: " + error);
                            context.send("general.error");
                            return;
                          }
                          switch (outcome.status()) {
                            case UNKNOWN_TARGET ->
                                context.send("general.unknown-player", "player", name);
                            case SELF -> context.send("economy.self-pay");
                            case INSUFFICIENT_FUNDS ->
                                context.send(
                                    "general.not-enough-money",
                                    "amount",
                                    plugin.config().formatMoney(outcome.amount()),
                                    "balance",
                                    plugin.config().formatMoney(outcome.balance()));
                            case INVALID ->
                                context.send(
                                    "economy.pay-limits",
                                    "min",
                                    plugin
                                        .config()
                                        .formatMoney(plugin.economy().minimumPaymentCents()),
                                    "max",
                                    plugin
                                        .config()
                                        .formatMoney(plugin.economy().maximumPaymentCents()));
                            case SUCCESS -> {
                              context.send(
                                  "economy.paid",
                                  "amount",
                                  plugin.config().formatMoney(outcome.amount()),
                                  "player",
                                  name);
                              if (outcome.fee() > 0) {
                                context.send(
                                    "economy.fee",
                                    "fee",
                                    plugin.config().formatMoney(outcome.fee()));
                              }
                              plugin
                                  .feedback()
                                  .sound(
                                      player,
                                      com.fracturedsmp.core.config.SoundProfile.Event.PURCHASE);
                            }
                            default -> context.send("general.error");
                          }
                        }));
  }

  private void baltop(CommandContext context) {
    int page = 1;
    if (context.argCount() > 0) {
      try {
        page = Math.max(1, Integer.parseInt(context.arg(0)));
      } catch (NumberFormatException exception) {
        context.usage("baltop [page]");
        return;
      }
    }
    int requested = page;
    int pageSize = Math.max(1, plugin.config().getInt("economy.baltop.page-size", 10));
    plugin
        .economy()
        .top(page, pageSize)
        .whenComplete(
            (result, error) ->
                plugin
                    .scheduler()
                    .sync(
                        () -> {
                          if (error != null) {
                            context.send("general.error");
                            return;
                          }
                          context.send("economy.baltop-header", "page", result.page());
                          if (result.entries().isEmpty()) {
                            context.send("economy.baltop-empty");
                            return;
                          }
                          int rank = (requested - 1) * pageSize + 1;
                          for (EconomyService.TopEntry entry : result.entries()) {
                            context.send(
                                "economy.baltop-entry",
                                "rank",
                                rank++,
                                "player",
                                entry.name(),
                                "balance",
                                plugin.config().formatMoney(entry.balanceCents()));
                          }
                        }));
  }

  private void change(CommandContext context, String action) {
    context.requireArgs(2);
    String name = context.arg(0);
    long amount;
    try {
      amount =
          "set".equals(action)
              ? Money.requireNonNegativeCents(context.arg(1))
              : Money.requirePositiveCents(context.arg(1));
    } catch (IllegalArgumentException exception) {
      context.fail("general.invalid-amount", "amount", context.arg(1));
      return;
    }
    UUID actor = context.isPlayer() ? context.player().getUniqueId() : null;
    plugin
        .playerService()
        .findByName(name)
        .thenCompose(
            optional -> {
              if (optional.isEmpty()) {
                return CompletableFuture.failedFuture(
                    new IllegalArgumentException("unknown player"));
              }
              UUID target = optional.get();
              return switch (action) {
                case "give" ->
                    plugin
                        .economy()
                        .give(LedgerService.Currency.MONEY, target, amount, actor, "admin_give");
                case "take" ->
                    plugin
                        .economy()
                        .take(LedgerService.Currency.MONEY, target, amount, actor, "admin_take");
                default ->
                    plugin
                        .economy()
                        .set(LedgerService.Currency.MONEY, target, amount, actor, "admin_set");
              };
            })
        .whenComplete(
            (outcome, error) ->
                plugin
                    .scheduler()
                    .sync(
                        () -> {
                          if (error != null) {
                            if (error.getCause() instanceof IllegalArgumentException) {
                              context.send("general.unknown-player", "player", name);
                            } else {
                              context.send("general.error");
                            }
                            return;
                          }
                          if (outcome.status() == EconomyService.Status.INSUFFICIENT_FUNDS) {
                            context.send(
                                "economy.eco-insufficient",
                                "player",
                                name,
                                "balance",
                                plugin.config().formatMoney(outcome.balance()));
                            return;
                          }
                          context.send(
                              "economy.eco-" + action,
                              "player",
                              name,
                              "amount",
                              plugin.config().formatMoney(amount));
                          plugin
                              .audit()
                              .record(
                                  context.sender(),
                                  "eco_" + action,
                                  name,
                                  plugin.config().formatMoney(amount));
                        }));
  }

  private boolean belowPlaytime(CommandContext context, Player player) {
    if (!plugin.config().getBoolean("economy.anti-alt.enabled", true)
        || plugin.permissions().isStaff(player)) {
      return false;
    }
    int minutes = Math.max(0, plugin.config().getInt("economy.anti-alt.min-playtime-minutes", 10));
    if (minutes <= 0) {
      return false;
    }
    long playedSeconds =
        plugin
            .playerService()
            .get(player.getUniqueId())
            .map(PlayerData::playtimeSeconds)
            .orElse(0L);
    if (playedSeconds >= minutes * 60L) {
      return false;
    }
    context.send("general.playtime-required", "minutes", minutes);
    return true;
  }

  private List<String> completeChange(org.bukkit.command.CommandSender sender, List<String> args) {
    if (args.size() == 1) {
      return onlineNames();
    }
    if (args.size() == 2) {
      return List.of("100", "1000", "10000");
    }
    return List.of();
  }

  private void clear(CommandContext context) {
    context.requireArgs(1);
    String target = context.arg(0);
    UUID actor = context.isPlayer() ? context.player().getUniqueId() : null;
    if (target.equalsIgnoreCase("all")) {
      plugin
          .storage()
          .query(
              connection -> {
                List<UUID> uuids = new ArrayList<>();
                try (PreparedStatement statement =
                        connection.prepareStatement("SELECT uuid FROM players");
                    ResultSet result = statement.executeQuery()) {
                  while (result.next()) {
                    uuids.add(UUID.fromString(result.getString("uuid")));
                  }
                }
                return uuids;
              })
          .whenComplete(
              (uuids, error) ->
                  plugin
                      .scheduler()
                      .sync(
                          () -> {
                            if (error != null) {
                              context.send("general.error");
                              return;
                            }
                            List<CompletableFuture<EconomyService.AdminOutcome>> futures =
                                new ArrayList<>();
                            for (UUID uuid : uuids) {
                              futures.add(
                                  plugin
                                      .economy()
                                      .set(
                                          LedgerService.Currency.MONEY,
                                          uuid,
                                          0L,
                                          actor,
                                          "admin_clear"));
                            }
                            CompletableFuture.allOf(futures.toArray(new CompletableFuture[0]))
                                .whenComplete(
                                    (ignored, clearError) ->
                                        plugin
                                            .scheduler()
                                            .sync(
                                                () -> {
                                                  if (clearError != null) {
                                                    context.send("general.error");
                                                    return;
                                                  }
                                                  context.send("economy.eco-clear-all");
                                                  plugin
                                                      .audit()
                                                      .record(
                                                          context.sender(),
                                                          "eco_clear_all",
                                                          "all",
                                                          plugin.config().formatMoney(0L));
                                                }));
                          }));
      return;
    }
    plugin
        .playerService()
        .findByName(target)
        .thenCompose(
            optional -> {
              if (optional.isEmpty()) {
                return CompletableFuture.failedFuture(new IllegalArgumentException("unknown"));
              }
              return plugin
                  .economy()
                  .set(LedgerService.Currency.MONEY, optional.get(), 0L, actor, "admin_clear");
            })
        .whenComplete(
            (outcome, error) ->
                plugin
                    .scheduler()
                    .sync(
                        () -> {
                          if (error != null) {
                            if (error.getCause() instanceof IllegalArgumentException) {
                              context.send("general.unknown-player", "player", target);
                            } else {
                              context.send("general.error");
                            }
                            return;
                          }
                          context.send("economy.eco-clear", "player", target);
                          plugin
                              .audit()
                              .record(
                                  context.sender(),
                                  "eco_clear",
                                  target,
                                  plugin.config().formatMoney(0L));
                        }));
  }

  private List<String> completeClear(org.bukkit.command.CommandSender sender, List<String> args) {
    if (args.size() != 1) {
      return List.of();
    }
    List<String> suggestions = new ArrayList<>(onlineNames());
    suggestions.add("all");
    return suggestions;
  }

  private List<String> onlineNames() {
    return Bukkit.getOnlinePlayers().stream().map(Player::getName).toList();
  }
}
