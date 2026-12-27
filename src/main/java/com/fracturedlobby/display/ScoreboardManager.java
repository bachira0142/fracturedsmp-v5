package com.fracturedlobby.display;

import com.fracturedlobby.config.LobbyConfig;
import com.fracturedlobby.db.PlayerStats;
import com.fracturedlobby.db.SmpDatabaseService;
import com.fracturedlobby.placeholder.PlaceholderHook;
import com.fracturedlobby.proxy.ProxyService;
import com.fracturedlobby.util.TextFormatter;
import io.papermc.paper.scoreboard.numbers.NumberFormat;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.RenderType;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Non-flickering Adventure/MiniMessage sidebar scoreboard using Paper NumberFormat.blank() and per-line diffing.
 */
public final class ScoreboardManager {

    private static final int MAX_LINES = 15;
    private static final String[] LINE_ENTRIES = {
        "\u00A70\u00A7r", "\u00A71\u00A7r", "\u00A72\u00A7r", "\u00A73\u00A7r", "\u00A74\u00A7r",
        "\u00A75\u00A7r", "\u00A76\u00A7r", "\u00A77\u00A7r", "\u00A78\u00A7r", "\u00A79\u00A7r",
        "\u00A7a\u00A7r", "\u00A7b\u00A7r", "\u00A7c\u00A7r", "\u00A7d\u00A7r", "\u00A7e\u00A7r"
    };

    private final Plugin plugin;
    private volatile LobbyConfig config;
    private final SmpDatabaseService databaseService;
    private final ProxyService proxyService;

    private final ConcurrentHashMap<UUID, PlayerBoardState> boards = new ConcurrentHashMap<>();
    private BukkitTask updateTask;

    public ScoreboardManager(
        Plugin plugin,
        LobbyConfig config,
        SmpDatabaseService databaseService,
        ProxyService proxyService
    ) {
        this.plugin = plugin;
        this.config = config;
        this.databaseService = databaseService;
        this.proxyService = proxyService;
    }

    public void start() {
        scheduleTask();
        for (Player player : Bukkit.getOnlinePlayers()) {
            setupPlayer(player);
        }
    }

    public void reload(LobbyConfig newConfig) {
        this.config = newConfig;
        if (updateTask != null) {
            updateTask.cancel();
            updateTask = null;
        }
        if (!newConfig.isScoreboardEnabled()) {
            for (Player player : Bukkit.getOnlinePlayers()) {
                removePlayer(player);
            }
            return;
        }
        scheduleTask();
        for (Player player : Bukkit.getOnlinePlayers()) {
            setupPlayer(player);
        }
    }

    private void scheduleTask() {
        if (!config.isScoreboardEnabled()) {
            return;
        }
        long period = Math.max(5, config.getScoreboardUpdateTicks());
        updateTask = Bukkit.getScheduler().runTaskTimer(plugin, this::updateAll, 10L, period);
    }

    public void setupPlayer(Player player) {
        if (!config.isScoreboardEnabled() || player == null || !player.isOnline()) {
            return;
        }
        boards.computeIfAbsent(player.getUniqueId(), id -> createBoardState(player));
        updatePlayer(player);
    }

    public void removePlayer(Player player) {
        if (player == null) {
            return;
        }
        boards.remove(player.getUniqueId());
        if (player.isOnline()) {
            player.setScoreboard(Bukkit.getScoreboardManager().getMainScoreboard());
        }
    }

    public void evictPlayer(UUID uuid) {
        boards.remove(uuid);
    }

    public void updateAll() {
        if (!config.isScoreboardEnabled()) {
            return;
        }
        for (Player player : Bukkit.getOnlinePlayers()) {
            updatePlayer(player);
        }
    }

    public void updatePlayer(Player player) {
        LobbyConfig cfg = this.config;
        if (!cfg.isScoreboardEnabled() || !player.isOnline()) {
            return;
        }
        PlayerBoardState state = boards.computeIfAbsent(player.getUniqueId(), id -> createBoardState(player));
        Map<String, String> placeholders = buildPlaceholders(player, cfg, databaseService, proxyService);

        String rawTitle = PlaceholderHook.applyIfPresent(player, TextFormatter.applyPlaceholders(cfg.getScoreboardTitle(), placeholders));
        Component titleComponent = TextFormatter.mini(rawTitle);
        if (!titleComponent.equals(state.lastTitle)) {
            state.objective.displayName(titleComponent);
            state.lastTitle = titleComponent;
        }

        List<String> lines = cfg.getScoreboardLines();
        int count = Math.min(MAX_LINES, lines.size());

        for (int i = 0; i < MAX_LINES; i++) {
            String entry = LINE_ENTRIES[i];
            if (i < count) {
                String rawLine = TextFormatter.applyPlaceholders(lines.get(i), placeholders);
                rawLine = PlaceholderHook.applyIfPresent(player, rawLine);
                Component lineComp = TextFormatter.mini(rawLine);

                Team team = state.teams[i];
                if (!lineComp.equals(state.lastLines[i])) {
                    team.prefix(lineComp);
                    state.lastLines[i] = lineComp;
                }
                int targetScore = count - i;
                if (state.lastScores[i] != targetScore) {
                    state.objective.getScore(entry).setScore(targetScore);
                    state.lastScores[i] = targetScore;
                }
            } else if (state.lastScores[i] != Integer.MIN_VALUE) {
                state.scoreboard.resetScores(entry);
                state.lastLines[i] = null;
                state.lastScores[i] = Integer.MIN_VALUE;
            }
        }
    }

    private PlayerBoardState createBoardState(Player player) {
        Scoreboard sb = Bukkit.getScoreboardManager().getNewScoreboard();
        Objective obj = sb.registerNewObjective("flobby", Criteria.DUMMY, TextFormatter.mini(config.getScoreboardTitle()), RenderType.INTEGER);
        obj.setDisplaySlot(DisplaySlot.SIDEBAR);
        obj.numberFormat(NumberFormat.blank());

        Team[] teams = new Team[MAX_LINES];
        for (int i = 0; i < MAX_LINES; i++) {
            Team team = sb.registerNewTeam("fl_line_" + i);
            team.addEntry(LINE_ENTRIES[i]);
            teams[i] = team;
        }

        player.setScoreboard(sb);
        return new PlayerBoardState(sb, obj, teams);
    }

    public static Map<String, String> buildPlaceholders(
        Player player,
        LobbyConfig cfg,
        SmpDatabaseService db,
        ProxyService proxy
    ) {
        PlayerStats stats = db.getCachedPlayerStats(player.getUniqueId(), player.getName());
        Map<String, String> map = new HashMap<>();
        map.put("{player}", player.getName());
        map.put("{player_name}", player.getName());
        map.put("{network_online}", String.valueOf(proxy.getNetworkOnline()));
        map.put("{smp_online}", String.valueOf(proxy.getSmpOnline()));
        map.put("{player_kills}", String.valueOf(stats.kills()));
        map.put("{player_deaths}", String.valueOf(stats.deaths()));
        map.put("{player_kdr}", stats.formattedKdr());
        map.put("{player_balance}", stats.formattedBalance());
        map.put("{player_shards}", stats.formattedShards());
        map.put("{player_playtime}", stats.formattedPlaytime());
        map.put("{player_clan}", stats.clanDisplay());

        for (LobbyConfig.ServerItemConfig srv : cfg.getServers().values()) {
            map.put("{online_" + srv.id() + "}", String.valueOf(proxy.getServerCount(srv.proxyName())));
            map.put("{online_" + srv.proxyName().toLowerCase() + "}", String.valueOf(proxy.getServerCount(srv.proxyName())));
        }
        return map;
    }

    public void shutdown() {
        if (updateTask != null) {
            updateTask.cancel();
            updateTask = null;
        }
        for (Player player : Bukkit.getOnlinePlayers()) {
            removePlayer(player);
        }
        boards.clear();
    }

    private static final class PlayerBoardState {
        final Scoreboard scoreboard;
        final Objective objective;
        final Team[] teams;
        final Component[] lastLines = new Component[MAX_LINES];
        final int[] lastScores = new int[MAX_LINES];
        Component lastTitle;

        PlayerBoardState(Scoreboard scoreboard, Objective objective, Team[] teams) {
            this.scoreboard = scoreboard;
            this.objective = objective;
            this.teams = teams;
            for (int i = 0; i < MAX_LINES; i++) {
                lastScores[i] = Integer.MIN_VALUE;
            }
        }
    }
}
