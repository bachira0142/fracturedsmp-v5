package com.fracturedsmp.core.ui;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.util.ItemBuilder;
import com.fracturedsmp.util.Text;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;

/** Reads GUI layout values from GUI/*.yml files. Supports MiniMessage and legacy '&' colours. */
public final class GuiLayout {
  private static final LegacyComponentSerializer LEGACY =
      LegacyComponentSerializer.legacyAmpersand();
  private static final LegacyComponentSerializer SECTION =
      LegacyComponentSerializer.legacySection();

  private final FracturedSMPPlugin plugin;
  private final String name;
  private final YamlConfiguration yaml;

  public GuiLayout(FracturedSMPPlugin plugin, String name) {
    this.plugin = plugin;
    this.name = name;
    this.yaml = plugin.guiConfig().get(name);
  }

  public String name() {
    return name;
  }

  public YamlConfiguration yaml() {
    return yaml;
  }

  public Component title(String fallback) {
    return parse(yaml.getString("title", fallback));
  }

  public Component title(Component fallback) {
    String configured = yaml.getString("title");
    return configured == null ? fallback : parse(configured);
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

  /** Frame/border material; defaults to the theme border when not configured. */
  public Material frame(Material fallback) {
    return material("frame", fallback);
  }

  public ItemStack fillerItem(Material fallback) {
    return GuiTheme.markDecorative(
        new ItemBuilder(filler(fallback)).name(Component.empty()).hideAll().build());
  }

  public boolean isButtonEnabled(String button) {
    return yaml.getBoolean("buttons." + button + ".enabled", true)
        && yaml.getBoolean("navigation." + button + ".enabled", true);
  }

  public int slot(String button, int fallback) {
    int slot = yaml.getInt("buttons." + button + ".slot", fallback);
    if (slot < 0) {
      slot = size(54) + slot;
    }
    if (slot < 0 || slot >= size(54)) {
      return fallback;
    }
    return slot;
  }

  public int navigationSlot(String button, int fallback) {
    String navPath = "navigation." + button + ".slot";
    if (yaml.contains(navPath)) {
      int slot = yaml.getInt(navPath, fallback);
      if (slot < 0) {
        slot = size(54) + slot;
      }
      if (slot >= 0 && slot < size(54)) {
        return slot;
      }
      return fallback;
    }
    if (yaml.contains("buttons." + button + ".slot")) {
      return slot(button, fallback);
    }
    return fallback;
  }

  public Material buttonMaterial(String button, Material fallback) {
    return material(buttonPath(button, "material"), fallback);
  }

  public String buttonName(String button, String fallback) {
    return yaml.getString(buttonPath(button, "name"), fallback);
  }

  public List<String> buttonLore(String button) {
    return yaml.getStringList(buttonPath(button, "lore"));
  }

  public ItemStack button(String button, Material fallbackMaterial, String fallbackName) {
    return button(button, fallbackMaterial, Text.parse(fallbackName), List.of());
  }

  /**
   * Builds a configured button item. When the YAML defines a name/lore it wins; otherwise the
   * provided localized component fallbacks are used. Returns null when the button is disabled.
   */
  public ItemStack button(
      String button,
      Material fallbackMaterial,
      Component fallbackName,
      List<Component> fallbackLore,
      Object... placeholders) {
    if (!isButtonEnabled(button)) {
      return null;
    }
    Material material = buttonMaterial(button, fallbackMaterial);
    String rawName = yaml.getString(buttonPath(button, "name"), null);
    List<String> rawLore = yaml.getStringList(buttonPath(button, "lore"));
    ItemBuilder builder = new ItemBuilder(material).hideAll();
    Component displayName =
        rawName == null ? fallbackName : parse(applyPlaceholders(rawName, placeholders));
    builder.name(displayName == null ? Component.empty() : displayName);
    List<Component> lore = new ArrayList<>();
    if (!rawLore.isEmpty()) {
      for (String line : rawLore) {
        lore.add(parse(applyPlaceholders(line, placeholders)));
      }
    } else if (fallbackLore != null) {
      lore.addAll(fallbackLore);
    }
    if (!lore.isEmpty()) {
      builder.lore(lore);
    }
    return builder.build();
  }

  public ItemStack navigationButton(
      String button,
      Material fallbackMaterial,
      Component fallbackName,
      List<Component> fallbackLore,
      Object... placeholders) {
    if (!isButtonEnabled(button)) {
      return null;
    }
    Material material = buttonMaterial(button, fallbackMaterial);
    String rawName = yaml.getString(buttonPath(button, "name"), null);
    List<String> rawLore = yaml.getStringList(buttonPath(button, "lore"));
    ItemBuilder builder = new ItemBuilder(material).hideAll();
    builder.name(rawName == null ? fallbackName : parse(applyPlaceholders(rawName, placeholders)));
    List<Component> lore = new ArrayList<>();
    if (!rawLore.isEmpty()) {
      for (String line : rawLore) {
        lore.add(parse(applyPlaceholders(line, placeholders)));
      }
    } else if (fallbackLore != null) {
      lore.addAll(fallbackLore);
    }
    if (!lore.isEmpty()) {
      builder.lore(lore);
    }
    return builder.build();
  }

  private static String applyPlaceholders(String line, Object... placeholders) {
    if (line == null || placeholders == null) {
      return line;
    }
    String result = line;
    for (int index = 0; index + 1 < placeholders.length; index += 2) {
      Object value = placeholders[index + 1];
      String replacement =
          value instanceof Component component
              ? Text.mini().serialize(component)
              : Text.escape(String.valueOf(value));
      result = result.replace("{" + placeholders[index] + "}", replacement);
    }
    return result;
  }

  public int rows(int fallback) {
    return size(fallback) / 9;
  }

  public static Component parse(String raw) {
    if (raw == null || raw.isEmpty()) {
      return Component.empty();
    }
    if (raw.indexOf('&') >= 0) {
      return LEGACY.deserialize(raw);
    }
    if (raw.indexOf('§') >= 0) {
      return SECTION.deserialize(raw);
    }
    return Text.parse(raw);
  }

  private String buttonPath(String button, String key) {
    String nav = "navigation." + button + "." + key;
    if (yaml.contains(nav)) {
      return nav;
    }
    return "buttons." + button + "." + key;
  }

  private Material material(String path, Material fallback) {
    String raw = yaml.getString(path, fallback == null ? "STONE" : fallback.name());
    if (raw == null || raw.isBlank()) {
      return fallback;
    }
    try {
      Material material = Material.matchMaterial(raw.trim().toUpperCase(Locale.ROOT));
      return material == null ? fallback : material;
    } catch (IllegalArgumentException exception) {
      return fallback;
    }
  }
}
