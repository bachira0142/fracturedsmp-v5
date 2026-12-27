package com.fracturedsmp.core.ui;

import com.fracturedsmp.FracturedSMPPlugin;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.InventoryHolder;

/** Central menu listener. Cancels item movement and dispatches clicks to the owning Menu. */
public final class MenuManager implements Listener {
  private final FracturedSMPPlugin plugin;

  public MenuManager(FracturedSMPPlugin plugin) {
    this.plugin = plugin;
    plugin.getServer().getPluginManager().registerEvents(this, plugin);
  }

  @EventHandler(priority = EventPriority.HIGHEST)
  public void onClick(InventoryClickEvent event) {
    InventoryHolder holder = event.getView().getTopInventory().getHolder();
    if (!(holder instanceof Menu menu)) {
      return;
    }
    event.setCancelled(true);
    if (!(event.getWhoClicked() instanceof Player player)) {
      return;
    }
    plugin.feedback().sound(player, com.fracturedsmp.core.config.SoundProfile.Event.CLICK);
    if (event.getRawSlot() >= 0 && event.getRawSlot() < menu.size()) {
      try {
        menu.handleClick(player, event.getRawSlot(), event.getClick(), event);
      } catch (RuntimeException exception) {
        plugin
            .getLogger()
            .warning("Menu click failed in " + menu.getClass().getSimpleName() + ": " + exception);
        if (plugin.config().debug()) {
          exception.printStackTrace();
        }
      }
    }
  }

  @EventHandler(priority = EventPriority.HIGHEST)
  public void onDrag(InventoryDragEvent event) {
    InventoryHolder holder = event.getView().getTopInventory().getHolder();
    if (!(holder instanceof Menu menu)) {
      return;
    }
    for (int rawSlot : event.getRawSlots()) {
      if (rawSlot < menu.size()) {
        event.setCancelled(true);
        return;
      }
    }
  }

  @EventHandler
  public void onClose(InventoryCloseEvent event) {
    InventoryHolder holder = event.getView().getTopInventory().getHolder();
    if (!(holder instanceof Menu menu) || !(event.getPlayer() instanceof Player player)) {
      return;
    }
    plugin.feedback().sound(player, com.fracturedsmp.core.config.SoundProfile.Event.CLOSE);
    try {
      menu.onClose(player);
    } catch (RuntimeException exception) {
      plugin
          .getLogger()
          .warning("Menu close failed in " + menu.getClass().getSimpleName() + ": " + exception);
    }
  }
}
