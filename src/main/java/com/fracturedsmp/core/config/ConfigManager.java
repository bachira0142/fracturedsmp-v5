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
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;

/**
 * Owns configuration. Shared settings live in config.yml, visible text in messages.yml, roles and
 * permissions in roles.yml, and feature settings in their split files (kits.yml, auth.yml,
 * lobby.yml, scoreboard.yml, clans.yml, dimensions.yml, sell.yml). Legacy single-section files are
 * merged into config.yml once and removed after a verified save; legacy sections still present in
 * config.yml are moved into their split files.
 */
public final class ConfigManager {
  private static final List<String> SPLIT_RESOURCES =
      List.of(
          "kits.yml",
          "auth.yml",
          "lobby.yml",
          "scoreboard.yml",
          "clans.yml",
          "dimensions.yml",
          "sell.yml",
          "theme.yml");

  private final FracturedSMPPlugin plugin;
  private YamlConfiguration effective = new YamlConfiguration();
  private final Map<String, YamlConfiguration> splitConfigs = new LinkedHashMap<>();
  private final Messages messages;
  private final SoundProfile sounds;
  private final RoleConfig roles;

  public ConfigManager(FracturedSMPPlugin plugin) {
    this.plugin = plugin;
    File folder = plugin.getDataFolder();
    if (!folder.exists() && !folder.mkdirs()) {
      plugin.getLogger().warning("Could not create plugin data folder " + folder);
    }
    ensureConfigFile("config.yml", new File(folder, "config.yml"));
    safeReloadBukkitConfig();
    boolean legacyChanged = migrateLegacyFiles();
    if (legacyChanged) {
      safeReloadBukkitConfig();
    }
    migrateConfigToSplitFiles();
    safeReloadBukkitConfig();
    for (String resource : List.of("messages.yml", "roles.yml")) {
      ensureConfigFile(resource, new File(folder, resource));
    }
    for (String resource : SPLIT_RESOURCES) {
      ensureConfigFile(resource, new File(folder, resource));
    }
    safeReloadBukkitConfig();
    ensureRolePermission();
    this.messages = new Messages(plugin);
    this.sounds = new SoundProfile(plugin);
    this.roles = new RoleConfig(plugin);
    reload();
  }

  /**
   * Creates missing files from bundled defaults and brings existing files up to date: strict YAML
   * validation, schema migration, missing-key backfill, and backup + atomic save when changed.
   * Existing values, unknown keys and comments are always kept; invalid files are left untouched.
   */
  private boolean ensureConfigFile(String resource, File file) {
    YamlConfiguration bundled = null;
    try (InputStream stream = plugin.getResource(resource)) {
      if (stream != null) {
        bundled = YamlConfigFiles.loadDefaults(stream);
      }
    } catch (Exception exception) {
      plugin
          .getLogger()
          .warning("Could not read bundled default " + resource + ": " + exception.getMessage());
    }
    if (bundled != null && resource.equals("config.yml")) {
      // Split feature files own these sections. They exist in the bundled config.yml resource for
      // reference and legacy migration, but must not be re-added to config.yml after being moved.
      for (String splitKey : List.of("kits", "auth", "lobby", "scoreboard", "clans")) {
        bundled.set(splitKey, null);
      }
    }
    if (!file.exists()) {
      if (bundled == null) {
        return false;
      }
      YamlConfigFiles.migrateSchema(bundled, YamlConfigFiles.CURRENT_SCHEMA_VERSION, null);
      if (YamlConfigFiles.writeAtomically(file.toPath(), bundled, plugin.getLogger(), false)) {
        plugin.getLogger().info("Created " + resource + " from bundled defaults");
        return true;
      }
      return false;
    }
    YamlConfiguration existing;
    try {
      existing = YamlConfigFiles.loadStrict(file.toPath());
    } catch (Exception exception) {
      plugin
          .getLogger()
          .warning(
              "Could not read "
                  + resource
                  + "; file left unchanged and last valid values are used: "
                  + exception.getMessage());
      return false;
    }
    int version = YamlConfigFiles.schemaVersion(existing);
    if (version > YamlConfigFiles.CURRENT_SCHEMA_VERSION) {
      plugin
          .getLogger()
          .warning(
              resource
                  + " has newer config-version "
                  + version
                  + " (plugin supports "
                  + YamlConfigFiles.CURRENT_SCHEMA_VERSION
                  + "); file left unchanged.");
      return false;
    }
    boolean changed =
        YamlConfigFiles.migrateSchema(
            existing, YamlConfigFiles.CURRENT_SCHEMA_VERSION, migrationsFor(resource));
    if (bundled != null) {
      changed |= YamlConfigFiles.mergeMissing(bundled, existing);
    }
    if (!changed) {
      return false;
    }
    if (YamlConfigFiles.writeAtomically(file.toPath(), existing, plugin.getLogger())) {
      plugin
          .getLogger()
          .info(
              "Updated "
                  + resource
                  + " with new defaults/schema v"
                  + YamlConfigFiles.schemaVersion(existing)
                  + " (original backed up)");
      return true;
    }
    return false;
  }

  /** Schema migrations keyed by target version. Version 1 is the baseline for all files. */
  private Map<Integer, java.util.function.Consumer<YamlConfiguration>> migrationsFor(
      String resource) {
    return Map.of();
  }

  /**
   * Reloads config.yml only when it is valid; otherwise the last valid in-memory config is kept.
   */
  private void safeReloadBukkitConfig() {
    File configFile = new File(plugin.getDataFolder(), "config.yml");
    if (!configFile.exists()) {
      return;
    }
    try {
      YamlConfigFiles.loadStrict(configFile.toPath());
      plugin.reloadConfig();
    } catch (Exception exception) {
      plugin
          .getLogger()
          .warning(
              "Could not read config.yml; file left unchanged and last valid/default values are "
                  + "used: "
                  + exception.getMessage());
      if (plugin.getConfig().getKeys(false).isEmpty()) {
        try (InputStream stream = plugin.getResource("config.yml")) {
          if (stream != null) {
            YamlConfiguration defaults = YamlConfigFiles.loadDefaults(stream);
            for (String key : defaults.getKeys(true)) {
              if (!defaults.isConfigurationSection(key)) {
                plugin.getConfig().set(key, defaults.get(key));
              }
            }
          }
        } catch (Exception ignored) {
          // Fallback defaults are best-effort; the user's invalid file stays untouched on disk.
        }
      }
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
      for (String required :
          List.of("fractured.lobby.bypass", "fractured.clanglobal", "fractured.uuid.lookup")) {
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
    // Only truly obsolete single-section files from older versions are merged into config.yml.
    // Active split files (kits, auth, lobby, scoreboard, clans, dimensions, sell) stay in their own
    // files; migrateConfigToSplitFiles moves legacy sections out of config.yml.
    changed |= migrateSection(folder, config, "chat.yml", "chat", "chat", migrated);
    changed |= migrateSection(folder, config, "combat.yml", "combat", "combat", migrated);
    changed |=
        migrateSection(folder, config, "borders.yml", "world-border", "world-border", migrated);
    changed |=
        migrateSection(folder, config, "performance.yml", "performance", "performance", migrated);
    changed |= migrateSounds(folder, config, migrated);
    if (changed) {
      if (!writeConfigAtomically()) {
        plugin
            .getLogger()
            .warning(
                "Could not safely merge old config files into config.yml; old files were kept.");
        return false;
      }
      try {
        YamlConfigFiles.loadStrict(new File(folder, "config.yml").toPath());
      } catch (Exception exception) {
        plugin
            .getLogger()
            .warning(
                "Merged config.yml failed verification; old files were kept: "
                    + exception.getMessage());
        return false;
      }
      for (File file : migrated) {
        String backup =
            YamlConfigFiles.backupTimestamped(file.toPath(), plugin.getLogger())
                .map(Path::getFileName)
                .map(Path::toString)
                .orElse("none");
        if (!file.delete()) {
          plugin.getLogger().warning("Could not delete migrated old config file " + file.getName());
        } else {
          plugin
              .getLogger()
              .info("Migrated " + file.getName() + " into config.yml (backup: " + backup + ")");
        }
      }
    }
    // Obsolete files that carry no settings used by the plugin anymore.
    for (String obsolete : List.of("colours.yml", "modules.yml", "lobbybeautify.yml")) {
      File file = new File(folder, obsolete);
      if (!file.exists()) {
        continue;
      }
      String backup =
          YamlConfigFiles.backupTimestamped(file.toPath(), plugin.getLogger())
              .map(Path::getFileName)
              .map(Path::toString)
              .orElse("none");
      if (file.delete()) {
        plugin.getLogger().info("Removed obsolete " + obsolete + " (backup: " + backup + ")");
      } else {
        plugin.getLogger().warning("Could not delete obsolete config file " + obsolete);
      }
    }
    return changed;
  }

  private boolean writeConfigAtomically() {
    FileConfiguration config = plugin.getConfig();
    if (config instanceof YamlConfiguration yaml) {
      return YamlConfigFiles.writeAtomically(
          new File(plugin.getDataFolder(), "config.yml").toPath(), yaml, plugin.getLogger());
    }
    plugin.getLogger().warning("Could not save config.yml atomically; file left unchanged.");
    return false;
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
      if (changed) {
        migrated.add(file);
      }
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
      if (changed) {
        migrated.add(file);
      }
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
      if (changed) {
        migrated.add(file);
      }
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
    File folder = plugin.getDataFolder();
    if (folder != null) {
      ensureConfigFile("config.yml", new File(folder, "config.yml"));
      for (String resource : List.of("messages.yml", "roles.yml")) {
        ensureConfigFile(resource, new File(folder, resource));
      }
      for (String resource : SPLIT_RESOURCES) {
        ensureConfigFile(resource, new File(folder, resource));
      }
    }
    safeReloadBukkitConfig();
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
    Theme.load(splitConfigs.get("theme.yml"));
    messages.reload();
    sounds.reload();
    roles.reload();
    if (plugin.guiConfig() != null) {
      plugin.guiConfig().reload();
    }
  }

  /** Returns a read-only view of a loaded split config file such as sell.yml. */
  public YamlConfiguration splitConfig(String fileName) {
    return splitConfigs.get(fileName);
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

  /** Saves the file owning {@code path} atomically without creating runtime backups. */
  public void saveFile(String path) {
    if (path != null && SPLIT_RESOURCES.contains(path)) {
      saveSplit(path);
      return;
    }
    SplitOwner owner = ownerOf(path);
    if (owner == null) {
      FileConfiguration config = plugin.getConfig();
      if (config instanceof YamlConfiguration yaml) {
        if (!YamlConfigFiles.writeAtomically(
            new File(plugin.getDataFolder(), "config.yml").toPath(),
            yaml,
            plugin.getLogger(),
            false)) {
          plugin.getLogger().warning("Could not save config.yml; file left unchanged.");
        }
      } else {
        plugin.getLogger().warning("Could not save config.yml atomically; file left unchanged.");
      }
      return;
    }
    saveSplit(owner.file);
  }

  private void saveSplit(String fileName) {
    YamlConfiguration split = splitConfigs.get(fileName);
    if (split == null) {
      return;
    }
    File file = new File(plugin.getDataFolder(), fileName);
    if (!YamlConfigFiles.writeAtomically(file.toPath(), split, plugin.getLogger(), false)) {
      plugin.getLogger().warning("Could not save " + fileName + "; file left unchanged.");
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
        if (com.fracturedsmp.modules.clans.ClanColor.parse(color, null) == null) {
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
    Map<String, YamlConfiguration> loaded = new LinkedHashMap<>();
    for (String resource : SPLIT_RESOURCES) {
      File file = new File(plugin.getDataFolder(), resource);
      YamlConfiguration yaml = null;
      if (file.exists()) {
        try {
          yaml = YamlConfigFiles.loadStrict(file.toPath());
        } catch (Exception exception) {
          plugin
              .getLogger()
              .warning(
                  "Could not read "
                      + resource
                      + "; file left unchanged, using last valid values/defaults: "
                      + exception.getMessage());
        }
      }
      if (yaml == null) {
        YamlConfiguration previous = splitConfigs.get(resource);
        if (previous != null) {
          yaml = previous;
        } else {
          yaml = new YamlConfiguration();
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
      }
      loaded.put(resource, yaml);
    }
    splitConfigs.clear();
    splitConfigs.putAll(loaded);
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
    FileConfiguration config = plugin.getConfig();
    boolean changed = false;
    // dimensions first, so clans migration does not copy them
    if (config.contains("clans.dimensions")) {
      changed |=
          migrateSectionToSplit(
              folder, config, "clans.dimensions", "dimensions.yml", "dimensions", null);
    }
    changed |= migrateTopSection(folder, config, "kits", "kits.yml", "kits", null);
    changed |= migrateTopSection(folder, config, "auth", "auth.yml", "auth", null);
    changed |= migrateTopSection(folder, config, "lobby", "lobby.yml", "lobby", null);
    changed |=
        migrateTopSection(folder, config, "scoreboard", "scoreboard.yml", "scoreboard", null);
    changed |=
        migrateTopSection(folder, config, "clans", "clans.yml", "clans", List.of("dimensions"));
    // lobbybeautify was removed from the plugin; drop its legacy toggle and settings section after
    // config.yml is backed up below.
    if (config.contains("lobbybeautify")) {
      config.set("lobbybeautify", null);
      changed = true;
    }
    if (config.contains("modules.lobbybeautify")) {
      config.set("modules.lobbybeautify", null);
      changed = true;
    }
    if (changed) {
      if (!writeConfigAtomically()) {
        plugin
            .getLogger()
            .warning(
                "Could not save config.yml after split migration; remaining sections will migrate "
                    + "on next start.");
      }
    }
  }

  private boolean migrateTopSection(
      File folder,
      FileConfiguration config,
      String key,
      String fileName,
      String topKey,
      List<String> skip) {
    return migrateSectionToSplit(folder, config, key, fileName, topKey, skip);
  }

  private boolean migrateSectionToSplit(
      File folder,
      FileConfiguration config,
      String path,
      String fileName,
      String topKey,
      List<String> skip) {
    if (!config.contains(path)) {
      return false;
    }
    File file = new File(folder, fileName);
    boolean created = !file.exists();
    try {
      YamlConfiguration split;
      if (created) {
        try (InputStream stream = plugin.getResource(fileName)) {
          split = stream == null ? new YamlConfiguration() : YamlConfigFiles.loadDefaults(stream);
        }
      } else {
        split = YamlConfigFiles.loadStrict(file.toPath());
      }
      ConfigurationSection source = config.getConfigurationSection(path);
      if (source == null) {
        return false;
      }
      ConfigurationSection target = split.getConfigurationSection(topKey);
      if (target == null) {
        target = split.createSection(topKey);
      }
      boolean changed = false;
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
        // A freshly created split file takes the user's old config values over fresh defaults.
        // An existing split file is server customization and is only filled with missing keys.
        if (created || !target.contains(leaf)) {
          target.set(leaf, source.get(leaf));
          changed = true;
        }
      }
      if (!changed) {
        config.set(path, null);
        return true;
      }
      if (!YamlConfigFiles.writeAtomically(file.toPath(), split, plugin.getLogger())) {
        return false;
      }
      config.set(path, null);
      plugin
          .getLogger()
          .info(
              "Moved "
                  + path
                  + " into "
                  + fileName
                  + (created ? " (new file)" : " (filled missing keys only)"));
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
    if (path.equals("sell") || path.startsWith("sell.")) {
      return new SplitOwner("sell.yml", path);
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
