package com.fracturedlobby.config;

import com.fracturedlobby.db.LeaderboardDefinition;
import com.fracturedlobby.util.SqlSanitizer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Display;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;

/**
 * Typed configuration wrapper for FracturedLobby's config.yml.
 */
public final class LobbyConfig {

    public enum DatabaseType {
        MYSQL,
        SQLITE
    }

    public record ServerItemConfig(
        String id,
        String proxyName,
        int slot,
        Material material,
        String displayName,
        List<String> lore,
        String bedrockButton,
        String bedrockIconType,
        String bedrockIcon
    ) {}

    private final DatabaseType databaseType;
    private final String mysqlHost;
    private final int mysqlPort;
    private final String mysqlDatabase;
    private final String mysqlUsername;
    private final String mysqlPassword;
    private final boolean mysqlUseSsl;
    private final String mysqlParameters;
    private final String sqliteFile;
    private final String playersTable;
    private final String clansTable;
    private final int poolMaxSize;
    private final int poolMinIdle;
    private final long poolConnTimeoutMs;
    private final long poolIdleTimeoutMs;
    private final long poolMaxLifetimeMs;
    private final int dbRefreshSeconds;

    private final Map<String, LeaderboardDefinition> leaderboards;

    private final int proxyPollIntervalSeconds;
    private final int proxyConnectCooldownSeconds;
    private final String defaultSmpServer;

    private final String selectorTitle;
    private final int selectorSize;
    private final Material selectorFillerMaterial;
    private final String bedrockSelectorTitle;
    private final String bedrockSelectorContent;
    private final Map<String, ServerItemConfig> servers;

    private final boolean compassEnabled;
    private final int compassSlot;
    private final Material compassMaterial;
    private final String compassName;
    private final List<String> compassLore;

    private final boolean visibilityEnabled;
    private final int visibilitySlot;
    private final int visibilityCooldownSeconds;
    private final Material visibleMaterial;
    private final String visibleName;
    private final List<String> visibleLore;
    private final Material hiddenMaterial;
    private final String hiddenName;
    private final List<String> hiddenLore;

    private final boolean holoItemDisplayEnabled;
    private final double holoItemYOffset;
    private final float holoItemScale;
    private final int holoLineWidth;
    private final int holoBackgroundArgb;
    private final Display.Billboard holoBillboard;
    private final boolean holoShadowed;
    private final boolean holoSeeThrough;
    private final String holoFooter;

    private final int npcClickCooldownSeconds;

    private final boolean scoreboardEnabled;
    private final int scoreboardUpdateTicks;
    private final String scoreboardTitle;
    private final List<String> scoreboardLines;

    private final boolean tablistEnabled;
    private final int tablistUpdateTicks;
    private final List<String> tablistHeader;
    private final List<String> tablistFooter;

    private final boolean teleportOnJoin;
    private final boolean teleportOnRespawn;
    private final boolean adventureModeOnJoin;
    private final double voidYThreshold;
    private final boolean disablePvp;
    private final boolean disableDamage;
    private final boolean disableHunger;
    private final boolean disableBlockBreak;
    private final boolean disableBlockPlace;
    private final boolean disableItemDrop;
    private final boolean disableItemPickup;
    private final boolean disablePhysicalInteract;
    private final boolean disableWeather;
    private final boolean timeLockEnabled;
    private final long lockedTime;

    private final boolean doubleJumpEnabled;
    private final double doubleJumpVelocityY;
    private final double doubleJumpVelocityForward;
    private final long doubleJumpCooldownMs;
    private final String doubleJumpSound;
    private final float doubleJumpSoundVolume;
    private final float doubleJumpSoundPitch;
    private final Particle doubleJumpParticle;
    private final int doubleJumpParticleCount;

    private final String spawnWorld;
    private final double spawnX;
    private final double spawnY;
    private final double spawnZ;
    private final float spawnYaw;
    private final float spawnPitch;

    private final Map<String, String> messages;

    private LobbyConfig(FileConfiguration cfg, Logger logger) {
        String rawDbType = cfg.getString("database.type", "MYSQL");
        this.databaseType = "SQLITE".equalsIgnoreCase(rawDbType) ? DatabaseType.SQLITE : DatabaseType.MYSQL;
        this.mysqlHost = cfg.getString("database.mysql.host", "127.0.0.1");
        this.mysqlPort = cfg.getInt("database.mysql.port", 3306);
        this.mysqlDatabase = cfg.getString("database.mysql.database", "fractured_smp");
        this.mysqlUsername = cfg.getString("database.mysql.username", "root");
        this.mysqlPassword = cfg.getString("database.mysql.password", "");
        this.mysqlUseSsl = cfg.getBoolean("database.mysql.use-ssl", false);
        this.mysqlParameters = cfg.getString("database.mysql.parameters", "useUnicode=true&characterEncoding=utf8&autoReconnect=true");
        this.sqliteFile = cfg.getString("database.sqlite.file", "../FracturedSMP/plugins/FracturedSMP/database.db");
        this.playersTable = SqlSanitizer.requireValidIdentifier(
            cfg.getString("database.tables.players", "players"),
            "database.tables.players"
        );
        this.clansTable = SqlSanitizer.requireValidIdentifier(
            cfg.getString("database.tables.clans", "clans"),
            "database.tables.clans"
        );
        this.poolMaxSize = Math.max(1, cfg.getInt("database.pool.maximum-pool-size", 6));
        this.poolMinIdle = Math.max(1, Math.min(poolMaxSize, cfg.getInt("database.pool.minimum-idle", 2)));
        this.poolConnTimeoutMs = Math.max(1000L, cfg.getLong("database.pool.connection-timeout-ms", 5000L));
        this.poolIdleTimeoutMs = Math.max(10000L, cfg.getLong("database.pool.idle-timeout-ms", 300000L));
        this.poolMaxLifetimeMs = Math.max(30000L, cfg.getLong("database.pool.max-lifetime-ms", 1800000L));
        this.dbRefreshSeconds = Math.max(5, cfg.getInt("database.refresh-seconds", 30));

        Map<String, LeaderboardDefinition> parsedBoards = new LinkedHashMap<>();
        ConfigurationSection boardsSec = cfg.getConfigurationSection("leaderboards");
        if (boardsSec != null) {
            for (String key : boardsSec.getKeys(false)) {
                ConfigurationSection sec = boardsSec.getConfigurationSection(key);
                if (sec == null) {
                    continue;
                }
                try {
                    LeaderboardDefinition.BoardType type = LeaderboardDefinition.BoardType.fromString(sec.getString("type", "PLAYER_STAT"));
                    Material mat = parseMaterial(sec.getString("item-material", "NETHER_STAR"), Material.NETHER_STAR, logger);
                    LeaderboardDefinition def = new LeaderboardDefinition(
                        key.toLowerCase(),
                        type,
                        sec.getString("table", type == LeaderboardDefinition.BoardType.CLAN_MEMBERS ? clansTable : playersTable),
                        sec.getString("name-column", type == LeaderboardDefinition.BoardType.CLAN_MEMBERS ? "display_name" : "name"),
                        sec.getString("fallback-name-column", "name"),
                        sec.getString("value-column", "kills"),
                        sec.getString("prefix-column", "prefix"),
                        sec.getString("color-column", "color"),
                        sec.getString("members-column", "members"),
                        sec.getDouble("divisor", 1.0),
                        Math.max(0, sec.getInt("decimals", 0)),
                        sec.getString("prefix", ""),
                        sec.getString("suffix", ""),
                        Math.max(1, sec.getInt("limit", 10)),
                        sec.getString("title", "<gold><bold>" + key.toUpperCase() + "</bold></gold>"),
                        sec.getString("entry-format", "<gray>#{rank}</gray> <white>{name}</white> <dark_gray>-</dark_gray> <yellow>{value}</yellow>"),
                        sec.getString("empty-format", "<gray>#{rank}</gray> <dark_gray>---</dark_gray>"),
                        mat
                    );
                    parsedBoards.put(def.id(), def);
                } catch (IllegalArgumentException ex) {
                    logger.warning("Skipping invalid leaderboard '" + key + "': " + ex.getMessage());
                }
            }
        }
        this.leaderboards = Collections.unmodifiableMap(parsedBoards);

        this.proxyPollIntervalSeconds = Math.max(3, cfg.getInt("proxy.poll-interval-seconds", 10));
        this.proxyConnectCooldownSeconds = Math.max(0, cfg.getInt("proxy.connect-cooldown-seconds", 2));
        this.defaultSmpServer = cfg.getString("proxy.default-smp-server", "smp");

        this.selectorTitle = cfg.getString("selector-gui.title", "<dark_gray><bold>Servers</bold></dark_gray>");
        int rawSize = cfg.getInt("selector-gui.size", 27);
        int clampedSize = Math.max(9, Math.min(54, ((rawSize + 8) / 9) * 9));
        this.selectorSize = clampedSize;
        this.selectorFillerMaterial = parseMaterial(cfg.getString("selector-gui.filler-material", "BLACK_STAINED_GLASS_PANE"), Material.BLACK_STAINED_GLASS_PANE, logger);
        this.bedrockSelectorTitle = cfg.getString("selector-gui.bedrock-title", "Fractured Network");
        this.bedrockSelectorContent = cfg.getString("selector-gui.bedrock-content", "Select a server to join:");

        Map<String, ServerItemConfig> parsedServers = new LinkedHashMap<>();
        ConfigurationSection srvSec = cfg.getConfigurationSection("servers");
        if (srvSec != null) {
            for (String key : srvSec.getKeys(false)) {
                ConfigurationSection sec = srvSec.getConfigurationSection(key);
                if (sec == null) {
                    continue;
                }
                String proxyName = sec.getString("proxy-name", key);
                int slot = Math.max(0, Math.min(clampedSize - 1, sec.getInt("slot", 13)));
                Material mat = parseMaterial(sec.getString("material", "GRASS_BLOCK"), Material.GRASS_BLOCK, logger);
                parsedServers.put(key.toLowerCase(), new ServerItemConfig(
                    key.toLowerCase(),
                    proxyName,
                    slot,
                    mat,
                    sec.getString("display-name", "<green>" + key + "</green>"),
                    sec.getStringList("lore"),
                    sec.getString("bedrock-button", key + " ({online} online)"),
                    sec.getString("bedrock-icon-type", "NONE"),
                    sec.getString("bedrock-icon", "")
                ));
            }
        }
        this.servers = Collections.unmodifiableMap(parsedServers);

        this.compassEnabled = cfg.getBoolean("hotbar.compass.enabled", true);
        this.compassSlot = clampHotbarSlot(cfg.getInt("hotbar.compass.slot", 0));
        this.compassMaterial = parseMaterial(cfg.getString("hotbar.compass.material", "COMPASS"), Material.COMPASS, logger);
        this.compassName = cfg.getString("hotbar.compass.name", "<aqua>Server Selector</aqua>");
        this.compassLore = cfg.getStringList("hotbar.compass.lore");

        this.visibilityEnabled = cfg.getBoolean("hotbar.visibility.enabled", true);
        this.visibilitySlot = clampHotbarSlot(cfg.getInt("hotbar.visibility.slot", 8));
        this.visibilityCooldownSeconds = Math.max(0, cfg.getInt("hotbar.visibility.cooldown-seconds", 1));
        this.visibleMaterial = parseMaterial(cfg.getString("hotbar.visibility.visible-material", "LIME_DYE"), Material.LIME_DYE, logger);
        this.visibleName = cfg.getString("hotbar.visibility.visible-name", "<green>Players: Visible</green>");
        this.visibleLore = cfg.getStringList("hotbar.visibility.visible-lore");
        this.hiddenMaterial = parseMaterial(cfg.getString("hotbar.visibility.hidden-material", "GRAY_DYE"), Material.GRAY_DYE, logger);
        this.hiddenName = cfg.getString("hotbar.visibility.hidden-name", "<gray>Players: Hidden</gray>");
        this.hiddenLore = cfg.getStringList("hotbar.visibility.hidden-lore");

        this.holoItemDisplayEnabled = cfg.getBoolean("holograms.item-display-enabled", true);
        this.holoItemYOffset = cfg.getDouble("holograms.item-y-offset", 2.35);
        this.holoItemScale = (float) cfg.getDouble("holograms.item-scale", 0.75);
        this.holoLineWidth = Math.max(80, cfg.getInt("holograms.line-width", 240));
        this.holoBackgroundArgb = cfg.getInt("holograms.background-argb", 0x60000000);
        this.holoBillboard = parseBillboard(cfg.getString("holograms.billboard", "CENTER"));
        this.holoShadowed = cfg.getBoolean("holograms.shadowed", true);
        this.holoSeeThrough = cfg.getBoolean("holograms.see-through", false);
        this.holoFooter = cfg.getString("holograms.footer", "<dark_gray>Updates every 30s</dark_gray>");

        this.npcClickCooldownSeconds = Math.max(0, cfg.getInt("npcs.click-cooldown-seconds", 2));

        this.scoreboardEnabled = cfg.getBoolean("scoreboard.enabled", true);
        this.scoreboardUpdateTicks = Math.max(5, cfg.getInt("scoreboard.update-interval-ticks", 20));
        this.scoreboardTitle = cfg.getString("scoreboard.title", "<aqua><bold>FRACTURED LOBBY</bold></aqua>");
        this.scoreboardLines = cfg.getStringList("scoreboard.lines");

        this.tablistEnabled = cfg.getBoolean("tablist.enabled", true);
        this.tablistUpdateTicks = Math.max(10, cfg.getInt("tablist.update-interval-ticks", 40));
        this.tablistHeader = cfg.getStringList("tablist.header");
        this.tablistFooter = cfg.getStringList("tablist.footer");

        this.teleportOnJoin = cfg.getBoolean("protection.teleport-on-join", true);
        this.teleportOnRespawn = cfg.getBoolean("protection.teleport-on-respawn", true);
        this.adventureModeOnJoin = cfg.getBoolean("protection.adventure-mode-on-join", true);
        this.voidYThreshold = cfg.getDouble("protection.void-y-threshold", -10.0);
        this.disablePvp = cfg.getBoolean("protection.disable-pvp", true);
        this.disableDamage = cfg.getBoolean("protection.disable-damage", true);
        this.disableHunger = cfg.getBoolean("protection.disable-hunger", true);
        this.disableBlockBreak = cfg.getBoolean("protection.disable-block-break", true);
        this.disableBlockPlace = cfg.getBoolean("protection.disable-block-place", true);
        this.disableItemDrop = cfg.getBoolean("protection.disable-item-drop", true);
        this.disableItemPickup = cfg.getBoolean("protection.disable-item-pickup", true);
        this.disablePhysicalInteract = cfg.getBoolean("protection.disable-physical-interact", true);
        this.disableWeather = cfg.getBoolean("protection.disable-weather", true);
        this.timeLockEnabled = cfg.getBoolean("protection.time-lock-enabled", true);
        this.lockedTime = cfg.getLong("protection.locked-time", 6000L);

        this.doubleJumpEnabled = cfg.getBoolean("double-jump.enabled", true);
        this.doubleJumpVelocityY = cfg.getDouble("double-jump.velocity-y", 0.9);
        this.doubleJumpVelocityForward = cfg.getDouble("double-jump.velocity-forward", 1.15);
        this.doubleJumpCooldownMs = Math.max(0L, cfg.getLong("double-jump.cooldown-ms", 1200L));
        this.doubleJumpSound = cfg.getString("double-jump.sound", "minecraft:entity.bat.takeoff");
        this.doubleJumpSoundVolume = (float) cfg.getDouble("double-jump.sound-volume", 0.7);
        this.doubleJumpSoundPitch = (float) cfg.getDouble("double-jump.sound-pitch", 1.2);
        this.doubleJumpParticle = parseParticle(cfg.getString("double-jump.particle", "CLOUD"), Particle.CLOUD, logger);
        this.doubleJumpParticleCount = Math.max(0, cfg.getInt("double-jump.particle-count", 14));

        this.spawnWorld = cfg.getString("spawn.world", "world");
        this.spawnX = cfg.getDouble("spawn.x", 0.5);
        this.spawnY = cfg.getDouble("spawn.y", 65.0);
        this.spawnZ = cfg.getDouble("spawn.z", 0.5);
        this.spawnYaw = (float) cfg.getDouble("spawn.yaw", 0.0);
        this.spawnPitch = (float) cfg.getDouble("spawn.pitch", 0.0);

        Map<String, String> parsedMessages = new LinkedHashMap<>();
        ConfigurationSection msgSec = cfg.getConfigurationSection("messages");
        if (msgSec != null) {
            for (String key : msgSec.getKeys(false)) {
                parsedMessages.put(key, msgSec.getString(key, ""));
            }
        }
        this.messages = Collections.unmodifiableMap(parsedMessages);
    }

    public static LobbyConfig load(FileConfiguration cfg, Logger logger) {
        return new LobbyConfig(cfg, logger);
    }

    private static int clampHotbarSlot(int slot) {
        return Math.max(0, Math.min(8, slot));
    }

    private static Material parseMaterial(String name, Material fallback, Logger logger) {
        if (name == null || name.isBlank()) {
            return fallback;
        }
        Material matched = Material.matchMaterial(name.trim());
        if (matched == null) {
            logger.warning("Unknown material '" + name + "', falling back to " + fallback.name());
            return fallback;
        }
        return matched;
    }

    private static Display.Billboard parseBillboard(String raw) {
        if (raw == null) {
            return Display.Billboard.CENTER;
        }
        try {
            return Display.Billboard.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException ignored) {
            return Display.Billboard.CENTER;
        }
    }

    private static Particle parseParticle(String name, Particle fallback, Logger logger) {
        if (name == null || name.isBlank()) {
            return fallback;
        }
        try {
            return Particle.valueOf(name.trim().toUpperCase());
        } catch (IllegalArgumentException ignored) {
            logger.warning("Unknown particle '" + name + "', falling back to " + fallback.name());
            return fallback;
        }
    }

    public Location resolveSpawnLocation() {
        World world = Bukkit.getWorld(spawnWorld);
        if (world == null && !Bukkit.getWorlds().isEmpty()) {
            world = Bukkit.getWorlds().get(0);
        }
        if (world == null) {
            return null;
        }
        return new Location(world, spawnX, spawnY, spawnZ, spawnYaw, spawnPitch);
    }

    public String message(String key) {
        String prefix = messages.getOrDefault("prefix", "");
        String raw = messages.getOrDefault(key, "{prefix}<red>Missing message: " + key + "</red>");
        return raw.replace("{prefix}", prefix);
    }

    public DatabaseType getDatabaseType() { return databaseType; }
    public String getMysqlHost() { return mysqlHost; }
    public int getMysqlPort() { return mysqlPort; }
    public String getMysqlDatabase() { return mysqlDatabase; }
    public String getMysqlUsername() { return mysqlUsername; }
    public String getMysqlPassword() { return mysqlPassword; }
    public boolean isMysqlUseSsl() { return mysqlUseSsl; }
    public String getMysqlParameters() { return mysqlParameters; }
    public String getSqliteFile() { return sqliteFile; }
    public String getPlayersTable() { return playersTable; }
    public String getClansTable() { return clansTable; }
    public int getPoolMaxSize() { return poolMaxSize; }
    public int getPoolMinIdle() { return poolMinIdle; }
    public long getPoolConnTimeoutMs() { return poolConnTimeoutMs; }
    public long getPoolIdleTimeoutMs() { return poolIdleTimeoutMs; }
    public long getPoolMaxLifetimeMs() { return poolMaxLifetimeMs; }
    public int getDbRefreshSeconds() { return dbRefreshSeconds; }
    public Map<String, LeaderboardDefinition> getLeaderboards() { return leaderboards; }
    public int getProxyPollIntervalSeconds() { return proxyPollIntervalSeconds; }
    public int getProxyConnectCooldownSeconds() { return proxyConnectCooldownSeconds; }
    public String getDefaultSmpServer() { return defaultSmpServer; }
    public String getSelectorTitle() { return selectorTitle; }
    public int getSelectorSize() { return selectorSize; }
    public Material getSelectorFillerMaterial() { return selectorFillerMaterial; }
    public String getBedrockSelectorTitle() { return bedrockSelectorTitle; }
    public String getBedrockSelectorContent() { return bedrockSelectorContent; }
    public Map<String, ServerItemConfig> getServers() { return servers; }
    public boolean isCompassEnabled() { return compassEnabled; }
    public int getCompassSlot() { return compassSlot; }
    public Material getCompassMaterial() { return compassMaterial; }
    public String getCompassName() { return compassName; }
    public List<String> getCompassLore() { return compassLore; }
    public boolean isVisibilityEnabled() { return visibilityEnabled; }
    public int getVisibilitySlot() { return visibilitySlot; }
    public int getVisibilityCooldownSeconds() { return visibilityCooldownSeconds; }
    public Material getVisibleMaterial() { return visibleMaterial; }
    public String getVisibleName() { return visibleName; }
    public List<String> getVisibleLore() { return visibleLore; }
    public Material getHiddenMaterial() { return hiddenMaterial; }
    public String getHiddenName() { return hiddenName; }
    public List<String> getHiddenLore() { return hiddenLore; }
    public boolean isHoloItemDisplayEnabled() { return holoItemDisplayEnabled; }
    public double getHoloItemYOffset() { return holoItemYOffset; }
    public float getHoloItemScale() { return holoItemScale; }
    public int getHoloLineWidth() { return holoLineWidth; }
    public int getHoloBackgroundArgb() { return holoBackgroundArgb; }
    public Display.Billboard getHoloBillboard() { return holoBillboard; }
    public boolean isHoloShadowed() { return holoShadowed; }
    public boolean isHoloSeeThrough() { return holoSeeThrough; }
    public String getHoloFooter() { return holoFooter; }
    public int getNpcClickCooldownSeconds() { return npcClickCooldownSeconds; }
    public boolean isScoreboardEnabled() { return scoreboardEnabled; }
    public int getScoreboardUpdateTicks() { return scoreboardUpdateTicks; }
    public String getScoreboardTitle() { return scoreboardTitle; }
    public List<String> getScoreboardLines() { return scoreboardLines; }
    public boolean isTablistEnabled() { return tablistEnabled; }
    public int getTablistUpdateTicks() { return tablistUpdateTicks; }
    public List<String> getTablistHeader() { return tablistHeader; }
    public List<String> getTablistFooter() { return tablistFooter; }
    public boolean isTeleportOnJoin() { return teleportOnJoin; }
    public boolean isTeleportOnRespawn() { return teleportOnRespawn; }
    public boolean isAdventureModeOnJoin() { return adventureModeOnJoin; }
    public double getVoidYThreshold() { return voidYThreshold; }
    public boolean isDisablePvp() { return disablePvp; }
    public boolean isDisableDamage() { return disableDamage; }
    public boolean isDisableHunger() { return disableHunger; }
    public boolean isDisableBlockBreak() { return disableBlockBreak; }
    public boolean isDisableBlockPlace() { return disableBlockPlace; }
    public boolean isDisableItemDrop() { return disableItemDrop; }
    public boolean isDisableItemPickup() { return disableItemPickup; }
    public boolean isDisablePhysicalInteract() { return disablePhysicalInteract; }
    public boolean isDisableWeather() { return disableWeather; }
    public boolean isTimeLockEnabled() { return timeLockEnabled; }
    public long getLockedTime() { return lockedTime; }
    public boolean isDoubleJumpEnabled() { return doubleJumpEnabled; }
    public double getDoubleJumpVelocityY() { return doubleJumpVelocityY; }
    public double getDoubleJumpVelocityForward() { return doubleJumpVelocityForward; }
    public long getDoubleJumpCooldownMs() { return doubleJumpCooldownMs; }
    public String getDoubleJumpSound() { return doubleJumpSound; }
    public float getDoubleJumpSoundVolume() { return doubleJumpSoundVolume; }
    public float getDoubleJumpSoundPitch() { return doubleJumpSoundPitch; }
    public Particle getDoubleJumpParticle() { return doubleJumpParticle; }
    public int getDoubleJumpParticleCount() { return doubleJumpParticleCount; }
}
