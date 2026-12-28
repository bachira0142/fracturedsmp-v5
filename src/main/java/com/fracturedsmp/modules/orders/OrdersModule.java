package com.fracturedsmp.modules.orders;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.command.CommandContext;
import com.fracturedsmp.core.command.CommandSpec;
import com.fracturedsmp.core.command.SubCommand;
import com.fracturedsmp.core.module.AbstractModule;
import com.fracturedsmp.core.module.ModuleInfo;
import com.fracturedsmp.core.permission.PermissionNodes;
import com.fracturedsmp.storage.LedgerService;
import com.fracturedsmp.util.Money;
import com.fracturedsmp.util.Text;
import java.util.List;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/** /orders create|cancel and the buy-order browser. */
public final class OrdersModule extends AbstractModule {
  private final OrdersService orders;

  public OrdersModule(FracturedSMPPlugin plugin) {
    super(plugin, new ModuleInfo("orders", "Buy Orders", "Escrowed player buy orders", true));
    this.orders = new OrdersService(plugin, plugin.storage());
  }

  @Override
  protected void onEnable() {
    command(
        CommandSpec.builder("orders")
            .permission(PermissionNodes.ORDERS_USE)
            .usage(
                "orders [create <price> [amount]|search [query]|active|completed|cancelled|expired|cancel <id>]")
            .fallbackToRoot()
            .completer(this::complete)
            .root(
                context -> {
                  Player player = context.playerOrFail();
                  if (context.argCount() == 0) {
                    new OrdersMenu(plugin, orders).open(player);
                    return;
                  }
                  String first = context.arg(0).toLowerCase();
                  if (first.equals("active")
                      || first.equals("completed")
                      || first.equals("cancelled")
                      || first.equals("expired")) {
                    String status =
                        first.equals("active")
                            ? "ACTIVE"
                            : first.equals("completed")
                                ? "COMPLETED"
                                : first.equals("cancelled") ? "CANCELLED" : "EXPIRED";
                    new OrdersMenu(plugin, orders, player.getUniqueId(), status).open(player);
                    return;
                  }
                  String query = Text.sanitizePlain(context.joinArgs(0), 32);
                  new OrdersMenu(plugin, orders, query).open(player);
                })
            .subcommand(
                SubCommand.builder("create")
                    .usage("orders create <price> [amount]")
                    .action(this::create)
                    .completer((sender, args) -> List.of("10", "100", "1000"))
                    .build())
            .subcommand(
                SubCommand.builder("search")
                    .usage("orders search [query]")
                    .action(this::search)
                    .build())
            .subcommand(
                SubCommand.builder("active")
                    .usage("orders active")
                    .action(
                        context ->
                            new OrdersMenu(plugin, orders, context.player().getUniqueId(), "ACTIVE")
                                .open(context.player()))
                    .build())
            .subcommand(
                SubCommand.builder("completed")
                    .usage("orders completed")
                    .action(
                        context ->
                            new OrdersMenu(
                                    plugin, orders, context.player().getUniqueId(), "COMPLETED")
                                .open(context.player()))
                    .build())
            .subcommand(
                SubCommand.builder("cancelled")
                    .usage("orders cancelled")
                    .action(
                        context ->
                            new OrdersMenu(
                                    plugin, orders, context.player().getUniqueId(), "CANCELLED")
                                .open(context.player()))
                    .build())
            .subcommand(
                SubCommand.builder("expired")
                    .usage("orders expired")
                    .action(
                        context ->
                            new OrdersMenu(
                                    plugin, orders, context.player().getUniqueId(), "EXPIRED")
                                .open(context.player()))
                    .build())
            .subcommand(
                SubCommand.builder("cancel")
                    .usage("orders cancel <id>")
                    .action(this::cancel)
                    .build())
            .build());
    schedule(
        () ->
            orders
                .expireDue()
                .exceptionally(
                    error -> {
                      plugin
                          .getLogger()
                          .warning("Order expiry sweep failed: " + error.getMessage());
                      return 0;
                    }),
        20L * 30L,
        20L * Math.max(30, plugin.config().getInt("orders.expiry-check-seconds", 60)));
  }

  private void create(CommandContext context) {
    context.requireArgs(1);
    Player player = context.playerOrFail();
    ItemStack held = player.getInventory().getItemInMainHand();
    if (held == null || held.getType().isAir()) {
      context.send("general.inventory-empty");
      return;
    }
    long price;
    try {
      price = Money.requirePositiveCents(context.arg(0));
    } catch (IllegalArgumentException exception) {
      context.fail("general.invalid-amount", "amount", context.arg(0));
      return;
    }
    if (price < minimumPrice() || price > maximumPrice()) {
      context.send(
          "auction.invalid-price",
          "min",
          plugin.config().formatMoney(minimumPrice()),
          "max",
          plugin.config().formatMoney(maximumPrice()));
      return;
    }
    int amount = held.getAmount();
    if (context.argCount() >= 2) {
      try {
        amount = Integer.parseInt(context.arg(1));
      } catch (NumberFormatException exception) {
        context.fail("general.invalid-amount", "amount", context.arg(1));
        return;
      }
    }
    if (amount <= 0) {
      context.fail("orders.invalid-amount", "amount", held.getAmount());
      return;
    }
    ItemStack unit = held.clone();
    unit.setAmount(1);
    int requestedAmount = amount;
    long escrow;
    try {
      escrow = Math.multiplyExact((long) requestedAmount, price);
    } catch (ArithmeticException exception) {
      context.fail("orders.invalid-amount", "amount", requestedAmount);
      return;
    }
    ItemStack display = unit.clone();
    display.setAmount(Math.min(requestedAmount, display.getMaxStackSize()));
    plugin
        .confirmations()
        .confirm(player, display, () -> doCreate(player, unit, requestedAmount, price, escrow));
  }

  private void doCreate(
      Player player, ItemStack unit, int requestedAmount, long price, long escrow) {
    orders
        .create(
            player.getUniqueId(),
            player.getName(),
            unit,
            requestedAmount,
            price,
            Math.max(1, plugin.config().getInt("orders.duration-hours", 72)))
        .whenComplete(
            (result, error) ->
                plugin
                    .scheduler()
                    .sync(
                        () -> {
                          if (error != null) {
                            plugin.messages().send(player, "general.error");
                            return;
                          }
                          switch (result.status()) {
                            case SUCCESS -> {
                              if (result.change() != null) {
                                plugin
                                    .economy()
                                    .applyChange(LedgerService.Currency.MONEY, result.change());
                                plugin
                                    .economy()
                                    .publishChange(
                                        LedgerService.Currency.MONEY,
                                        result.change(),
                                        "order_escrow",
                                        player.getUniqueId(),
                                        null,
                                        false);
                              }
                              plugin
                                  .messages()
                                  .send(
                                      player,
                                      "orders.created",
                                      "amount",
                                      requestedAmount,
                                      "item",
                                      com.fracturedsmp.core.ui.GuiItems.plainItemName(unit),
                                      "price",
                                      plugin.config().formatMoney(price));
                              plugin
                                  .feedback()
                                  .sound(
                                      player,
                                      com.fracturedsmp.core.config.SoundProfile.Event.SUCCESS);
                              plugin
                                  .audit()
                                  .record(
                                      player,
                                      "order_create",
                                      result.orderId(),
                                      requestedAmount + "x " + price);
                            }
                            case LIMIT_REACHED -> {
                              plugin
                                  .messages()
                                  .send(player, "orders.limit", "limit", orders.maxOrders());
                            }
                            case INSUFFICIENT_FUNDS -> {
                              plugin
                                  .messages()
                                  .send(
                                      player,
                                      "orders.cannot-afford",
                                      "price",
                                      plugin.config().formatMoney(result.escrow()));
                            }
                            default -> {
                              plugin
                                  .messages()
                                  .send(player, "orders.invalid-amount", "amount", requestedAmount);
                            }
                          }
                        }));
  }

  private long minimumPrice() {
    try {
      return Money.parseCents(plugin.config().getString("orders.minimum-price", "0.01"));
    } catch (RuntimeException exception) {
      return 1;
    }
  }

  private long maximumPrice() {
    try {
      return Money.parseCents(plugin.config().getString("orders.maximum-price", "100000000"));
    } catch (RuntimeException exception) {
      return Long.MAX_VALUE;
    }
  }

  private void search(CommandContext context) {
    Player player = context.playerOrFail();
    if (context.argCount() == 0) {
      plugin
          .chatInput()
          .prompt(
              player,
              "orders.search-prompt",
              plugin.config().getInt("security.sanitize.max-search-length", 32),
              query -> new OrdersMenu(plugin, orders, query).open(player));
      return;
    }
    String query = Text.sanitizePlain(context.joinArgs(0), 32);
    new OrdersMenu(plugin, orders, query).open(player);
  }

  private void cancel(CommandContext context) {
    context.requireArgs(1);
    Player player = context.playerOrFail();
    String id = context.arg(0);
    orders
        .cancel(player.getUniqueId(), id)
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
                          if (result.status() != OrdersService.Status.SUCCESS) {
                            context.send("orders.not-found");
                            return;
                          }
                          if (result.change() != null) {
                            plugin
                                .economy()
                                .applyChange(LedgerService.Currency.MONEY, result.change());
                            plugin
                                .economy()
                                .publishChange(
                                    LedgerService.Currency.MONEY,
                                    result.change(),
                                    "order_refund",
                                    player.getUniqueId(),
                                    null,
                                    true);
                          }
                          context.send(
                              "orders.cancelled",
                              "refund",
                              plugin.config().formatMoney(result.refund()));
                          plugin
                              .feedback()
                              .sound(
                                  player, com.fracturedsmp.core.config.SoundProfile.Event.SUCCESS);
                          plugin
                              .audit()
                              .record(
                                  context.sender(),
                                  "order_cancel",
                                  id,
                                  Long.toString(result.refund()));
                        }));
  }

  private List<String> complete(org.bukkit.command.CommandSender sender, List<String> args) {
    if (args.size() == 1) {
      List<String> values =
          List.of("create", "search", "active", "completed", "cancelled", "expired", "cancel");
      String prefix = args.get(0).toLowerCase(java.util.Locale.ROOT);
      List<String> matches = new java.util.ArrayList<>();
      for (String value : values) {
        if (value.startsWith(prefix)) {
          matches.add(value);
        }
      }
      return matches;
    }
    if (args.size() == 2 && args.get(0).equalsIgnoreCase("create")) {
      return List.of("10", "100", "1000");
    }
    return List.of();
  }

  public OrdersService service() {
    return orders;
  }
}
