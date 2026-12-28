package com.fracturedsmp.core.ui;

import com.fracturedsmp.FracturedSMPPlugin;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

public final class ConfirmationService {
  private final FracturedSMPPlugin plugin;

  public ConfirmationService(FracturedSMPPlugin plugin) {
    this.plugin = plugin;
  }

  public void confirm(Player player, ItemStack display, Runnable onConfirm) {
    confirm(player, display, onConfirm, null);
  }

  public void confirm(Player player, ItemStack display, Runnable onConfirm, Runnable onCancel) {
    new ConfirmMenu(plugin, "gui.confirm.title", display, onConfirm, onCancel).open(player);
  }
}
