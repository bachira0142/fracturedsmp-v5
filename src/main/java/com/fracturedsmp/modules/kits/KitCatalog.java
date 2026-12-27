package com.fracturedsmp.modules.kits;

import com.fracturedsmp.FracturedSMPPlugin;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

/** Loads the kits section of config.yml into immutable definitions. */
public final class KitCatalog {
  private final FracturedSMPPlugin plugin;
  private Map<String, Kit> kits = Map.of();

  public KitCatalog(FracturedSMPPlugin plugin) {
    this.plugin = plugin;
    reload();
  }

  public void reload() {
    ConfigurationSection section = plugin.config().getSection("kits");
    if (section == null) {
      kits = Map.of();
      return;
    }
    Map<String, Kit> loaded = new LinkedHashMap<>();
    for (String id : section.getKeys(false)) {
      ConfigurationSection kitSection = section.getConfigurationSection(id);
      if (kitSection == null) {
        continue;
      }
      Material icon = Material.matchMaterial(kitSection.getString("icon", "CHEST"));
      if (icon == null || icon.isAir()) {
        icon = Material.CHEST;
      }
      long cooldownMillis =
          com.fracturedsmp.util.TimeUtil.parseDurationSeconds(
                  kitSection.getString("cooldown", "0"), 0L)
              * 1000L;
      long costCents;
      try {
        costCents = com.fracturedsmp.util.Money.parseCents(kitSection.getString("cost", "0"));
      } catch (RuntimeException exception) {
        plugin.getLogger().warning("Kit " + id + " has an invalid cost; using 0");
        costCents = 0;
      }
      List<ItemStack> items = new ArrayList<>();
      for (Map<?, ?> raw : kitSection.getMapList("items")) {
        ItemStack item = parseItem(id, raw);
        if (item != null) {
          items.add(item);
        }
      }
      if (items.isEmpty()) {
        plugin.getLogger().warning("Kit " + id + " has no valid items and was skipped");
        continue;
      }
      loaded.put(
          id.toLowerCase(Locale.ROOT),
          new Kit(
              id.toLowerCase(Locale.ROOT),
              kitSection.getString("display", id),
              icon,
              Math.max(0, cooldownMillis),
              Math.max(0, costCents),
              kitSection.getString("permission", "fractured.kits.use"),
              kitSection.getBoolean("one-time", false),
              items));
    }
    kits = Map.copyOf(loaded);
  }

  private ItemStack parseItem(String kit, Map<?, ?> raw) {
    Object materialRaw = raw.get("material");
    Material material =
        materialRaw == null ? null : Material.matchMaterial(String.valueOf(materialRaw));
    if (material == null || material.isAir()) {
      plugin.getLogger().warning("Kit " + kit + " has an invalid material: " + materialRaw);
      return null;
    }
    int amount = 1;
    Object amountRaw = raw.get("amount");
    if (amountRaw instanceof Number number) {
      amount = Math.max(1, Math.min(64, number.intValue()));
    }
    ItemStack item = new ItemStack(material, amount);
    ItemMeta meta = item.getItemMeta();
    if (meta == null) {
      return item;
    }
    Object nameRaw = raw.get("name");
    if (nameRaw != null) {
      meta.displayName(
          Component.empty()
              .decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false)
              .append(com.fracturedsmp.util.Text.parse(String.valueOf(nameRaw))));
    }
    Object loreRaw = raw.get("lore");
    if (loreRaw instanceof List<?> lines) {
      List<Component> lore = new ArrayList<>();
      for (Object line : lines) {
        lore.add(
            Component.empty()
                .decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false)
                .append(com.fracturedsmp.util.Text.parse(String.valueOf(line))));
      }
      meta.lore(lore);
    }
    Object enchantsRaw = raw.get("enchantments");
    if (enchantsRaw instanceof Map<?, ?> enchantments) {
      for (Map.Entry<?, ?> entry : enchantments.entrySet()) {
        String key = String.valueOf(entry.getKey()).toLowerCase(Locale.ROOT);
        int level = entry.getValue() instanceof Number number ? number.intValue() : 1;
        Enchantment enchantment =
            Registry.ENCHANTMENT.get(NamespacedKey.minecraft(key.replace(' ', '_')));
        if (enchantment == null) {
          plugin.getLogger().warning("Kit " + kit + " has an unknown enchantment: " + key);
          continue;
        }
        meta.addEnchant(enchantment, Math.max(1, level), true);
      }
    }
    item.setItemMeta(meta);
    return item;
  }

  public Map<String, Kit> kits() {
    return kits;
  }

  public Kit find(String id) {
    return kits.get(id.toLowerCase(Locale.ROOT));
  }
}
