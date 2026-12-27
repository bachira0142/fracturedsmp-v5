package com.fracturedsmp.core.config;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.logging.Logger;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

/**
 * Safe helpers for reading, merging and writing YAML config files. Existing files are never
 * overwritten unless the replacement was first written to a temporary file and validated.
 */
public final class YamlConfigFiles {
  private YamlConfigFiles() {}

  /** Loads a YAML file strictly. Invalid YAML throws instead of returning an empty config. */
  public static YamlConfiguration loadStrict(Path file)
      throws IOException, InvalidConfigurationException {
    String text = Files.readString(file, StandardCharsets.UTF_8);
    YamlConfiguration configuration = new YamlConfiguration();
    configuration.loadFromString(text);
    return configuration;
  }

  /** Loads bundled default YAML strictly from a resource stream. */
  public static YamlConfiguration loadDefaults(InputStream stream)
      throws IOException, InvalidConfigurationException {
    String text = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
    YamlConfiguration configuration = new YamlConfiguration();
    configuration.loadFromString(text);
    return configuration;
  }

  /**
   * Adds keys from {@code defaults} that do not exist in {@code target}. Existing values and
   * unknown keys are kept. Comments from the default file are copied with new keys.
   *
   * @return true when at least one key was added
   */
  public static boolean mergeMissing(ConfigurationSection defaults, ConfigurationSection target) {
    boolean changed = false;
    for (String key : defaults.getKeys(false)) {
      ConfigurationSection sourceChild = defaults.getConfigurationSection(key);
      if (sourceChild != null) {
        if (!target.contains(key)) {
          ConfigurationSection created = target.createSection(key);
          copyComments(defaults, key, created, key);
          changed |= mergeMissing(sourceChild, created);
        } else {
          ConfigurationSection targetChild = target.getConfigurationSection(key);
          if (targetChild != null) {
            changed |= mergeMissing(sourceChild, targetChild);
          }
          // If the user stored a plain value where defaults have a section, keep their value.
        }
      } else if (!target.contains(key)) {
        target.set(key, defaults.get(key));
        target.setComments(key, defaults.getComments(key));
        target.setInlineComments(key, defaults.getInlineComments(key));
        changed = true;
      }
    }
    return changed;
  }

  private static void copyComments(
      ConfigurationSection source,
      String sourceKey,
      ConfigurationSection target,
      String targetKey) {
    target.setComments(targetKey, source.getComments(sourceKey));
    target.setInlineComments(targetKey, source.getInlineComments(sourceKey));
  }

  /**
   * Copies leaf values from an old config section into a target config under {@code targetBase}.
   * Values already present in the target are replaced by the old user value; keys in the target
   * that are not in the old section (new defaults) are kept. Unknown keys in the old section are
   * copied too, unless {@code skip} returns true for the key.
   */
  public static boolean overlayLegacy(
      ConfigurationSection legacy,
      ConfigurationSection target,
      String targetBase,
      java.util.function.Predicate<String> skip) {
    boolean changed = false;
    for (String key : legacy.getKeys(true)) {
      if (legacy.isConfigurationSection(key) || skip.test(key)) {
        continue;
      }
      target.set(targetBase + "." + key, legacy.get(key));
      changed = true;
    }
    return changed;
  }

  /**
   * Writes YAML to a temporary file next to {@code target}, validates that the temporary file can
   * be parsed back, and only then replaces {@code target}. On any failure the original file is left
   * unchanged and the temporary file is removed.
   */
  public static boolean writeAtomically(Path target, YamlConfiguration yaml, Logger logger) {
    Path parent = target.toAbsolutePath().getParent();
    Path temp = null;
    try {
      if (parent != null) {
        Files.createDirectories(parent);
      }
      temp = Files.createTempFile(parent, target.getFileName().toString() + ".", ".tmp");
      yaml.save(temp.toFile());
      YamlConfiguration check = loadStrict(temp);
      if (!check.getKeys(true).containsAll(yaml.getKeys(true))) {
        throw new IOException("written YAML is missing keys after validation");
      }
      try {
        Files.move(
            temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
      } catch (AtomicMoveNotSupportedException exception) {
        Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
      }
      temp = null;
      return true;
    } catch (Exception exception) {
      logger.warning(
          "Could not safely update "
              + target.getFileName()
              + ": "
              + exception.getMessage()
              + ". Original file left unchanged.");
      return false;
    } finally {
      if (temp != null) {
        try {
          Files.deleteIfExists(temp);
        } catch (IOException exception) {
          logger.warning("Could not remove temporary file " + temp + ": " + exception.getMessage());
        }
      }
    }
  }
}
