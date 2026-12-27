package com.fracturedsmp.core.ui;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.config.SoundProfile;
import com.fracturedsmp.util.ItemBuilder;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;

/** Shared yes/no confirmation menu driven by GUI/confirm.yml. */
public final class ConfirmMenu extends Menu {
  private final ItemStack display;
  private final Runnable onConfirm;
  private final Runnable onCancel;
  private final GuiLayout layout;
  private final int confirmSlot;
  private final int cancelSlot;
  private final int itemSlot;
  private boolean resolved;
  private boolean ready;

  public ConfirmMenu(
      FracturedSMPPlugin plugin,
      String titleKey,
      ItemStack display,
      Runnable onConfirm,
      Runnable onCancel) {
    super(
        plugin,
        new GuiLayout(plugin, "confirm").title("&cConfirm"),
        new GuiLayout(plugin, "confirm").size(27));
    this.display = display;
    this.onConfirm = onConfirm;
    this.onCancel = onCancel;
    this.layout = new GuiLayout(plugin, "confirm");
    GuiTheme.frame(this);
    ItemStack accent =
        new ItemBuilder(layout.filler(GuiTheme.ACCENT)).name(Component.empty()).build();
    for (int slot = 10; slot < 17; slot++) {
      set(slot, accent.clone());
    }
    this.itemSlot = layout.slot("item", 13);
    this.confirmSlot = layout.slot("confirm", 11);
    this.cancelSlot = layout.slot("cancel", 15);
    set(itemSlot, display);
    set(confirmSlot, layout.button("confirm", GuiTheme.CONFIRM, "Confirm"));
    set(cancelSlot, layout.button("cancel", GuiTheme.CANCEL, "Cancel"));
    ready = true;
  }

  @Override
  public void open(Player player) {
    resolved = false;
    ready = true;
    super.open(player);
  }

  @Override
  public void handleClick(Player player, int slot, ClickType clickType, InventoryClickEvent event) {
    if (!ready) {
      return;
    }
    if (slot == confirmSlot) {
      resolved = true;
      player.closeInventory();
      plugin.feedback().sound(player, SoundProfile.Event.PURCHASE);
      plugin.scheduler().syncLater(onConfirm, 1L);
      return;
    }
    if (slot == cancelSlot || slot == GuiTheme.backSlot(this) || slot == GuiTheme.closeSlot(this)) {
      resolved = true;
      player.closeInventory();
      plugin.feedback().sound(player, SoundProfile.Event.CLICK);
      if (onCancel != null) {
        plugin.scheduler().syncLater(onCancel, 1L);
      }
    }
  }

  @Override
  public void onClose(Player player) {
    if (!resolved) {
      resolved = true;
      if (onCancel != null) {
        plugin.scheduler().syncLater(onCancel, 1L);
      }
    }
  }
}
