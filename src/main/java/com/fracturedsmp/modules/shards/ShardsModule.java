package com.fracturedsmp.modules.shards;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.command.CommandContext;
import com.fracturedsmp.core.command.CommandSpec;
import com.fracturedsmp.core.command.SubCommand;
import com.fracturedsmp.core.module.AbstractModule;
import com.fracturedsmp.core.module.ModuleInfo;
import com.fracturedsmp.core.permission.PermissionNodes;
import com.fracturedsmp.economy.EconomyService;
import com.fracturedsmp.storage.LedgerService;
import com.fracturedsmp.util.Money;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/** Ledger-backed second currency. Transfers and admin changes go through EconomyService. */
public final class ShardsModule extends AbstractModule {
  public ShardsModule(FracturedSMPPlugin plugin) {
    super(plugin, new ModuleInfo("shards", "Shards", "Second ledger-backed currency", true));
  }

  @Override
  protected void onEnable() {
    command(
        CommandSpec.builder("shards")
            .permission(PermissionNodes.SHARDS_USE)
            .consoleAllowed()
            .fallbackToRoot()
            .usage("shards [pay <player> <amount>|give|take|set <player> <amount>]")
            .root(this::root)
            .subcommand(
                SubCommand.builder("pay")
                    .usage("shards pay <player> <amount>")
                    .action(this::pay)
                    .completer(this::complete)
                    .build())
            .subcommand(
                SubCommand.builder("give")
                    .permission(PermissionNodes.SHARDS_ADMIN)
                    .consoleAllowed()
                    .usage("shards give <player> <amount>")
                    .action(context -> adminChange(context, "give"))
                    .completer(this::complete)
                    .build())
            .subcommand(
                SubCommand.builder("take")
                    .permission(PermissionNodes.SHARDS_ADMIN)
                    .consoleAllowed()
                    .usage("shards take <player> <amount>")
                    .action(context -> adminChange(context, "take"))
                    .completer(this::complete)
                    .build())
            .subcommand(
                SubCommand.builder("set")
                    .permission(PermissionNodes.SHARDS_ADMIN)
                    .consoleAllowed()
                    .usage("shards set <player> <amount>")
                    .action(context -> adminChange(context, "set"))
                    .completer(this::complete)
                    .build())
            .build());
  }

  private void root(CommandContext context) {
    if (context.argCount() > 0) {
      context.usage("shards [pay|give|take|set] <player> <amount>");
      return;
    }
    Player player = context.playerOrFail();
    context.send("shards.balance", "shards", context.data().shards());
  }

  private void pay(CommandContext context) {
    context.requireArgs(2);
    Player player = context.playerOrFail();
    String name = context.arg(0);
    long amount;
    try {
      amount = Money.requirePositiveWhole(context.arg(1));
    } catch (IllegalArgumentException exception) {
      context.fail("general.invalid-amount", "amount", context.arg(1));
      return;
    }
    if (!(plugin.permissions().isStaff(player) && plugin.config().staffRateLimitBypass())
        && !plugin
            .rateLimiter()
            .tryAcquire(
                "shards:" + player.getUniqueId(),
                plugin.config().getInt("security.rate-limit.pay.limit", 5),
                Math.max(1, plugin.config().getLong("security.rate-limit.pay.window-seconds", 10))
                    * 1000L)) {
      context.fail("command.rate-limited");
      return;
    }
    plugin
        .economy()
        .payShards(player, name, amount)
        .whenComplete(
            (outcome, error) ->
                plugin
                    .scheduler()
                    .sync(
                        () -> {
                          if (error != null) {
                            context.send("general.error");
                            return;
                          }
                          switch (outcome.status()) {
                            case UNKNOWN_TARGET ->
                                context.send("general.unknown-player", "player", name);
                            case SELF -> context.send("economy.self-pay");
                            case INSUFFICIENT_FUNDS ->
                                context.send("shards.not-enough", "balance", outcome.balance());
                            case INVALID ->
                                context.send("general.invalid-amount", "amount", context.arg(1));
                            case SUCCESS -> {
                              context.send("shards.paid", "amount", amount, "player", name);
                              Player target =
                                  Bukkit.getOnlinePlayers().stream()
                                      .filter(
                                          candidate -> candidate.getName().equalsIgnoreCase(name))
                                      .findFirst()
                                      .orElse(null);
                              if (target == null) {
                                return;
                              }
                              plugin
                                  .messages()
                                  .send(
                                      target,
                                      "shards.received",
                                      "amount",
                                      amount,
                                      "player",
                                      player.getName());
                            }
                            default -> context.send("general.error");
                          }
                        }));
  }

  private void adminChange(CommandContext context, String action) {
    context.requireArgs(2);
    String name = context.arg(0);
    long amount;
    try {
      amount =
          "set".equals(action)
              ? Money.requireNonNegativeWhole(context.arg(1))
              : Money.requirePositiveWhole(context.arg(1));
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
                return CompletableFuture.failedFuture(new IllegalArgumentException("unknown"));
              }
              UUID target = optional.get();
              return switch (action) {
                case "give" ->
                    plugin
                        .economy()
                        .give(LedgerService.Currency.SHARDS, target, amount, actor, "shards_admin");
                case "take" ->
                    plugin
                        .economy()
                        .take(LedgerService.Currency.SHARDS, target, amount, actor, "shards_admin");
                default ->
                    plugin
                        .economy()
                        .set(LedgerService.Currency.SHARDS, target, amount, actor, "shards_admin");
              };
            })
        .whenComplete(
            (outcome, error) ->
                plugin
                    .scheduler()
                    .sync(
                        () -> {
                          if (error != null) {
                            context.send("general.unknown-player", "player", name);
                            return;
                          }
                          if (outcome.status() == EconomyService.Status.INSUFFICIENT_FUNDS) {
                            context.send("shards.not-enough", "balance", outcome.balance());
                            return;
                          }
                          context.send("shards.admin-" + action, "player", name, "amount", amount);
                          plugin
                              .audit()
                              .record(
                                  context.sender(),
                                  "shards_" + action,
                                  name,
                                  Long.toString(amount));
                        }));
  }

  private List<String> complete(org.bukkit.command.CommandSender sender, List<String> args) {
    if (args.size() == 1) {
      return Bukkit.getOnlinePlayers().stream().map(Player::getName).toList();
    }
    if (args.size() == 2) {
      return List.of("10", "100", "1000");
    }
    return List.of();
  }
}
