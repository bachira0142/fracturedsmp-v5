package com.fracturedsmp.core.ui;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.util.ItemBuilder;
import com.fracturedsmp.util.Text;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

public final class GuiItems {
  private GuiItems() {}

  public static ItemStack item(
      FracturedSMPPlugin plugin, Material material, String key, Object... placeholders) {
    List<Component> lore = plugin.messages().getList(key + ".lore", placeholders);
    return new ItemBuilder(material)
        .name(plugin.messages().get(key + ".name", placeholders))
        .lore(lore)
        .hideAll()
        .build();
  }

  public static ItemStack glowItem(
      FracturedSMPPlugin plugin, Material material, String key, Object... placeholders) {
    List<Component> lore = plugin.messages().getList(key + ".lore", placeholders);
    return new ItemBuilder(material)
        .name(plugin.messages().get(key + ".name", placeholders))
        .lore(lore)
        .hideAll()
        .glow(true)
        .build();
  }

  public static ItemStack item(
      FracturedSMPPlugin plugin,
      Material material,
      int amount,
      String key,
      Object... placeholders) {
    List<Component> lore = plugin.messages().getList(key + ".lore", placeholders);
    return new ItemBuilder(material, amount)
        .name(plugin.messages().get(key + ".name", placeholders))
        .lore(lore)
        .hideAll()
        .build();
  }

  public static ItemStack displayItem(
      FracturedSMPPlugin plugin, Material material, String key, Object... placeholders) {
    List<Component> lore = plugin.messages().getList(key + ".lore", placeholders);
    return new ItemBuilder(material)
        .name(plugin.messages().get(key + ".name", placeholders))
        .lore(lore)
        .build();
  }

  public static ItemStack playerHead(ItemStack base, org.bukkit.OfflinePlayer player) {
    ItemStack item = base.clone();
    item.setType(Material.PLAYER_HEAD);
    if (item.getItemMeta() instanceof org.bukkit.inventory.meta.SkullMeta skull) {
      skull.setOwningPlayer(player);
      item.setItemMeta(skull);
    }
    return item;
  }

  public static Component itemName(ItemStack item) {
    if (item == null) {
      return Component.empty();
    }
    ItemMeta meta = item.getItemMeta();
    if (meta != null && meta.hasDisplayName()) {
      return meta.displayName();
    }
    return Component.text(pretty(item.getType()));
  }

  public static String plainItemName(ItemStack item) {
    return Text.plain(itemName(item));
  }

  public static String pretty(Material material) {
    String[] words = material.name().toLowerCase(Locale.ROOT).split("_");
    StringBuilder result = new StringBuilder();
    for (String word : words) {
      if (!result.isEmpty()) {
        result.append(' ');
      }
      result.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
    }
    return result.toString();
  }

  public static List<Component> combinedLore(ItemStack item, List<Component> extra) {
    List<Component> lore = new ArrayList<>();
    ItemMeta meta = item == null ? null : item.getItemMeta();
    if (meta != null && meta.lore() != null) {
      lore.addAll(meta.lore());
    }
    lore.addAll(extra);
    return lore;
  }
}
