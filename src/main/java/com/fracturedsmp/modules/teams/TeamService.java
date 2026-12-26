package com.fracturedsmp.modules.teams;

import com.fracturedsmp.core.integrations.ExternalClanBridge;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.economy.EconomyService;
import com.fracturedsmp.economy.MoneyUtil;
import com.fracturedsmp.modules.notifications.OfflineNotificationService;
import com.fracturedsmp.storage.DatabaseManager;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Full FracturedSMP v4.1 Clan System (/clan & /team):
 *  - Custom Clan Tags [TAG], Clan MOTD/Description, Clan Levels & XP progression
 *  - Ranks: LEADER, OFFICER, MEMBER
 *  - Shared Bank, Shared Vault, Upgrades (Slots, Homes, Haste Aura), Diplomacy (Ally/Enemy)
 *  - Top Clans leaderboard (/clan top & /holo clans)
 */
public final class TeamService implements Listener {
    public enum Relation { NEUTRAL, ALLY, ENEMY }

    public enum ClanColor {
        AQUA("<#38bdf8>"),
        GOLD("<#fbbf24>"),
        RED("<#f87171>"),
        GREEN("<#4ade80>"),
        BLUE("<#60a5fa>"),
        LIGHT_PURPLE("<#c084fc>"),
        YELLOW("<#fde047>"),
        CYAN("<#22d3ee>"),
        DARK_RED("<#dc2626>"),
        GRAY("<#94a3b8>"),
        WHITE("<#ffffff>");

        public final String mmTag;
        ClanColor(String mmTag) { this.mmTag = mmTag; }

        public static ClanColor parse(String raw, ClanColor fallback) {
            if (raw == null || raw.isBlank()) return fallback;
            try { return valueOf(raw.trim().toUpperCase(Locale.ROOT)); }
            catch (IllegalArgumentException ex) { return fallback; }
        }
    }

    public record TeamInfo(
            String name,
            UUID leaderUuid,
            long bankCents,
            long lastWithdrawAt,
            int slotsLevel,
            int homesLevel,
            int hasteLevel,
            String tag,
            ClanColor color,
            String description,
            long xp,
            int level,
            List<UUID> members,
            Map<UUID, String> roles
    ) {
        public String displayTag() {
            return (tag != null && !tag.isBlank()) ? tag : name;
        }
        public String formattedColoredTag() {
            ClanColor c = color != null ? color : ClanColor.AQUA;
            return c.mmTag + "[" + displayTag() + "]";
        }
        public long xpNeededForNextLevel() {
            return Math.max(250L, level * 500L);
        }
        public String roleOf(UUID uuid) {
            if (leaderUuid.equals(uuid)) return "LEADER";
            return roles.getOrDefault(uuid, "MEMBER");
        }
    }

    public record BankLog(String actorName, long deltaCents, long createdAt) {}

    private final Plugin plugin;
    private final DatabaseManager db;
    private final EconomyService economy;
    private final Map<UUID, String> pendingInvites = new ConcurrentHashMap<>();
    private final Map<UUID, String> playerTeamCache = new ConcurrentHashMap<>();
    private final Map<String, TeamInfo> teamInfoCache = new ConcurrentHashMap<>();
    private final Object lock = new Object();
    private BukkitTask perkTask;
    private OfflineNotificationService offlineNotify;
    private ExternalClanBridge externalClans;
    private BukkitTask upkeepTask;

    public TeamService(Plugin plugin, DatabaseManager db, EconomyService economy) {
        this.plugin = plugin;
        this.db = db;
        this.economy = economy;
    }

    public void setOfflineNotify(OfflineNotificationService offlineNotify) { this.offlineNotify = offlineNotify; }
    public void setExternalClans(ExternalClanBridge externalClans) { this.externalClans = externalClans; }

    public void start() {
        reloadCache();
        perkTask = Bukkit.getScheduler().runTaskTimer(plugin, this::applyTeamPerks, 80L, 80L);
        upkeepTask = Bukkit.getScheduler().runTaskTimerAsynchronously(plugin, this::collectLargeTeamUpkeep, 1728000L, 1728000L);
    }

    public void shutdown() {
        if (perkTask != null) { perkTask.cancel(); perkTask = null; }
        if (upkeepTask != null) { upkeepTask.cancel(); upkeepTask = null; }
    }

    private void collectLargeTeamUpkeep() {
        if (!plugin.getConfig().getBoolean("teams.upkeep.enabled", true)) return;
        int minMembers = Math.max(2, plugin.getConfig().getInt("teams.upkeep.min-members-for-tax", 5));
        double pct = Math.clamp(plugin.getConfig().getDouble("teams.upkeep.daily-tax-percent", 2.0), 0.1, 20.0);
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement(
                     "SELECT t.name, t.bank_cents, COUNT(m.uuid) AS cnt FROM teams t JOIN team_members m ON t.name = m.team_name GROUP BY t.name, t.bank_cents HAVING COUNT(m.uuid) >= ?")) {
            ps.setInt(1, minMembers);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String tName = rs.getString(1);
                    long bank = rs.getLong(2);
                    long tax = Math.round(bank * (pct / 100.0));
                    if (tax <= 0L) continue;
                    try (PreparedStatement upd = c.prepareStatement("UPDATE teams SET bank_cents = bank_cents - ? WHERE name = ?")) {
                        upd.setLong(1, tax);
                        upd.setString(2, tName);
                        upd.executeUpdate();
                    }
                    try (PreparedStatement log = c.prepareStatement("INSERT INTO team_bank_logs (team_name, actor_name, delta_cents, created_at) VALUES (?, 'UpkeepTax', ?, ?)")) {
                        log.setString(1, tName);
                        log.setLong(2, -tax);
                        log.setLong(3, System.currentTimeMillis());
                        log.executeUpdate();
                    }
                    refreshTeamCache(tName);
                }
            }
        } catch (SQLException ignored) {}
    }

    private void applyTeamPerks() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            String teamName = getPlayerTeam(p.getUniqueId());
            if (teamName == null) continue;
            TeamInfo info = getTeam(teamName);
            if (info != null && info.hasteLevel() > 0) {
                p.addPotionEffect(new PotionEffect(PotionEffectType.HASTE, 120, info.hasteLevel() - 1, true, false, false));
            }
        }
    }

    public void reloadCache() {
        playerTeamCache.clear();
        teamInfoCache.clear();
        try (Connection c = db.getConnection()) {
            try (PreparedStatement ps = c.prepareStatement("SELECT uuid, team_name FROM team_members");
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    try { playerTeamCache.put(UUID.fromString(rs.getString(1)), rs.getString(2)); } catch (Exception ignored) {}
                }
            }
            try (PreparedStatement ps = c.prepareStatement("SELECT name FROM teams");
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    TeamInfo info = loadTeamFromDb(rs.getString(1));
                    if (info != null) teamInfoCache.put(info.name().toLowerCase(Locale.ROOT), info);
                }
            }
        } catch (SQLException ignored) {}
    }

    private void refreshTeamCache(String teamName) {
        if (teamName == null) return;
        TeamInfo info = loadTeamFromDb(teamName);
        String key = teamName.toLowerCase(Locale.ROOT);
        if (info == null) {
            teamInfoCache.remove(key);
            playerTeamCache.entrySet().removeIf(e -> e.getValue().equalsIgnoreCase(teamName));
        } else {
            teamInfoCache.put(key, info);
            playerTeamCache.entrySet().removeIf(e -> e.getValue().equalsIgnoreCase(teamName));
            for (UUID m : info.members()) playerTeamCache.put(m, info.name());
        }
    }

    public String getPlayerTeam(UUID uuid) {
        if (uuid == null) return null;
        return playerTeamCache.get(uuid);
    }

    public String getColoredClanBadge(UUID uuid) {
        String team = getPlayerTeam(uuid);
        if (team != null) {
            TeamInfo info = getTeam(team);
            return info != null ? info.formattedColoredTag() + " " : GuiTheme.ACCENT + "[" + team + "] ";
        }
        if (externalClans != null) {
            String ext = externalClans.getExternalClanTag(uuid);
            if (ext != null && !ext.isBlank()) return GuiTheme.ACCENT + "[" + ext + "] ";
        }
        return "";
    }

    public String getFormattedClanTag(UUID uuid) {
        String team = getPlayerTeam(uuid);
        if (team != null) {
            TeamInfo info = getTeam(team);
            return info != null ? info.displayTag() : team;
        }
        if (externalClans != null) {
            return externalClans.getExternalClanTag(uuid);
        }
        return null;
    }

    public TeamInfo getTeam(String name) {
        if (name == null) return null;
        TeamInfo cached = teamInfoCache.get(name.toLowerCase(Locale.ROOT));
        if (cached != null) return cached;
        TeamInfo loaded = loadTeamFromDb(name);
        if (loaded != null) teamInfoCache.put(loaded.name().toLowerCase(Locale.ROOT), loaded);
        return loaded;
    }

    public List<TeamInfo> getTopClans(int limit) {
        List<TeamInfo> list = new ArrayList<>(teamInfoCache.values());
        list.sort(Comparator.comparingInt(TeamInfo::level).reversed()
                .thenComparing(Comparator.comparingLong(TeamInfo::xp).reversed())
                .thenComparing(Comparator.comparingLong(TeamInfo::bankCents).reversed()));
        return list.size() > limit ? list.subList(0, limit) : list;
    }

    private TeamInfo loadTeamFromDb(String name) {
        if (name == null) return null;
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement(
                     "SELECT name, leader_uuid, bank_cents, last_withdraw_at, slots_level, homes_level, haste_level, clan_tag, clan_color, clan_desc, clan_xp, clan_level FROM teams WHERE LOWER(name) = LOWER(?)")) {
            ps.setString(1, name);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return null;
                String exactName = rs.getString(1);
                UUID leader = UUID.fromString(rs.getString(2));
                long bank = rs.getLong(3);
                long lastW = rs.getLong(4);
                int slotsLvl = rs.getInt(5);
                int homesLvl = rs.getInt(6);
                int hasteLvl = rs.getInt(7);
                String tag = rs.getString(8);
                ClanColor color = ClanColor.parse(rs.getString(9), ClanColor.AQUA);
                String desc = rs.getString(10);
                long xp = rs.getLong(11);
                int level = Math.max(1, rs.getInt(12));

                List<UUID> members = new ArrayList<>();
                Map<UUID, String> roles = new LinkedHashMap<>();
                try (PreparedStatement ms = c.prepareStatement("SELECT uuid, role FROM team_members WHERE team_name = ?")) {
                    ms.setString(1, exactName);
                    try (ResultSet mrs = ms.executeQuery()) {
                        while (mrs.next()) {
                            UUID u = UUID.fromString(mrs.getString(1));
                            members.add(u);
                            roles.put(u, mrs.getString(2) != null ? mrs.getString(2).toUpperCase(Locale.ROOT) : "MEMBER");
                        }
                    }
                }
                return new TeamInfo(exactName, leader, bank, lastW, slotsLvl, homesLvl, hasteLvl,
                        tag == null ? "" : tag, color, desc == null ? "" : desc, xp, level, members, roles);
            }
        } catch (SQLException ignored) {}
        return null;
    }

    public boolean isOfficerOrLeader(TeamInfo info, UUID uuid) {
        if (info == null || uuid == null) return false;
        String r = info.roleOf(uuid);
        return "LEADER".equals(r) || "OFFICER".equals(r);
    }

    public int maxMembersFor(TeamInfo info) {
        return plugin.getConfig().getInt("teams.base-max-members", 6) + (info.slotsLevel() * 2) + Math.min(4, (info.level() - 1) / 3);
    }

    public int maxHomesFor(TeamInfo info) {
        return plugin.getConfig().getInt("teams.base-max-homes", 2) + info.homesLevel();
    }

    public long upgradeCost(String type, int currentLevel) {
        long base = Math.max(10_000L, MoneyUtil.parseCents(plugin.getConfig().getString("teams.upgrades." + type + "-cost-base", "100000.00")));
        return base * (currentLevel + 1L);
    }

    public String setClanTag(Player actor, String rawTag) {
        synchronized (lock) {
            String teamName = getPlayerTeam(actor.getUniqueId());
            if (teamName == null) return "You are not in a clan.";
            TeamInfo info = getTeam(teamName);
            if (info == null || !isOfficerOrLeader(info, actor.getUniqueId())) return "Only the Clan Leader or Officers can set the Clan Tag.";
            String clean = rawTag == null ? "" : rawTag.trim().toUpperCase(Locale.ROOT);
            if (!clean.matches("[A-Z0-9]{2,5}")) return "Clan tag must be 2-5 letters or numbers (e.g. VOID, APEX).";
            for (TeamInfo other : teamInfoCache.values()) {
                if (!other.name().equalsIgnoreCase(teamName) && clean.equalsIgnoreCase(other.tag())) {
                    return "Clan tag [" + clean + "] is already taken by another clan.";
                }
            }
            try (Connection c = db.getConnection();
                 PreparedStatement ps = c.prepareStatement("UPDATE teams SET clan_tag = ? WHERE name = ?")) {
                ps.setString(1, clean);
                ps.setString(2, teamName);
                ps.executeUpdate();
                refreshTeamCache(teamName);
                return null;
            } catch (SQLException e) {
                return "Database error: " + e.getMessage();
            }
        }
    }

    public String setClanColor(Player actor, String rawColor) {
        synchronized (lock) {
            String teamName = getPlayerTeam(actor.getUniqueId());
            if (teamName == null) return "You are not in a clan.";
            TeamInfo info = getTeam(teamName);
            if (info == null || !isOfficerOrLeader(info, actor.getUniqueId())) return "Only the Clan Leader or Officers can change Clan Color.";
            ClanColor parsed;
            try { parsed = ClanColor.valueOf(rawColor.trim().toUpperCase(Locale.ROOT)); }
            catch (Exception ex) { return "Unknown color! Choose: AQUA, GOLD, RED, GREEN, BLUE, LIGHT_PURPLE, YELLOW, CYAN, DARK_RED, GRAY, WHITE."; }
            try (Connection c = db.getConnection();
                 PreparedStatement ps = c.prepareStatement("UPDATE teams SET clan_color = ? WHERE name = ?")) {
                ps.setString(1, parsed.name());
                ps.setString(2, teamName);
                ps.executeUpdate();
                refreshTeamCache(teamName);
                return null;
            } catch (SQLException e) {
                return "Database error: " + e.getMessage();
            }
        }
    }

    public boolean deductBankForWar(String teamName, long cents, String reason) {
        if (cents <= 0L) return true;
        synchronized (lock) {
            TeamInfo info = getTeam(teamName);
            if (info == null || info.bankCents() < cents) return false;
            try (Connection c = db.getConnection()) {
                try (PreparedStatement upd = c.prepareStatement("UPDATE teams SET bank_cents = bank_cents - ? WHERE name = ?")) {
                    upd.setLong(1, cents);
                    upd.setString(2, info.name());
                    upd.executeUpdate();
                }
                logBank(c, info.name(), reason, -cents);
                refreshTeamCache(info.name());
                return true;
            } catch (SQLException e) {
                return false;
            }
        }
    }

    public void creditBankForWar(String teamName, long cents, String reason) {
        if (cents <= 0L) return;
        synchronized (lock) {
            TeamInfo info = getTeam(teamName);
            if (info == null) return;
            try (Connection c = db.getConnection()) {
                try (PreparedStatement upd = c.prepareStatement("UPDATE teams SET bank_cents = bank_cents + ? WHERE name = ?")) {
                    upd.setLong(1, cents);
                    upd.setString(2, info.name());
                    upd.executeUpdate();
                }
                logBank(c, info.name(), reason, +cents);
                refreshTeamCache(info.name());
            } catch (SQLException ignored) {}
        }
    }

    public String setClanDescription(Player actor, String rawDesc) {
        synchronized (lock) {
            String teamName = getPlayerTeam(actor.getUniqueId());
            if (teamName == null) return "You are not in a clan.";
            TeamInfo info = getTeam(teamName);
            if (info == null || !isOfficerOrLeader(info, actor.getUniqueId())) return "Only the Clan Leader or Officers can set the Clan MOTD.";
            String clean = rawDesc == null ? "" : rawDesc.trim();
            if (clean.length() > 75) clean = clean.substring(0, 75);
            try (Connection c = db.getConnection();
                 PreparedStatement ps = c.prepareStatement("UPDATE teams SET clan_desc = ? WHERE name = ?")) {
                ps.setString(1, clean);
                ps.setString(2, teamName);
                ps.executeUpdate();
                refreshTeamCache(teamName);
                return null;
            } catch (SQLException e) {
                return "Database error: " + e.getMessage();
            }
        }
    }

    public String toggleOfficer(Player leader, UUID targetUuid) {
        synchronized (lock) {
            String teamName = getPlayerTeam(leader.getUniqueId());
            if (teamName == null) return "You are not in a clan.";
            TeamInfo info = getTeam(teamName);
            if (info == null || !info.leaderUuid().equals(leader.getUniqueId())) return "Only the Clan Leader can promote or demote Officers.";
            if (leader.getUniqueId().equals(targetUuid)) return "You are already the Clan Leader.";
            if (!info.members().contains(targetUuid)) return "That player is not in your clan.";
            String nextRole = "OFFICER".equals(info.roleOf(targetUuid)) ? "MEMBER" : "OFFICER";
            try (Connection c = db.getConnection();
                 PreparedStatement ps = c.prepareStatement("UPDATE team_members SET role = ? WHERE uuid = ? AND team_name = ?")) {
                ps.setString(1, nextRole);
                ps.setString(2, targetUuid.toString());
                ps.setString(3, teamName);
                ps.executeUpdate();
                refreshTeamCache(teamName);
                Player online = Bukkit.getPlayer(targetUuid);
                if (online != null && online.isOnline()) {
                    online.sendMessage(GuiTheme.mm(GuiTheme.GOLD + "⚑ Your Clan rank in [" + info.displayTag() + "] is now <white>" + nextRole + GuiTheme.GOLD + "!"));
                }
                return "ROLE:" + nextRole;
            } catch (SQLException e) {
                return "Database error: " + e.getMessage();
            }
        }
    }

    public void addClanXp(String teamName, long deltaXp, String reason) {
        if (teamName == null || deltaXp <= 0) return;
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            synchronized (lock) {
                TeamInfo info = getTeam(teamName);
                if (info == null) return;
                long newXp = info.xp() + deltaXp;
                int newLevel = info.level();
                boolean leveledUp = false;
                while (newXp >= Math.max(250L, newLevel * 500L) && newLevel < 50) {
                    newXp -= Math.max(250L, newLevel * 500L);
                    newLevel++;
                    leveledUp = true;
                }
                try (Connection c = db.getConnection();
                     PreparedStatement ps = c.prepareStatement("UPDATE teams SET clan_xp = ?, clan_level = ? WHERE name = ?")) {
                    ps.setLong(1, newXp);
                    ps.setInt(2, newLevel);
                    ps.setString(3, info.name());
                    ps.executeUpdate();
                    refreshTeamCache(info.name());
                } catch (SQLException ignored) {
                    return;
                }
                if (leveledUp) {
                    final int finalLvl = newLevel;
                    final String disp = info.displayTag();
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        for (UUID m : info.members()) {
                            Player online = Bukkit.getPlayer(m);
                            if (online != null && online.isOnline()) {
                                online.playSound(online.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.9f, 1.2f);
                                online.sendMessage(GuiTheme.mm(GuiTheme.GOLD + "<bold>⚑ CLAN LEVEL UP!</bold> "
                                        + GuiTheme.ACCENT + "[" + disp + "] " + GuiTheme.SUCCESS + "reached <white>Level " + finalLvl + GuiTheme.SUCCESS + "!"));
                            }
                        }
                    });
                }
            }
        });
    }

    public String purchaseUpgrade(Player leader, String type) {
        synchronized (lock) {
            String teamName = getPlayerTeam(leader.getUniqueId());
            if (teamName == null) return "You are not in a clan.";
            TeamInfo info = getTeam(teamName);
            if (info == null || !info.leaderUuid().equals(leader.getUniqueId())) return "Only the Clan Leader can buy upgrades.";

            int curLevel = switch (type) {
                case "slots" -> info.slotsLevel();
                case "homes" -> info.homesLevel();
                case "haste" -> info.hasteLevel();
                default -> 99;
            };
            int maxLvl = type.equals("haste") ? 2 : 5;
            if (curLevel >= maxLvl) return "Upgrade already at max level (" + maxLvl + ").";

            long cost = upgradeCost(type, curLevel);
            if (info.bankCents() < cost) {
                return "Clan Bank needs " + MoneyUtil.format(economy.symbol(), cost) + " for this upgrade.";
            }

            String col = type + "_level";
            try (Connection c = db.getConnection()) {
                try (PreparedStatement upd = c.prepareStatement("UPDATE teams SET bank_cents = bank_cents - ?, " + col + " = " + col + " + 1 WHERE name = ?")) {
                    upd.setLong(1, cost);
                    upd.setString(2, teamName);
                    upd.executeUpdate();
                }
                logBank(c, teamName, leader.getName() + " [Upgrade]", -cost);
                refreshTeamCache(teamName);
                return null;
            } catch (SQLException e) {
                return "Database error: " + e.getMessage();
            }
        }
    }

    public void sendTeamChat(Player sender, String message) {
        String teamName = getPlayerTeam(sender.getUniqueId());
        if (teamName == null) {
            sender.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "You are not in a clan. Create one with /clan create <name>."));
            return;
        }
        TeamInfo info = getTeam(teamName);
        if (info == null) return;
        String rankBadge = "LEADER".equals(info.roleOf(sender.getUniqueId())) ? GuiTheme.GOLD + "👑 "
                : ("OFFICER".equals(info.roleOf(sender.getUniqueId())) ? GuiTheme.ACCENT + "★ " : "");
        String formatted = GuiTheme.ACCENT + "<bold>[" + info.displayTag() + "]</bold> " + rankBadge + "<white>" + sender.getName() + " <#64748b>» <#bae6fd>" + message;
        for (UUID m : info.members()) {
            Player online = Bukkit.getPlayer(m);
            if (online != null) online.sendMessage(GuiTheme.mm(formatted));
            else if (offlineNotify != null) offlineNotify.notifyIfOffline(m, GuiTheme.ACCENT + "[" + info.displayTag() + "] <white>" + sender.getName() + ": <#bae6fd>" + message);
        }
    }

    public String createTeam(Player creator, String name) {
        if (!name.matches("[A-Za-z0-9_]{3,16}")) return "Clan name must be 3-16 letters, numbers, or underscores.";
        synchronized (lock) {
            if (getPlayerTeam(creator.getUniqueId()) != null) return "You are already in a clan.";
            if (getTeam(name) != null) return "A clan with that name already exists.";
            String defaultTag = name.length() <= 4 ? name.toUpperCase(Locale.ROOT) : name.substring(0, 4).toUpperCase(Locale.ROOT);
            try (Connection c = db.getConnection()) {
                try (PreparedStatement ps = c.prepareStatement(
                        "INSERT INTO teams (name, leader_uuid, bank_cents, last_withdraw_at, slots_level, homes_level, haste_level, created_at, clan_tag, clan_color, clan_desc, clan_xp, clan_level) VALUES (?, ?, 0, 0, 0, 0, 0, ?, ?, 'AQUA', '', 0, 1)")) {
                    ps.setString(1, name);
                    ps.setString(2, creator.getUniqueId().toString());
                    ps.setLong(3, System.currentTimeMillis());
                    ps.setString(4, defaultTag);
                    ps.executeUpdate();
                }
                try (PreparedStatement ps = c.prepareStatement("INSERT INTO team_members (uuid, team_name, role) VALUES (?, ?, 'LEADER')")) {
                    ps.setString(1, creator.getUniqueId().toString());
                    ps.setString(2, name);
                    ps.executeUpdate();
                }
                refreshTeamCache(name);
                return null;
            } catch (SQLException e) {
                return "Database error: " + e.getMessage();
            }
        }
    }

    public String invite(Player inviter, Player target, String explicitTeamName) {
        String ownTeam = getPlayerTeam(inviter.getUniqueId());
        if (ownTeam == null) return "You are not in a clan.";
        if (explicitTeamName != null && !ownTeam.equalsIgnoreCase(explicitTeamName)) {
            return "You can only invite players into your own clan (" + ownTeam + ").";
        }
        TeamInfo info = getTeam(ownTeam);
        if (info == null || !isOfficerOrLeader(info, inviter.getUniqueId())) return "Only the Clan Leader or Officers can invite players.";
        if (info.members().size() >= maxMembersFor(info)) return "Your clan is full (" + maxMembersFor(info) + " max). Upgrade slots in /clan!";
        if (getPlayerTeam(target.getUniqueId()) != null) return target.getName() + " is already in a clan.";
        pendingInvites.put(target.getUniqueId(), info.name());
        return null;
    }

    public String acceptInvite(Player player) {
        synchronized (lock) {
            String teamName = pendingInvites.remove(player.getUniqueId());
            if (teamName == null) return "You have no pending clan invites.";
            if (getPlayerTeam(player.getUniqueId()) != null) return "You are already in a clan.";
            try (Connection c = db.getConnection();
                 PreparedStatement ps = c.prepareStatement("INSERT INTO team_members (uuid, team_name, role) VALUES (?, ?, 'MEMBER')")) {
                ps.setString(1, player.getUniqueId().toString());
                ps.setString(2, teamName);
                ps.executeUpdate();
                refreshTeamCache(teamName);
                return null;
            } catch (SQLException e) {
                return "Database error: " + e.getMessage();
            }
        }
    }

    public String leaveTeam(Player player) {
        synchronized (lock) {
            String teamName = getPlayerTeam(player.getUniqueId());
            if (teamName == null) return "You are not in a clan.";
            TeamInfo info = getTeam(teamName);
            try (Connection c = db.getConnection()) {
                if (info != null && info.leaderUuid().equals(player.getUniqueId())) {
                    try (PreparedStatement d1 = c.prepareStatement("DELETE FROM team_members WHERE team_name = ?");
                         PreparedStatement d2 = c.prepareStatement("DELETE FROM team_locations WHERE team_name = ?");
                         PreparedStatement d3 = c.prepareStatement("DELETE FROM teams WHERE name = ?")) {
                        d1.setString(1, teamName); d1.executeUpdate();
                        d2.setString(1, teamName); d2.executeUpdate();
                        d3.setString(1, teamName); d3.executeUpdate();
                    }
                    if (info.bankCents() > 0) {
                        economy.deposit(player.getUniqueId(), info.bankCents(), "clan:disband-refund:" + teamName);
                    }
                    refreshTeamCache(teamName);
                    return "DISBANDED";
                }
                try (PreparedStatement del = c.prepareStatement("DELETE FROM team_members WHERE uuid = ?")) {
                    del.setString(1, player.getUniqueId().toString());
                    del.executeUpdate();
                }
                refreshTeamCache(teamName);
                return null;
            } catch (SQLException e) {
                return "Database error: " + e.getMessage();
            }
        }
    }

    public String depositBank(Player player, long cents) {
        if (cents <= 0) return "Amount must be greater than zero.";
        synchronized (lock) {
            String teamName = getPlayerTeam(player.getUniqueId());
            if (teamName == null) return "You are not in a clan.";
            if (!economy.withdraw(player.getUniqueId(), cents, "clan:bank-deposit:" + teamName)) {
                return "Insufficient personal funds.";
            }
            try (Connection c = db.getConnection()) {
                try (PreparedStatement upd = c.prepareStatement("UPDATE teams SET bank_cents = bank_cents + ? WHERE name = ?")) {
                    upd.setLong(1, cents);
                    upd.setString(2, teamName);
                    upd.executeUpdate();
                }
                logBank(c, teamName, player.getName(), +cents);
                refreshTeamCache(teamName);
                return null;
            } catch (SQLException e) {
                economy.deposit(player.getUniqueId(), cents, "clan:bank-refund-error");
                return "Database error: " + e.getMessage();
            }
        }
    }

    public String withdrawBank(Player player, long cents) {
        if (cents <= 0) return "Amount must be greater than zero.";
        synchronized (lock) {
            String teamName = getPlayerTeam(player.getUniqueId());
            if (teamName == null) return "You are not in a clan.";
            TeamInfo info = getTeam(teamName);
            if (info == null || !info.leaderUuid().equals(player.getUniqueId())) {
                return "Only the Clan Leader can withdraw from the Clan Bank.";
            }
            long cooldownMs = plugin.getConfig().getLong("teams.bank-withdraw-cooldown-seconds", 300) * 1000L;
            long now = System.currentTimeMillis();
            if (now - info.lastWithdrawAt() < cooldownMs) {
                long secs = (cooldownMs - (now - info.lastWithdrawAt())) / 1000L;
                return "Clan bank withdrawal cooldown active (" + secs + "s remaining).";
            }
            double maxPct = plugin.getConfig().getDouble("teams.bank-max-withdraw-percent", 80.0);
            long minReserve = Math.max(0L, MoneyUtil.parseCents(plugin.getConfig().getString("teams.bank-min-reserve", "100.00")));
            long maxAllowed = Math.min(Math.round(info.bankCents() * (maxPct / 100.0)), Math.max(0L, info.bankCents() - minReserve));
            if (cents > maxAllowed) {
                return "Withdrawal exceeds the " + (int) maxPct + "% cap / reserve floor (Max: " + MoneyUtil.format(economy.symbol(), maxAllowed) + ").";
            }
            try (Connection c = db.getConnection()) {
                try (PreparedStatement upd = c.prepareStatement("UPDATE teams SET bank_cents = bank_cents - ?, last_withdraw_at = ? WHERE name = ?")) {
                    upd.setLong(1, cents);
                    upd.setLong(2, now);
                    upd.setString(3, teamName);
                    upd.executeUpdate();
                }
                logBank(c, teamName, player.getName(), -cents);
                economy.deposit(player.getUniqueId(), cents, "clan:bank-withdraw:" + teamName);
                refreshTeamCache(teamName);
                return null;
            } catch (SQLException e) {
                return "Database error: " + e.getMessage();
            }
        }
    }

    private void logBank(Connection c, String team, String actor, long delta) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("INSERT INTO team_bank_logs (team_name, actor_name, delta_cents, created_at) VALUES (?, ?, ?, ?)")) {
            ps.setString(1, team);
            ps.setString(2, actor);
            ps.setLong(3, delta);
            ps.setLong(4, System.currentTimeMillis());
            ps.executeUpdate();
        }
    }

    public List<BankLog> getBankLogs(String teamName) {
        List<BankLog> logs = new ArrayList<>();
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("SELECT actor_name, delta_cents, created_at FROM team_bank_logs WHERE team_name = ? ORDER BY created_at DESC LIMIT 8")) {
            ps.setString(1, teamName);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) logs.add(new BankLog(rs.getString(1), rs.getLong(2), rs.getLong(3)));
            }
        } catch (SQLException ignored) {}
        return logs;
    }

    public String setLocation(Player actor, String type, String locName) {
        if (!locName.matches("[A-Za-z0-9_]{1,20}")) return "Invalid location name.";
        String teamName = getPlayerTeam(actor.getUniqueId());
        if (teamName == null) return "You are not in a clan.";
        TeamInfo info = getTeam(teamName);
        if (info == null || !isOfficerOrLeader(info, actor.getUniqueId())) return "Only the Clan Leader or Officers can set clan " + type + "s.";

        List<String> existing = listLocations(teamName, type);
        int limit = type.equalsIgnoreCase("HOME") ? maxHomesFor(info) : plugin.getConfig().getInt("teams.base-max-warps", 2);
        if (!existing.contains(locName.toLowerCase(Locale.ROOT)) && existing.size() >= limit) {
            return "Reached clan " + type.toLowerCase(Locale.ROOT) + " limit (" + limit + "). Upgrade in /clan!";
        }

        Location l = actor.getLocation();
        String sql = db.isMysql()
                ? "INSERT INTO team_locations (team_name, loc_type, loc_name, world, x, y, z, yaw, pitch) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?) ON DUPLICATE KEY UPDATE world=VALUES(world), x=VALUES(x), y=VALUES(y), z=VALUES(z), yaw=VALUES(yaw), pitch=VALUES(pitch)"
                : "INSERT INTO team_locations (team_name, loc_type, loc_name, world, x, y, z, yaw, pitch) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?) ON CONFLICT(team_name, loc_type, loc_name) DO UPDATE SET world=excluded.world, x=excluded.x, y=excluded.y, z=excluded.z, yaw=excluded.yaw, pitch=excluded.pitch";
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, teamName);
            ps.setString(2, type.toUpperCase(Locale.ROOT));
            ps.setString(3, locName.toLowerCase(Locale.ROOT));
            ps.setString(4, l.getWorld().getName());
            ps.setDouble(5, l.getX());
            ps.setDouble(6, l.getY());
            ps.setDouble(7, l.getZ());
            ps.setFloat(8, l.getYaw());
            ps.setFloat(9, l.getPitch());
            ps.executeUpdate();
            return null;
        } catch (SQLException e) {
            return "Database error: " + e.getMessage();
        }
    }

    public Location getLocation(String teamName, String type, String locName) {
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("SELECT world, x, y, z, yaw, pitch FROM team_locations WHERE team_name = ? AND loc_type = ? AND loc_name = ?")) {
            ps.setString(1, teamName);
            ps.setString(2, type.toUpperCase(Locale.ROOT));
            ps.setString(3, locName.toLowerCase(Locale.ROOT));
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    World w = Bukkit.getWorld(rs.getString(1));
                    if (w != null) return new Location(w, rs.getDouble(2), rs.getDouble(3), rs.getDouble(4), rs.getFloat(5), rs.getFloat(6));
                }
            }
        } catch (SQLException ignored) {}
        return null;
    }

    public String kickMember(Player actor, UUID targetUuid) {
        String teamName = getPlayerTeam(actor.getUniqueId());
        if (teamName == null) return "You are not in a clan.";
        TeamInfo info = getTeam(teamName);
        if (info == null || !isOfficerOrLeader(info, actor.getUniqueId())) return "Only the Clan Leader or Officers can kick members.";
        if (actor.getUniqueId().equals(targetUuid)) return "You cannot kick yourself (use /clan leave).";
        if (info.leaderUuid().equals(targetUuid)) return "You cannot kick the Clan Leader.";
        if ("OFFICER".equals(info.roleOf(targetUuid)) && !info.leaderUuid().equals(actor.getUniqueId())) {
            return "Only the Clan Leader can kick an Officer.";
        }
        if (!info.members().contains(targetUuid)) return "That player is not in your clan.";
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("DELETE FROM team_members WHERE uuid = ? AND team_name = ?")) {
            ps.setString(1, targetUuid.toString());
            ps.setString(2, teamName);
            ps.executeUpdate();
            refreshTeamCache(teamName);
            Player kicked = Bukkit.getPlayer(targetUuid);
            if (kicked != null && kicked.isOnline()) {
                kicked.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "You were kicked from clan [" + info.displayTag() + "] by " + actor.getName() + "."));
            }
            return null;
        } catch (SQLException e) {
            return "Database error: " + e.getMessage();
        }
    }

    public String promoteLeader(Player leader, UUID newLeaderUuid) {
        String teamName = getPlayerTeam(leader.getUniqueId());
        if (teamName == null) return "You are not in a clan.";
        TeamInfo info = getTeam(teamName);
        if (info == null || !info.leaderUuid().equals(leader.getUniqueId())) return "Only the Clan Leader can transfer leadership.";
        if (leader.getUniqueId().equals(newLeaderUuid)) return "You are already the Clan Leader.";
        if (!info.members().contains(newLeaderUuid)) return "That player is not in your clan.";
        try (Connection c = db.getConnection()) {
            try (PreparedStatement u1 = c.prepareStatement("UPDATE teams SET leader_uuid = ? WHERE name = ?")) {
                u1.setString(1, newLeaderUuid.toString());
                u1.setString(2, teamName);
                u1.executeUpdate();
            }
            try (PreparedStatement u2 = c.prepareStatement("UPDATE team_members SET role = 'OFFICER' WHERE uuid = ?")) {
                u2.setString(1, leader.getUniqueId().toString());
                u2.executeUpdate();
            }
            try (PreparedStatement u3 = c.prepareStatement("UPDATE team_members SET role = 'LEADER' WHERE uuid = ?")) {
                u3.setString(1, newLeaderUuid.toString());
                u3.executeUpdate();
            }
            refreshTeamCache(teamName);
            Player promoted = Bukkit.getPlayer(newLeaderUuid);
            if (promoted != null && promoted.isOnline()) {
                promoted.sendMessage(GuiTheme.mm(GuiTheme.GOLD + "<bold>👑 PROMOTED!</bold> " + GuiTheme.SUCCESS + "You are now the Leader of [" + info.displayTag() + "]!"));
            }
            return null;
        } catch (SQLException e) {
            return "Database error: " + e.getMessage();
        }
    }

    public String setRelation(Player leader, String otherTeamName, Relation relation) {
        String myTeam = getPlayerTeam(leader.getUniqueId());
        if (myTeam == null) return "You are not in a clan.";
        TeamInfo info = getTeam(myTeam);
        if (info == null || !isOfficerOrLeader(info, leader.getUniqueId())) return "Only the Clan Leader or Officers can change clan diplomacy.";
        TeamInfo other = getTeam(otherTeamName);
        if (other == null) return "Clan '" + otherTeamName + "' does not exist.";
        if (other.name().equalsIgnoreCase(myTeam)) return "You cannot set diplomacy with your own clan.";
        if (relation == Relation.ALLY && getRelation(myTeam, other.name()) != Relation.ALLY) {
            int maxAllies = Math.max(1, plugin.getConfig().getInt("teams.max-allies", 2));
            if (countAllies(myTeam) >= maxAllies) return "Your clan already has the maximum of " + maxAllies + " formal Allies! Remove one with /clan neutral <clan>.";
        }

        String a = myTeam.compareToIgnoreCase(other.name()) < 0 ? myTeam : other.name();
        String b = myTeam.compareToIgnoreCase(other.name()) < 0 ? other.name() : myTeam;
        try (Connection c = db.getConnection()) {
            if (relation == Relation.NEUTRAL) {
                try (PreparedStatement ps = c.prepareStatement("DELETE FROM team_relations WHERE team_a = ? AND team_b = ?")) {
                    ps.setString(1, a); ps.setString(2, b); ps.executeUpdate();
                }
            } else {
                String sql = db.isMysql()
                        ? "INSERT INTO team_relations (team_a, team_b, relation) VALUES (?, ?, ?) ON DUPLICATE KEY UPDATE relation = VALUES(relation)"
                        : "INSERT INTO team_relations (team_a, team_b, relation) VALUES (?, ?, ?) ON CONFLICT(team_a, team_b) DO UPDATE SET relation = excluded.relation";
                try (PreparedStatement ps = c.prepareStatement(sql)) {
                    ps.setString(1, a); ps.setString(2, b); ps.setString(3, relation.name()); ps.executeUpdate();
                }
            }
            Bukkit.broadcast(GuiTheme.mm(
                    (relation == Relation.ALLY ? GuiTheme.SUCCESS + "🤝 CLAN ALLIANCE! " : (relation == Relation.ENEMY ? GuiTheme.DANGER + "⚔ CLAN RIVALRY! " : GuiTheme.GOLD + "⚑ DIPLOMACY: "))
                    + "<white>[" + info.displayTag() + "]</white> " + GuiTheme.MUTED + "marked <white>[" + other.displayTag() + "]</white> as <white>" + relation.name() + "</white>."
            ));
            return null;
        } catch (SQLException e) {
            return "Database error: " + e.getMessage();
        }
    }

    public Relation getRelation(String team1, String team2) {
        if (team1 == null || team2 == null) return Relation.NEUTRAL;
        if (team1.equalsIgnoreCase(team2)) return Relation.ALLY;
        String a = team1.compareToIgnoreCase(team2) < 0 ? team1 : team2;
        String b = team1.compareToIgnoreCase(team2) < 0 ? team2 : team1;
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("SELECT relation FROM team_relations WHERE team_a = ? AND team_b = ?")) {
            ps.setString(1, a);
            ps.setString(2, b);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return Relation.valueOf(rs.getString(1));
            }
        } catch (Exception ignored) {}
        return Relation.NEUTRAL;
    }

    public int countAllies(String teamName) {
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement(
                     "SELECT COUNT(*) FROM team_relations WHERE (team_a = ? OR team_b = ?) AND relation = 'ALLY'")) {
            ps.setString(1, teamName);
            ps.setString(2, teamName);
            try (ResultSet rs = ps.executeQuery()) { if (rs.next()) return rs.getInt(1); }
        } catch (SQLException ignored) {}
        return 0;
    }

    public List<String> listRelations(String teamName) {
        List<String> out = new ArrayList<>();
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("SELECT team_a, team_b, relation FROM team_relations WHERE team_a = ? OR team_b = ?")) {
            ps.setString(1, teamName);
            ps.setString(2, teamName);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String other = rs.getString(1).equalsIgnoreCase(teamName) ? rs.getString(2) : rs.getString(1);
                    out.add("[" + other + "] (" + rs.getString(3) + ")");
                }
            }
        } catch (SQLException ignored) {}
        return out;
    }

    @EventHandler
    public void onJoinMotd(PlayerJoinEvent event) {
        Player p = event.getPlayer();
        String teamName = getPlayerTeam(p.getUniqueId());
        if (teamName == null) return;
        TeamInfo info = getTeam(teamName);
        if (info != null && info.description() != null && !info.description().isBlank()) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (p.isOnline()) {
                    p.sendMessage(GuiTheme.mm(GuiTheme.ACCENT + "⚑ [" + info.displayTag() + " MOTD] " + GuiTheme.MUTED + info.description()));
                }
            }, 30L);
        }
    }

    @EventHandler
    public void onClanPvpKill(PlayerDeathEvent event) {
        Player killer = event.getEntity().getKiller();
        if (killer == null || killer.equals(event.getEntity())) return;
        String killerClan = getPlayerTeam(killer.getUniqueId());
        if (killerClan == null) return;
        String victimClan = getPlayerTeam(event.getEntity().getUniqueId());
        if (victimClan != null && killerClan.equalsIgnoreCase(victimClan)) return;
        addClanXp(killerClan, 50L, "PvP Kill: " + event.getEntity().getName());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTeamAllyFriendlyFire(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player victim)) return;
        Player attacker = null;
        if (event.getDamager() instanceof Player p) attacker = p;
        else if (event.getDamager() instanceof Projectile proj && proj.getShooter() instanceof Player p) attacker = p;
        if (attacker == null || attacker.equals(victim)) return;

        String t1 = getPlayerTeam(attacker.getUniqueId());
        String t2 = getPlayerTeam(victim.getUniqueId());
        if (t1 != null && t2 != null && getRelation(t1, t2) == Relation.ALLY) {
            event.setCancelled(true);
            attacker.sendActionBar(GuiTheme.mm(GuiTheme.SUCCESS + "🤝 Friendly fire disabled with clan/ally!"));
        }
    }

    public List<String> listLocations(String teamName, String type) {
        List<String> list = new ArrayList<>();
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("SELECT loc_name FROM team_locations WHERE team_name = ? AND loc_type = ? ORDER BY loc_name ASC")) {
            ps.setString(1, teamName);
            ps.setString(2, type.toUpperCase(Locale.ROOT));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) list.add(rs.getString(1));
            }
        } catch (SQLException ignored) {}
        return list;
    }
}
