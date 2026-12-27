package com.fracturedlobby.db;

import com.fracturedlobby.config.LobbyConfig;
import com.fracturedlobby.util.ClanMemberParser;
import com.fracturedlobby.util.SqlSanitizer;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Asynchronous HikariCP connector and 30-second cached reader for FracturedSMP v3.5.0's external database.
 * Never executes SQL on the Bukkit main thread.
 */
public final class SmpDatabaseService {

    private final Plugin plugin;
    private volatile LobbyConfig config;

    private final ScheduledExecutorService executor;
    private volatile HikariDataSource dataSource;
    private volatile ScheduledFuture<?> refreshTask;

    private final ConcurrentHashMap<String, List<LeaderboardEntry>> leaderboardCache = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<UUID, PlayerStats> playerStatsCache = new ConcurrentHashMap<>();
    private volatile Map<String, String> memberClanCache = Collections.emptyMap();

    private final AtomicBoolean refreshing = new AtomicBoolean(false);
    private final AtomicBoolean closed = new AtomicBoolean(false);
    private final AtomicLong lastWarnMs = new AtomicLong(0L);
    private volatile Runnable onRefreshCallback;

    public SmpDatabaseService(Plugin plugin, LobbyConfig config) {
        this.plugin = plugin;
        this.config = config;
        this.executor = Executors.newScheduledThreadPool(2, r -> {
            Thread t = new Thread(r, "FracturedLobby-DB");
            t.setDaemon(true);
            return t;
        });
    }

    public void setOnRefreshCallback(Runnable onRefreshCallback) {
        this.onRefreshCallback = onRefreshCallback;
    }

    public void start() {
        closed.set(false);
        CompletableFuture.runAsync(this::initPoolSafe, executor)
            .thenRun(this::refreshAllSyncSafe);
        scheduleRefreshTask();
    }

    public void reload(LobbyConfig newConfig) {
        this.config = newConfig;
        if (refreshTask != null) {
            refreshTask.cancel(false);
        }
        CompletableFuture.runAsync(() -> {
            closePoolSafe();
            initPoolSafe();
            refreshAllSyncSafe();
        }, executor);
        scheduleRefreshTask();
    }

    private void scheduleRefreshTask() {
        int interval = Math.max(5, config.getDbRefreshSeconds());
        refreshTask = executor.scheduleAtFixedRate(
            this::refreshAllSyncSafe,
            interval,
            interval,
            TimeUnit.SECONDS
        );
    }

    public CompletableFuture<Void> refreshNowAsync() {
        if (closed.get()) {
            return CompletableFuture.completedFuture(null);
        }
        return CompletableFuture.runAsync(this::refreshAllSyncSafe, executor);
    }

    private synchronized void initPoolSafe() {
        if (closed.get()) {
            return;
        }
        LobbyConfig cfg = this.config;
        try {
            HikariConfig hc = new HikariConfig();
            hc.setPoolName("FracturedLobby-SMP-Pool");
            hc.setConnectionTimeout(cfg.getPoolConnTimeoutMs());
            hc.setIdleTimeout(cfg.getPoolIdleTimeoutMs());
            hc.setMaxLifetime(cfg.getPoolMaxLifetimeMs());
            // Allow graceful startup & lazy reconnect even if SMP DB is momentarily offline
            hc.setInitializationFailTimeout(-1L);

            if (cfg.getDatabaseType() == LobbyConfig.DatabaseType.SQLITE) {
                File dbFile = new File(cfg.getSqliteFile());
                if (!dbFile.isAbsolute()) {
                    dbFile = new File(plugin.getDataFolder(), cfg.getSqliteFile()).getCanonicalFile();
                }
                hc.setDriverClassName("org.sqlite.JDBC");
                hc.setJdbcUrl("jdbc:sqlite:" + dbFile.getAbsolutePath());
                hc.setMaximumPoolSize(1);
                hc.setMinimumIdle(1);
                hc.addDataSourceProperty("busy_timeout", "5000");
            } else {
                hc.setDriverClassName("com.mysql.cj.jdbc.Driver");
                String params = cfg.getMysqlParameters();
                StringBuilder url = new StringBuilder("jdbc:mysql://")
                    .append(cfg.getMysqlHost())
                    .append(':')
                    .append(cfg.getMysqlPort())
                    .append('/')
                    .append(cfg.getMysqlDatabase())
                    .append("?useSSL=").append(cfg.isMysqlUseSsl());
                if (params != null && !params.isBlank()) {
                    url.append('&').append(params.startsWith("?") ? params.substring(1) : params);
                }
                hc.setJdbcUrl(url.toString());
                hc.setUsername(cfg.getMysqlUsername());
                hc.setPassword(cfg.getMysqlPassword());
                hc.setMaximumPoolSize(cfg.getPoolMaxSize());
                hc.setMinimumIdle(cfg.getPoolMinIdle());
                hc.setReadOnly(true);
                hc.setKeepaliveTime(60000L);
            }

            HikariDataSource newDs = new HikariDataSource(hc);
            this.dataSource = newDs;
            plugin.getLogger().info("Initialized HikariCP pool (" + cfg.getDatabaseType() + ") for FracturedSMP database.");
        } catch (Throwable ex) {
            warnThrottled("Failed to initialize HikariCP pool: " + ex.getMessage());
        }
    }

    private Connection obtainConnection() throws SQLException {
        HikariDataSource ds = this.dataSource;
        if (ds == null || ds.isClosed()) {
            initPoolSafe();
            ds = this.dataSource;
        }
        if (ds == null || ds.isClosed()) {
            throw new SQLException("SMP database pool is not available.");
        }
        return ds.getConnection();
    }

    private void refreshAllSyncSafe() {
        if (closed.get() || !refreshing.compareAndSet(false, true)) {
            return;
        }
        try (Connection conn = obtainConnection()) {
            LobbyConfig cfg = this.config;
            boolean mysql = cfg.getDatabaseType() == LobbyConfig.DatabaseType.MYSQL;

            // 1. Refresh clan membership lookup map from `clans` table
            Map<String, String> newMemberClanMap = fetchMemberClanMap(conn, cfg, mysql);
            this.memberClanCache = Collections.unmodifiableMap(newMemberClanMap);

            // 2. Refresh all configured leaderboards
            for (LeaderboardDefinition def : cfg.getLeaderboards().values()) {
                List<LeaderboardEntry> entries = queryLeaderboard(conn, def, mysql);
                leaderboardCache.put(def.id(), Collections.unmodifiableList(entries));
            }

            // 3. Refresh cached PlayerStats for currently online players
            List<UUID> onlineUuids = new ArrayList<>();
            Map<UUID, String> fallbackNames = new HashMap<>();
            for (Player p : Bukkit.getOnlinePlayers()) {
                onlineUuids.add(p.getUniqueId());
                fallbackNames.put(p.getUniqueId(), p.getName());
            }
            for (UUID uuid : onlineUuids) {
                PlayerStats stats = queryPlayerStats(conn, cfg, uuid, fallbackNames.get(uuid), newMemberClanMap, mysql);
                playerStatsCache.put(uuid, stats);
            }

            Runnable cb = this.onRefreshCallback;
            if (cb != null && plugin.isEnabled()) {
                Bukkit.getScheduler().runTask(plugin, cb);
            }
        } catch (SQLException ex) {
            warnThrottled("SMP database refresh error (will retry): " + ex.getMessage());
        } catch (Throwable ex) {
            warnThrottled("Unexpected error during SMP database refresh: " + ex.getMessage());
        } finally {
            refreshing.set(false);
        }
    }

    private Map<String, String> fetchMemberClanMap(Connection conn, LobbyConfig cfg, boolean mysql) {
        Map<String, String> map = new HashMap<>();
        String clansTable = SqlSanitizer.quoteIdentifier(cfg.getClansTable(), mysql);
        String sql = "SELECT "
            + SqlSanitizer.quoteIdentifier("name", mysql) + ", "
            + SqlSanitizer.quoteIdentifier("display_name", mysql) + ", "
            + SqlSanitizer.quoteIdentifier("prefix", mysql) + ", "
            + SqlSanitizer.quoteIdentifier("members", mysql)
            + " FROM " + clansTable;

        try (PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                String name = rs.getString("name");
                String displayName = rs.getString("display_name");
                String prefix = rs.getString("prefix");
                String membersRaw = rs.getString("members");

                String label = (displayName != null && !displayName.isBlank()) ? displayName
                    : (prefix != null && !prefix.isBlank() ? prefix : name);
                if (label == null || label.isBlank()) {
                    continue;
                }
                Set<String> members = ClanMemberParser.parseMembers(membersRaw);
                for (String member : members) {
                    map.put(member.toLowerCase(Locale.ROOT), label);
                }
            }
        } catch (SQLException ex) {
            warnThrottled("Could not read clans table '" + cfg.getClansTable() + "': " + ex.getMessage());
        }
        return map;
    }

    private List<LeaderboardEntry> queryLeaderboard(Connection conn, LeaderboardDefinition def, boolean mysql) throws SQLException {
        String table = SqlSanitizer.quoteIdentifier(def.table(), mysql);
        String nameCol = SqlSanitizer.quoteIdentifier(def.nameColumn(), mysql);

        if (def.type() == LeaderboardDefinition.BoardType.CLAN_MEMBERS) {
            String fallbackCol = SqlSanitizer.quoteIdentifier(def.fallbackNameColumn(), mysql);
            String prefixCol = SqlSanitizer.quoteIdentifier(def.prefixColumn(), mysql);
            String colorCol = SqlSanitizer.quoteIdentifier(def.colorColumn(), mysql);
            String membersCol = SqlSanitizer.quoteIdentifier(def.membersColumn(), mysql);

            String sql = "SELECT " + nameCol + ", " + fallbackCol + ", " + prefixCol + ", " + colorCol + ", " + membersCol
                + " FROM " + table;

            record ClanRow(String name, int count, String prefix, String color) {}
            List<ClanRow> rows = new ArrayList<>();
            try (PreparedStatement ps = conn.prepareStatement(sql);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String primaryName = rs.getString(1);
                    String fallbackName = rs.getString(2);
                    String displayName = (primaryName != null && !primaryName.isBlank()) ? primaryName
                        : (fallbackName != null && !fallbackName.isBlank() ? fallbackName : "Unnamed");
                    String prefix = safeString(rs.getString(3));
                    String color = safeString(rs.getString(4));
                    int count = ClanMemberParser.countMembers(rs.getString(5));
                    rows.add(new ClanRow(displayName, count, prefix, color));
                }
            }

            rows.sort(Comparator.comparingInt(ClanRow::count).reversed().thenComparing(ClanRow::name));
            List<LeaderboardEntry> result = new ArrayList<>(Math.min(def.limit(), rows.size()));
            int limit = Math.min(def.limit(), rows.size());
            for (int i = 0; i < limit; i++) {
                ClanRow row = rows.get(i);
                result.add(new LeaderboardEntry(
                    i + 1,
                    row.name(),
                    row.count(),
                    def.format(row.count()),
                    row.prefix(),
                    row.color()
                ));
            }
            return result;
        }

        String valueCol = SqlSanitizer.quoteIdentifier(def.valueColumn(), mysql);
        String sql = "SELECT " + nameCol + ", " + valueCol
            + " FROM " + table
            + " WHERE " + nameCol + " IS NOT NULL"
            + " ORDER BY " + valueCol + " DESC"
            + " LIMIT ?";

        List<LeaderboardEntry> result = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, def.limit());
            try (ResultSet rs = ps.executeQuery()) {
                int rank = 1;
                while (rs.next()) {
                    String name = safeString(rs.getString(1));
                    if (name.isEmpty()) {
                        name = "Unknown";
                    }
                    double rawVal = rs.getDouble(2);
                    result.add(new LeaderboardEntry(rank++, name, rawVal, def.format(rawVal)));
                }
            }
        }
        return result;
    }

    private PlayerStats queryPlayerStats(
        Connection conn,
        LobbyConfig cfg,
        UUID uuid,
        String fallbackName,
        Map<String, String> clanMap,
        boolean mysql
    ) throws SQLException {
        String playersTable = SqlSanitizer.quoteIdentifier(cfg.getPlayersTable(), mysql);
        String sql = "SELECT "
            + SqlSanitizer.quoteIdentifier("name", mysql) + ", "
            + SqlSanitizer.quoteIdentifier("balance_cents", mysql) + ", "
            + SqlSanitizer.quoteIdentifier("shards", mysql) + ", "
            + SqlSanitizer.quoteIdentifier("kills", mysql) + ", "
            + SqlSanitizer.quoteIdentifier("deaths", mysql) + ", "
            + SqlSanitizer.quoteIdentifier("playtime_seconds", mysql)
            + " FROM " + playersTable
            + " WHERE " + SqlSanitizer.quoteIdentifier("uuid", mysql) + " = ? LIMIT 1";

        String clan = resolveClanForPlayer(uuid, fallbackName, clanMap);
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, uuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    String dbName = safeString(rs.getString("name"));
                    String finalName = dbName.isEmpty() ? (fallbackName == null ? "Unknown" : fallbackName) : dbName;
                    String resolvedClan = resolveClanForPlayer(uuid, finalName, clanMap);
                    return new PlayerStats(
                        uuid,
                        finalName,
                        rs.getLong("balance_cents"),
                        rs.getLong("shards"),
                        rs.getInt("kills"),
                        rs.getInt("deaths"),
                        rs.getLong("playtime_seconds"),
                        resolvedClan
                    );
                }
            }
        }
        return new PlayerStats(uuid, fallbackName == null ? "Unknown" : fallbackName, 0L, 0L, 0, 0, 0L, clan);
    }

    private static String resolveClanForPlayer(UUID uuid, String name, Map<String, String> clanMap) {
        if (clanMap == null || clanMap.isEmpty()) {
            return "None";
        }
        String byUuid = clanMap.get(uuid.toString().toLowerCase(Locale.ROOT));
        if (byUuid != null) {
            return byUuid;
        }
        if (name != null) {
            String byName = clanMap.get(name.toLowerCase(Locale.ROOT));
            if (byName != null) {
                return byName;
            }
        }
        return "None";
    }

    public CompletableFuture<PlayerStats> loadPlayerStatsAsync(UUID uuid, String fallbackName) {
        if (closed.get()) {
            return CompletableFuture.completedFuture(PlayerStats.empty(uuid, fallbackName));
        }
        return CompletableFuture.supplyAsync(() -> {
            try (Connection conn = obtainConnection()) {
                PlayerStats stats = queryPlayerStats(conn, config, uuid, fallbackName, memberClanCache, config.getDatabaseType() == LobbyConfig.DatabaseType.MYSQL);
                playerStatsCache.put(uuid, stats);
                return stats;
            } catch (SQLException ex) {
                warnThrottled("Failed to load stats for " + uuid + ": " + ex.getMessage());
                return playerStatsCache.computeIfAbsent(uuid, id -> PlayerStats.empty(id, fallbackName));
            }
        }, executor);
    }

    public PlayerStats getCachedPlayerStats(UUID uuid, String fallbackName) {
        return playerStatsCache.getOrDefault(uuid, PlayerStats.empty(uuid, fallbackName));
    }

    public void evictPlayer(UUID uuid) {
        playerStatsCache.remove(uuid);
    }

    public List<LeaderboardEntry> getLeaderboard(String boardId) {
        if (boardId == null) {
            return Collections.emptyList();
        }
        return leaderboardCache.getOrDefault(boardId.toLowerCase(Locale.ROOT), Collections.emptyList());
    }

    public LeaderboardEntry getLeaderboardEntry(String boardId, int rank) {
        if (rank <= 0) {
            return null;
        }
        List<LeaderboardEntry> entries = getLeaderboard(boardId);
        if (rank > entries.size()) {
            return null;
        }
        return entries.get(rank - 1);
    }

    public boolean isConnected() {
        HikariDataSource ds = this.dataSource;
        return ds != null && !ds.isClosed() && ds.isRunning();
    }

    public void shutdown() {
        closed.set(true);
        if (refreshTask != null) {
            refreshTask.cancel(false);
        }
        executor.shutdownNow();
        closePoolSafe();
    }

    private void closePoolSafe() {
        HikariDataSource ds = this.dataSource;
        this.dataSource = null;
        if (ds != null && !ds.isClosed()) {
            try {
                ds.close();
            } catch (Throwable ignored) {
            }
        }
    }

    private void warnThrottled(String msg) {
        long now = System.currentTimeMillis();
        long prev = lastWarnMs.get();
        if (now - prev >= 15000L && lastWarnMs.compareAndSet(prev, now)) {
            plugin.getLogger().warning(msg);
        }
    }

    private static String safeString(String s) {
        return s == null ? "" : s;
    }
}
