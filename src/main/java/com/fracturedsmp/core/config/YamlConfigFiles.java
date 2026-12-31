package com.fracturedsmp.core.config;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.logging.Logger;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

/**
 * Safe helpers for reading, merging and writing YAML config files. Existing files are never
 * overwritten unless the replacement was first written to a temporary file and validated. A
 * timestamped backup is created before any existing file is replaced.
 */
public final class YamlConfigFiles {
  /** Top-level key holding the per-file config schema version. */
  public static final String SCHEMA_KEY = "config-version";

  /** Current schema version for bundled config files. */
  public static final int CURRENT_SCHEMA_VERSION = 1;

  private static final DateTimeFormatter BACKUP_STAMP =
      DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").withZone(ZoneId.systemDefault());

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
          target.setComments(key, defaults.getComments(key));
          target.setInlineComments(key, defaults.getInlineComments(key));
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

  /** Returns the schema version stored in a file, or 0 for legacy files without a version. */
  public static int schemaVersion(ConfigurationSection yaml) {
    if (yaml == null || !yaml.contains(SCHEMA_KEY)) {
      return 0;
    }
    return Math.max(0, yaml.getInt(SCHEMA_KEY, 0));
  }

  /**
   * Runs ordered schema migrations from the file's stored version up to {@code targetVersion} and
   * records the new version. Files created by a newer plugin version are never downgraded.
   *
   * @return true when the version or any value was changed
   */
  public static boolean migrateSchema(
      YamlConfiguration yaml,
      int targetVersion,
      Map<Integer, ? extends Consumer<YamlConfiguration>> migrations) {
    int current = schemaVersion(yaml);
    if (current > targetVersion) {
      return false;
    }
    boolean changed = false;
    for (int version = current + 1; version <= targetVersion; version++) {
      Consumer<YamlConfiguration> migration = migrations == null ? null : migrations.get(version);
      if (migration != null) {
        migration.accept(yaml);
        changed = true;
      }
    }
    if (current < targetVersion) {
      yaml.set(SCHEMA_KEY, targetVersion);
      changed = true;
    }
    return changed;
  }

  /**
   * Copies an existing regular file to a timestamped backup inside the dedicated {@code backups}
   * folder next to its parent folder (or {@code backups/GUI} for files inside a {@code GUI}
   * folder). Returns the backup path, or empty when the file does not exist or could not be copied.
   */
  public static Optional<Path> backupTimestamped(Path file, Logger logger) {
    return backupTimestamped(file, backupDirectoryFor(file), logger);
  }

  /**
   * Copies an existing regular file to a timestamped backup inside {@code backupDirectory}. Returns
   * the backup path, or empty when the file does not exist or could not be copied.
   */
  public static Optional<Path> backupTimestamped(Path file, Path backupDirectory, Logger logger) {
    if (file == null || backupDirectory == null || !Files.isRegularFile(file)) {
      return Optional.empty();
    }
    try {
      Files.createDirectories(backupDirectory);
      String stamp = BACKUP_STAMP.format(Instant.now());
      Path backup = backupDirectory.resolve(file.getFileName() + ".bak-" + stamp);
      int suffix = 1;
      while (Files.exists(backup)) {
        backup = backupDirectory.resolve(file.getFileName() + ".bak-" + stamp + "-" + suffix++);
      }
      Files.copy(file, backup, StandardCopyOption.COPY_ATTRIBUTES);
      if (logger != null) {
        logger.info("Created config backup " + backup.getFileName());
      }
      return Optional.of(backup);
    } catch (IOException exception) {
      if (logger != null) {
        logger.warning(
            "Could not create backup for "
                + file.getFileName()
                + ": "
                + exception.getMessage()
                + ". File left unchanged.");
      }
      return Optional.empty();
    }
  }

  /**
   * Returns the backup folder used for a config file: {@code backups/} beside config files in the
   * plugin folder, or {@code backups/GUI/} for files inside the {@code GUI} folder.
   */
  public static Path backupDirectoryFor(Path file) {
    if (file == null) {
      return Path.of("backups");
    }
    Path parent = file.toAbsolutePath().normalize().getParent();
    if (parent == null) {
      return Path.of("backups");
    }
    Path root = parent;
    String type;
    if (parent.getFileName() != null && parent.getFileName().toString().equalsIgnoreCase("GUI")) {
      root = parent.getParent() == null ? parent : parent.getParent();
      type = "GUI";
    } else {
      type =
          file.getFileName() == null
              ? "config"
              : file.getFileName().toString().replaceFirst("\\.[^.]+$", "");
      if (type.isBlank()) {
        type = "config";
      }
    }
    return root.resolve("backups").resolve(type);
  }

  /**
   * Writes YAML to a temporary file next to {@code target}, validates that the temporary file can
   * be parsed back, backs up any existing target, and only then replaces {@code target}. On any
   * failure the original file is left unchanged and the temporary file is removed.
   */
  public static boolean writeAtomically(Path target, YamlConfiguration yaml, Logger logger) {
    return writeAtomically(target, yaml, logger, true);
  }

  /**
   * Same as {@link #writeAtomically(Path, YamlConfiguration, Logger)} with control over whether an
   * existing destination is backed up first.
   */
  public static boolean writeAtomically(
      Path target, YamlConfiguration yaml, Logger logger, boolean backup) {
    Path parent = target.toAbsolutePath().getParent();
    Path temp = null;
    try {
      if (parent != null) {
        Files.createDirectories(parent);
      }
      if (backup && Files.isRegularFile(target)) {
        if (backupTimestamped(target, logger).isEmpty()) {
          return false;
        }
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
      if (logger != null) {
        logger.warning(
            "Could not safely update "
                + target.getFileName()
                + ": "
                + exception.getMessage()
                + ". Original file left unchanged.");
      }
      return false;
    } finally {
      if (temp != null) {
        try {
          Files.deleteIfExists(temp);
        } catch (IOException exception) {
          if (logger != null) {
            logger.warning(
                "Could not remove temporary file " + temp + ": " + exception.getMessage());
          }
        }
      }
    }
  }
}
