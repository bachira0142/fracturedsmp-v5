package com.fracturedsmp.core.config;

import com.fracturedsmp.FracturedSMPPlugin;
import java.io.File;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.title.Title;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

/** Loads messages.yml and applies MiniMessage templates with safe placeholder values. */
public final class Messages {
  private final FracturedSMPPlugin plugin;
  private final File file;
  private YamlConfiguration configuration = new YamlConfiguration();
  private final Set<String> warnedKeys = new HashSet<>();

  public Messages(FracturedSMPPlugin plugin) {
    this.plugin = plugin;
    this.file = new File(plugin.getDataFolder(), "messages.yml");
    reload();
  }

  public void reload() {
    YamlConfiguration bundled = null;
    try (InputStream stream = plugin.getResource("messages.yml")) {
      if (stream != null) {
        bundled = YamlConfigFiles.loadDefaults(stream);
      }
    } catch (Exception exception) {
      plugin.getLogger().warning("Could not load default messages.yml: " + exception.getMessage());
    }
    if (file.exists()) {
      try {
        YamlConfiguration loaded = YamlConfigFiles.loadStrict(file.toPath());
        int version = YamlConfigFiles.schemaVersion(loaded);
        if (version > YamlConfigFiles.CURRENT_SCHEMA_VERSION) {
          plugin
              .getLogger()
              .warning(
                  "messages.yml has newer config-version "
                      + version
                      + " (plugin supports "
                      + YamlConfigFiles.CURRENT_SCHEMA_VERSION
                      + "); file left unchanged.");
          this.configuration = loaded;
          this.warnedKeys.clear();
          return;
        }
        boolean changed =
            YamlConfigFiles.migrateSchema(loaded, YamlConfigFiles.CURRENT_SCHEMA_VERSION, null);
        if (bundled != null) {
          changed |= YamlConfigFiles.mergeMissing(bundled, loaded);
        }
        if (changed
            && !YamlConfigFiles.writeAtomically(file.toPath(), loaded, plugin.getLogger())) {
          plugin
              .getLogger()
              .warning("Could not update messages.yml; using in-memory values for this run.");
        }
        this.configuration = loaded;
        this.warnedKeys.clear();
        return;
      } catch (Exception exception) {
        plugin
            .getLogger()
            .warning(
                "Could not read messages.yml; file left unchanged and the last valid messages are "
                    + "kept: "
                    + exception.getMessage());
        if (!this.configuration.getKeys(false).isEmpty()) {
          return;
        }
      }
    }
    if (bundled != null) {
      YamlConfigFiles.migrateSchema(bundled, YamlConfigFiles.CURRENT_SCHEMA_VERSION, null);
      this.configuration = bundled;
    }
    this.warnedKeys.clear();
  }

  public String raw(String key) {
    String value = configuration.getString(key);
    if (value == null) {
      if (warnedKeys.add(key)) {
        plugin.getLogger().warning("Missing message key: " + key);
      }
      return "<red>[missing message: " + key + "]";
    }
    return value;
  }

  public Component get(String key, Object... placeholders) {
    return MiniMessage.miniMessage().deserialize(apply(raw(key), placeholders));
  }

  public List<Component> getList(String key, Object... placeholders) {
    List<String> lines = configuration.getStringList(key);
    if (lines.isEmpty()) {
      return List.of();
    }
    List<Component> components = new ArrayList<>(lines.size());
    for (String line : lines) {
      components.add(MiniMessage.miniMessage().deserialize(apply(line, placeholders)));
    }
    return components;
  }

  public Component prefix() {
    return get("prefix");
  }

  public void send(CommandSender sender, String key, Object... placeholders) {
    sender.sendMessage(prefix().append(space()).append(get(key, placeholders)));
  }

  public void sendRaw(CommandSender sender, String key, Object... placeholders) {
    sender.sendMessage(get(key, placeholders));
  }

  public void sendList(CommandSender sender, String key, Object... placeholders) {
    for (String line : configuration.getStringList(key)) {
      sender.sendMessage(MiniMessage.miniMessage().deserialize(apply(line, placeholders)));
    }
  }

  public void sendActionBar(Player player, String key, Object... placeholders) {
    player.sendActionBar(get(key, placeholders));
  }

  public void sendTitle(
      Player player, String titleKey, String subtitleKey, Object... placeholders) {
    Title title =
        Title.title(
            get(titleKey, placeholders),
            get(subtitleKey, placeholders),
            Title.Times.times(
                java.time.Duration.ZERO,
                java.time.Duration.ofSeconds(2),
                java.time.Duration.ofMillis(300)));
    player.showTitle(title);
  }

  private Component space() {
    return Component.space();
  }

  private String apply(String template, Object... placeholders) {
    String result = Theme.apply(template);
    if (placeholders == null || placeholders.length == 0) {
      return result;
    }
    for (int index = 0; index + 1 < placeholders.length; index += 2) {
      String placeholder = String.valueOf(placeholders[index]);
      Object value = placeholders[index + 1];
      String replacement;
      if (value instanceof Component component) {
        replacement = MiniMessage.miniMessage().serialize(component);
      } else {
        replacement = MiniMessage.miniMessage().escapeTags(String.valueOf(value));
      }
      result = result.replace("{" + placeholder + "}", replacement);
    }
    return result;
  }
}
