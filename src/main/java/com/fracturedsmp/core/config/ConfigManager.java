package com.fracturedsmp.core.config;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.role.RoleConfig;
import com.fracturedsmp.storage.MySqlStorageProvider;
import com.fracturedsmp.storage.SQLiteStorageProvider;
import com.fracturedsmp.storage.StorageProvider;
import com.fracturedsmp.storage.StorageType;
import com.fracturedsmp.util.Money;
import java.io.File;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;

/**
 * Owns configuration. All settings live in config.yml; visible text lives in messages.yml and roles
 * and permissions live in roles.yml. Older split feature files are merged into config.yml once and
 * removed.
 */
public final class ConfigManager {
  private static final List<String> PLAIN_RESOURCES =
      List.of("config.yml", "messages.yml", "roles.yml");
  private static final List<String> SPLIT_RESOURCES =
      List.of("kits.yml", "auth.yml", "lobby.yml", "scoreboard.yml", "clans.yml", "dimensions.yml");

  private final FracturedSMPPlugin plugin;
  private YamlConfiguration effective;
  private final java.util.Map<String, YamlConfiguration> splitConfigs =
      new java.util.LinkedHashMap<>();
  private final Messages messages;
  private final SoundProfile sounds;
  private final RoleConfig roles;

  public ConfigManager(FracturedSMPPlugin plugin) {
    this.plugin = plugin;
    plugin.saveDefaultConfig();
    plugin.reloadConfig();
    boolean migrated = migrateLegacyFiles();
    if (migrated) {
      plugin.reloadConfig();
    }
    for (String resource : PLAIN_RESOURCES) {
      if (resource.equals("config.yml")) {
        continue;
      }
      if (!new File(plugin.getDataFolder(), resource).exists()) {
        plugin.saveResource(resource, false);
      }
    }
    for (String resource : SPLIT_RESOURCES) {
      if (!new File(plugin.getDataFolder(), resource).exists()) {
        plugin.saveResource(resource, false);
      }
    }
    migrateConfigToSplitFiles();
    for (String resource : PLAIN_RESOURCES) {
      File file = new File(plugin.getDataFolder(), resource);
      if (file.exists() && !resource.equals("config.yml")) {
        backfillMissingKeys(resource, file);
      }
    }
    for (String resource : SPLIT_RESOURCES) {
      File file = new File(plugin.getDataFolder(), resource);
      if (file.exists()) {
        backfillMissingKeys(resource, file);
      }
    }
    plugin.reloadConfig();
    ensureRolePermission();
    this.messages = new Messages(plugin);
    this.sounds = new SoundProfile(plugin);
    this.roles = new RoleConfig(plugin);
    reload();
  }

  /**
   * Adds keys that exist in the bundled resource but not yet in the server file. Existing values,
   * unknown keys and comments are kept. Invalid files are left untouched.
   */
  private void backfillMissingKeys(String resource, File file) {
    try (InputStream stream = plugin.getResource(resource)) {
      if (stream == null) {
        return;
      }
      YamlConfiguration bundled = YamlConfigFiles.loadDefaults(stream);
      YamlConfiguration existing = YamlConfigFiles.loadStrict(file.toPath());
      if (!YamlConfigFiles.mergeMissing(bundled, existing)) {
        return;
      }
      if (YamlConfigFiles.writeAtomically(file.toPath(), existing, plugin.getLogger())) {
        plugin.getLogger().info("Added new default keys to " + resource);
      }
    } catch (InvalidConfigurationException exception) {
      plugin
          .getLogger()
          .warning(
              "Could not read " + resource + "; file left unchanged: " + exception.getMessage());
    } catch (Exception exception) {
      plugin
          .getLogger()
          .warning(
              "Could not update " + resource + "; file left unchanged: " + exception.getMessage());
    }
  }

  /** Adds required admin permissions to old roles.yml files. */
  private void ensureRolePermission() {
    File file = new File(plugin.getDataFolder(), "roles.yml");
    if (!file.exists()) {
      return;
    }
    try {
      YamlConfiguration yaml = YamlConfigFiles.loadStrict(file.toPath());
      List<String> admin = new ArrayList<>(yaml.getStringList("roles.admin.permissions"));
      if (admin.isEmpty()) {
        return;
      }
      boolean changed = false;
      for (String required : List.of("fractured.lobby.bypass", "fractured.clanglobal")) {
        if (!admin.contains(required)) {
          admin.add(required);
          changed = true;
        }
      }
      if (!changed) {
        return;
      }
      yaml.set("roles.admin.permissions", admin);
      if (!YamlConfigFiles.writeAtomically(file.toPath(), yaml, plugin.getLogger())) {
        plugin.getLogger().warning("Could not update roles.yml; file left unchanged.");
      }
    } catch (Exception exception) {
      plugin
          .getLogger()
          .warning("Could not update roles.yml; file left unchanged: " + exception.getMessage());
    }
  }

  /**
   * Moves settings from the old split config files into config.yml once, keeping existing values.
   * Each old file is deleted only after config.yml has been written with its values.
   */
  private boolean migrateLegacyFiles() {
    File folder = plugin.getDataFolder();
    FileConfiguration config = plugin.getConfig();
    List<File> migrated = new ArrayList<>();
    boolean changed = false;
    changed |= migrateSection(folder, config, "clans.yml", "clans", "clans", migrated);
    changed |=
        migrateSection(
            folder, config, "dimensions.yml", "dimensions", "clans.dimensions", migrated);
    changed |= migrateSection(folder, config, "lobby.yml", "lobby", "lobby", migrated);
    changed |= migrateSection(folder, config, "chat.yml", "chat", "chat", migrated);
    changed |= migrateSection(folder, config, "combat.yml", "combat", "combat", migrated);
    changed |=
        migrateSection(folder, config, "borders.yml", "world-border", "world-border", migrated);
    changed |=
        migrateSection(folder, config, "performance.yml", "performance", "performance", migrated);
    changed |= migrateSection(folder, config, "kits.yml", "kits", "kits", migrated);
    changed |= migrateRoot(folder, config, "auth.yml", "auth", migrated);
    changed |= migrateRoot(folder, config, "scoreboard.yml", "scoreboard", migrated);
    changed |= migrateSounds(folder, config, migrated);
    if (changed) {
      try {
        plugin.saveConfig();
      } catch (RuntimeException exception) {
        plugin
            .getLogger()
            .warning("Could not merge old config files into config.yml: " + exception.getMessage());
        return false;
      }
    }
    for (File file : migrated) {
      if (!file.delete()) {
        plugin.getLogger().warning("Could not delete old config file " + file.getName());
      }
    }
    // Obsolete files that carry no settings used by the plugin.
    for (String obsolete : List.of("colours.yml", "modules.yml")) {
      File file = new File(folder, obsolete);
      if (file.exists() && !file.delete()) {
        plugin.getLogger().warning("Could not delete obsolete config file " + obsolete);
      }
    }
    return changed;
  }

  private boolean migrateSection(
      File folder,
      FileConfiguration config,
      String fileName,
      String sourceBase,
      String targetBase,
      List<File> migrated) {
    File file = new File(folder, fileName);
    if (!file.exists()) {
      return false;
    }
    try {
      YamlConfiguration source = YamlConfigFiles.loadStrict(file.toPath());
      ConfigurationSection sourceSection =
          sourceBase == null ? null : source.getConfigurationSection(sourceBase);
      ConfigurationSection target = config.getConfigurationSection(targetBase);
      if (target == null) {
        target = config.createSection(targetBase);
      }
      boolean changed = copySection(sourceSection == null ? source : sourceSection, target);
      migrated.add(file);
      return changed;
    } catch (Exception exception) {
      plugin
          .getLogger()
          .warning(
              "Could not migrate " + fileName + "; file left unchanged: " + exception.getMessage());
      return false;
    }
  }

  private boolean migrateRoot(
      File folder,
      FileConfiguration config,
      String fileName,
      String targetBase,
      List<File> migrated) {
    File file = new File(folder, fileName);
    if (!file.exists()) {
      return false;
    }
    try {
      YamlConfiguration source = YamlConfigFiles.loadStrict(file.toPath());
      ConfigurationSection target = config.getConfigurationSection(targetBase);
      if (target == null) {
        target = config.createSection(targetBase);
      }
      boolean changed = copySection(source, target);
      migrated.add(file);
      return changed;
    } catch (Exception exception) {
      plugin
          .getLogger()
          .warning(
              "Could not migrate " + fileName + "; file left unchanged: " + exception.getMessage());
      return false;
    }
  }

  private boolean migrateSounds(File folder, FileConfiguration config, List<File> migrated) {
    File file = new File(folder, "sounds.yml");
    if (!file.exists()) {
      return false;
    }
    try {
      YamlConfiguration source = YamlConfigFiles.loadStrict(file.toPath());
      ConfigurationSection target = config.getConfigurationSection("sounds");
      if (target == null) {
        target = config.createSection("sounds");
      }
      boolean changed = false;
      if (source.contains("enabled")) {
        target.set("enabled", source.getBoolean("enabled", true));
        changed = true;
      }
      ConfigurationSection events = source.getConfigurationSection("sounds");
      if (events != null) {
        changed |= copySection(events, target);
      }
      migrated.add(file);
      return changed;
    } catch (Exception exception) {
      plugin
          .getLogger()
          .warning("Could not migrate sounds.yml; file left unchanged: " + exception.getMessage());
      return false;
    }
  }

  private boolean copySection(ConfigurationSection source, ConfigurationSection target) {
    boolean changed = false;
    for (String key : source.getKeys(true)) {
      if (source.isConfigurationSection(key)) {
        continue;
      }
      target.set(key, source.get(key));
      changed = true;
    }
    return changed;
  }

  public void reload() {
    plugin.reloadConfig();
    loadSplitConfigs();
    effective = new YamlConfiguration();
    ConfigurationSection cfg = plugin.getConfig();
    for (String key : cfg.getKeys(true)) {
      if (cfg.isConfigurationSection(key)) {
        continue;
      }
      effective.set(key, cfg.get(key));
    }
    overlaySplit("kits.yml", "kits", "kits");
    overlaySplit("auth.yml", "auth", "auth");
    overlaySplit("lobby.yml", "lobby", "lobby");
    overlaySplit("scoreboard.yml", "scoreboard", "scoreboard");
    overlaySplit("clans.yml", "clans", "clans");
    YamlConfiguration dims = splitConfigs.get("dimensions.yml");
    if (dims != null) {
      ConfigurationSection dimsSection = dims.getConfigurationSection("dimensions");
      if (dimsSection != null) {
        for (String key : dimsSection.getKeys(true)) {
          if (dimsSection.isConfigurationSection(key)) {
            continue;
          }
          effective.set("clans.dimensions." + key, dimsSection.get(key));
        }
      }
    }
    messages.reload();
    sounds.reload();
    roles.reload();
  }

  public Messages messages() {
    return messages;
  }

  public SoundProfile sounds() {
    return sounds;
  }

  public RoleConfig roles() {
    return roles;
  }

  public boolean debug() {
    return effective.getBoolean("debug", false);
  }

  public String getString(String path, String fallback) {
    if (path == null) {
      return fallback;
    }
    return effective.getString(path, fallback);
  }

  public boolean getBoolean(String path, boolean fallback) {
    if (path == null) {
      return fallback;
    }
    return effective.getBoolean(path, fallback);
  }

  public int getInt(String path, int fallback) {
    if (path == null) {
      return fallback;
    }
    return effective.getInt(path, fallback);
  }

  public long getLong(String path, long fallback) {
    if (path == null) {
      return fallback;
    }
    return effective.getLong(path, fallback);
  }

  public double getDouble(String path, double fallback) {
    if (path == null) {
      return fallback;
    }
    return effective.getDouble(path, fallback);
  }

  public List<String> getStringList(String path) {
    if (path == null) {
      return List.of();
    }
    return effective.getStringList(path);
  }

  public ConfigurationSection getSection(String path) {
    if (path == null) {
      return null;
    }
    return effective.getConfigurationSection(path);
  }

  /** Writes a setting to config.yml. Call saveFile(path) afterwards. */
  public void set(String path, Object value) {
    if (path == null) {
      return;
    }
    effective.set(path, value);
    SplitOwner owner = ownerOf(path);
    if (owner == null) {
      plugin.getConfig().set(path, value);
    } else {
      YamlConfiguration split = splitConfigs.get(owner.file);
      if (split != null) {
        split.set(owner.path, value);
      }
    }
  }

  /** Saves config.yml. */
  public void saveFile(String path) {
    SplitOwner owner = ownerOf(path);
    if (owner == null) {
      try {
        plugin.saveConfig();
      } catch (RuntimeException exception) {
        plugin.getLogger().warning("Could not save config.yml: " + exception.getMessage());
      }
      return;
    }
    File file = new File(plugin.getDataFolder(), owner.file);
    YamlConfiguration split = splitConfigs.get(owner.file);
    if (split == null) {
      return;
    }
    if (!YamlConfigFiles.writeAtomically(file.toPath(), split, plugin.getLogger())) {
      plugin.getLogger().warning("Could not save " + owner.file + "; file left unchanged.");
    }
  }

  public boolean moduleEnabled(String id, boolean fallback) {
    return effective.getBoolean("modules." + id + ".enabled", fallback);
  }

  /** Server root folder (the folder that contains plugins/). */
  public Path serverRoot() {
    Path dataFolder = plugin.getDataFolder().toPath().toAbsolutePath().normalize();
    Path parent = dataFolder.getParent();
    Path root = parent == null ? dataFolder : parent.getParent();
    return root == null ? dataFolder : root;
  }

  /** Configures lobby world path validation: returns an error message or null when valid. */
  public String validateLobbyWorldPath() {
    if (getBoolean("lobby.proxy.enabled", false)) {
      String serverName = getString("lobby.proxy.server-name", "lobby");
      if (serverName == null || serverName.isBlank()) {
        return "lobby.proxy.server-name is empty. Set it to your Velocity lobby server name.";
      }
      return null;
    }
    String raw = getString("lobby.world-path", "");
    if (raw == null || raw.isBlank()) {
      return "lobby.world-path is empty. Set it to the lobby world folder inside the server folder.";
    }
    Path relative = Path.of(raw.trim());
    Path resolved = (relative.isAbsolute() ? relative : serverRoot().resolve(relative)).normalize();
    if (!resolved.startsWith(serverRoot())) {
      return "lobby.world-path '" + raw + "' points outside the server folder.";
    }
    if (!Files.isDirectory(resolved)) {
      return "lobby.world-path '" + raw + "' does not exist (expected folder " + resolved + ").";
    }
    if (!Files.isRegularFile(resolved.resolve("level.dat"))) {
      return "lobby.world-path '" + raw + "' is not a Minecraft world (level.dat not found).";
    }
    try {
      if (Bukkit.getWorld(resolved.getFileName().toString()) == null) {
        return null;
      }
    } catch (RuntimeException ignored) {
      // World lookup is only available on a running server.
    }
    return null;
  }

  /** Validates configuration values and returns a list of human-readable issues. */
  public List<String> validate() {
    List<String> issues = new ArrayList<>();
    String lobbyIssue = validateLobbyWorldPath();
    if (lobbyIssue != null) {
      issues.add(lobbyIssue);
    }
    requirePositive(issues, "homes.default-limit", getInt("homes.default-limit", 3));
    requirePositive(
        issues,
        "security.rate-limit.commands.limit",
        getInt("security.rate-limit.commands.limit", 8));
    requirePositive(
        issues, "security.rate-limit.chat.limit", getInt("security.rate-limit.chat.limit", 4));
    requirePositive(
        issues, "auction.max-listings-per-player", getInt("auction.max-listings-per-player", 15));
    requirePositive(
        issues, "orders.max-orders-per-player", getInt("orders.max-orders-per-player", 10));
    requirePositive(issues, "chat.max-length", getInt("chat.max-length", 256));
    int maxLength = getInt("chat.max-length", 256);
    if (maxLength > 1024) {
      issues.add("chat.max-length should be 1024 or less (found " + maxLength + ").");
    }
    requirePositive(
        issues, "chat.spam.min-interval-millis", getInt("chat.spam.min-interval-millis", 1500));
    requirePositive(issues, "chat.repeat.history-size", getInt("chat.repeat.history-size", 5));
    double threshold = getDouble("chat.repeat.similarity-threshold", 0.85);
    if (threshold < 0.0 || threshold > 1.0) {
      issues.add(
          "chat.repeat.similarity-threshold must be between 0 and 1 (found " + threshold + ").");
    }
    requirePositive(issues, "clans.max-clans", getInt("clans.max-clans", 3));
    int maxClans = getInt("clans.max-clans", 3);
    if (maxClans > 3) {
      issues.add("clans.max-clans may not exceed 3 (one per dimension); found " + maxClans + ".");
    }
    requirePositive(
        issues, "clans.war.duration-minutes", getLong("clans.war.duration-minutes", 30));
    requirePositive(
        issues, "clans.war.declare-expire-minutes", getLong("clans.war.declare-expire-minutes", 5));
    if (getInt("clans.war.kills-to-win", 0) < 0) {
      issues.add("clans.war.kills-to-win cannot be negative (use 0 for no kill limit).");
    }
    requirePositive(
        issues, "clans.leader-totem.max-uses", getInt("clans.leader-totem.max-uses", 1000));
    int minRadius = getInt("clans.rtp.min-radius", 100);
    int maxRadius = getInt("clans.rtp.max-radius", 1000);
    if (minRadius < 0) {
      issues.add("clans.rtp.min-radius cannot be negative (found " + minRadius + ").");
    }
    if (maxRadius <= 0 || maxRadius < minRadius) {
      issues.add(
          "clans.rtp.max-radius must be greater than min-radius (found "
              + maxRadius
              + " < "
              + minRadius
              + ").");
    }
    requirePositive(issues, "clans.rtp.attempts", getInt("clans.rtp.attempts", 12));
    for (String dimension : List.of("overworld", "nether", "end")) {
      requirePositive(
          issues,
          "world-border." + dimension + ".default-size",
          getLong("world-border." + dimension + ".default-size", 6000));
      String clan = getString("clans.dimensions." + dimension + ".clan", "");
      String leader = getString("clans.dimensions." + dimension + ".leader", "");
      boolean hasClan = clan != null && !clan.isBlank();
      boolean hasLeader = leader != null && !leader.isBlank();
      if (!hasClan && hasLeader) {
        issues.add(
            "clans.dimensions."
                + dimension
                + " has a leader but no clan name; the clan will not be created.");
      }
      String color = getString("clans.dimensions." + dimension + ".color", "");
      if (hasClan && color != null && !color.isBlank()) {
        if (com.fracturedsmp.modules.clans.ClanModule.ClanColor.parse(color, null) == null) {
          issues.add(
              "clans.dimensions." + dimension + ".color '" + color + "' is not a valid colour.");
        }
      }
    }
    requirePositive(
        issues,
        "performance.redstone.max-events-per-second",
        getInt("performance.redstone.max-events-per-second", 300));
    requirePositive(
        issues,
        "performance.redstone.cooldown-seconds",
        getInt("performance.redstone.cooldown-seconds", 5));
    requirePositive(
        issues,
        "performance.block-updates.max-per-player-per-second",
        getInt("performance.block-updates.max-per-player-per-second", 40));
    requirePositive(
        issues,
        "performance.entities.max-per-chunk",
        getInt("performance.entities.max-per-chunk", 200));
    requirePositive(
        issues,
        "performance.notifications.log-cooldown-seconds",
        getInt("performance.notifications.log-cooldown-seconds", 30));
    return issues;
  }

  private void requirePositive(List<String> issues, String path, long value) {
    if (value <= 0) {
      issues.add(path + " must be greater than 0 (found " + value + ").");
    }
  }

  private void requirePositive(List<String> issues, String path, double value) {
    if (value <= 0) {
      issues.add(path + " must be greater than 0 (found " + value + ").");
    }
  }

  public String currencySymbol() {
    return getString("economy.currency-symbol", "$");
  }

  public String formatMoney(long cents) {
    return Money.format(cents, currencySymbol());
  }

  public long startingBalanceCents() {
    String raw = getString("economy.starting-balance", "0");
    try {
      long cents = Money.parseCents(raw);
      return Math.max(0, cents);
    } catch (RuntimeException exception) {
      plugin.getLogger().warning("Invalid economy.starting-balance: " + raw);
      return 0;
    }
  }

  public int commandRateLimit() {
    return Math.max(1, getInt("security.rate-limit.commands.limit", 8));
  }

  public long commandRateWindowMillis() {
    return Math.max(1, getLong("security.rate-limit.commands.window-seconds", 5)) * 1000L;
  }

  public boolean staffRateLimitBypass() {
    return getBoolean("security.rate-limit.staff-bypass", true);
  }

  public List<String> freezeAllowedCommands() {
    List<String> configured = getStringList("security.freeze.allowed-commands");
    if (configured.isEmpty()) {
      return List.of("msg", "reply", "settings");
    }
    return configured;
  }

  public boolean freezePreventMovement() {
    return getBoolean("security.freeze.prevent-movement", true);
  }

  public int defaultHomeLimit() {
    return Math.max(1, getInt("homes.default-limit", 3));
  }

  public StorageProvider createStorageProvider(Logger logger) {
    StorageType type = StorageType.fromString(getString("storage.type", "sqlite"));
    if (type == StorageType.MYSQL) {
      return new MySqlStorageProvider(
          envString("storage.mysql.host", "127.0.0.1"),
          getInt("storage.mysql.port", 3306),
          envString("storage.mysql.database", "fracturedsmp"),
          envString("storage.mysql.username", "fracturedsmp"),
          envString("storage.mysql.password", ""),
          getBoolean("storage.mysql.ssl", false),
          getBoolean("storage.mysql.allow-public-key-retrieval", true));
    }
    String configured = getString("storage.sqlite.file", "fracturedsmp/fracturedsmp.db");
    if (configured == null || configured.isBlank()) {
      configured = "fracturedsmp/fracturedsmp.db";
    }
    Path dataFolder = plugin.getDataFolder().toPath().toAbsolutePath().normalize();
    Path serverRoot =
        dataFolder.getParent() == null ? dataFolder : dataFolder.getParent().getParent();
    if (serverRoot == null) {
      serverRoot = dataFolder;
    }
    Path configuredPath = Path.of(configured);
    Path database =
        (configuredPath.isAbsolute() ? configuredPath : serverRoot.resolve(configured)).normalize();
    if (database.startsWith(dataFolder)) {
      logger.warning(
          "storage.sqlite.file points inside the plugins folder ("
              + database
              + "). Updates may delete it. Use a path outside plugins/, e.g. "
              + "fracturedsmp/fracturedsmp.db");
    }
    migrateLegacyDatabase(dataFolder, database, logger);
    return new SQLiteStorageProvider(database, logger);
  }

  /**
   * Copies an old database from plugins/FracturedSMP to the new server folder path once. The old
   * files are kept as a backup. Existing destination files are never overwritten.
   */
  private void migrateLegacyDatabase(Path dataFolder, Path database, Logger logger) {
    if (Files.exists(database)) {
      return;
    }
    Path legacy = dataFolder.resolve("fracturedsmp.db");
    if (!Files.exists(legacy)) {
      return;
    }
    List<Path> tempFiles = new ArrayList<>();
    List<Path> copiedSidecars = new ArrayList<>();
    try {
      if (database.getParent() != null) {
        Files.createDirectories(database.getParent());
      }
      Path tempMain =
          Files.createTempFile(database.getParent(), database.getFileName().toString(), ".tmp");
      tempFiles.add(tempMain);
      Files.copy(legacy, tempMain, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
      if (Files.size(tempMain) != Files.size(legacy)) {
        throw new java.io.IOException("copied database size does not match original");
      }
      Map<Path, Path> sidecars = new LinkedHashMap<>();
      for (String suffix : List.of("-wal", "-shm")) {
        Path source = dataFolder.resolve("fracturedsmp.db" + suffix);
        if (!Files.exists(source)) {
          continue;
        }
        Path target = database.resolveSibling(database.getFileName() + suffix);
        if (Files.exists(target)) {
          continue;
        }
        Path tempSidecar =
            Files.createTempFile(
                database.getParent(), database.getFileName().toString() + suffix, ".tmp");
        tempFiles.add(tempSidecar);
        Files.copy(source, tempSidecar, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        sidecars.put(tempSidecar, target);
      }
      for (Map.Entry<Path, Path> entry : sidecars.entrySet()) {
        Files.move(entry.getKey(), entry.getValue());
        copiedSidecars.add(entry.getValue());
      }
      Files.move(tempMain, database);
      tempFiles.clear();
      logger.info("Copied old database from " + legacy + " to " + database + " (original kept).");
    } catch (Exception exception) {
      for (Path path : tempFiles) {
        try {
          Files.deleteIfExists(path);
        } catch (Exception ignored) {
          // Cleanup of our temporary files only. Original files are never touched.
        }
      }
      for (Path path : copiedSidecars) {
        try {
          Files.deleteIfExists(path);
        } catch (Exception ignored) {
          // These files were created by this migration attempt.
        }
      }
      logger.warning(
          "Could not copy old database from "
              + legacy
              + " to "
              + database
              + ": "
              + exception.getMessage()
              + ". Original database was not changed.");
    }
  }

  private void loadSplitConfigs() {
    splitConfigs.clear();
    for (String resource : SPLIT_RESOURCES) {
      File file = new File(plugin.getDataFolder(), resource);
      YamlConfiguration yaml = new YamlConfiguration();
      if (file.exists()) {
        try {
          yaml = YamlConfigFiles.loadStrict(file.toPath());
        } catch (Exception exception) {
          plugin
              .getLogger()
              .warning(
                  "Could not read " + resource + "; using defaults: " + exception.getMessage());
          yaml = new YamlConfiguration();
        }
      } else {
        try (InputStream stream = plugin.getResource(resource)) {
          if (stream != null) {
            yaml = YamlConfigFiles.loadDefaults(stream);
          }
        } catch (Exception exception) {
          plugin
              .getLogger()
              .warning("Could not load default " + resource + ": " + exception.getMessage());
        }
      }
      splitConfigs.put(resource, yaml);
    }
  }

  private void overlaySplit(String file, String sourceTop, String targetTop) {
    YamlConfiguration split = splitConfigs.get(file);
    if (split == null) {
      return;
    }
    ConfigurationSection section = split.getConfigurationSection(sourceTop);
    if (section == null) {
      return;
    }
    for (String key : section.getKeys(true)) {
      if (section.isConfigurationSection(key)) {
        continue;
      }
      effective.set(targetTop + "." + key, section.get(key));
    }
  }

  private void migrateConfigToSplitFiles() {
    File folder = plugin.getDataFolder();
    File configFile = new File(folder, "config.yml");
    if (!configFile.exists()) {
      return;
    }
    YamlConfiguration rawConfig;
    try {
      // Load strictly from disk WITHOUT bundled defaults so JAR defaults never overwrite user files.
      rawConfig = YamlConfigFiles.loadStrict(configFile.toPath());
    } catch (Exception exception) {
      plugin
          .getLogger()
          .warning("Could not inspect config.yml for split migration: " + exception.getMessage());
      return;
    }
    boolean changed = false;
    // dimensions first, so clans migration does not copy them
    if (rawConfig.isConfigurationSection("clans.dimensions")) {
      changed |=
          migrateSectionToSplit(
              folder, rawConfig, "clans.dimensions", "dimensions.yml", "dimensions", null);
    }
    changed |= migrateTopSection(folder, rawConfig, "kits", "kits.yml", "kits", null);
    changed |= migrateTopSection(folder, rawConfig, "auth", "auth.yml", "auth", null);
    changed |= migrateTopSection(folder, rawConfig, "lobby", "lobby.yml", "lobby", null);
    changed |=
        migrateTopSection(folder, rawConfig, "scoreboard", "scoreboard.yml", "scoreboard", null);
    changed |=
        migrateTopSection(
            folder, rawConfig, "clans", "clans.yml", "clans", List.of("dimensions"));
    if (changed) {
      if (!YamlConfigFiles.writeAtomically(configFile.toPath(), rawConfig, plugin.getLogger())) {
        plugin
            .getLogger()
            .warning("Could not save config.yml after split migration; original file left intact.");
      } else {
        plugin.reloadConfig();
      }
    }
  }

  private boolean migrateTopSection(
      File folder,
      YamlConfiguration rawConfig,
      String key,
      String fileName,
      String topKey,
      List<String> skip) {
    if (!rawConfig.isConfigurationSection(key)) {
      return false;
    }
    File file = new File(folder, fileName);
    boolean existedBefore = file.exists();
    if (!existedBefore) {
      try {
        plugin.saveResource(fileName, false);
      } catch (RuntimeException ignored) {
        // Resource may already exist.
      }
    }
    try {
      YamlConfiguration split = YamlConfigFiles.loadStrict(file.toPath());
      ConfigurationSection source = rawConfig.getConfigurationSection(key);
      if (source == null) {
        return false;
      }
      ConfigurationSection target = split.getConfigurationSection(topKey);
      if (target == null) {
        target = split.createSection(topKey);
      }
      boolean splitChanged = false;
      for (String leaf : source.getKeys(true)) {
        if (source.isConfigurationSection(leaf)) {
          continue;
        }
        if (skip != null) {
          boolean skipped = false;
          for (String prefix : skip) {
            if (leaf.equals(prefix) || leaf.startsWith(prefix + ".")) {
              skipped = true;
              break;
            }
          }
          if (skipped) {
            continue;
          }
        }
        // Never overwrite existing user-edited keys in an already-present split file.
        if (!existedBefore || !target.contains(leaf)) {
          target.set(leaf, source.get(leaf));
          splitChanged = true;
        }
      }
      if (splitChanged
          && !YamlConfigFiles.writeAtomically(file.toPath(), split, plugin.getLogger())) {
        return false;
      }
      rawConfig.set(key, null);
      return true;
    } catch (Exception exception) {
      plugin
          .getLogger()
          .warning("Could not migrate " + key + " to " + fileName + ": " + exception.getMessage());
      return false;
    }
  }

  private boolean migrateSectionToSplit(
      File folder,
      YamlConfiguration rawConfig,
      String path,
      String fileName,
      String topKey,
      List<String> skip) {
    if (!rawConfig.isConfigurationSection(path)) {
      return false;
    }
    File file = new File(folder, fileName);
    boolean existedBefore = file.exists();
    if (!existedBefore) {
      try {
        plugin.saveResource(fileName, false);
      } catch (RuntimeException ignored) {
        // Resource may already exist.
      }
    }
    try {
      YamlConfiguration split = YamlConfigFiles.loadStrict(file.toPath());
      ConfigurationSection source = rawConfig.getConfigurationSection(path);
      if (source == null) {
        return false;
      }
      ConfigurationSection target = split.getConfigurationSection(topKey);
      if (target == null) {
        target = split.createSection(topKey);
      }
      boolean splitChanged = false;
      for (String leaf : source.getKeys(true)) {
        if (source.isConfigurationSection(leaf)) {
          continue;
        }
        if (skip != null) {
          boolean skipped = false;
          for (String prefix : skip) {
            if (leaf.equals(prefix) || leaf.startsWith(prefix + ".")) {
              skipped = true;
              break;
            }
          }
          if (skipped) {
            continue;
          }
        }
        // Never overwrite existing user-edited keys in an already-present split file.
        if (!existedBefore || !target.contains(leaf)) {
          target.set(leaf, source.get(leaf));
          splitChanged = true;
        }
      }
      if (splitChanged
          && !YamlConfigFiles.writeAtomically(file.toPath(), split, plugin.getLogger())) {
        return false;
      }
      rawConfig.set(path, null);
      return true;
    } catch (Exception exception) {
      plugin
          .getLogger()
          .warning("Could not migrate " + path + " to " + fileName + ": " + exception.getMessage());
      return false;
    }
  }

  private record SplitOwner(String file, String path) {}

  private SplitOwner ownerOf(String path) {
    if (path == null) {
      return null;
    }
    if (path.equals("kits") || path.startsWith("kits.")) {
      return new SplitOwner("kits.yml", path);
    }
    if (path.equals("auth") || path.startsWith("auth.")) {
      return new SplitOwner("auth.yml", path);
    }
    if (path.equals("lobby") || path.startsWith("lobby.")) {
      return new SplitOwner("lobby.yml", path);
    }
    if (path.equals("scoreboard") || path.startsWith("scoreboard.")) {
      return new SplitOwner("scoreboard.yml", path);
    }
    if (path.equals("clans") || path.startsWith("clans.")) {
      if (path.equals("clans.dimensions") || path.startsWith("clans.dimensions.")) {
        String rest = path.substring("clans.dimensions".length());
        return new SplitOwner("dimensions.yml", "dimensions" + rest);
      }
      return new SplitOwner("clans.yml", path);
    }
    return null;
  }

  private String envString(String path, String fallback) {
    String value = getString(path, fallback);
    if (value == null) {
      return "";
    }
    String resolved = value;
    int start;
    while ((start = resolved.indexOf("${")) >= 0) {
      int end = resolved.indexOf('}', start + 2);
      if (end < 0) {
        break;
      }
      String variable = resolved.substring(start + 2, end);
      String replacement = System.getenv(variable);
      resolved =
          resolved.substring(0, start)
              + (replacement == null ? "" : replacement)
              + resolved.substring(end + 1);
    }
    return resolved;
  }
}
