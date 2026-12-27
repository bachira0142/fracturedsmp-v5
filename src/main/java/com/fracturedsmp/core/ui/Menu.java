package com.fracturedsmp.core.ui;

import com.fracturedsmp.FracturedSMPPlugin;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

/** Base class for all plugin menus. Menus never allow item movement. */
public abstract class Menu implements InventoryHolder {
  protected final FracturedSMPPlugin plugin;
  private final Inventory inventory;
  private final Component title;

  protected Menu(FracturedSMPPlugin plugin, Component title, int size) {
    if (size % 9 != 0 || size < 9 || size > 54) {
      throw new IllegalArgumentException("Invalid inventory size: " + size);
    }
    this.plugin = plugin;
    this.title = title;
    this.inventory = Bukkit.createInventory(this, size, title);
  }

  @Override
  public Inventory getInventory() {
    return inventory;
  }

  public Component title() {
    return title;
  }

  public int size() {
    return inventory.getSize();
  }

  public void open(Player player) {
    player.openInventory(inventory);
    plugin.feedback().sound(player, com.fracturedsmp.core.config.SoundProfile.Event.OPEN);
  }

  public boolean isViewing(Player player) {
    return player.getOpenInventory().getTopInventory().getHolder() == this;
  }

  public abstract void handleClick(
      Player player, int slot, ClickType clickType, InventoryClickEvent event);

  public void onClose(Player player) {}

  protected void set(int slot, org.bukkit.inventory.ItemStack item) {
    if (slot >= 0 && slot < inventory.getSize()) {
      inventory.setItem(slot, item);
    }
  }

  protected void fillEmpty(org.bukkit.inventory.ItemStack item) {
    for (int slot = 0; slot < inventory.getSize(); slot++) {
      if (inventory.getItem(slot) == null) {
        inventory.setItem(slot, item);
      }
    }
  }
}
