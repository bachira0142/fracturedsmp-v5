package com.fracturedsmp.lobby;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import java.io.File;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

/**
 * Asynchronous read-only reader for FracturedSMP v4.0.0's database (MySQL or SQLite).
 * Queries ONLY players, clans, and player_roles on a background timer and caches top-N
 * leaderboards, per-player stats, role metadata, and vanish counts in memory so placeholders
 * and GUIs never block the main thread.
 */
public final class LeaderboardService {
    public record Entry(String name, long value) {}

    public record RoleMeta(
            String id,
            String display,
            String prefix,
            String color,
            int priority,
            int sortOrder) {}

    public record PlayerSnapshot(
            String name,
            long balanceCents,
            long shards,
            long kills,
            long deaths,
            long playtimeSeconds,
            boolean vanished,
            String clan,
            String roleId,
            String role) {}

    public enum Kind { MONEY, COUNT, DURATION }

    public enum Board {
        BALANCE("balance", Kind.MONEY,
                "SELECT name, balance_cents, vanished FROM players ORDER BY balance_cents DESC LIMIT ?"),
        KILLS("kills", Kind.COUNT,
                "SELECT name, kills, vanished FROM players WHERE kills > 0 ORDER BY kills DESC LIMIT ?"),
        DEATHS("deaths", Kind.COUNT,
                "SELECT name, deaths, vanished FROM players WHERE deaths > 0 ORDER BY deaths DESC LIMIT ?"),
        PLAYTIME("playtime", Kind.DURATION,
                "SELECT name, playtime_seconds, vanished FROM players WHERE playtime_seconds > 0 ORDER BY playtime_seconds DESC LIMIT ?"),
        SHARDS("shards", Kind.COUNT,
                "SELECT name, shards, vanished FROM players WHERE shards > 0 ORDER BY shards DESC LIMIT ?"),
        CLANS("clans", Kind.COUNT, null);

        private final String id;
        private final Kind kind;
        private final String sql;

        Board(String id, Kind kind, String sql) {
            this.id = id;
            this.kind = kind;
            this.sql = sql;
        }

        public String id() { return id; }
        public Kind kind() { return kind; }

        public static Board byId(String id) {
            if (id == null) return null;
            for (Board b : values()) {
                if (b.id.equalsIgnoreCase(id)) return b;
            }
            return null;
        }
    }

    private static final RoleMeta MEMBER_META =
            new RoleMeta("member", "Member", "<gray>• Member</gray>", "white", 20, 8);

    private static final Map<String, RoleMeta> ROLES = Map.of(
            "leader", new RoleMeta("leader", "Leader", "<gradient:#ffd700:#ff8c00>★ Leader</gradient>", "gold", 100, 1),
            "co_owner", new RoleMeta("co_owner", "Co-Owner", "<gradient:#ff4d4d:#ffd700>★ Co-Owner</gradient>", "light_purple", 90, 2),
            "admin", new RoleMeta("admin", "Admin", "<red>✦ Admin</red>", "red", 80, 3),
            "moderator", new RoleMeta("moderator", "Moderator", "<blue>🛡 Mod</blue>", "blue", 70, 4),
            "clan_leader", new RoleMeta("clan_leader", "Clan Leader", "<aqua>⚔ Clan Leader</aqua>", "aqua", 60, 5),
            "helper", new RoleMeta("helper", "Helper", "<green>✦ Helper</green>", "green", 50, 6),
            "media", new RoleMeta("media", "Media", "<light_purple>▶ Media</light_purple>", "light_purple", 40, 7),
            "member", MEMBER_META
    );

    private final JavaPlugin plugin;
    private volatile HikariDataSource dataSource;
    private volatile Map<Board, List<Entry>> cache = new EnumMap<>(Board.class);
    private volatile Map<UUID, PlayerSnapshot> playerCache = Map.of();
    private volatile int vanishedCount = 0;
    private volatile int clanCount = 0;
    private volatile long lastUpdateMs = 0L;
    private volatile String lastError = "not loaded yet";
    private volatile String lastLoggedError = "";
    private BukkitTask task;

    public LeaderboardService(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    public synchronized void start() {
        stop();
        if (!plugin.getConfig().getBoolean("database.enabled", true)) {
            lastError = "database disabled in config.yml";
            return;
        }
        long ticks = Math.max(10L, plugin.getConfig().getLong("leaderboards.refresh-seconds", 30L)) * 20L;
        task = Bukkit.getScheduler().runTaskTimerAsynchronously(plugin, this::refresh, 20L, ticks);
    }

    public synchronized void stop() {
        if (task != null) {
            task.cancel();
            task = null;
        }
        closePool();
    }

    public void restart() {
        start();
    }

    public void triggerRefreshNow() {
        if (!plugin.isEnabled() || !plugin.getConfig().getBoolean("database.enabled", true)) {
            return;
        }
        Bukkit.getScheduler().runTaskAsynchronously(plugin, this::refresh);
    }

    public List<Entry> top(Board board) {
        List<Entry> list = cache.get(board);
        return list == null ? List.of() : list;
    }

    public Entry entry(Board board, int rank) {
        List<Entry> list = top(board);
        return rank >= 1 && rank <= list.size() ? list.get(rank - 1) : null;
    }

    public PlayerSnapshot playerStats(UUID uuid) {
        if (uuid == null) return null;
        return playerCache.get(uuid);
    }

    public int cachedPlayerCount() {
        return playerCache.size();
    }

    public int cachedClanCount() {
        return clanCount;
    }

    public int vanishedCount() {
        return vanishedCount;
    }

    public static int visibleOnline(int rawProxyCount, int vanishedInDb) {
        return Math.max(0, rawProxyCount - Math.max(0, vanishedInDb));
    }

    public long secondsSinceUpdate() {
        return lastUpdateMs == 0L ? -1L : (System.currentTimeMillis() - lastUpdateMs) / 1000L;
    }

    public String lastError() {
        return lastError;
    }

    public String format(Board board, long value) {
        FileConfiguration c = plugin.getConfig();
        return switch (board.kind()) {
            case MONEY -> money(c.getString("leaderboards.currency-symbol", "$"), value);
            case DURATION -> duration(value);
            case COUNT -> String.format(Locale.US, "%,d", value);
        };
    }

    public String formatMoney(long cents) {
        return money(plugin.getConfig().getString("leaderboards.currency-symbol", "$"), cents);
    }

    public static String money(String symbol, long cents) {
        long abs = Math.abs(cents);
        String sign = cents < 0 ? "-" : "";
        return sign + symbol + String.format(Locale.US, "%,d", abs / 100L)
                + "." + String.format(Locale.US, "%02d", abs % 100L);
    }

    public static String duration(long seconds) {
        long safe = Math.max(0L, seconds);
        long days = safe / 86_400L;
        long hours = (safe % 86_400L) / 3_600L;
        long minutes = (safe % 3_600L) / 60L;
        if (days > 0) return days + "d " + hours + "h";
        if (hours > 0) return hours + "h " + minutes + "m";
        return minutes + "m";
    }

    public static String formatKdr(long kills, long deaths) {
        long safeKills = Math.max(0L, kills);
        long safeDeaths = Math.max(0L, deaths);
        double ratio = safeDeaths == 0L ? (double) safeKills : ((double) safeKills / (double) safeDeaths);
        return String.format(Locale.US, "%.2f", ratio);
    }

    public static List<String> parseMemberUuids(String rawMembers) {
        if (rawMembers == null || rawMembers.isBlank()) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (String token : rawMembers.split(",")) {
            String trimmed = token.trim();
            if (!trimmed.isEmpty()) {
                out.add(trimmed);
            }
        }
        return out;
    }

    public static RoleMeta roleMeta(String roleId) {
        if (roleId == null || roleId.isBlank()) {
            return MEMBER_META;
        }
        String normalized = roleId.trim().toLowerCase(Locale.ROOT);
        return switch (normalized) {
            case "owner" -> ROLES.get("leader");
            case "coowner", "co-owner", "co_owner" -> ROLES.get("co_owner");
            case "mod", "moderator" -> ROLES.get("moderator");
            case "creator", "yt", "youtube", "media" -> ROLES.get("media");
            default -> ROLES.getOrDefault(normalized, MEMBER_META);
        };
    }

    public static List<RoleMeta> allRolesOrdered() {
        return ROLES.values().stream()
                .sorted(Comparator.comparingInt(RoleMeta::sortOrder))
                .toList();
    }

    public static String sortedTeamName(RoleMeta meta) {
        String base = String.format(Locale.ROOT, "l%02d_%s", meta.sortOrder(), meta.id());
        return base.length() <= 16 ? base : base.substring(0, 16);
    }

    public static String displayRole(String roleId) {
        return roleMeta(roleId).display();
    }

    public static int rolePriority(String roleId) {
        return roleMeta(roleId).priority();
    }

    private synchronized HikariDataSource ensurePool() throws SQLException {
        if (dataSource != null && !dataSource.isClosed()) {
            return dataSource;
        }
        FileConfiguration c = plugin.getConfig();
        String type = c.getString("database.type", "MYSQL").trim().toUpperCase(Locale.ROOT);
        int timeoutMs = Math.max(1, c.getInt("database.timeout-seconds", 5)) * 1000;
        int poolSize = Math.max(1, Math.min(10, c.getInt("database.pool-size", 4)));

        HikariConfig hc = new HikariConfig();
        hc.setPoolName("FracturedLobby-ReadOnly");
        hc.setConnectionTimeout(timeoutMs);
        hc.setMaximumPoolSize("SQLITE".equals(type) ? 1 : poolSize);
        hc.setMinimumIdle(1);
        hc.setIdleTimeout(300_000L);
        hc.setMaxLifetime(1_800_000L);
        hc.setConnectionTestQuery("SELECT 1");

        if ("SQLITE".equals(type)) {
            try {
                Class.forName("org.sqlite.JDBC");
            } catch (ClassNotFoundException e) {
                throw new SQLException("SQLite JDBC driver missing from jar", e);
            }
            String rawPath = c.getString("database.sqlite-file", "../smp/fracturedsmp/fracturedsmp.db");
            File file = new File(rawPath);
            if (!file.exists()) {
                throw new SQLException("SQLite file not found: " + file.getAbsolutePath());
            }
            hc.setJdbcUrl("jdbc:sqlite:" + file.getAbsolutePath());
        } else {
            try {
                Class.forName("com.mysql.cj.jdbc.Driver");
            } catch (ClassNotFoundException e) {
                throw new SQLException("MySQL JDBC driver missing from jar", e);
            }
            String host = c.getString("database.host", "127.0.0.1");
            int port = c.getInt("database.port", 3306);
            String db = c.getString("database.name", "fracturedsmp");
            String user = c.getString("database.username", "lobby_reader");
            String pass = c.getString("database.password", "");
            boolean ssl = c.getBoolean("database.use-ssl", false);
            String url = "jdbc:mysql://" + host + ":" + port + "/" + db
                    + "?useSSL=" + ssl
                    + "&allowPublicKeyRetrieval=" + (!ssl)
                    + "&connectTimeout=" + timeoutMs
                    + "&socketTimeout=" + timeoutMs;
            hc.setJdbcUrl(url);
            hc.setUsername(user);
            hc.setPassword(pass);
        }

        dataSource = new HikariDataSource(hc);
        return dataSource;
    }

    private synchronized void closePool() {
        if (dataSource != null) {
            try {
                if (!dataSource.isClosed()) {
                    dataSource.close();
                }
            } catch (Exception ignored) {
                // Ignore shutdown close errors.
            }
            dataSource = null;
        }
    }

    private void refresh() {
        FileConfiguration c = plugin.getConfig();
        int size = Math.max(1, Math.min(50, c.getInt("leaderboards.size", 10)));
        boolean excludeVanished = c.getBoolean("leaderboards.exclude-vanished", false);
        Set<String> excluded = new HashSet<>();
        for (String n : c.getStringList("leaderboards.exclude-names")) {
            if (n != null && !n.isBlank()) {
                excluded.add(n.trim().toLowerCase(Locale.ROOT));
            }
        }

        try {
            HikariDataSource ds = ensurePool();
            Map<Board, List<Entry>> nextBoards = new EnumMap<>(Board.class);
            Map<UUID, String> clanByPlayer = new HashMap<>();
            Map<UUID, String> roleByPlayer = new HashMap<>();
            Map<UUID, PlayerSnapshot> nextPlayers = new HashMap<>();
            int[] counts = new int[2];

            try (Connection con = ds.getConnection()) {
                for (Board board : Board.values()) {
                    if (board == Board.CLANS) {
                        nextBoards.put(board, queryClans(con, size, clanByPlayer, counts));
                    } else {
                        nextBoards.put(board, queryPlayerBoard(con, board, size, excluded, excludeVanished));
                    }
                }
                queryRoles(con, roleByPlayer);
                counts[0] = queryPlayerSnapshots(con, clanByPlayer, roleByPlayer, nextPlayers);
            }

            cache = nextBoards;
            playerCache = nextPlayers;
            vanishedCount = counts[0];
            clanCount = counts[1];
            lastUpdateMs = System.currentTimeMillis();
            lastError = "";
            lastLoggedError = "";
        } catch (Exception e) {
            lastError = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            closePool();
            if (!lastError.equals(lastLoggedError)) {
                lastLoggedError = lastError;
                plugin.getLogger().warning("Leaderboard refresh failed: " + lastError);
            }
        }
    }

    private List<Entry> queryPlayerBoard(
            Connection con, Board board, int size, Set<String> excluded, boolean excludeVanished)
            throws SQLException {
        int fetchLimit = size + excluded.size() + (excludeVanished ? 15 : 0);
        try (PreparedStatement ps = con.prepareStatement(board.sql)) {
            ps.setInt(1, fetchLimit);
            try (ResultSet rs = ps.executeQuery()) {
                List<Entry> out = new ArrayList<>();
                while (rs.next() && out.size() < size) {
                    String name = rs.getString(1);
                    if (name == null || name.isBlank()) name = "Unknown";
                    if (excluded.contains(name.toLowerCase(Locale.ROOT))) continue;
                    boolean vanished = rs.getInt(3) == 1;
                    if (excludeVanished && vanished) continue;
                    out.add(new Entry(name, rs.getLong(2)));
                }
                return out;
            }
        }
    }

    private List<Entry> queryClans(
            Connection con, int size, Map<UUID, String> clanByPlayer, int[] counts) throws SQLException {
        List<Entry> clans = new ArrayList<>();
        String sql = "SELECT display_name, name, members FROM clans";
        try (PreparedStatement ps = con.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                String display = rs.getString(1);
                String name = rs.getString(2);
                String label = (display != null && !display.isBlank()) ? display : (name == null ? "Clan" : name);
                List<String> memberIds = parseMemberUuids(rs.getString(3));
                for (String rawUuid : memberIds) {
                    try {
                        clanByPlayer.put(UUID.fromString(rawUuid), label);
                    } catch (IllegalArgumentException ignored) {
                        // Skip malformed UUID entry.
                    }
                }
                clans.add(new Entry(label, memberIds.size()));
            }
        }
        counts[1] = clans.size();
        clans.sort(Comparator.comparingLong(Entry::value).reversed().thenComparing(Entry::name));
        return clans.size() > size ? List.copyOf(clans.subList(0, size)) : List.copyOf(clans);
    }

    private void queryRoles(Connection con, Map<UUID, String> roleByPlayer) {
        String sql = "SELECT uuid, role FROM player_roles";
        try (PreparedStatement ps = con.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                String rawUuid = rs.getString(1);
                String role = rs.getString(2);
                if (rawUuid == null || role == null) continue;
                try {
                    UUID uuid = UUID.fromString(rawUuid);
                    roleByPlayer.merge(uuid, role, (existing, candidate) ->
                            rolePriority(candidate) > rolePriority(existing) ? candidate : existing);
                } catch (IllegalArgumentException ignored) {
                    // Ignore malformed UUID.
                }
            }
        } catch (SQLException ignored) {
            // Optional table grant: gracefully default to Member if player_roles is not granted.
        }
    }

    private int queryPlayerSnapshots(
            Connection con,
            Map<UUID, String> clanByPlayer,
            Map<UUID, String> roleByPlayer,
            Map<UUID, PlayerSnapshot> out) throws SQLException {
        String sql =
                "SELECT uuid, name, balance_cents, shards, kills, deaths, playtime_seconds, vanished FROM players";
        int vanishedTotal = 0;
        try (PreparedStatement ps = con.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                String rawUuid = rs.getString(1);
                if (rawUuid == null) continue;
                try {
                    UUID uuid = UUID.fromString(rawUuid);
                    String name = rs.getString(2);
                    boolean vanished = rs.getInt(8) == 1;
                    if (vanished) {
                        vanishedTotal++;
                    }
                    String clan = clanByPlayer.getOrDefault(uuid, "None");
                    RoleMeta meta = roleMeta(roleByPlayer.get(uuid));
                    out.put(uuid, new PlayerSnapshot(
                            name == null ? "Unknown" : name,
                            rs.getLong(3),
                            rs.getLong(4),
                            rs.getLong(5),
                            rs.getLong(6),
                            rs.getLong(7),
                            vanished,
                            clan,
                            meta.id(),
                            meta.display()));
                } catch (IllegalArgumentException ignored) {
                    // Ignore malformed UUID.
                }
            }
        }
        return vanishedTotal;
    }
}
