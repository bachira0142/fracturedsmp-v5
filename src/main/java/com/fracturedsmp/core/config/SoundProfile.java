package com.fracturedsmp.core.config;

import com.fracturedsmp.FracturedSMPPlugin;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;

/** Configurable map from plugin events to vanilla sound events. */
public final class SoundProfile {
  public enum Event {
    CLICK,
    PAGE,
    OPEN,
    CLOSE,
    SUCCESS,
    ERROR,
    PURCHASE,
    LEVEL_UP,
    TELEPORT,
    NOTIFICATION,
    BROADCAST,
    WAR_DECLARE,
    WAR_START,
    WAR_VICTORY,
    WAR_LOST,
    WAR_DRAW
  }

  private record Definition(Sound sound, float volume, float pitch) {}

  private final FracturedSMPPlugin plugin;
  private final Map<Event, Definition> definitions = new EnumMap<>(Event.class);
  private boolean enabled = true;

  public SoundProfile(FracturedSMPPlugin plugin) {
    this.plugin = plugin;
    reload();
  }

  public void reload() {
    definitions.clear();
    FileConfiguration configuration = plugin.getConfig();
    enabled = configuration.getBoolean("sounds.enabled", true);
    for (Event event : Event.values()) {
      String id = event.name().toLowerCase(Locale.ROOT);
      ConfigurationSection section = configuration.getConfigurationSection("sounds." + id);
      String key =
          section == null ? defaultKey(event) : section.getString("key", defaultKey(event));
      float volume = section == null ? 0.7F : (float) section.getDouble("volume", 0.7D);
      float pitch = section == null ? 1.0F : (float) section.getDouble("pitch", 1.0D);
      Sound sound = resolve(key);
      if (sound == null) {
        plugin
            .getLogger()
            .warning("Unknown sound '" + key + "' for event " + id + "; using fallback");
        sound = resolve(defaultKey(event));
      }
      if (sound != null) {
        definitions.put(event, new Definition(sound, clamp(volume), clamp(pitch)));
      }
    }
  }

  public void play(Player player, Event event) {
    Definition definition = definitions.get(event);
    if (!enabled || definition == null || player == null) {
      return;
    }
    player.playSound(
        player.getLocation(),
        definition.sound(),
        SoundCategory.MASTER,
        definition.volume(),
        definition.pitch());
  }

  private float clamp(float value) {
    return Math.max(0.0F, Math.min(2.0F, value));
  }

  private Sound resolve(String key) {
    if (key == null || key.isBlank()) {
      return null;
    }
    NamespacedKey namespaced = NamespacedKey.fromString(key.toLowerCase(Locale.ROOT));
    if (namespaced == null) {
      return null;
    }
    return Registry.SOUNDS.get(namespaced);
  }

  private String defaultKey(Event event) {
    return switch (event) {
      case CLICK -> "ui.button.click";
      case PAGE -> "item.book.page_turn";
      case OPEN -> "block.chest.open";
      case CLOSE -> "block.chest.close";
      case SUCCESS -> "entity.player.levelup";
      case ERROR -> "entity.villager.no";
      case PURCHASE -> "entity.experience_orb.pickup";
      case LEVEL_UP -> "ui.toast.challenge_complete";
      case TELEPORT -> "entity.enderman.teleport";
      case NOTIFICATION -> "block.note_block.pling";
      case BROADCAST -> "block.bell.use";
      case WAR_DECLARE -> "entity.ender_dragon.growl";
      case WAR_START -> "entity.lightning_bolt.thunder";
      case WAR_VICTORY -> "ui.toast.challenge_complete";
      case WAR_LOST -> "entity.wither.death";
      case WAR_DRAW -> "block.anvil.land";
    };
  }
}
