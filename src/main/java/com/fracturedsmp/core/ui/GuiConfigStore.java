package com.fracturedsmp.core.ui;

import com.fracturedsmp.FracturedSMPPlugin;
import java.io.File;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.bukkit.configuration.file.YamlConfiguration;

/** Loads editable GUI definition files from plugins/FracturedSMP/GUI. */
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
          "clan",
          "clanselection",
          "clanteleport",
          "clanwars");

  private final FracturedSMPPlugin plugin;
  private final File folder;
  private final Map<String, YamlConfiguration> files = new LinkedHashMap<>();

  public GuiConfigStore(FracturedSMPPlugin plugin) {
    this.plugin = plugin;
    folder = new File(plugin.getDataFolder(), "GUI");
    if (!folder.exists()) {
      folder.mkdirs();
    }
    for (String name : GUI_NAMES) {
      File file = new File(folder, name + ".yml");
      if (!file.exists()) {
        try {
          plugin.saveResource("GUI/" + name + ".yml", false);
        } catch (RuntimeException exception) {
          plugin
              .getLogger()
              .warning(
                  "Could not save default GUI file " + name + ".yml: " + exception.getMessage());
        }
      }
      load(name, file);
    }
  }

  private void load(String name, File file) {
    YamlConfiguration yaml = new YamlConfiguration();
    if (file.exists()) {
      try {
        yaml = YamlConfiguration.loadConfiguration(file);
      } catch (RuntimeException exception) {
        plugin
            .getLogger()
            .warning("Could not read GUI file " + name + ".yml: " + exception.getMessage());
      }
    }
    files.put(name, yaml);
  }

  public YamlConfiguration get(String name) {
    YamlConfiguration yaml = files.get(name);
    if (yaml == null) {
      yaml = new YamlConfiguration();
      files.put(name, yaml);
    }
    return yaml;
  }

  public void reload() {
    for (String name : GUI_NAMES) {
      load(name, new File(folder, name + ".yml"));
    }
  }

  public File folder() {
    return folder;
  }
}
