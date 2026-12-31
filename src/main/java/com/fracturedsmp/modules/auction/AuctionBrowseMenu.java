package com.fracturedsmp.modules.auction;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.ui.GuiItems;
import com.fracturedsmp.core.ui.GuiLayout;
import com.fracturedsmp.core.ui.GuiTheme;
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
  private final GuiLayout layout;
  private final int searchSlot;
  private final int mineSlot;
  private final int sortSlot;
  private final AuctionService auction;
  private final UUID seller;
  private final String status;
  private final String search;
  private AuctionService.Sort sort;

  public AuctionBrowseMenu(FracturedSMPPlugin plugin, AuctionService auction, String search) {
    this(plugin, auction, null, "ACTIVE", search, AuctionService.Sort.NEWEST);
  }

  public AuctionBrowseMenu(
      FracturedSMPPlugin plugin,
      AuctionService auction,
      UUID seller,
      String status,
      String search) {
    this(plugin, auction, seller, status, search, AuctionService.Sort.NEWEST);
  }

  public AuctionBrowseMenu(
      FracturedSMPPlugin plugin,
      AuctionService auction,
      UUID seller,
      String status,
      String search,
      AuctionService.Sort sort) {
    super(plugin, new GuiLayout(plugin, "auction"), titleFor(plugin, search, status));
    this.layout = layout();
    this.searchSlot = layout.slot("search", 45);
    this.mineSlot = layout.slot("mine", 53);
    this.sortSlot = layout.slot("sort", 50);
    this.auction = auction;
    this.seller = seller;
    this.status = status;
    this.search = search;
    this.sort = sort == null ? AuctionService.Sort.NEWEST : sort;
  }

  @Override
  protected CompletableFuture<PageData<AuctionService.Listing>> loadPage(Player player, int page) {
    int pageSize = CONTENT_SLOTS.length;
    CompletableFuture<AuctionService.Page> future;
    if (seller != null) {
      future = auction.browseBySeller(seller, status, page, pageSize);
    } else {
      future = auction.browse(search, page, pageSize, sort);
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
      plugin.feedback().error(player, "auction.not-found");
      return;
    }
    if (seller != null && "ACTIVE".equalsIgnoreCase(status)) {
      plugin
          .confirmations()
          .confirm(
              player,
              itemBuilder(plugin, listing).build(),
              () -> cancel(player, listing),
              com.fracturedsmp.core.config.SoundProfile.Event.CLICK);
      return;
    }
    plugin
        .confirmations()
        .confirm(
            player,
            itemBuilder(plugin, listing).build(),
            () -> buy(player, listing),
            com.fracturedsmp.core.config.SoundProfile.Event.PURCHASE);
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
                          if (!player.isOnline()) {
                            return;
                          }
                          if (error != null
                              || result == null
                              || result.status() != AuctionService.Status.SUCCESS) {
                            plugin.feedback().error(player, "general.error");
                            return;
                          }
                          plugin
                              .feedback()
                              .success(
                                  player,
                                  "auction.cancelled",
                                  "item",
                                  result.itemName() == null ? "" : result.itemName());
                          plugin.mailbox().notifyPending(player);
                          if (isViewing(player)) {
                            refresh(player);
                          }
                        }));
  }

  @Override
  protected ItemStack emptyItem(Player player) {
    return GuiItems.item(plugin, Material.PAPER, "auction.empty");
  }

  @Override
  protected void decoratePage(Player player) {
    setButton(
        searchSlot,
        layout.button(
            "search",
            Material.WRITABLE_BOOK,
            plugin.messages().get("auction.search-name"),
            plugin.messages().getList("auction.search-lore")));
    setButton(
        mineSlot,
        layout.button(
            "mine",
            Material.BOOK,
            plugin.messages().get("auction.mine-name"),
            plugin.messages().getList("auction.mine-lore")));
    setButton(
        sortSlot,
        layout.button(
            "sort",
            Material.HOPPER,
            plugin.messages().get("auction.sort-name", "sort", sortLabel()),
            plugin.messages().getList("auction.sort-lore", "sort", sortLabel())));
  }

  private String sortLabel() {
    return switch (sort) {
      case NEWEST -> plugin.messages().raw("auction.sort-newest");
      case PRICE_HIGH -> plugin.messages().raw("auction.sort-price-high");
      case PRICE_LOW -> plugin.messages().raw("auction.sort-price-low");
    };
  }

  private void setButton(int slot, ItemStack button) {
    set(slot, button == null ? GuiTheme.border(GuiTheme.borderMaterial(this)).clone() : button);
  }

  @Override
  protected void onCustomClick(Player player, int slot, ClickType clickType) {
    if (slot == searchSlot && layout.isButtonEnabled("search")) {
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
    if (slot == mineSlot && layout.isButtonEnabled("mine")) {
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
                          if (error != null || result == null) {
                            plugin
                                .getLogger()
                                .warning(
                                    "Auction purchase failed: "
                                        + (error == null ? "empty result" : error.getMessage()));
                            if (player.isOnline()) {
                              plugin.feedback().error(player, "general.error");
                            }
                            return;
                          }
                          switch (result.status()) {
                            case NOT_FOUND -> {
                              if (player.isOnline()) {
                                plugin.feedback().error(player, "auction.not-found");
                              }
                            }
                            case OWN_LISTING -> {
                              if (player.isOnline()) {
                                plugin.feedback().error(player, "auction.own-listing");
                              }
                            }
                            case INSUFFICIENT_FUNDS -> {
                              if (player.isOnline()) {
                                plugin
                                    .feedback()
                                    .error(
                                        player,
                                        "auction.not-enough",
                                        "price",
                                        plugin.config().formatMoney(listing.priceCents()));
                              }
                            }
                            case SUCCESS -> {
                              if (player.isOnline()) {
                                plugin
                                    .feedback()
                                    .purchase(
                                        player,
                                        "auction.bought",
                                        "item",
                                        listing.itemName(),
                                        "price",
                                        plugin.config().formatMoney(listing.priceCents()));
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
                                plugin.feedback().error(player, "general.error");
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
