package com.fracturedsmp.modules.auction;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.command.CommandContext;
import com.fracturedsmp.core.command.CommandSpec;
import com.fracturedsmp.core.command.SubCommand;
import com.fracturedsmp.core.mailbox.MailboxMenu;
import com.fracturedsmp.core.module.AbstractModule;
import com.fracturedsmp.core.module.ModuleInfo;
import com.fracturedsmp.core.permission.PermissionNodes;
import com.fracturedsmp.util.Money;
import com.fracturedsmp.util.Text;
import java.util.List;
import java.util.Map;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/** Auction house commands, browser and expiry sweep. */
public final class AuctionHouseModule extends AbstractModule {
  private final AuctionService auction;

  public AuctionHouseModule(FracturedSMPPlugin plugin) {
    super(
        plugin,
        new ModuleInfo("auctionhouse", "Auction House", "Player listings and purchases", true));
    this.auction = new AuctionService(plugin, plugin.storage());
  }

  @Override
  protected void onEnable() {
    command(
        CommandSpec.builder("ah")
            .permission(PermissionNodes.AUCTION_USE)
            .usage("ah [sell <price>|search [query]|active|sold|expired|collect|cancel <id>]")
            .fallbackToRoot()
            .completer(this::complete)
            .root(
                context -> {
                  Player player = context.playerOrFail();
                  if (context.argCount() == 0) {
                    new AuctionBrowseMenu(plugin, auction, null).open(player);
                    return;
                  }
                  String first = context.arg(0).toLowerCase();
                  if (first.equals("active")
                      || first.equals("selling")
                      || first.equals("sold")
                      || first.equals("expired")
                      || first.equals("cancelled")) {
                    String status =
                        first.equals("active") || first.equals("selling")
                            ? "ACTIVE"
                            : first.equals("sold")
                                ? "SOLD"
                                : first.equals("expired") ? "EXPIRED" : "CANCELLED";
                    new AuctionBrowseMenu(plugin, auction, player.getUniqueId(), status, null)
                        .open(player);
                    return;
                  }
                  String query = Text.sanitizePlain(context.joinArgs(0), 32);
                  new AuctionBrowseMenu(plugin, auction, query).open(player);
                })
            .subcommand(
                SubCommand.builder("sell")
                    .usage("ah sell <price>")
                    .action(this::sell)
                    .completer((sender, args) -> List.of("100", "1000", "10000"))
                    .build())
            .subcommand(
                SubCommand.builder("search")
                    .usage("ah search [query]")
                    .action(this::search)
                    .build())
            .subcommand(
                SubCommand.builder("active")
                    .usage("ah active")
                    .action(
                        context ->
                            new AuctionBrowseMenu(
                                    plugin, auction, context.player().getUniqueId(), "ACTIVE", null)
                                .open(context.player()))
                    .build())
            .subcommand(
                SubCommand.builder("sold")
                    .usage("ah sold")
                    .action(
                        context ->
                            new AuctionBrowseMenu(
                                    plugin, auction, context.player().getUniqueId(), "SOLD", null)
                                .open(context.player()))
                    .build())
            .subcommand(
                SubCommand.builder("expired")
                    .usage("ah expired")
                    .action(
                        context ->
                            new AuctionBrowseMenu(
                                    plugin,
                                    auction,
                                    context.player().getUniqueId(),
                                    "EXPIRED",
                                    null)
                                .open(context.player()))
                    .build())
            .subcommand(
                SubCommand.builder("collect")
                    .usage("ah collect")
                    .action(context -> new MailboxMenu(plugin).open(context.player()))
                    .build())
            .subcommand(
                SubCommand.builder("cancel")
                    .usage("ah cancel <listing-id>")
                    .action(this::cancel)
                    .build())
            .build());
    schedule(
        () ->
            auction
                .expireDue()
                .exceptionally(
                    error -> {
                      plugin
                          .getLogger()
                          .warning("Auction expiry sweep failed: " + error.getMessage());
                      return 0;
                    }),
        20L * 30L,
        20L * Math.max(30, plugin.config().getInt("auction.expiry-check-seconds", 60)));
  }

  private boolean allowAuction(Player player) {
    if (plugin.permissions().isStaff(player) && plugin.config().staffRateLimitBypass()) {
      return true;
    }
    return plugin
        .rateLimiter()
        .tryAcquire(
            "auction:" + player.getUniqueId(),
            plugin.config().getInt("security.rate-limit.auction.limit", 6),
            Math.max(1, plugin.config().getLong("security.rate-limit.auction.window-seconds", 10))
                * 1000L);
  }

  private List<String> complete(org.bukkit.command.CommandSender sender, List<String> args) {
    if (args.size() == 1) {
      List<String> values =
          List.of("sell", "search", "active", "sold", "expired", "collect", "cancel");
      String prefix = args.get(0).toLowerCase(java.util.Locale.ROOT);
      List<String> matches = new java.util.ArrayList<>();
      for (String value : values) {
        if (value.startsWith(prefix)) {
          matches.add(value);
        }
      }
      return matches;
    }
    if (args.size() == 2 && args.get(0).equalsIgnoreCase("sell")) {
      return List.of("100", "1000", "10000");
    }
    return List.of();
  }

  private void sell(CommandContext context) {
    context.requireArgs(1);
    Player player = context.playerOrFail();
    if (!allowAuction(player)) {
      context.send("command.rate-limited");
      return;
    }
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
    if (price < auction.minimumPriceCents() || price > auction.maximumPriceCents()) {
      context.send(
          "auction.invalid-price",
          "min",
          plugin.config().formatMoney(auction.minimumPriceCents()),
          "max",
          plugin.config().formatMoney(auction.maximumPriceCents()));
      return;
    }
    ItemStack listed = held.clone();
    plugin
        .confirmations()
        .confirm(
            player,
            listed,
            () -> doSell(player, listed, price),
            com.fracturedsmp.core.config.SoundProfile.Event.PURCHASE);
  }

  private void doSell(Player player, ItemStack listed, long price) {
    ItemStack held = player.getInventory().getItemInMainHand();
    if (held == null
        || held.getType() != listed.getType()
        || held.getAmount() < listed.getAmount()) {
      plugin.messages().send(player, "general.inventory-empty");
      return;
    }
    if (held.getAmount() > listed.getAmount()) {
      held.setAmount(held.getAmount() - listed.getAmount());
    } else {
      player.getInventory().setItemInMainHand(null);
    }
    auction
        .create(
            player.getUniqueId(),
            player.getName(),
            listed,
            price,
            Math.max(1, plugin.config().getInt("auction.duration-hours", 48)))
        .whenComplete(
            (result, error) ->
                plugin
                    .scheduler()
                    .sync(
                        () -> {
                          if (error != null) {
                            returnItem(player, listed);
                            plugin
                                .getLogger()
                                .warning("Auction creation failed: " + error.getMessage());
                            plugin.messages().send(player, "general.error");
                            return;
                          }
                          switch (result.status()) {
                            case SUCCESS -> {
                              plugin
                                  .messages()
                                  .send(
                                      player,
                                      "auction.listed",
                                      "item",
                                      com.fracturedsmp.core.ui.GuiItems.plainItemName(listed),
                                      "price",
                                      plugin.config().formatMoney(price),
                                      "fee",
                                      plugin.config().formatMoney(result.fee()));
                              plugin
                                  .feedback()
                                  .sound(
                                      player,
                                      com.fracturedsmp.core.config.SoundProfile.Event.PURCHASE);
                              plugin
                                  .audit()
                                  .record(
                                      player, "auction_list", result.listingId(), price + " cents");
                            }
                            case LIMIT_REACHED -> {
                              returnItem(player, listed);
                              plugin
                                  .messages()
                                  .send(player, "auction.limit", "limit", auction.maxListings());
                            }
                            case INSUFFICIENT_FUNDS -> {
                              returnItem(player, listed);
                              plugin
                                  .messages()
                                  .send(
                                      player,
                                      "auction.listing-fee",
                                      "fee",
                                      plugin.config().formatMoney(result.fee()));
                            }
                            default -> {
                              returnItem(player, listed);
                              plugin.messages().send(player, "general.error");
                            }
                          }
                        }));
  }

  private void cancel(CommandContext context) {
    context.requireArgs(1);
    Player player = context.playerOrFail();
    if (!allowAuction(player)) {
      context.send("command.rate-limited");
      return;
    }
    String id = context.arg(0);
    auction
        .cancel(player.getUniqueId(), id)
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
                          if (result.status() != AuctionService.Status.SUCCESS) {
                            plugin.messages().send(player, "auction.not-found");
                            return;
                          }
                          if (result.mailboxItem() == null) {
                            plugin.messages().send(player, "general.error");
                            return;
                          }
                          plugin
                              .messages()
                              .send(
                                  player,
                                  "auction.cancelled",
                                  "item",
                                  result.itemName() == null ? "" : result.itemName());
                          plugin.mailbox().notifyPending(player);
                          plugin
                              .feedback()
                              .sound(
                                  player, com.fracturedsmp.core.config.SoundProfile.Event.SUCCESS);
                        }));
  }

  private void returnItem(Player player, ItemStack item) {
    if (!player.isOnline()) {
      plugin.mailbox().enqueue(player.getUniqueId(), item, "auction", "Listing failed");
      return;
    }
    Map<Integer, ItemStack> leftover = player.getInventory().addItem(item);
    for (ItemStack remaining : leftover.values()) {
      plugin.mailbox().enqueue(player.getUniqueId(), remaining, "auction", "Listing failed");
    }
  }

  private void search(CommandContext context) {
    Player player = context.playerOrFail();
    if (context.argCount() == 0) {
      plugin
          .chatInput()
          .prompt(
              player,
              "auction.search-prompt",
              plugin.config().getInt("security.sanitize.max-search-length", 32),
              query -> new AuctionBrowseMenu(plugin, auction, query).open(player));
      return;
    }
    String query = Text.sanitizePlain(context.joinArgs(0), 32);
    new AuctionBrowseMenu(plugin, auction, query).open(player);
  }

  public AuctionService service() {
    return auction;
  }
}
