package com.fracturedsmp.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fracturedsmp.core.config.YamlConfigFiles;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.logging.Logger;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class YamlConfigFilesTest {
  private static final Logger LOGGER = Logger.getAnonymousLogger();
  @TempDir Path tempDir;

  private YamlConfiguration defaults(String yaml) throws Exception {
    try (InputStream stream = new ByteArrayInputStream(yaml.getBytes(StandardCharsets.UTF_8))) {
      return YamlConfigFiles.loadDefaults(stream);
    }
  }

  private YamlConfiguration bundled(String resource) throws Exception {
    try (InputStream stream = getClass().getResourceAsStream("/" + resource)) {
      return YamlConfigFiles.loadDefaults(stream);
    }
  }

  @Test
  void firstTimeSetupCreatesMissingConfigFromDefaults() throws Exception {
    Path target = tempDir.resolve("lobby.yml");
    assertFalse(Files.exists(target));

    YamlConfiguration lobby = bundled("config.yml");
    assertTrue(YamlConfigFiles.writeAtomically(target, lobby, LOGGER));
    assertTrue(Files.exists(target));

    YamlConfiguration written = YamlConfigFiles.loadStrict(target);
    assertEquals("lobby", written.getString("lobby.world-path"));
    assertTrue(written.getBoolean("lobby.bypass.staff.enabled"));
  }

  @Test
  void upgradeKeepsCustomValuesAndUnknownKeysAndAddsNewDefaults() throws Exception {
    Path target = tempDir.resolve("clans.yml");
    Files.writeString(
        target,
        """
        # My custom comment
        clans:
          max-clans: 2 # keep my value
          my-unknown-key: keep-me
          war:
            enabled: false
            my-war-extra: custom-value
        """);

    YamlConfiguration existing = YamlConfigFiles.loadStrict(target);
    YamlConfiguration defaults =
        defaults(
            """
            clans:
              max-clans: 3
              new-feature:
                enabled: true
              war:
                enabled: true
                duration-minutes: 30
            """);
    assertTrue(YamlConfigFiles.mergeMissing(defaults, existing));
    // Second merge must not change anything.
    assertFalse(YamlConfigFiles.mergeMissing(defaults, existing));
    assertTrue(YamlConfigFiles.writeAtomically(target, existing, LOGGER));

    YamlConfiguration result = YamlConfigFiles.loadStrict(target);
    assertEquals(2, result.getInt("clans.max-clans"));
    assertFalse(result.getBoolean("clans.war.enabled"));
    assertEquals("keep-me", result.getString("clans.my-unknown-key"));
    assertEquals("custom-value", result.getString("clans.war.my-war-extra"));
    assertTrue(result.getBoolean("clans.new-feature.enabled"));
    assertEquals(30, result.getInt("clans.war.duration-minutes"));
    assertTrue(Files.readString(target).contains("# My custom comment"));
  }

  @Test
  void defaultsDoNotReplaceUserScalarWithSection() throws Exception {
    Path target = tempDir.resolve("lobby.yml");
    Files.writeString(
        target,
        """
        lobby:
          bypass: my-own-value
          my-extra: 1
        """);
    YamlConfiguration existing = YamlConfigFiles.loadStrict(target);
    YamlConfiguration defaults =
        defaults(
            """
            lobby:
              bypass:
                permission: fractured.lobby.bypass
              new-key: default
            """);
    YamlConfigFiles.mergeMissing(defaults, existing);

    assertEquals("my-own-value", existing.getString("lobby.bypass"));
    assertEquals("default", existing.getString("lobby.new-key"));
    assertEquals(1, existing.getInt("lobby.my-extra"));
  }

  @Test
  void legacyMigrationKeepsOldCustomValuesNewDefaultsAndUnknownKeys() throws Exception {
    YamlConfiguration legacy =
        defaults(
            """
            lobby:
              world-path: my-lobby
              no-pvp: false
              custom-old-key: old-value
            """);
    YamlConfiguration target =
        defaults(
            """
            lobby:
              world-path: lobby
              no-pvp: true
              bypass:
                permission: fractured.lobby.bypass
                staff:
                  enabled: true
              new-default: true
            """);

    YamlConfigFiles.overlayLegacy(
        legacy.getConfigurationSection("lobby"), target, "lobby", key -> false);

    assertEquals("my-lobby", target.getString("lobby.world-path"));
    assertFalse(target.getBoolean("lobby.no-pvp"));
    assertEquals("old-value", target.getString("lobby.custom-old-key"));
    assertEquals("fractured.lobby.bypass", target.getString("lobby.bypass.permission"));
    assertTrue(target.getBoolean("lobby.bypass.staff.enabled"));
    assertTrue(target.getBoolean("lobby.new-default"));
  }

  @Test
  void invalidExistingFileFailsWithoutChangingIt() throws Exception {
    Path target = tempDir.resolve("clans.yml");
    String original = "clans: [unclosed\n  # my data stays\n";
    Files.writeString(target, original);

    assertThrows(InvalidConfigurationException.class, () -> YamlConfigFiles.loadStrict(target));
    assertEquals(original, Files.readString(target));
  }

  @Test
  void failedWriteLeavesOriginalFileUntouchedAndRemovesTempFile() throws Exception {
    Path target = tempDir.resolve("lobby.yml");
    String original = "lobby:\n  world-path: lobby\n";
    Files.writeString(target, original);

    // A directory cannot be replaced by a file, so the final move must fail.
    Path directoryTarget = tempDir.resolve("config-dir");
    Files.createDirectory(directoryTarget);
    Files.writeString(directoryTarget.resolve("keep.txt"), "keep");
    YamlConfiguration yaml = new YamlConfiguration();
    yaml.set("lobby.world-path", "other");

    assertFalse(YamlConfigFiles.writeAtomically(directoryTarget, yaml, LOGGER));
    assertEquals("keep", Files.readString(directoryTarget.resolve("keep.txt")));
    assertTrue(Files.exists(directoryTarget));
    // No temporary files were left in the folder.
    try (var files = Files.list(tempDir)) {
      assertFalse(files.anyMatch(path -> path.getFileName().toString().endsWith(".tmp")));
    }
    assertEquals(original, Files.readString(target));
  }
}
