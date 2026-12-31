package com.fracturedsmp.modules.sell;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.ui.GuiItems;
import com.fracturedsmp.core.ui.GuiLayout;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.core.ui.Menu;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;

/** Sell GUI. Items go in the upper rows; nothing is sold until the Sell button is pressed. */
public final class SellMenu extends Menu {
  private final SellModule module;
  private boolean settled;
  private long shownCents;
  private int totalToken;

  public SellMenu(FracturedSMPPlugin plugin, SellModule module) {
    super(plugin, new GuiLayout(plugin, "sell").title("<gold>Sell Items</gold>"), sizeOf(plugin));
    this.module = module;
    useLayout(new GuiLayout(plugin, "sell"));
    renderControls();
  }

  private static int sizeOf(FracturedSMPPlugin plugin) {
    int configured = new GuiLayout(plugin, "sell").size(54);
    return configured < 18 ? 54 : configured;
  }

  @Override
  public boolean allowsItemMovement() {
    return true;
  }

  @Override
  public void handleClick(Player player, int slot, ClickType clickType, InventoryClickEvent event) {
    // Item-placement clicks are handled by SellModule's own listeners.
  }

  public boolean isSettled() {
    return settled;
  }

  public void markSettled() {
    settled = true;
  }

  /** Number of slots that hold items; the last row is for buttons. */
  public int sellAreaSize() {
    return size() - 9;
  }

  public boolean isSellArea(int rawSlot) {
    return !settled && rawSlot >= 0 && rawSlot < sellAreaSize();
  }

  public int cancelSlot() {
    return size() - 8;
  }

  public int sellSlot() {
    return size() - 2;
  }

  /** Redraws the live total from whatever is in the sell area, counting up when animated. */
  public void updateTotal() {
    long total = 0L;
    for (int slot = 0; slot < sellAreaSize(); slot++) {
      total += module.valueCents(getInventory().getItem(slot));
    }
    boolean animate =
        plugin.config().getBoolean("animations.enabled", true)
            && plugin.config().getBoolean("animations.sell-count-up", true);
    if (!animate || shownCents == total) {
      totalToken++;
      shownCents = total;
      renderTotal(total);
      return;
    }
    int token = ++totalToken;
    long from = shownCents;
    long to = total;
    long difference = to - from;
    int steps = 10;
    int[] step = {0};
    plugin
        .animations()
        .add(
            () -> {
              if (token != totalToken || settled) {
                return true;
              }
              step[0]++;
              long value =
                  step[0] >= steps
                      ? to
                      : from + Math.round(difference * (step[0] / (double) steps));
              shownCents = value;
              renderTotal(value);
              return step[0] >= steps;
            });
  }

  private void renderTotal(long cents) {
    set(
        size() - 5,
        GuiItems.item(
            plugin,
            Material.GOLD_INGOT,
            "gui.sell.total",
            "amount",
            plugin.config().formatMoney(cents)));
  }

  private void renderControls() {
    ItemStack pane =
        GuiTheme.border(layout() == null ? GuiTheme.BORDER : layout().frame(GuiTheme.BORDER));
    for (int slot = sellAreaSize(); slot < size(); slot++) {
      set(slot, pane.clone());
    }
    set(cancelSlot(), GuiItems.item(plugin, Material.BARRIER, "gui.sell.cancel"));
    set(sellSlot(), GuiItems.item(plugin, Material.LIME_DYE, "gui.sell.sell"));
    updateTotal();
  }
}
