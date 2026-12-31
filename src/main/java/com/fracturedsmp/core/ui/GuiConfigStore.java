package com.fracturedsmp.core.ui;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.config.YamlConfigFiles;
import java.io.File;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

/**
 * Loads editable GUI definition files from plugins/FracturedSMP/GUI. Every file is validated
 * strictly, backfilled with missing bundled defaults, schema-migrated and backed up into
 * backups/GUI before writing. Invalid files are left untouched and the last valid (or bundled
 * default) layout is used.
 */
public final class GuiConfigStore {
  private static final List<String> GUI_NAMES =
      List.of(
          "homes",
          "auction",
          "orders",
          "kits",
          "warps",
          "settings",
          "mailbox",
          "sell",
          "confirm",
          "freeze",
          "serverstatus",
          "staff",
          "clanselection",
          "clanteleport",
          "clanwars",
          "clan",
          "menu",
          "shop");

  private final FracturedSMPPlugin plugin;
  private final File folder;
  private final Map<String, YamlConfiguration> files = new LinkedHashMap<>();
  private final Map<String, String> problems = new LinkedHashMap<>();

  public GuiConfigStore(FracturedSMPPlugin plugin) {
    this.plugin = plugin;
    folder = new File(plugin.getDataFolder(), "GUI");
    if (!folder.exists() && !folder.mkdirs()) {
      plugin.getLogger().warning("Could not create GUI config folder " + folder);
    }
    for (String name : GUI_NAMES) {
      load(name, new File(folder, name + ".yml"), true);
    }
  }

  private void load(String name, File file, boolean createMissing) {
    if (!file.exists() && createMissing) {
      try {
        plugin.saveResource("GUI/" + name + ".yml", false);
      } catch (RuntimeException exception) {
        plugin
            .getLogger()
            .warning("Could not save default GUI file " + name + ".yml: " + exception.getMessage());
      }
    }
    YamlConfiguration bundled = bundled(name);
    YamlConfiguration loaded = null;
    if (file.exists()) {
      try {
        loaded = YamlConfigFiles.loadStrict(file.toPath());
      } catch (Exception exception) {
        String problem = "Invalid GUI file " + name + ".yml: " + exception.getMessage();
        problems.put(name, problem);
        plugin
            .getLogger()
            .warning(
                problem + "; file left unchanged, using last valid/default layout for this menu.");
      }
    }
    if (loaded != null) {
      problems.remove(name);
      boolean changed = false;
      int version = YamlConfigFiles.schemaVersion(loaded);
      if (version > YamlConfigFiles.CURRENT_SCHEMA_VERSION) {
        plugin
            .getLogger()
            .warning(
                "GUI file "
                    + name
                    + ".yml has newer config-version "
                    + version
                    + " (plugin supports "
                    + YamlConfigFiles.CURRENT_SCHEMA_VERSION
                    + "); file left unchanged.");
        validate(name, loaded);
        files.put(name, loaded);
        return;
      }
      changed |=
          YamlConfigFiles.migrateSchema(loaded, YamlConfigFiles.CURRENT_SCHEMA_VERSION, null);
      validate(name, loaded);
      if (changed) {
        if (YamlConfigFiles.writeAtomically(file.toPath(), loaded, plugin.getLogger())) {
          plugin
              .getLogger()
              .info(
                  "Updated GUI/"
                      + name
                      + ".yml with current defaults (version "
                      + YamlConfigFiles.schemaVersion(loaded)
                      + ")");
        }
      }
      files.put(name, loaded);
      return;
    }
    if (files.containsKey(name)) {
      // Keep the previous valid layout on reload after an invalid edit.
      return;
    }
    YamlConfiguration fallback = new YamlConfiguration();
    if (bundled != null) {
      YamlConfigFiles.migrateSchema(bundled, YamlConfigFiles.CURRENT_SCHEMA_VERSION, null);
      fallback = bundled;
    }
    validate(name, fallback);
    files.put(name, fallback);
  }

  private YamlConfiguration bundled(String name) {
    try (InputStream stream = plugin.getResource("GUI/" + name + ".yml")) {
      if (stream == null) {
        return null;
      }
      return YamlConfigFiles.loadDefaults(stream);
    } catch (Exception exception) {
      plugin
          .getLogger()
          .warning("Could not read bundled GUI/" + name + ".yml: " + exception.getMessage());
      return null;
    }
  }

  private void validate(String name, YamlConfiguration yaml) {
    List<String> issues = new ArrayList<>();
    if (yaml.contains("title") && !yaml.isString("title")) {
      issues.add("title must be a string");
    }
    if (yaml.contains("size")) {
      int size = yaml.getInt("size", -1);
      if (!yaml.isInt("size") || size < 9 || size > 54 || size % 9 != 0) {
        issues.add("size must be a multiple of 9 between 9 and 54");
      }
    }
    if (yaml.contains("filler") && !validMaterial(yaml.getString("filler"))) {
      issues.add("filler '" + yaml.getString("filler") + "' is not a valid material");
    }
    ConfigurationSection buttons = yaml.getConfigurationSection("buttons");
    if (buttons != null) {
      int size = yaml.getInt("size", 54);
      for (String button : buttons.getKeys(false)) {
        ConfigurationSection section = buttons.getConfigurationSection(button);
        if (section == null) {
          continue;
        }
        if (section.contains("slot")) {
          int slot = section.getInt("slot", Integer.MIN_VALUE);
          if (!section.isInt("slot") || !validSlot(slot, size)) {
            issues.add("buttons." + button + ".slot " + slot + " is outside the menu");
          }
        }
        if (section.contains("material") && !validMaterial(section.getString("material"))) {
          issues.add(
              "buttons."
                  + button
                  + ".material '"
                  + section.getString("material")
                  + "' is not a valid material");
        }
        if (section.contains("enabled") && !section.isBoolean("enabled")) {
          issues.add("buttons." + button + ".enabled must be true or false");
        }
      }
    }
    if (yaml.contains("frame") && !validMaterial(yaml.getString("frame"))) {
      issues.add("frame '" + yaml.getString("frame") + "' is not a valid material");
    }
    ConfigurationSection navigation = yaml.getConfigurationSection("navigation");
    if (navigation != null) {
      int size = yaml.getInt("size", 54);
      for (String button : navigation.getKeys(false)) {
        ConfigurationSection section = navigation.getConfigurationSection(button);
        if (section == null) {
          continue;
        }
        if (section.contains("slot")) {
          int slot = section.getInt("slot", Integer.MIN_VALUE);
          if (!section.isInt("slot") || !validSlot(slot, size)) {
            issues.add("navigation." + button + ".slot " + slot + " is outside the menu");
          }
        }
        if (section.contains("material") && !validMaterial(section.getString("material"))) {
          issues.add(
              "navigation."
                  + button
                  + ".material '"
                  + section.getString("material")
                  + "' is not a valid material");
        }
        if (section.contains("enabled") && !section.isBoolean("enabled")) {
          issues.add("navigation." + button + ".enabled must be true or false");
        }
      }
    }
    if (!issues.isEmpty()) {
      plugin
          .getLogger()
          .warning(
              "GUI/" + name + ".yml has invalid values (file kept): " + String.join("; ", issues));
    }
  }

  private boolean validSlot(int slot, int size) {
    int menuSize = Math.max(9, size);
    return (slot >= 0 && slot < menuSize) || (slot < 0 && slot >= -menuSize);
  }

  private boolean validMaterial(String raw) {
    if (raw == null || raw.isBlank()) {
      return false;
    }
    Material material = Material.matchMaterial(raw.trim().toUpperCase(Locale.ROOT));
    return material != null && material.isItem();
  }

  public YamlConfiguration get(String name) {
    return files.computeIfAbsent(name, ignored -> new YamlConfiguration());
  }

  public Optional<String> problem(String name) {
    return Optional.ofNullable(problems.get(name));
  }

  public void reload() {
    for (String name : GUI_NAMES) {
      load(name, new File(folder, name + ".yml"), false);
    }
  }

  public File folder() {
    return folder;
  }
}
