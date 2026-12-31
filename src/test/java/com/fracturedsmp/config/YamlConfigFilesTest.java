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

    YamlConfiguration lobby = bundled("lobby.yml");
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

  @Test
  void schemaMigrationRunsOrderedMigrationsAndStampsVersion() throws Exception {
    YamlConfiguration yaml = defaults("config-version: 0\nvalue: 1\n");
    java.util.List<String> order = new java.util.ArrayList<>();
    java.util.Map<Integer, java.util.function.Consumer<YamlConfiguration>> migrations =
        new java.util.LinkedHashMap<>();
    migrations.put(
        1,
        config -> {
          order.add("v1");
          config.set("value", config.getInt("value") + 10);
        });
    migrations.put(
        2,
        config -> {
          order.add("v2");
          config.set("value", config.getInt("value") * 2);
        });

    assertTrue(YamlConfigFiles.migrateSchema(yaml, 2, migrations));
    assertEquals(java.util.List.of("v1", "v2"), order);
    assertEquals(22, yaml.getInt("value"));
    assertEquals(2, YamlConfigFiles.schemaVersion(yaml));
    // Running again is a no-op.
    assertFalse(YamlConfigFiles.migrateSchema(yaml, 2, migrations));
  }

  @Test
  void newerSchemaIsNeverDowngradedOrMigrated() throws Exception {
    YamlConfiguration yaml = defaults("config-version: 5\nvalue: keep\n");
    assertFalse(
        YamlConfigFiles.migrateSchema(
            yaml,
            2,
            java.util.Map.of(
                2,
                ignored -> {
                  throw new AssertionError("should not run");
                })));
    assertEquals(5, YamlConfigFiles.schemaVersion(yaml));
    assertEquals("keep", yaml.getString("value"));
  }

  @Test
  void atomicWriteBackupsExistingFileInsideBackupsFolderBeforeReplacing() throws Exception {
    Path target = tempDir.resolve("sell.yml");
    String original = "prices:\n  DIRT: \"1\"\n";
    Files.writeString(target, original);

    YamlConfiguration updated = YamlConfigFiles.loadStrict(target);
    updated.set("prices.STONE", "2");
    assertTrue(YamlConfigFiles.writeAtomically(target, updated, LOGGER));

    assertEquals("2", YamlConfigFiles.loadStrict(target).getString("prices.STONE"));
    // Backups live in the dedicated folder, not next to the live config file.
    try (var files = Files.list(tempDir)) {
      assertFalse(files.anyMatch(path -> path.getFileName().toString().contains(".bak-")));
    }
    try (var files = Files.list(tempDir.resolve("backups").resolve("sell"))) {
      Path backup =
          files
              .filter(path -> path.getFileName().toString().startsWith("sell.yml.bak-"))
              .findFirst()
              .orElseThrow();
      assertEquals("prices:\n  DIRT: \"1\"\n", Files.readString(backup));
    }
  }

  @Test
  void guiConfigBackupsGoIntoBackupsGuiFolder() throws Exception {
    Path guiFolder = tempDir.resolve("GUI");
    Files.createDirectories(guiFolder);
    Path target = guiFolder.resolve("homes.yml");
    Files.writeString(target, "title: \"&6Homes\"\n");
    YamlConfiguration updated = YamlConfigFiles.loadStrict(target);
    updated.set("title", "&6My Homes");
    assertTrue(YamlConfigFiles.writeAtomically(target, updated, LOGGER));

    try (var files = Files.list(guiFolder)) {
      assertFalse(files.anyMatch(path -> path.getFileName().toString().contains(".bak-")));
    }
    try (var files = Files.list(tempDir.resolve("backups").resolve("GUI"))) {
      Path backup =
          files
              .filter(path -> path.getFileName().toString().startsWith("homes.yml.bak-"))
              .findFirst()
              .orElseThrow();
      assertEquals("title: \"&6Homes\"\n", Files.readString(backup));
    }
  }

  @Test
  void runtimeWriteCanSkipBackup() throws Exception {
    Path target = tempDir.resolve("roles.yml");
    Files.writeString(target, "roles:\n  member:\n    permissions: []\n");
    YamlConfiguration yaml = YamlConfigFiles.loadStrict(target);
    yaml.set("roles.member.nickname", "Member");
    assertTrue(YamlConfigFiles.writeAtomically(target, yaml, LOGGER, false));
    assertFalse(Files.exists(tempDir.resolve("backups")));
  }

  @Test
  void completeExistingConfigNeedsNoMigrationOrBackfill() throws Exception {
    Path target = tempDir.resolve("lobby.yml");
    String original;
    try (InputStream stream = getClass().getResourceAsStream("/lobby.yml")) {
      assertTrue(stream != null);
      original = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
    }
    Files.writeString(target, original);
    YamlConfiguration existing = YamlConfigFiles.loadStrict(target);
    YamlConfiguration defaults = bundled("lobby.yml");

    assertFalse(
        YamlConfigFiles.migrateSchema(
            existing, YamlConfigFiles.CURRENT_SCHEMA_VERSION, java.util.Map.of()));
    assertFalse(YamlConfigFiles.mergeMissing(defaults, existing));
    assertEquals(original, Files.readString(target));
  }
}
