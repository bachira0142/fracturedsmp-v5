package com.fracturedsmp.modules.orders;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.ui.GuiItems;
import com.fracturedsmp.core.ui.GuiLayout;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.core.ui.PaginatedMenu;
import com.fracturedsmp.util.InventoryUtil;
import com.fracturedsmp.util.TimeUtil;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.ItemStack;

/** Browse and fill escrowed buy orders. */
public final class OrdersMenu extends PaginatedMenu<OrdersService.Order> {
  private final GuiLayout layout;
  private final int searchSlot;
  private final int mineSlot;
  private final OrdersService orders;
  private final String search;
  private final UUID owner;
  private final String status;
  private final boolean ownerView;

  public OrdersMenu(FracturedSMPPlugin plugin, OrdersService orders) {
    this(plugin, orders, null, null, null);
  }

  public OrdersMenu(FracturedSMPPlugin plugin, OrdersService orders, String search) {
    this(plugin, orders, null, "ACTIVE", search);
  }

  public OrdersMenu(FracturedSMPPlugin plugin, OrdersService orders, UUID owner, String status) {
    this(plugin, orders, owner, status, null);
  }

  private OrdersMenu(
      FracturedSMPPlugin plugin, OrdersService orders, UUID owner, String status, String search) {
    super(plugin, new GuiLayout(plugin, "orders"), plugin.messages().get("orders.title"));
    this.layout = layout();
    this.searchSlot = layout.slot("search", 45);
    this.mineSlot = layout.slot("mine", 53);
    this.orders = orders;
    this.owner = owner;
    this.status = (status == null || status.isBlank()) ? "ACTIVE" : status;
    this.search = search;
    this.ownerView = owner != null;
  }

  @Override
  protected CompletableFuture<PageData<OrdersService.Order>> loadPage(Player player, int page) {
    int pageSize = CONTENT_SLOTS.length;
    CompletableFuture<OrdersService.Page> future;
    if (ownerView) {
      future = orders.browseByOwner(owner, status, page, pageSize);
    } else {
      future = orders.browse(search, page, pageSize);
    }
    return future.thenApply(result -> new PageData<>(result.entries(), result.totalPages()));
  }

  @Override
  protected ItemStack renderEntry(OrdersService.Order order) {
    ItemStack item = order.item();
    if (item == null) {
      return GuiItems.item(plugin, Material.BARRIER, "orders.unavailable");
    }
    item.setAmount(Math.max(1, Math.min(64, order.remaining())));
    return new com.fracturedsmp.util.ItemBuilder(item)
        .lore(
            plugin
                .messages()
                .getList(
                    "orders.entry-lore",
                    "owner",
                    order.ownerName(),
                    "price",
                    plugin.config().formatMoney(order.pricePerUnitCents()),
                    "remaining",
                    order.remaining(),
                    "expires",
                    TimeUtil.formatRemaining(order.expiresAt())))
        .build();
  }

  @Override
  protected ItemStack emptyItem(Player player) {
    return GuiItems.item(plugin, Material.PAPER, "orders.empty");
  }

  @Override
  protected void decoratePage(Player player) {
    setButton(
        searchSlot,
        layout.button(
            "search",
            Material.WRITABLE_BOOK,
            plugin.messages().get("orders.search-name"),
            plugin.messages().getList("orders.search-lore")));
    setButton(
        mineSlot,
        layout.button(
            "mine",
            Material.BOOK,
            plugin.messages().get("orders.mine-name"),
            plugin.messages().getList("orders.mine-lore")));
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
              "orders.search-prompt",
              plugin.config().getInt("security.sanitize.max-search-length", 32),
              query -> new OrdersMenu(plugin, orders, query).open(player));
      return;
    }
    if (slot == mineSlot && layout.isButtonEnabled("mine")) {
      new OrdersMenu(plugin, orders, player.getUniqueId(), "ACTIVE").open(player);
    }
  }

  @Override
  protected void onEntryClick(Player player, OrdersService.Order order) {
    if (ownerView) {
      if (!"ACTIVE".equalsIgnoreCase(status)) {
        plugin.feedback().error(player, "orders.not-found");
        return;
      }
      plugin.confirmations().confirm(player, renderEntry(order), () -> cancelOrder(player, order));
      return;
    }
    ItemStack template = order.item();
    if (template == null) {
      plugin.feedback().error(player, "orders.not-found");
      return;
    }
    template.setAmount(1);
    int available = InventoryUtil.countSimilar(player.getInventory(), template);
    int units = Math.min(Math.min(64, order.remaining()), available);
    if (units <= 0) {
      plugin.feedback().error(player, "orders.no-items");
      return;
    }
    ItemStack display = template.clone();
    display.setAmount(units);
    plugin
        .confirmations()
        .confirm(player, display, () -> fillOrder(player, order, template, units));
  }

  private void fillOrder(Player player, OrdersService.Order order, ItemStack template, int units) {
    int removed = InventoryUtil.removeSimilar(player.getInventory(), template, units);
    if (removed <= 0) {
      plugin.feedback().error(player, "orders.no-items");
      return;
    }
    orders
        .fill(player.getUniqueId(), order.id(), removed)
        .whenComplete(
            (result, error) ->
                plugin
                    .scheduler()
                    .sync(
                        () -> {
                          if (error != null || result == null) {
                            restore(player, template, removed);
                            if (player.isOnline()) {
                              plugin.feedback().error(player, "general.error");
                            }
                            return;
                          }
                          if (result.status() != OrdersService.Status.SUCCESS) {
                            restore(player, template, removed);
                            if (player.isOnline()) {
                              plugin
                                  .feedback()
                                  .error(
                                      player,
                                      result.status() == OrdersService.Status.OWN_ORDER
                                          ? "orders.own-order"
                                          : "orders.not-found");
                              if (isViewing(player)) {
                                refresh(player);
                              }
                            }
                            return;
                          }
                          int unused = removed - result.units();
                          if (unused > 0) {
                            restore(player, template, unused);
                          }
                          if (player.isOnline()) {
                            plugin
                                .feedback()
                                .purchase(
                                    player,
                                    "orders.filled",
                                    "amount",
                                    result.units(),
                                    "item",
                                    order.itemName(),
                                    "price",
                                    plugin
                                        .config()
                                        .formatMoney(result.units() * order.pricePerUnitCents()));
                          }
                          Player owner = org.bukkit.Bukkit.getPlayer(order.ownerUuid());
                          if (owner != null) {
                            plugin
                                .messages()
                                .send(
                                    owner,
                                    "orders.owner-filled",
                                    "item",
                                    order.itemName(),
                                    "amount",
                                    result.units());
                            plugin.mailbox().notifyPending(owner);
                          }
                          if (player.isOnline()) {
                            refresh(player);
                          }
                        }));
  }

  private void cancelOrder(Player player, OrdersService.Order order) {
    orders
        .cancel(player.getUniqueId(), order.id())
        .whenComplete(
            (result, error) ->
                plugin
                    .scheduler()
                    .sync(
                        () -> {
                          if (error != null || result == null) {
                            if (player.isOnline()) {
                              plugin.feedback().error(player, "general.error");
                            }
                            return;
                          }
                          if (result.status() != OrdersService.Status.SUCCESS) {
                            if (player.isOnline()) {
                              plugin.feedback().error(player, "orders.not-found");
                            }
                            return;
                          }
                          if (result.change() != null) {
                            plugin
                                .economy()
                                .applyChange(
                                    com.fracturedsmp.storage.LedgerService.Currency.MONEY,
                                    result.change());
                            plugin
                                .economy()
                                .publishChange(
                                    com.fracturedsmp.storage.LedgerService.Currency.MONEY,
                                    result.change(),
                                    "order_refund",
                                    player.getUniqueId(),
                                    null,
                                    true);
                          }
                          if (player.isOnline()) {
                            plugin
                                .feedback()
                                .success(
                                    player,
                                    "orders.cancelled",
                                    "refund",
                                    plugin.config().formatMoney(result.refund()));
                            if (isViewing(player)) {
                              refresh(player);
                            }
                          }
                        }));
  }

  private void restore(Player player, ItemStack template, int amount) {
    int remaining = amount;
    int max = Math.max(1, template.getMaxStackSize());
    boolean online = player.isOnline();
    while (remaining > 0) {
      int stack = Math.min(max, remaining);
      ItemStack item = template.clone();
      item.setAmount(stack);
      if (!online) {
        plugin.mailbox().enqueue(player.getUniqueId(), item, "order", "Order fill restore");
      } else {
        Map<Integer, ItemStack> leftover = player.getInventory().addItem(item);
        for (ItemStack overflow : leftover.values()) {
          plugin.mailbox().enqueue(player.getUniqueId(), overflow, "order", "Order fill restore");
        }
      }
      remaining -= stack;
    }
  }
}
