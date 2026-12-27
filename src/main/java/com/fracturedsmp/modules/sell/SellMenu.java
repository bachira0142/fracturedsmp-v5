package com.fracturedsmp.modules.sell;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.ui.GuiLayout;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.util.ItemBuilder;
import com.fracturedsmp.util.Text;
import java.util.ArrayList;
import java.util.List;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

/**
 * 54-slot Sell GUI with a 45-slot item deposit area (0-44) and a locked bottom control bar (45-53)
 * driven by GUI/sell.yml. Confirming pays immediately with mailbox refund protection; closing
 * returns all deposited items safely.
 */
public final class SellMenu implements InventoryHolder {
  public static final int DEPOSIT_SIZE = 45;
  public static final int CONTROL_START = 45;
  public static final int MENU_SIZE = 54;

  public record Tally(
      List<ItemStack> sellable, List<ItemStack> unsellable, long totalCents, int sellableCount) {}

  private final FracturedSMPPlugin plugin;
  private final SellModule module;
  private final GuiLayout layout;
  private final Inventory inventory;
  private final int sellSlot;
  private final int summarySlot;
  private final int closeSlot;
  private boolean settled;

  public SellMenu(FracturedSMPPlugin plugin, SellModule module) {
    this.plugin = plugin;
    this.module = module;
    this.layout = new GuiLayout(plugin, "sell");
    this.inventory = Bukkit.createInventory(this, MENU_SIZE, layout.title("&6Sell Items"));
    this.sellSlot = clampControlSlot(layout.slot("sell", 48), 48);
    this.summarySlot = clampControlSlot(layout.slot("summary", 49), 49);
    this.closeSlot = clampControlSlot(layout.slot("close", 50), 50);
    renderControls();
  }

  private static int clampControlSlot(int slot, int fallback) {
    return (slot >= CONTROL_START && slot < MENU_SIZE) ? slot : fallback;
  }

  @Override
  public Inventory getInventory() {
    return inventory;
  }

  public boolean isSettled() {
    return settled;
  }

  public void markSettled() {
    settled = true;
  }

  public int sellSlot() {
    return sellSlot;
  }

  public int summarySlot() {
    return summarySlot;
  }

  public int closeSlot() {
    return closeSlot;
  }

  public static boolean isControlSlot(int rawSlot) {
    return rawSlot >= CONTROL_START && rawSlot < MENU_SIZE;
  }

  public static boolean isDepositSlot(int rawSlot) {
    return rawSlot >= 0 && rawSlot < DEPOSIT_SIZE;
  }

  public void open(Player player) {
    for (int slot = 0; slot < DEPOSIT_SIZE; slot++) {
      inventory.setItem(slot, null);
    }
    renderControls();
    player.openInventory(inventory);
    plugin.feedback().sound(player, com.fracturedsmp.core.config.SoundProfile.Event.OPEN);
  }

  public Tally tally() {
    List<ItemStack> sellable = new ArrayList<>();
    List<ItemStack> unsellable = new ArrayList<>();
    long totalCents = 0L;
    int sellableCount = 0;
    for (int slot = 0; slot < DEPOSIT_SIZE; slot++) {
      ItemStack item = inventory.getItem(slot);
      if (item == null || item.getType() == Material.AIR) {
        continue;
      }
      long price = module.priceCents(item.getType());
      if (price <= 0L) {
        unsellable.add(item.clone());
        continue;
      }
      try {
        long line = Math.multiplyExact(price, (long) item.getAmount());
        long nextTotal = Math.addExact(totalCents, line);
        totalCents = nextTotal;
        sellableCount += item.getAmount();
        sellable.add(item.clone());
      } catch (ArithmeticException overflow) {
        unsellable.add(item.clone());
      }
    }
    return new Tally(List.copyOf(sellable), List.copyOf(unsellable), totalCents, sellableCount);
  }

  public List<ItemStack> takeAllDeposited() {
    List<ItemStack> items = new ArrayList<>();
    for (int slot = 0; slot < DEPOSIT_SIZE; slot++) {
      ItemStack item = inventory.getItem(slot);
      if (item != null && item.getType() != Material.AIR) {
        items.add(item.clone());
      }
      inventory.setItem(slot, null);
    }
    return items;
  }

  public boolean canFitShiftClick(ItemStack incoming) {
    if (incoming == null || incoming.getType() == Material.AIR) {
      return false;
    }
    int maxStack = incoming.getMaxStackSize();
    for (int slot = 0; slot < DEPOSIT_SIZE; slot++) {
      ItemStack existing = inventory.getItem(slot);
      if (existing == null || existing.getType() == Material.AIR) {
        return true;
      }
      if (existing.isSimilar(incoming) && existing.getAmount() < maxStack) {
        return true;
      }
    }
    return false;
  }

  public void renderControls() {
    Tally tally = tally();
    String totalFormatted = plugin.config().formatMoney(tally.totalCents());
    int unsellableStacks = tally.unsellable().size();

    ItemStack filler =
        new ItemBuilder(layout.filler(GuiTheme.BORDER))
            .name(Component.empty())
            .hideAll()
            .build();
    for (int slot = CONTROL_START; slot < MENU_SIZE; slot++) {
      inventory.setItem(slot, filler.clone());
    }

    List<Component> sellLore = new ArrayList<>();
    sellLore.add(Text.parse("<gray>Sellable items: <white>" + tally.sellableCount() + "</white>"));
    sellLore.add(Text.parse("<gray>Total payout: <green>" + totalFormatted + "</green>"));
    if (unsellableStacks > 0) {
      sellLore.add(Text.parse("<yellow>Unsellable items will be returned.</yellow>"));
    }
    sellLore.add(Component.empty());
    sellLore.add(
        Text.parse(
            tally.totalCents() > 0L
                ? "<green>Click to sell now!</green>"
                : "<gray>Place items above to sell.</gray>"));

    Material sellMat = layout.buttonMaterial("sell", Material.LIME_CONCRETE);
    inventory.setItem(
        sellSlot,
        new ItemBuilder(sellMat)
            .name(Text.parse("<green><bold>Confirm Sale</bold></green>"))
            .lore(sellLore)
            .glow(tally.totalCents() > 0L)
            .hideAll()
            .build());

    if (summarySlot != sellSlot && summarySlot != closeSlot) {
      List<Component> summaryLore =
          List.of(
              Text.parse("<gray>Drop items in the top 5 rows.</gray>"),
              Text.parse("<gray>Value: <gold>" + totalFormatted + "</gold>"),
              Text.parse("<gray>Sellable count: <white>" + tally.sellableCount() + "</white>"));
      Material summaryMat = layout.buttonMaterial("summary", Material.GOLD_INGOT);
      inventory.setItem(
          summarySlot,
          new ItemBuilder(summaryMat)
              .name(Text.parse("<gold><bold>Sale Summary</bold></gold>"))
              .lore(summaryLore)
              .hideAll()
              .build());
    }

    Material closeMat = layout.buttonMaterial("close", Material.RED_CONCRETE);
    inventory.setItem(
        closeSlot,
        new ItemBuilder(closeMat)
            .name(Text.parse("<red><bold>Cancel & Return</bold></red>"))
            .lore(List.of(Text.parse("<gray>Returns all items and closes.</gray>")))
            .hideAll()
            .build());
  }
}
