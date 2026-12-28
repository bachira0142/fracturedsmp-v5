package com.fracturedsmp.modules.auction;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.ui.GuiLayout;
import com.fracturedsmp.core.ui.PaginatedMenu;
import com.fracturedsmp.util.ItemBuilder;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.ItemStack;

/** Paginated auction browser with optional search, seller and status filters. */
public final class AuctionBrowseMenu extends PaginatedMenu<AuctionService.Listing> {
  private final int searchSlot;
  private final int mineSlot;
  private final AuctionService auction;
  private final UUID seller;
  private final String status;
  private final String search;

  public AuctionBrowseMenu(FracturedSMPPlugin plugin, AuctionService auction, String search) {
    this(plugin, auction, null, "ACTIVE", search);
  }

  public AuctionBrowseMenu(
      FracturedSMPPlugin plugin,
      AuctionService auction,
      UUID seller,
      String status,
      String search) {
    super(plugin, titleFor(plugin, search, status));
    GuiLayout layout = new GuiLayout(plugin, "auction");
    this.searchSlot = layout.slot("search", 46);
    this.mineSlot = layout.slot("mine", 47);
    this.auction = auction;
    this.seller = seller;
    this.status = status;
    this.search = search;
  }

  @Override
  protected CompletableFuture<PageData<AuctionService.Listing>> loadPage(Player player, int page) {
    int pageSize = CONTENT_SLOTS.length;
    CompletableFuture<AuctionService.Page> future;
    if (seller != null) {
      future = auction.browseBySeller(seller, status, page, pageSize);
    } else {
      future = auction.browse(search, page, pageSize);
    }
    return future.thenApply(result -> new PageData<>(result.entries(), result.totalPages()));
  }

  @Override
  protected ItemStack renderEntry(AuctionService.Listing listing) {
    ItemStack item = listing.item();
    if (item == null) {
      return new ItemBuilder(Material.BARRIER)
          .name(plugin.messages().get("auction.not-found"))
          .build();
    }
    return itemBuilder(plugin, listing).build();
  }

  @Override
  protected void onEntryClick(Player player, AuctionService.Listing listing) {
    ItemStack item = listing.item();
    if (item == null) {
      plugin.messages().send(player, "auction.not-found");
      return;
    }
    if (seller != null && "ACTIVE".equalsIgnoreCase(status)) {
      plugin
          .confirmations()
          .confirm(player, itemBuilder(plugin, listing).build(), () -> cancel(player, listing));
      return;
    }
    plugin
        .confirmations()
        .confirm(player, itemBuilder(plugin, listing).build(), () -> buy(player, listing));
  }

  private void cancel(Player player, AuctionService.Listing listing) {
    auction
        .cancel(player.getUniqueId(), listing.id())
        .whenComplete(
            (result, error) ->
                plugin
                    .scheduler()
                    .sync(
                        () -> {
                          if (error != null || result.status() != AuctionService.Status.SUCCESS) {
                            plugin.messages().send(player, "auction.not-found");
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
                          if (player.isOnline()) {
                            refresh(player);
                          }
                        }));
  }

  @Override
  protected void decoratePage(Player player) {
    GuiLayout layout = new GuiLayout(plugin, "auction");
    set(
        searchSlot,
        new com.fracturedsmp.util.ItemBuilder(
                layout.buttonMaterial("search", org.bukkit.Material.WRITABLE_BOOK))
            .name(plugin.messages().get("auction.search-name"))
            .lore(plugin.messages().getList("auction.search-lore"))
            .hideAll()
            .build());
    set(
        mineSlot,
        new com.fracturedsmp.util.ItemBuilder(
                layout.buttonMaterial("mine", org.bukkit.Material.BOOK))
            .name(plugin.messages().get("auction.mine-name"))
            .lore(plugin.messages().getList("auction.mine-lore"))
            .hideAll()
            .build());
  }

  @Override
  protected void onCustomClick(Player player, int slot, ClickType clickType) {
    if (slot == searchSlot) {
      plugin.feedback().sound(player, com.fracturedsmp.core.config.SoundProfile.Event.CLICK);
      player.closeInventory();
      plugin
          .chatInput()
          .prompt(
              player,
              "auction.search-prompt",
              plugin.config().getInt("security.sanitize.max-search-length", 32),
              query -> new AuctionBrowseMenu(plugin, auction, query).open(player));
      return;
    }
    if (slot == mineSlot) {
      plugin.feedback().sound(player, com.fracturedsmp.core.config.SoundProfile.Event.CLICK);
      new AuctionBrowseMenu(plugin, auction, player.getUniqueId(), "ACTIVE", null).open(player);
    }
  }

  @Override
  protected void onBack(Player player) {
    player.closeInventory();
  }

  private void buy(Player player, AuctionService.Listing listing) {
    auction
        .buy(player.getUniqueId(), player.getName(), listing.id())
        .whenComplete(
            (result, error) ->
                plugin
                    .scheduler()
                    .sync(
                        () -> {
                          if (error != null) {
                            plugin
                                .getLogger()
                                .warning("Auction purchase failed: " + error.getMessage());
                            if (player.isOnline()) {
                              plugin.messages().send(player, "general.error");
                            }
                            return;
                          }
                          switch (result.status()) {
                            case NOT_FOUND -> {
                              if (player.isOnline()) {
                                plugin.messages().send(player, "auction.not-found");
                              }
                            }
                            case OWN_LISTING -> {
                              if (player.isOnline()) {
                                plugin.messages().send(player, "auction.own-listing");
                              }
                            }
                            case INSUFFICIENT_FUNDS -> {
                              if (player.isOnline()) {
                                plugin
                                    .messages()
                                    .send(
                                        player,
                                        "auction.not-enough",
                                        "price",
                                        plugin.config().formatMoney(listing.priceCents()));
                              }
                            }
                            case SUCCESS -> {
                              if (player.isOnline()) {
                                plugin
                                    .messages()
                                    .send(
                                        player,
                                        "auction.bought",
                                        "item",
                                        listing.itemName(),
                                        "price",
                                        plugin.config().formatMoney(listing.priceCents()));
                                plugin
                                    .feedback()
                                    .sound(
                                        player,
                                        com.fracturedsmp.core.config.SoundProfile.Event.PURCHASE);
                                if (result.mailboxItem() != null) {
                                  plugin.mailbox().claimAndDeliver(player, result.mailboxItem());
                                }
                              }
                              var seller = org.bukkit.Bukkit.getPlayer(listing.sellerUuid());
                              if (seller != null) {
                                plugin
                                    .messages()
                                    .send(
                                        seller,
                                        "auction.sold",
                                        "item",
                                        listing.itemName(),
                                        "price",
                                        plugin.config().formatMoney(listing.priceCents()));
                                plugin
                                    .feedback()
                                    .sound(
                                        seller,
                                        com.fracturedsmp.core.config.SoundProfile.Event
                                            .NOTIFICATION);
                              }
                              if (player.isOnline()) {
                                refresh(player);
                              }
                            }
                            default -> {
                              if (player.isOnline()) {
                                plugin.messages().send(player, "general.error");
                              }
                            }
                          }
                        }));
  }

  static Component titleFor(FracturedSMPPlugin plugin, String search, String status) {
    Component title = plugin.messages().get("auction.title");
    if (status != null && !"ACTIVE".equalsIgnoreCase(status)) {
      title = title.append(Component.text(" · " + status.toLowerCase()));
    }
    if (search != null && !search.isBlank()) {
      return title.append(Component.text(" · " + search));
    }
    return title;
  }

  static ItemBuilder itemBuilder(FracturedSMPPlugin plugin, AuctionService.Listing listing) {
    var item = listing.item();
    if (item == null) {
      return new ItemBuilder(Material.BARRIER);
    }
    int qty = Math.max(1, item.getAmount());
    long perUnit = qty > 0 ? listing.priceCents() / qty : listing.priceCents();
    return new ItemBuilder(item)
        .lore(
            plugin
                .messages()
                .getList(
                    "auction.entry-lore",
                    "seller",
                    listing.sellerName(),
                    "price",
                    plugin.config().formatMoney(listing.priceCents()),
                    "expires",
                    com.fracturedsmp.util.TimeUtil.formatRemaining(listing.expiresAt())));
  }
}
