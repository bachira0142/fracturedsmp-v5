package com.fracturedsmp.modules.sell;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.command.CommandContext;
import com.fracturedsmp.core.command.CommandSpec;
import com.fracturedsmp.core.config.SoundProfile;
import com.fracturedsmp.core.module.AbstractModule;
import com.fracturedsmp.core.module.ModuleInfo;
import com.fracturedsmp.core.permission.PermissionNodes;
import com.fracturedsmp.storage.LedgerService;
import com.fracturedsmp.util.Money;
import java.io.File;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.ItemStack;

/** Sell GUI: players place items in slots 0-44 and click Confirm or Cancel in the locked bar. */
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

  @EventHandler(priority = EventPriority.HIGHEST)
  public void onClick(InventoryClickEvent event) {
    if (!(event.getView().getTopInventory().getHolder() instanceof SellMenu menu)) {
      return;
    }
    if (!(event.getWhoClicked() instanceof Player player)) {
      event.setCancelled(true);
      return;
    }
    if (menu.isSettled()) {
      event.setCancelled(true);
      return;
    }
    int rawSlot = event.getRawSlot();

    // Prevent double-click collect-to-cursor from pulling locked control buttons.
    if (event.getAction() == InventoryAction.COLLECT_TO_CURSOR
        || event.getClick() == ClickType.DOUBLE_CLICK) {
      event.setCancelled(true);
      return;
    }

    // Bottom control row (45-53) is strictly locked: no taking, placing, number-key, or F swaps.
    if (SellMenu.isControlSlot(rawSlot)) {
      event.setCancelled(true);
      if (event.getClick() == ClickType.NUMBER_KEY
          || event.getClick() == ClickType.SWAP_OFFHAND) {
        return;
      }
      if (rawSlot == menu.sellSlot()) {
        confirmSell(player, menu);
      } else if (rawSlot == menu.closeSlot()) {
        cancelSell(player, menu, true);
      }
      return;
    }

    // Prevent shift-click from player inventory from spilling into the control bar.
    if (event.isShiftClick() && rawSlot >= SellMenu.MENU_SIZE) {
      ItemStack moving = event.getCurrentItem();
      if (!menu.canFitShiftClick(moving)) {
        event.setCancelled(true);
        return;
      }
    }

    plugin
        .scheduler()
        .syncLater(
            () -> {
              if (!menu.isSettled() && player.isOnline()) {
                menu.renderControls();
              }
            },
            1L);
  }

  @EventHandler(priority = EventPriority.HIGHEST)
  public void onDrag(InventoryDragEvent event) {
    if (!(event.getView().getTopInventory().getHolder() instanceof SellMenu menu)) {
      return;
    }
    if (menu.isSettled()) {
      event.setCancelled(true);
      return;
    }
    for (int rawSlot : event.getRawSlots()) {
      if (SellMenu.isControlSlot(rawSlot)) {
        event.setCancelled(true);
        return;
      }
    }
    if (event.getWhoClicked() instanceof Player player) {
      plugin
          .scheduler()
          .syncLater(
              () -> {
                if (!menu.isSettled() && player.isOnline()) {
                  menu.renderControls();
                }
              },
              1L);
    }
  }

  @EventHandler
  public void onClose(InventoryCloseEvent event) {
    if (!(event.getInventory().getHolder() instanceof SellMenu menu)) {
      return;
    }
    if (!(event.getPlayer() instanceof Player player)) {
      return;
    }
    if (menu.isSettled()) {
      return;
    }
    cancelSell(player, menu, false);
  }

  private void confirmSell(Player player, SellMenu menu) {
    if (menu.isSettled()) {
      return;
    }
    SellMenu.Tally tally = menu.tally();
    if (tally.sellable().isEmpty() || tally.totalCents() <= 0L) {
      plugin.messages().send(player, "sell.no-value");
      plugin.feedback().sound(player, SoundProfile.Event.ERROR);
      menu.renderControls();
      return;
    }
    menu.markSettled();
    menu.takeAllDeposited();
    player.closeInventory();

    returnItems(player, tally.unsellable());

    final long payout = tally.totalCents();
    final int count = tally.sellableCount();
    final List<ItemStack> refundCopies = tally.sellable();
    plugin
        .economy()
        .give(
            LedgerService.Currency.MONEY,
            player.getUniqueId(),
            payout,
            player.getUniqueId(),
            "sell")
        .thenAccept(
            outcome ->
                plugin
                    .scheduler()
                    .sync(
                        () -> {
                          if (!player.isOnline()) {
                            return;
                          }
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
                        }))
        .exceptionally(
            error -> {
              plugin
                  .scheduler()
                  .sync(
                      () -> {
                        for (ItemStack item : refundCopies) {
                          plugin
                              .mailbox()
                              .deliverOrMail(player, item, "sell_refund", "Sell payout failed");
                        }
                        if (player.isOnline()) {
                          plugin.messages().send(player, "sell.failed");
                          plugin.feedback().sound(player, SoundProfile.Event.ERROR);
                        }
                      });
              return null;
            });
  }

  private void cancelSell(Player player, SellMenu menu, boolean closeInventory) {
    if (menu.isSettled()) {
      return;
    }
    menu.markSettled();
    List<ItemStack> deposited = menu.takeAllDeposited();
    if (closeInventory) {
      player.closeInventory();
    }
    returnItems(player, deposited);
    plugin.feedback().sound(player, SoundProfile.Event.CLOSE);
    if (!deposited.isEmpty()) {
      plugin.messages().send(player, "general.cancelled");
    }
  }

  private void returnItems(Player player, List<ItemStack> items) {
    for (ItemStack item : items) {
      if (item == null || item.getType() == Material.AIR) {
        continue;
      }
      if (!player.isOnline()) {
        plugin.mailbox().enqueue(player.getUniqueId(), item, "sell_return", "Returned from /sell");
        continue;
      }
      Map<Integer, ItemStack> leftover = player.getInventory().addItem(item);
      for (ItemStack extra : leftover.values()) {
        player.getWorld().dropItemNaturally(player.getLocation(), extra);
      }
    }
  }

  public long priceCents(Material material) {
    if (material == null) {
      return 0L;
    }
    String key = material.name();
    Object raw = sellConfig.get("prices." + key);
    if (raw == null) {
      return 0L;
    }
    try {
      String text = String.valueOf(raw).trim();
      if (text.isEmpty()) {
        return 0L;
      }
      long cents = Money.parseCents(text);
      return Math.max(0L, cents);
    } catch (RuntimeException exception) {
      return 0L;
    }
  }

  private void loadConfig() {
    File file = new File(plugin.getDataFolder(), "sell.yml");
    if (!file.exists()) {
      try (InputStream in = plugin.getResource("sell.yml")) {
        if (in != null) {
          Files.copy(in, file.toPath());
        }
      } catch (Exception exception) {
        plugin.getLogger().warning("Could not create sell.yml: " + exception.getMessage());
      }
    }
    sellConfig = YamlConfiguration.loadConfiguration(file);
    if (sellConfig.getConfigurationSection("prices") == null) {
      sellConfig.createSection("prices");
    }
  }
}
