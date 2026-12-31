package com.fracturedsmp.core.ui;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.config.SoundProfile;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

public final class ConfirmationService {
  private final FracturedSMPPlugin plugin;

  public ConfirmationService(FracturedSMPPlugin plugin) {
    this.plugin = plugin;
  }

  public void confirm(Player player, ItemStack display, Runnable onConfirm) {
    confirm(player, display, onConfirm, null, SoundProfile.Event.SUCCESS);
  }

  public void confirm(
      Player player, ItemStack display, Runnable onConfirm, SoundProfile.Event confirmSound) {
    confirm(player, display, onConfirm, null, confirmSound);
  }

  public void confirm(Player player, ItemStack display, Runnable onConfirm, Runnable onCancel) {
    confirm(player, display, onConfirm, onCancel, SoundProfile.Event.SUCCESS);
  }

  public void confirm(
      Player player,
      ItemStack display,
      Runnable onConfirm,
      Runnable onCancel,
      SoundProfile.Event confirmSound) {
    new ConfirmMenu(plugin, "gui.confirm.title", display, onConfirm, onCancel, confirmSound)
        .open(player);
  }
}
