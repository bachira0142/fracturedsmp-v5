package com.fracturedsmp.core.ui;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.util.ItemBuilder;
import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;

/** Reads GUI layout values from GUI/*.yml files. */
public final class GuiLayout {
  private static final LegacyComponentSerializer LEGACY =
      LegacyComponentSerializer.legacyAmpersand();

  private final FracturedSMPPlugin plugin;
  private final String name;
  private final YamlConfiguration yaml;

  public GuiLayout(FracturedSMPPlugin plugin, String name) {
    this.plugin = plugin;
    this.name = name;
    this.yaml = plugin.guiConfig().get(name);
  }

  public Component title(String fallback) {
    return LEGACY.deserialize(yaml.getString("title", fallback));
  }

  public int size(int fallback) {
    int size = yaml.getInt("size", fallback);
    if (size % 9 != 0 || size < 9 || size > 54) {
      return fallback;
    }
    return size;
  }

  public Material filler(Material fallback) {
    return material("filler", fallback);
  }

  public ItemStack fillerItem(Material fallback) {
    return new ItemBuilder(filler(fallback))
        .name(net.kyori.adventure.text.Component.text(" "))
        .hideAll()
        .build();
  }

  public int slot(String button, int fallback) {
    return yaml.getInt("buttons." + button + ".slot", fallback);
  }

  public Material buttonMaterial(String button, Material fallback) {
    return material("buttons." + button + ".material", fallback);
  }

  public String buttonName(String button, String fallback) {
    return yaml.getString("buttons." + button + ".name", fallback);
  }

  public List<String> buttonLore(String button) {
    return yaml.getStringList("buttons." + button + ".lore");
  }

  public ItemStack button(String button, Material fallbackMaterial, String fallbackName) {
    Material material = buttonMaterial(button, fallbackMaterial);
    String name = buttonName(button, fallbackName);
    List<String> lore = buttonLore(button);
    ItemBuilder builder = new ItemBuilder(material).hideAll();
    if (name != null && !name.isBlank()) {
      builder.name(LEGACY.deserialize(name));
    } else {
      builder.name(Component.empty());
    }
    if (lore != null && !lore.isEmpty()) {
      java.util.ArrayList<Component> lines = new java.util.ArrayList<>();
      for (String line : lore) {
        lines.add(LEGACY.deserialize(line));
      }
      builder.lore(lines);
    }
    return builder.build();
  }

  public int rows(int fallback) {
    return size(fallback) / 9;
  }

  private Material material(String path, Material fallback) {
    String raw = yaml.getString(path, fallback == null ? "STONE" : fallback.name());
    if (raw == null || raw.isBlank()) {
      return fallback;
    }
    try {
      return Material.valueOf(raw.trim().toUpperCase(java.util.Locale.ROOT));
    } catch (IllegalArgumentException exception) {
      return fallback;
    }
  }
}
