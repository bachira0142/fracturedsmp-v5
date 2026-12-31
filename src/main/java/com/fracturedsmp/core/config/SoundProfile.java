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
    COUNTDOWN,
    NOTIFICATION,
    BROADCAST,
    WAR_DECLARE,
    WAR_START,
    WAR_VICTORY,
    WAR_LOST,
    WAR_DRAW
  }

  private record Definition(Sound sound, float volume, float pitch, boolean enabled) {}

  private final FracturedSMPPlugin plugin;
  private final Map<Event, Definition> definitions = new EnumMap<>(Event.class);
  private boolean enabled = true;
  private float masterVolume = 1.0F;

  public SoundProfile(FracturedSMPPlugin plugin) {
    this.plugin = plugin;
    reload();
  }

  public void reload() {
    definitions.clear();
    FileConfiguration configuration = plugin.getConfig();
    enabled = configuration.getBoolean("sounds.enabled", true);
    masterVolume = clamp(configuration.getDouble("sounds.master-volume", 1.0D));
    for (Event event : Event.values()) {
      String id = event.name().toLowerCase(Locale.ROOT);
      ConfigurationSection section = configuration.getConfigurationSection("sounds." + id);
      boolean eventEnabled = section == null || section.getBoolean("enabled", true);
      String key =
          section == null ? defaultKey(event) : section.getString("key", defaultKey(event));
      // Re-read the key here so the blank CLOSE default stays silent.
      double rawVolume =
          section == null
              ? defaultVolume(event)
              : section.getDouble("volume", defaultVolume(event));
      double rawPitch =
          section == null ? defaultPitch(event) : section.getDouble("pitch", defaultPitch(event));
      if (key == null || key.isBlank()) {
        definitions.put(event, new Definition(null, 0.0F, 1.0F, false));
        continue;
      }
      if (!Double.isFinite(rawVolume) || rawVolume < 0.0D || rawVolume > 2.0D) {
        plugin
            .getLogger()
            .warning(
                "Invalid sound volume "
                    + rawVolume
                    + " for event "
                    + id
                    + " (expected 0.0-2.0); clamping.");
      }
      if (!Double.isFinite(rawPitch) || rawPitch < 0.5D || rawPitch > 2.0D) {
        plugin
            .getLogger()
            .warning(
                "Invalid sound pitch "
                    + rawPitch
                    + " for event "
                    + id
                    + " (expected 0.5-2.0); clamping.");
      }
      float volume = clamp(rawVolume);
      float pitch = clampPitch(rawPitch);
      Sound sound = resolve(key);
      if (sound == null) {
        plugin
            .getLogger()
            .warning("Unknown sound '" + key + "' for event " + id + "; using fallback");
        sound = resolve(defaultKey(event));
      }
      if (sound == null) {
        plugin.getLogger().warning("Fallback sound missing for event " + id + "; sound disabled.");
        continue;
      }
      definitions.put(event, new Definition(sound, volume, pitch, eventEnabled));
    }
  }

  public void play(Player player, Event event) {
    Definition definition = definitions.get(event);
    if (!enabled || definition == null || !definition.enabled() || player == null) {
      return;
    }
    float volume = clamp(definition.volume() * masterVolume);
    if (volume <= 0.0F) {
      return;
    }
    player.playSound(
        player.getLocation(), definition.sound(), SoundCategory.MASTER, volume, definition.pitch());
    if (event == Event.SUCCESS) {
      // Two rising bell notes for a clear success cue.
      float secondPitch = clampPitch(definition.pitch() * 1.25D);
      plugin
          .scheduler()
          .syncLater(
              () ->
                  player.playSound(
                      player.getLocation(),
                      definition.sound(),
                      SoundCategory.MASTER,
                      clamp(definition.volume() * masterVolume * 0.85D),
                      secondPitch),
              3L);
    }
  }

  /** Plays an event with a pitch override, such as a teleport countdown that rises each second. */
  public void playPitch(Player player, Event event, float pitch) {
    Definition definition = definitions.get(event);
    if (!enabled || definition == null || !definition.enabled() || player == null) {
      return;
    }
    float volume = clamp(definition.volume() * masterVolume);
    if (volume <= 0.0F || definition.sound() == null) {
      return;
    }
    player.playSound(
        player.getLocation(), definition.sound(), SoundCategory.MASTER, volume, clampPitch(pitch));
  }

  public boolean enabled() {
    return enabled;
  }

  public float masterVolume() {
    return masterVolume;
  }

  public boolean hasSound(Event event) {
    Definition definition = definitions.get(event);
    return enabled && definition != null && definition.enabled() && definition.volume() > 0.0F;
  }

  /** Resolves a configured sound key such as {@code ui.button.click}; null when invalid. */
  public static Sound resolveKey(String key) {
    if (key == null || key.isBlank()) {
      return null;
    }
    NamespacedKey namespaced = NamespacedKey.fromString(key.trim().toLowerCase(Locale.ROOT));
    if (namespaced == null) {
      return null;
    }
    try {
      return Registry.SOUNDS.get(namespaced);
    } catch (RuntimeException exception) {
      return null;
    }
  }

  /** Clamps volume values; non-finite input falls back to 0 (silent) instead of propagating NaN. */
  public static float clamp(double value) {
    if (!Double.isFinite(value)) {
      return 0.0F;
    }
    return (float) Math.max(0.0D, Math.min(2.0D, value));
  }

  /** Clamps pitch to Minecraft's useful range; non-finite input falls back to 1.0. */
  public static float clampPitch(double value) {
    if (!Double.isFinite(value)) {
      return 1.0F;
    }
    return (float) Math.max(0.5D, Math.min(2.0D, value));
  }

  /** Default volume for an event when config.yml has no value. */
  public static double defaultVolume(Event event) {
    return switch (event) {
      case CLICK -> 0.25D;
      case PAGE -> 0.3D;
      case OPEN -> 0.4D;
      case CLOSE -> 0.0D;
      case SUCCESS -> 0.45D;
      case ERROR -> 0.6D;
      case PURCHASE -> 0.6D;
      case LEVEL_UP -> 0.6D;
      case TELEPORT -> 0.5D;
      case COUNTDOWN -> 0.35D;
      case NOTIFICATION -> 0.4D;
      case BROADCAST -> 0.7D;
      case WAR_DECLARE -> 0.9D;
      case WAR_START -> 1.0D;
      case WAR_VICTORY -> 1.0D;
      case WAR_LOST -> 0.8D;
      case WAR_DRAW -> 0.9D;
    };
  }

  /** Default pitch for an event when config.yml has no value. */
  public static double defaultPitch(Event event) {
    return switch (event) {
      case CLICK -> 1.1D;
      case ERROR -> 0.7D;
      case COUNTDOWN -> 0.9D;
      case NOTIFICATION -> 1.4D;
      default -> 1.0D;
    };
  }

  /** Default vanilla sound key for an event. */
  public static String defaultKey(Event event) {
    return switch (event) {
      case CLICK -> "ui.button.click";
      case PAGE -> "item.book.page_turn";
      case OPEN -> "block.amethyst_block.chime";
      case CLOSE -> "";
      case SUCCESS -> "block.note_block.bell";
      case ERROR -> "block.note_block.bass";
      case PURCHASE -> "entity.experience_orb.pickup";
      case LEVEL_UP -> "ui.toast.challenge_complete";
      case TELEPORT -> "block.amethyst_block.chime";
      case COUNTDOWN -> "block.note_block.hat";
      case NOTIFICATION -> "block.note_block.pling";
      case BROADCAST -> "block.bell.use";
      case WAR_DECLARE -> "entity.ender_dragon.growl";
      case WAR_START -> "entity.lightning_bolt.thunder";
      case WAR_VICTORY -> "ui.toast.challenge_complete";
      case WAR_LOST -> "entity.wither.death";
      case WAR_DRAW -> "block.anvil.land";
    };
  }

  private Sound resolve(String key) {
    return resolveKey(key);
  }
}
