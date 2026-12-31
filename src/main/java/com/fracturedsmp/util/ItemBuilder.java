package com.fracturedsmp.util;

import java.util.ArrayList;
import java.util.List;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

/** Fluent item builder used by every menu and message item. */
public final class ItemBuilder {
  private final ItemStack item;
  private final ItemMeta meta;

  public ItemBuilder(Material material) {
    this(material, 1);
  }

  public ItemBuilder(Material material, int amount) {
    this.item = new ItemStack(material, Math.max(1, amount));
    this.meta = item.getItemMeta();
  }

  public ItemBuilder(ItemStack existing) {
    this.item = existing.clone();
    this.meta = item.getItemMeta();
  }

  public ItemBuilder name(Component name) {
    if (meta != null) {
      meta.displayName(name);
    }
    return this;
  }

  public ItemBuilder lore(List<Component> lore) {
    if (meta != null) {
      meta.lore(lore == null ? List.of() : new ArrayList<>(lore));
    }
    return this;
  }

  public ItemBuilder lore(Component... lore) {
    return lore(List.of(lore));
  }

  public ItemBuilder amount(int amount) {
    item.setAmount(Math.max(1, Math.min(64, amount)));
    return this;
  }

  public ItemBuilder amountUncapped(int amount) {
    item.setAmount(Math.max(1, amount));
    return this;
  }

  public ItemBuilder glow(boolean glow) {
    if (glow && meta != null) {
      meta.addEnchant(Enchantment.UNBREAKING, 1, true);
      meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
    }
    return this;
  }

  public ItemBuilder hideAll() {
    if (meta != null) {
      meta.addItemFlags(ItemFlag.values());
    }
    return this;
  }

  public ItemBuilder modelData(int data) {
    if (meta != null) {
      meta.setCustomModelData(data);
    }
    return this;
  }

  public ItemStack build() {
    if (meta != null) {
      item.setItemMeta(meta);
    }
    return item;
  }
}
