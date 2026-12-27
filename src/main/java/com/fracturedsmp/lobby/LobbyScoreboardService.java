package com.fracturedsmp.lobby;

import com.fracturedsmp.lobby.LeaderboardService.PlayerSnapshot;
import com.fracturedsmp.lobby.LeaderboardService.RoleMeta;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Score;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;
import org.bukkit.scheduler.BukkitTask;

/**
 * Built-in flicker-free Lobby sidebar scoreboard and priority-sorted role tablist.
 * Automatically yields to TAB when TAB is installed and auto-disable-with-tab is true.
 */
public final class LobbyScoreboardService implements Listener {
    private static final String OBJECTIVE_NAME = "flobby";

    private final FracturedLobbyPlugin plugin;
    private final LeaderboardService leaderboards;
    private final ProxyBridge proxy;
    private final Map<UUID, List<Component>> lastLines = new ConcurrentHashMap<>();
    private BukkitTask task;

    public LobbyScoreboardService(
            FracturedLobbyPlugin plugin, LeaderboardService leaderboards, ProxyBridge proxy) {
        this.plugin = plugin;
        this.leaderboards = leaderboards;
        this.proxy = proxy;
    }

    public void start() {
        stop();
        long ticks = Math.max(1L, plugin.getConfig().getLong("scoreboard.update-seconds", 2L)) * 20L;
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tickAll, 20L, ticks);
    }

    public void stop() {
        if (task != null) {
            task.cancel();
            task = null;
        }
        lastLines.clear();
        if (Bukkit.getScoreboardManager() != null) {
            Scoreboard main = Bukkit.getScoreboardManager().getMainScoreboard();
            for (Player player : Bukkit.getOnlinePlayers()) {
                if (scoreboardActive()) {
                    player.setScoreboard(main);
                }
            }
        }
    }

    private boolean isTabPresent() {
        return Bukkit.getPluginManager().isPluginEnabled("TAB");
    }

    private boolean scoreboardActive() {
        if (!plugin.getConfig().getBoolean("scoreboard.enabled", true)) return false;
        return !(plugin.getConfig().getBoolean("scoreboard.auto-disable-with-tab", true) && isTabPresent());
    }

    private boolean tablistActive() {
        if (!plugin.getConfig().getBoolean("tablist.enabled", true)) return false;
        return !(plugin.getConfig().getBoolean("tablist.auto-disable-with-tab", true) && isTabPresent());
    }

    private void tickAll() {
        boolean sbOn = scoreboardActive();
        boolean tabOn = tablistActive();
        if (!sbOn && !tabOn) {
            return;
        }
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (sbOn) {
                updateSidebar(player);
            }
            if (tabOn) {
                updateTablist(player);
            }
        }
    }

    private void updateSidebar(Player player) {
        if (Bukkit.getScoreboardManager() == null) return;
        Scoreboard board = player.getScoreboard();
        Objective obj = board.getObjective(OBJECTIVE_NAME);
        Component title = TextUtil.parse(plugin.getConfig().getString(
                "scoreboard.title", "<gradient:#3fe0d0:#7c5cff><bold>FRACTURED SMP</bold></gradient>"));

        if (obj == null || board == Bukkit.getScoreboardManager().getMainScoreboard()) {
            board = Bukkit.getScoreboardManager().getNewScoreboard();
            obj = board.registerNewObjective(OBJECTIVE_NAME, Criteria.DUMMY, title);
            obj.setDisplaySlot(DisplaySlot.SIDEBAR);
            player.setScoreboard(board);
            lastLines.remove(player.getUniqueId());
        } else {
            obj.displayName(title);
        }

        if (tablistActive()) {
            syncRoleTeams(board);
        }

        List<String> templates = plugin.getConfig().getStringList("scoreboard.lines");
        List<Component> rendered = new ArrayList<>(Math.min(15, templates.size()));
        for (String line : templates) {
            if (rendered.size() >= 15) break;
            rendered.add(TextUtil.parse(applyPlaceholders(player, line)));
        }

        List<Component> previous = lastLines.get(player.getUniqueId());
        if (previous != null && previous.equals(rendered)) {
            return;
        }
        if (previous != null) {
            for (int i = rendered.size(); i < previous.size(); i++) {
                board.resetScores("fl_" + i);
            }
        }
        for (int i = 0; i < rendered.size(); i++) {
            Score score = obj.getScore("fl_" + i);
            Component text = rendered.get(i);
            if (previous == null || i >= previous.size() || !text.equals(previous.get(i))) {
                score.customName(text);
            }
            score.setScore(rendered.size() - i);
        }
        lastLines.put(player.getUniqueId(), List.copyOf(rendered));
    }

    private void updateTablist(Player player) {
        List<String> headerLines = plugin.getConfig().getStringList("tablist.header");
        List<String> footerLines = plugin.getConfig().getStringList("tablist.footer");
        Component header = joinLines(player, headerLines);
        Component footer = joinLines(player, footerLines);
        player.sendPlayerListHeaderAndFooter(header, footer);

        PlayerSnapshot snap = leaderboards.playerStats(player.getUniqueId());
        RoleMeta meta = LeaderboardService.roleMeta(snap == null ? "member" : snap.roleId());
        String prefix = meta.id().equals("member") ? "" : (meta.prefix() + " ");
        player.playerListName(TextUtil.parse(
                "<!italic>" + prefix + "<" + meta.color() + ">" + TextUtil.escape(player.getName()) + "</" + meta.color() + ">"));

        if (!scoreboardActive()) {
            syncRoleTeams(player.getScoreboard());
        }
    }

    private void syncRoleTeams(Scoreboard board) {
        if (board == null) return;
        for (RoleMeta meta : LeaderboardService.allRolesOrdered()) {
            String teamName = LeaderboardService.sortedTeamName(meta);
            Team team = board.getTeam(teamName);
            if (team == null) {
                team = board.registerNewTeam(teamName);
            }
            String prefix = meta.id().equals("member") ? "" : (meta.prefix() + " ");
            team.prefix(TextUtil.parse("<!italic>" + prefix));
            NamedTextColor color = NamedTextColor.NAMES.value(meta.color().toLowerCase(Locale.ROOT));
            team.color(color == null ? NamedTextColor.WHITE : color);
        }
        for (Player target : Bukkit.getOnlinePlayers()) {
            PlayerSnapshot snap = leaderboards.playerStats(target.getUniqueId());
            RoleMeta meta = LeaderboardService.roleMeta(snap == null ? "member" : snap.roleId());
            String desiredTeam = LeaderboardService.sortedTeamName(meta);
            for (RoleMeta candidate : LeaderboardService.allRolesOrdered()) {
                Team team = board.getTeam(LeaderboardService.sortedTeamName(candidate));
                if (team == null) continue;
                if (team.getName().equals(desiredTeam)) {
                    if (!team.hasEntry(target.getName())) {
                        team.addEntry(target.getName());
                    }
                } else if (team.hasEntry(target.getName())) {
                    team.removeEntry(target.getName());
                }
            }
        }
    }

    private Component joinLines(Player player, List<String> lines) {
        if (lines.isEmpty()) return Component.empty();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < lines.size(); i++) {
            if (i > 0) sb.append("
");
            sb.append(applyPlaceholders(player, lines.get(i)));
        }
        return TextUtil.parse(sb.toString());
    }

    private String applyPlaceholders(Player player, String template) {
        PlayerSnapshot snap = leaderboards.playerStats(player.getUniqueId());
        RoleMeta meta = LeaderboardService.roleMeta(snap == null ? "member" : snap.roleId());
        String smpServer = plugin.getConfig().getString("proxy.default-smp-server", "smp");
        int smpRaw = proxy.onlineCount(smpServer);
        int smpVisible = LeaderboardService.visibleOnline(smpRaw, leaderboards.vanishedCount());
        int allOnline = proxy.onlineCount("all");
        String balance = leaderboards.formatMoney(snap == null ? 0L : snap.balanceCents());
        String shards = String.format(Locale.US, "%,d", snap == null ? 0L : snap.shards());
        String kdr = LeaderboardService.formatKdr(snap == null ? 0L : snap.kills(), snap == null ? 0L : snap.deaths());
        String clan = snap == null ? "None" : snap.clan();
        String playtime = LeaderboardService.duration(snap == null ? 0L : snap.playtimeSeconds());

        return template
                .replace("{player}", TextUtil.escape(player.getName()))
                .replace("{role}", meta.display())
                .replace("{role_colored}", "<" + meta.color() + ">" + meta.display() + "</" + meta.color() + ">")
                .replace("{clan}", TextUtil.escape(clan))
                .replace("{balance}", balance)
                .replace("{shards}", shards)
                .replace("{kdr}", kdr)
                .replace("{playtime}", playtime)
                .replace("{online_smp}", String.valueOf(smpRaw))
                .replace("{online_smp_visible}", String.valueOf(smpVisible))
                .replace("{online_all}", String.valueOf(allOnline))
                .replace("{ping}", String.valueOf(player.getPing()));
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!player.isOnline()) return;
            if (scoreboardActive()) updateSidebar(player);
            if (tablistActive()) updateTablist(player);
        }, 15L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        lastLines.remove(event.getPlayer().getUniqueId());
    }
}
