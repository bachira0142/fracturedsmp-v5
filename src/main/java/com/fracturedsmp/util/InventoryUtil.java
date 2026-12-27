package com.fracturedsmp.util;

import java.util.Map;
import org.bukkit.Material;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

public final class InventoryUtil {
  private InventoryUtil() {}

  public static int countSimilar(Inventory inventory, ItemStack template) {
    int total = 0;
    for (ItemStack item : inventory.getStorageContents()) {
      if (item != null && item.isSimilar(template)) {
        total += item.getAmount();
      }
    }
    return total;
  }

  /** Removes up to {@code amount} matching items. Returns the number actually removed. */
  public static int removeSimilar(Inventory inventory, ItemStack template, int amount) {
    int remaining = Math.max(0, amount);
    ItemStack[] contents = inventory.getStorageContents();
    for (int index = 0; index < contents.length && remaining > 0; index++) {
      ItemStack item = contents[index];
      if (item == null || !item.isSimilar(template)) {
        continue;
      }
      int take = Math.min(remaining, item.getAmount());
      item.setAmount(item.getAmount() - take);
      remaining -= take;
      if (item.getAmount() <= 0) {
        contents[index] = null;
      }
    }
    inventory.setStorageContents(contents);
    return amount - remaining;
  }

  public static boolean hasSpace(Inventory inventory, ItemStack item) {
    if (inventory.firstEmpty() >= 0) {
      return true;
    }
    for (ItemStack existing : inventory.getStorageContents()) {
      if (existing != null
          && existing.isSimilar(item)
          && existing.getAmount() < existing.getMaxStackSize()) {
        return true;
      }
    }
    return false;
  }

  public static boolean hasSpaceForAll(Inventory inventory, Map<ItemStack, Integer> items) {
    int freeSlots = 0;
    for (ItemStack stack : inventory.getStorageContents()) {
      if (stack == null) {
        freeSlots++;
      }
    }
    int neededSlots = 0;
    for (Map.Entry<ItemStack, Integer> entry : items.entrySet()) {
      int max = Math.max(1, entry.getKey().getMaxStackSize());
      neededSlots += (int) Math.ceil(entry.getValue() / (double) max);
    }
    return freeSlots >= neededSlots;
  }

  public static boolean isAir(ItemStack item) {
    return item == null || item.getType().isAir();
  }

  public static boolean isGuiPlaceholder(ItemStack item) {
    if (isAir(item)) {
      return true;
    }
    Material type = item.getType();
    return type.name().endsWith("_STAINED_GLASS_PANE")
        || type == Material.BARRIER
        || type == Material.ARROW;
  }
}
