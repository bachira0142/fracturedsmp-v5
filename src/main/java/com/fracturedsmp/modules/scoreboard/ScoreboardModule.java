package com.fracturedsmp.modules.scoreboard;

import com.fracturedsmp.core.combat.CombatTagService;
import com.fracturedsmp.core.security.VanishService;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.economy.EconomyService;
import com.fracturedsmp.economy.MoneyUtil;
import com.fracturedsmp.modules.settings.SettingsService;
import com.fracturedsmp.modules.factions.FactionService;
import com.fracturedsmp.modules.bounty.BountyService;
import com.fracturedsmp.core.integrations.TabIntegration;
import com.fracturedsmp.modules.teams.TeamService;
import net.kyori.adventure.text.format.NamedTextColor;
import com.fracturedsmp.modules.grace.GracePeriodService;
import com.fracturedsmp.modules.zones.ZoneService;
import com.fracturedsmp.storage.DatabaseManager;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class ScoreboardModule implements Listener {
    private static final String[] ENTRIES = {
            "§0", "§1", "§2", "§3", "§4", "§5", "§6", "§7", "§8", "§9"
    };

    private final Plugin plugin;
    private final DatabaseManager db;
    private final EconomyService economy;
    private final TeamService teams;
    private final FactionService factions;
    private final SettingsService settings;
    private final CombatTagService combat;
    private final VanishService vanish;
    private final ZoneService zones;
    private GracePeriodService grace;
    private BountyService bounties;
    private TabIntegration tabIntegration;
    private int nametagTickCounter = 0;

    private final Map<UUID, Scoreboard> boards = new ConcurrentHashMap<>();
    private final Map<UUID, String[]> lastLines = new ConcurrentHashMap<>();
    private final Map<UUID, int[]> stats = new ConcurrentHashMap<>();
    private final Map<UUID, Long> playtimeSec = new ConcurrentHashMap<>();
    private BukkitTask task;

    public ScoreboardModule(Plugin plugin, DatabaseManager db, EconomyService economy, TeamService teams, FactionService factions, SettingsService settings, CombatTagService combat, VanishService vanish, ZoneService zones) {
        this.plugin = plugin;
        this.db = db;
        this.economy = economy;
        this.teams = teams;
        this.factions = factions;
        this.settings = settings;
        this.combat = combat;
        this.vanish = vanish;
        this.zones = zones;
    }

    public void setGrace(GracePeriodService grace) { this.grace = grace; }
    public void setBounties(BountyService bounties) { this.bounties = bounties; }
    public void setTabIntegration(TabIntegration tabIntegration) { this.tabIntegration = tabIntegration; }

    public long getPlaytimeSeconds(UUID uuid) { return playtimeSec.getOrDefault(uuid, 0L); }
    public int getKills(UUID uuid) { int[] s = stats.get(uuid); return s == null ? 0 : s[0]; }
    public int getDeaths(UUID uuid) { int[] s = stats.get(uuid); return s == null ? 0 : s[1]; }

    public void start() {
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 20L, 20L);
    }

    public void shutdown() {
        if (task != null) { task.cancel(); task = null; }
        for (Player p : Bukkit.getOnlinePlayers()) saveStats(p.getUniqueId());
        boards.clear();
        lastLines.clear();
    }

    private void tick() {
        if (!plugin.getConfig().getBoolean("scoreboard.enabled", true)) return;
        String ip = plugin.getConfig().getString("scoreboard.server-ip", "fracturedsmp.mcsh.gg");
        Scoreboard mainBoard = Bukkit.getScoreboardManager().getMainScoreboard();

        boolean refreshTags = (++nametagTickCounter % 3 == 0);
        for (Player p : Bukkit.getOnlinePlayers()) {
            UUID id = p.getUniqueId();
            playtimeSec.merge(id, 1L, Long::sum);

            if (!settings.isEnabled(id, SettingsService.Toggle.SCOREBOARD)) {
                if (p.getScoreboard() != mainBoard) p.setScoreboard(mainBoard);
                continue;
            }

            Scoreboard sb = boards.computeIfAbsent(id, k -> createBoard(p));
            if (p.getScoreboard() != sb) p.setScoreboard(sb);

            String teamName = teams.getPlayerTeam(id);
            int[] kd = stats.getOrDefault(id, new int[]{0, 0});
            long pt = playtimeSec.getOrDefault(id, 0L);
            long combatRem = combat.remainingSeconds(id);
            int visibleOnline = vanish.countVisibleOnline(p);
            String zoneLabel = zones.getFormattedZoneLabel(p.getLocation());

            List<String> lines = List.of(
                    GuiTheme.DARK + "━━━━━━━━━━━━━━━━",
                    GuiTheme.MUTED + "Balance: " + GuiTheme.GOLD + MoneyUtil.formatCompact(economy.symbol(), economy.getBalance(id)),
                    GuiTheme.MUTED + "Zone: " + zoneLabel,
                    GuiTheme.MUTED + "Clan: " + (factions.getPlayerFaction(id) != null ? factions.getPlayerFaction(id).tag() : GuiTheme.DARK + "None (/clan)"),
                    GuiTheme.MUTED + "Team: " + (teams.getFormattedClanTag(id) != null ? GuiTheme.ACCENT + "[" + teams.getFormattedClanTag(id) + "]" : GuiTheme.DARK + "Solo"),
                    combatRem > 0 ? GuiTheme.DANGER + "⚔ Combat: <white>" + combatRem + "s"
                            : ((grace != null && grace.isProtected(id)) ? GuiTheme.SUCCESS + "🛡 Grace: <white>" + grace.formattedRemaining(id)
                            : GuiTheme.MUTED + "Online: <white>" + visibleOnline),
                    GuiTheme.MUTED + "K/D: <#4ade80>" + kd[0] + GuiTheme.DARK + " / " + "<#f87171>" + kd[1],
                    GuiTheme.MUTED + "Time: <white>" + (pt / 3600) + "h " + ((pt % 3600) / 60) + "m " + GuiTheme.DARK + "| <#38bdf8>" + p.getPing() + "ms",
                    GuiTheme.DARK + "━━━━━━━━━━━━━━━━ ",
                    GuiTheme.PRIMARY + ip
            );

            String[] prev = lastLines.computeIfAbsent(id, k -> new String[ENTRIES.length]);
            for (int i = 0; i < Math.min(lines.size(), ENTRIES.length); i++) {
                String line = lines.get(i);
                if (!line.equals(prev[i])) {
                    Team t = sb.getTeam("l" + i);
                    if (t != null) t.prefix(GuiTheme.mm(line));
                    prev[i] = line;
                }
            }
            if (refreshTags && (tabIntegration == null || !tabIntegration.yieldNametagsToTab())) updateRelationNametags(p, sb, teamName);
        }
    }


    /** Per-viewer nametag coloring: Green [ALLY] for team/allies, Red [RIVAL] for enemies, Gold/Purple for 5+/10+/25+ kill streaks! */
    private void updateRelationNametags(Player viewer, Scoreboard sb, String viewerTeam) {
        Team ally = getOrCreateTagTeam(sb, "rel_ally", GuiTheme.SUCCESS + "[ALLY] ", NamedTextColor.GREEN);
        Team rival = getOrCreateTagTeam(sb, "rel_rival", GuiTheme.DANGER + "[RIVAL] ", NamedTextColor.RED);
        Team streak5 = getOrCreateTagTeam(sb, "rel_s5", GuiTheme.GOLD + "[5x🔥] ", NamedTextColor.GOLD);
        Team streak10 = getOrCreateTagTeam(sb, "rel_s10", GuiTheme.UNSTABLE + "[10x⚡] ", NamedTextColor.LIGHT_PURPLE);
        Team streak25 = getOrCreateTagTeam(sb, "rel_s25", "<#ff3b3b><bold>[25x☠]</bold> ", NamedTextColor.DARK_RED);
        Team neutral = getOrCreateTagTeam(sb, "rel_neutral", "", NamedTextColor.WHITE);

        for (Player other : Bukkit.getOnlinePlayers()) {
            String entry = other.getName();
            String otherTeam = teams.getPlayerTeam(other.getUniqueId());
            int streak = bounties != null ? bounties.getKillStreak(other.getUniqueId()) : 0;

            Team targetTeam = neutral;
            if (viewerTeam != null && otherTeam != null) {
                TeamService.Relation rel = teams.getRelation(viewerTeam, otherTeam);
                if (rel == TeamService.Relation.ALLY) targetTeam = ally;
                else if (rel == TeamService.Relation.ENEMY) targetTeam = rival;
            }
            if (targetTeam == neutral) {
                if (streak >= 25) targetTeam = streak25;
                else if (streak >= 10) targetTeam = streak10;
                else if (streak >= 5) targetTeam = streak5;
            }
            if (!targetTeam.hasEntry(entry)) targetTeam.addEntry(entry);
        }
    }

    private Team getOrCreateTagTeam(Scoreboard sb, String id, String prefixMm, NamedTextColor color) {
        Team t = sb.getTeam(id);
        if (t == null) {
            t = sb.registerNewTeam(id);
            if (!prefixMm.isEmpty()) t.prefix(GuiTheme.mm(prefixMm));
            t.color(color);
        }
        return t;
    }

    private Scoreboard createBoard(Player p) {
        Scoreboard sb = Bukkit.getScoreboardManager().getNewScoreboard();
        String title = plugin.getConfig().getString("scoreboard.title", GuiTheme.PRIMARY + "<bold>FRACTURED SMP</bold>");
        Objective obj = sb.registerNewObjective("fs_omega", Criteria.DUMMY, GuiTheme.mm(title));
        obj.setDisplaySlot(DisplaySlot.SIDEBAR);
        for (int i = 0; i < ENTRIES.length; i++) {
            Team t = sb.registerNewTeam("l" + i);
            t.addEntry(ENTRIES[i]);
            obj.getScore(ENTRIES[i]).setScore(ENTRIES.length - i);
        }
        return sb;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        UUID id = e.getPlayer().getUniqueId();
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> loadStats(id));
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        UUID id = e.getPlayer().getUniqueId();
        boards.remove(id);
        lastLines.remove(id);
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> saveStats(id));
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        UUID victim = e.getEntity().getUniqueId();
        stats.computeIfAbsent(victim, k -> new int[]{0, 0})[1]++;
        Player killer = e.getEntity().getKiller();
        if (killer != null) stats.computeIfAbsent(killer.getUniqueId(), k -> new int[]{0, 0})[0]++;
    }

    private void loadStats(UUID id) {
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("SELECT kills, deaths, playtime_seconds FROM player_stats WHERE uuid = ?")) {
            ps.setString(1, id.toString());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    stats.put(id, new int[]{rs.getInt(1), rs.getInt(2)});
                    playtimeSec.put(id, rs.getLong(3));
                    return;
                }
            }
        } catch (SQLException ignored) {}
        stats.putIfAbsent(id, new int[]{0, 0});
        playtimeSec.putIfAbsent(id, 0L);
    }

    private void saveStats(UUID id) {
        int[] kd = stats.getOrDefault(id, new int[]{0, 0});
        long pt = playtimeSec.getOrDefault(id, 0L);
        String sql = db.isMysql()
                ? "INSERT INTO player_stats (uuid, kills, deaths, playtime_seconds) VALUES (?, ?, ?, ?) ON DUPLICATE KEY UPDATE kills=VALUES(kills), deaths=VALUES(deaths), playtime_seconds=VALUES(playtime_seconds)"
                : "INSERT INTO player_stats (uuid, kills, deaths, playtime_seconds) VALUES (?, ?, ?, ?) ON CONFLICT(uuid) DO UPDATE SET kills=excluded.kills, deaths=excluded.deaths, playtime_seconds=excluded.playtime_seconds";
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, id.toString());
            ps.setInt(2, kd[0]);
            ps.setInt(3, kd[1]);
            ps.setLong(4, pt);
            ps.executeUpdate();
        } catch (SQLException ignored) {}
    }
}
