package com.fracturedsmp.modules.sell;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.command.CommandContext;
import com.fracturedsmp.core.command.CommandSpec;
import com.fracturedsmp.core.config.SoundProfile;
import com.fracturedsmp.core.event.QuestProgressEvent;
import com.fracturedsmp.core.module.AbstractModule;
import com.fracturedsmp.core.module.ModuleInfo;
import com.fracturedsmp.core.permission.PermissionNodes;
import com.fracturedsmp.economy.EconomyService;
import com.fracturedsmp.util.Money;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

/** Sell GUI: players place items in the interior slots and sell them for money. */
public final class SellModule extends AbstractModule implements Listener {
  private YamlConfiguration sellConfig = new YamlConfiguration();

  public SellModule(FracturedSMPPlugin plugin) {
    super(plugin, new ModuleInfo("sell", "Sell", "Sell items for money", true));
  }

  @Override
  protected void onEnable() {
    loadConfig();
    listen(this);
    command(
        CommandSpec.builder("sell")
            .permission(PermissionNodes.SELL_USE)
            .usage("sell")
            .root(this::openSell)
            .build());
  }

  @Override
  protected void onReload() {
    loadConfig();
  }

  private void openSell(CommandContext context) {
    Player player = context.playerOrFail();
    new SellMenu(plugin, this).open(player);
  }

  @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
  public void onClick(InventoryClickEvent event) {
    if (!(event.getView().getTopInventory().getHolder() instanceof SellMenu menu)) {
      return;
    }
    if (!(event.getWhoClicked() instanceof Player player)) {
      return;
    }
    int rawSlot = event.getRawSlot();
    int topSize = menu.getInventory().getSize();
    if (menu.isSettled()) {
      event.setCancelled(true);
      return;
    }
    if (rawSlot < 0) {
      // Clicking outside the inventory must never drop items held by the cursor.
      event.setCancelled(true);
      return;
    }
    if (rawSlot >= topSize) {
      // Player inventory clicks are allowed. Shift-click moves items into the sell area.
      if (isUnsafeTransfer(event.getClick()) || event.getClick() == ClickType.DOUBLE_CLICK) {
        event.setCancelled(true);
      }
      plugin.scheduler().sync(menu::updateTotal);
      return;
    }
    if (!menu.isSellArea(rawSlot)) {
      event.setCancelled(true);
      // Next tick: an inventory must not be closed from inside its own click event.
      if (rawSlot == menu.sellSlot()) {
        plugin.scheduler().sync(() -> sell(player, menu));
      } else if (rawSlot == menu.cancelSlot()) {
        plugin.scheduler().sync(player::closeInventory);
      }
      return;
    }
    plugin.scheduler().sync(menu::updateTotal);
    // Prevent swapping two filled slots inside the sell area.
    if (event.getCursor() != null
        && !event.getCursor().getType().isAir()
        && event.getCurrentItem() != null
        && !event.getCurrentItem().getType().isAir()) {
      event.setCancelled(true);
      return;
    }
    if (isUnsafeTransfer(event.getClick()) || event.getClick() == ClickType.DOUBLE_CLICK) {
      event.setCancelled(true);
    }
  }

  @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
  public void onDrag(InventoryDragEvent event) {
    if (!(event.getView().getTopInventory().getHolder() instanceof SellMenu menu)) {
      return;
    }
    if (menu.isSettled()) {
      event.setCancelled(true);
      return;
    }
    for (int rawSlot : event.getRawSlots()) {
      if (!menu.isSellArea(rawSlot)) {
        event.setCancelled(true);
        return;
      }
    }
    plugin.scheduler().sync(menu::updateTotal);
  }

  private boolean isUnsafeTransfer(ClickType clickType) {
    return switch (clickType) {
      case NUMBER_KEY, SWAP_OFFHAND, DROP, CONTROL_DROP, CREATIVE, UNKNOWN -> true;
      default -> false;
    };
  }

  /** Closing without pressing Sell hands everything back. */
  @EventHandler
  public void onClose(InventoryCloseEvent event) {
    if (event.getInventory().getHolder() instanceof SellMenu menu
        && event.getPlayer() instanceof Player player) {
      release(player, menu);
    }
  }

  @Override
  protected void onDisable() {
    // Called directly on shutdown, when close events no longer reach this listener.
    for (Player player : org.bukkit.Bukkit.getOnlinePlayers()) {
      if (player.getOpenInventory().getTopInventory().getHolder() instanceof SellMenu menu) {
        release(player, menu);
        player.closeInventory();
      }
    }
  }

  private void release(Player player, SellMenu menu) {
    if (menu.isSettled()) {
      return;
    }
    menu.markSettled();
    List<ItemStack> items = new ArrayList<>();
    for (int slot = 0; slot < menu.sellAreaSize(); slot++) {
      ItemStack item = menu.getInventory().getItem(slot);
      if (item != null && !item.getType().isAir()) {
        items.add(item.clone());
        menu.getInventory().setItem(slot, null);
      }
    }
    returnItems(player, items);
  }

  /** Sells priced, unmodified items and returns the rest. Sold items come back if payout fails. */
  private void sell(Player player, SellMenu menu) {
    if (menu.isSettled()) {
      return;
    }
    menu.markSettled();
    Inventory inventory = menu.getInventory();
    List<ItemStack> soldItems = new ArrayList<>();
    List<ItemStack> unsoldItems = new ArrayList<>();
    long totalCents = 0L;
    int soldCount = 0;
    for (int slot = 0; slot < menu.sellAreaSize(); slot++) {
      ItemStack item = inventory.getItem(slot);
      if (item == null || item.getType().isAir()) {
        continue;
      }
      ItemStack copy = item.clone();
      inventory.setItem(slot, null);
      long line = valueCents(copy);
      if (line <= 0) {
        unsoldItems.add(copy);
        continue;
      }
      soldItems.add(copy);
      totalCents += line;
      soldCount += copy.getAmount();
    }
    returnItems(player, unsoldItems);
    player.closeInventory();

    if (soldItems.isEmpty()) {
      if (!unsoldItems.isEmpty()) {
        plugin.messages().send(player, "sell.no-value");
      }
      return;
    }

    final long payout = totalCents;
    final int count = soldCount;
    plugin
        .economy()
        .give(
            com.fracturedsmp.storage.LedgerService.Currency.MONEY,
            player.getUniqueId(),
            payout,
            player.getUniqueId(),
            "sell")
        .thenAccept(
            outcome -> {
              if (outcome == null || outcome.status() != EconomyService.Status.SUCCESS) {
                restoreSold(player, soldItems);
              } else {
                plugin
                    .scheduler()
                    .sync(
                        () -> {
                          if (player.isOnline()) {
                            plugin
                                .messages()
                                .send(
                                    player,
                                    "sell.sold",
                                    "amount",
                                    plugin.config().formatMoney(payout),
                                    "count",
                                    String.valueOf(count));
                            plugin.feedback().sound(player, SoundProfile.Event.PURCHASE);
                            plugin
                                .eventBus()
                                .publish(new QuestProgressEvent(player.getUniqueId(), "sell"));
                          }
                        });
              }
            })
        .exceptionally(
            error -> {
              plugin.getLogger().warning("Sell payout failed: " + error.getMessage());
              restoreSold(player, soldItems);
              return null;
            });
  }

  private void restoreSold(Player player, List<ItemStack> soldItems) {
    if (!player.isOnline() || !plugin.isEnabled()) {
      for (ItemStack item : soldItems) {
        plugin.mailbox().enqueue(player.getUniqueId(), item, "sell", "Sell restore");
      }
      return;
    }
    plugin
        .scheduler()
        .sync(
            () -> {
              if (player.isOnline()) {
                returnItems(player, soldItems);
                plugin.messages().send(player, "sell.failed");
                plugin.feedback().sound(player, SoundProfile.Event.ERROR);
              } else {
                for (ItemStack item : soldItems) {
                  plugin.mailbox().enqueue(player.getUniqueId(), item, "sell", "Sell restore");
                }
              }
            });
  }

  private void returnItems(Player player, List<ItemStack> items) {
    if (items.isEmpty()) {
      return;
    }
    if (player.isDead()) {
      items.forEach(
          item -> plugin.mailbox().enqueue(player.getUniqueId(), item, "sell", "Sell return"));
      return;
    }
    for (ItemStack item : items) {
      if (item == null || item.getType().isAir()) {
        continue;
      }
      Map<Integer, ItemStack> leftover = player.getInventory().addItem(item.clone());
      for (ItemStack extra : leftover.values()) {
        plugin.mailbox().enqueue(player.getUniqueId(), extra, "sell", "Sell overflow");
      }
    }
  }

  /**
   * Value of a stack, or 0 if it cannot be sold. Only plain items sell: anything enchanted,
   * renamed, damaged or holding contents would otherwise go for the base price.
   */
  public long valueCents(ItemStack item) {
    if (item == null || item.getType().isAir() || !item.isSimilar(new ItemStack(item.getType()))) {
      return 0L;
    }
    return plainValue(priceCents(item.getType()), item.getAmount());
  }

  /** Value of plain items: unit price times amount; 0 for missing prices or overflow. */
  public static long plainValue(long unitPriceCents, int amount) {
    if (unitPriceCents <= 0L || amount <= 0) {
      return 0L;
    }
    try {
      return Math.multiplyExact(unitPriceCents, (long) amount);
    } catch (ArithmeticException overflow) {
      return 0L;
    }
  }

  public long priceCents(Material material) {
    if (material == null) {
      return 0L;
    }
    String key = material.name();
    return parsePriceCents(sellConfig.get("prices." + key));
  }

  /** Parses one sell price value into cents; invalid or negative values are 0. */
  public static long parsePriceCents(Object raw) {
    if (raw == null) {
      return 0L;
    }
    try {
      String text = String.valueOf(raw).trim();
      if (text.isEmpty()) {
        return 0L;
      }
      return Math.max(0L, Money.parseCents(text));
    } catch (RuntimeException exception) {
      return 0L;
    }
  }

  private void loadConfig() {
    YamlConfiguration loaded = plugin.config().splitConfig("sell.yml");
    if (loaded == null) {
      loaded = new YamlConfiguration();
    }
    sellConfig = loaded;
    if (sellConfig.getConfigurationSection("prices") == null) {
      sellConfig.createSection("prices");
    }
  }
}
