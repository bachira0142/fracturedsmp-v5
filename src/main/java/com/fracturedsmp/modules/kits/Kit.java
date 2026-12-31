package com.fracturedsmp.modules.kits;

import java.util.List;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

/** Immutable kit definition read from kits.yml. */
public record Kit(
    String id,
    String display,
    Material icon,
    long cooldownMillis,
    long costCents,
    String permission,
    boolean oneTime,
    List<ItemStack> items) {
  public Kit {
    items = items.stream().map(ItemStack::clone).toList();
  }

  public List<ItemStack> clonedItems() {
    return items.stream().map(ItemStack::clone).toList();
  }
}
