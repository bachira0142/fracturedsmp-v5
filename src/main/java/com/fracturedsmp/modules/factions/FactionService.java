package com.fracturedsmp.modules.factions;

import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.storage.DatabaseManager;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class FactionService implements Listener {
    public record FactionDef(
            String id, String display, String tag, String leaderIgn, String leaderTitle,
            String dimensionName, String dimensionWorld, PotionEffectType homeBuff, int buffAmp, String description
    ) {}

    public record FactionStats(int warWins, int warKills) {}

    private final Plugin plugin;
    private final DatabaseManager db;

    private final Map<String, FactionDef> factions = new LinkedHashMap<>();
    private final Map<UUID, String> memberFaction = new ConcurrentHashMap<>();
    private final Map<UUID, String> memberRank = new ConcurrentHashMap<>();
    private final Map<UUID, String> pendingRecruits = new ConcurrentHashMap<>();
    private final Map<String, Set<String>> allies = new ConcurrentHashMap<>();
    private final Map<String, Location> rallies = new ConcurrentHashMap<>();
    private final Map<String, FactionStats> stats = new ConcurrentHashMap<>();
    private BukkitTask buffTask;

    public FactionService(Plugin plugin, DatabaseManager db) {
        this.plugin = plugin;
        this.db = db;
    }

    public void start() {
        buffTask = Bukkit.getScheduler().runTaskTimer(plugin, this::applyDimensionHomeBuffs, 80L, 80L);
    }

    public void shutdown() {
        if (buffTask != null) { buffTask.cancel(); buffTask = null; }
    }

    public void reload() {
        factions.clear();
        File f = new File(plugin.getDataFolder(), "factions.yml");
        if (!f.exists()) plugin.saveResource("factions.yml", false);
        YamlConfiguration yml = YamlConfiguration.loadConfiguration(f);

        ConfigurationSection root = yml.getConfigurationSection("factions");
        if (root != null) {
            for (String id : root.getKeys(false)) {
                ConfigurationSection s = root.getConfigurationSection(id);
                if (s == null) continue;
                String key = id.toLowerCase(Locale.ROOT);
                PotionEffectType buff = resolveBuff(s.getString("home-buff", "SPEED"));
                factions.put(key, new FactionDef(
                        key,
                        s.getString("display", id),
                        s.getString("tag", "[" + id + "]"),
                        s.getString("leader-ign", ""),
                        s.getString("leader-title", "Leader"),
                        s.getString("dimension-name", "Overworld"),
                        s.getString("dimension-world", "world"),
                        buff,
                        s.getInt("home-buff-amplifier", 0),
                        s.getString("description", "")
                ));
            }
        }
        loadDbState();
    }

    private PotionEffectType resolveBuff(String raw) {
        if (raw == null) return PotionEffectType.SPEED;
        return switch (raw.toUpperCase(Locale.ROOT)) {
            case "FIRE_RESISTANCE" -> PotionEffectType.FIRE_RESISTANCE;
            case "JUMP_BOOST", "JUMP" -> PotionEffectType.JUMP_BOOST;
            case "SLOW_FALLING" -> PotionEffectType.SLOW_FALLING;
            case "HASTE" -> PotionEffectType.HASTE;
            case "NIGHT_VISION" -> PotionEffectType.NIGHT_VISION;
            default -> PotionEffectType.SPEED;
        };
    }

    private void loadDbState() {
        memberFaction.clear();
        memberRank.clear();
        allies.clear();
        rallies.clear();
        stats.clear();

        try (Connection c = db.getConnection()) {
            try (PreparedStatement ps = c.prepareStatement("SELECT uuid, faction_id, rank FROM faction_members");
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    UUID id = UUID.fromString(rs.getString(1));
                    memberFaction.put(id, rs.getString(2).toLowerCase(Locale.ROOT));
                    memberRank.put(id, rs.getString(3).toUpperCase(Locale.ROOT));
                }
            }
            try (PreparedStatement ps = c.prepareStatement("SELECT faction_a, faction_b FROM faction_allies");
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String a = rs.getString(1).toLowerCase(Locale.ROOT);
                    String b = rs.getString(2).toLowerCase(Locale.ROOT);
                    allies.computeIfAbsent(a, k -> ConcurrentHashMap.newKeySet()).add(b);
                    allies.computeIfAbsent(b, k -> ConcurrentHashMap.newKeySet()).add(a);
                }
            }
            try (PreparedStatement ps = c.prepareStatement("SELECT faction_id, world, x, y, z, yaw, pitch FROM faction_rallies");
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    World w = Bukkit.getWorld(rs.getString(2));
                    if (w != null) {
                        rallies.put(rs.getString(1).toLowerCase(Locale.ROOT),
                                new Location(w, rs.getDouble(3), rs.getDouble(4), rs.getDouble(5), rs.getFloat(6), rs.getFloat(7)));
                    }
                }
            }
            try (PreparedStatement ps = c.prepareStatement("SELECT faction_id, war_wins, war_kills FROM faction_stats");
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    stats.put(rs.getString(1).toLowerCase(Locale.ROOT), new FactionStats(rs.getInt(2), rs.getInt(3)));
                }
            }
        } catch (SQLException ignored) {}
    }

    public Collection<FactionDef> getFactions() { return new ArrayList<>(factions.values()); }
    public FactionDef getFaction(String id) { return id == null ? null : factions.get(id.toLowerCase(Locale.ROOT)); }
    public String getPlayerFactionId(UUID uuid) { return memberFaction.get(uuid); }
    public FactionDef getPlayerFaction(UUID uuid) { return getFaction(getPlayerFactionId(uuid)); }
    public String getPlayerRank(UUID uuid) { return memberRank.getOrDefault(uuid, "SOLDIER"); }
    public FactionStats getStats(String factionId) { return stats.getOrDefault(factionId.toLowerCase(Locale.ROOT), new FactionStats(0, 0)); }

    public int countMembers(String factionId) {
        String key = factionId.toLowerCase(Locale.ROOT);
        int c = 0;
        for (String v : memberFaction.values()) if (key.equals(v)) c++;
        return c;
    }

    public List<Player> getOnlineMembers(String factionId) {
        String key = factionId.toLowerCase(Locale.ROOT);
        List<Player> out = new ArrayList<>();
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (key.equals(memberFaction.get(p.getUniqueId()))) out.add(p);
        }
        return out;
    }

    public boolean isLeader(Player player, String factionId) {
        if (player.hasPermission("fractured.war.admin")) return true;
        FactionDef def = getFaction(factionId);
        if (def == null) return false;
        if (def.leaderIgn().equalsIgnoreCase(player.getName())) return true;
        return factionId.equalsIgnoreCase(getPlayerFactionId(player.getUniqueId())) && "LEADER".equals(getPlayerRank(player.getUniqueId()));
    }

    public String joinFaction(Player player, String factionId) {
        FactionDef def = getFaction(factionId);
        if (def == null) return "Unknown Dimension Army '" + factionId + "'. Choose: vsaders, executors, or arcs.";
        String cur = getPlayerFactionId(player.getUniqueId());
        if (def.id().equals(cur)) return "You are already serving in " + def.display() + "!";

        String rank = def.leaderIgn().equalsIgnoreCase(player.getName()) ? "LEADER" : "SOLDIER";
        saveMember(player.getUniqueId(), def.id(), rank);
        Bukkit.broadcast(GuiTheme.mm(def.tag() + " <white>" + player.getName() + GuiTheme.MUTED + " pledged allegiance to " + def.display() + " (" + def.dimensionName() + ")!"));
        return null;
    }

    public String leaveFaction(Player player) {
        String cur = getPlayerFactionId(player.getUniqueId());
        if (cur == null) return "You are not currently in any Dimension Army.";
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("DELETE FROM faction_members WHERE uuid = ?")) {
            ps.setString(1, player.getUniqueId().toString());
            ps.executeUpdate();
            memberFaction.remove(player.getUniqueId());
            memberRank.remove(player.getUniqueId());
            return null;
        } catch (SQLException e) {
            return "Database error: " + e.getMessage();
        }
    }

    public String recruitPlayer(Player recruiter, Player target) {
        String fId = getPlayerFactionId(recruiter.getUniqueId());
        if (fId == null) return "Join a Dimension Army first before recruiting!";
        FactionDef def = getFaction(fId);
        if (def == null) return "Invalid faction.";
        if (!isLeader(recruiter, fId) && !recruiter.hasPermission("fractured.faction.lead")) {
            return "Only the Army Leader or Officers can recruit players.";
        }
        pendingRecruits.put(target.getUniqueId(), fId);
        target.sendMessage(GuiTheme.mm(
                def.tag() + " <white>" + recruiter.getName() + GuiTheme.MUTED + " recruited you to join <white>" + def.display() + " (" + def.dimensionName() + ")" + GuiTheme.MUTED + "! "
                + "<#4ade80><click:run_command:'/faction accept'>[Accept & Join]</click></#4ade80>"
        ));
        return null;
    }

    public String acceptRecruit(Player player) {
        String fId = pendingRecruits.remove(player.getUniqueId());
        if (fId == null) return "You do not have any pending Dimension Army recruitment invites.";
        return joinFaction(player, fId);
    }

    public boolean areAllied(String fA, String fB) {
        if (fA == null || fB == null) return false;
        if (fA.equalsIgnoreCase(fB)) return true;
        return allies.getOrDefault(fA.toLowerCase(Locale.ROOT), Set.of()).contains(fB.toLowerCase(Locale.ROOT));
    }

    public String toggleAlly(Player actor, String targetFactionId) {
        String myId = getPlayerFactionId(actor.getUniqueId());
        if (myId == null) return "You are not in a Dimension Army.";
        if (!isLeader(actor, myId)) return "Only your Dimension Leader can forge or break alliances.";
        FactionDef target = getFaction(targetFactionId);
        if (target == null || target.id().equals(myId)) return "Specify another army (vsaders, executors, or arcs).";

        String a = myId.compareTo(target.id()) < 0 ? myId : target.id();
        String b = myId.compareTo(target.id()) < 0 ? target.id() : myId;

        if (areAllied(myId, target.id())) {
            allies.getOrDefault(myId, Set.of()).remove(target.id());
            allies.getOrDefault(target.id(), Set.of()).remove(myId);
            try (Connection c = db.getConnection();
                 PreparedStatement ps = c.prepareStatement("DELETE FROM faction_allies WHERE faction_a = ? AND faction_b = ?")) {
                ps.setString(1, a); ps.setString(2, b); ps.executeUpdate();
            } catch (SQLException ignored) {}
            Bukkit.broadcast(GuiTheme.mm(GuiTheme.DANGER + "⚔ ALLIANCE BROKEN! " + getFaction(myId).tag() + GuiTheme.MUTED + " and " + target.tag() + GuiTheme.MUTED + " are no longer allies."));
            return "UNALLIED";
        } else {
            allies.computeIfAbsent(myId, k -> ConcurrentHashMap.newKeySet()).add(target.id());
            allies.computeIfAbsent(target.id(), k -> ConcurrentHashMap.newKeySet()).add(myId);
            String sql = db.isMysql()
                    ? "INSERT IGNORE INTO faction_allies (faction_a, faction_b) VALUES (?, ?)"
                    : "INSERT OR IGNORE INTO faction_allies (faction_a, faction_b) VALUES (?, ?)";
            try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
                ps.setString(1, a); ps.setString(2, b); ps.executeUpdate();
            } catch (SQLException ignored) {}
            Bukkit.broadcast(GuiTheme.mm(GuiTheme.SUCCESS + "🤝 DIMENSION ALLIANCE! " + getFaction(myId).tag() + GuiTheme.MUTED + " forged an alliance with " + target.tag() + GuiTheme.MUTED + "!"));
            return "ALLIED";
        }
    }

    public String setRally(Player leader) {
        String fId = getPlayerFactionId(leader.getUniqueId());
        if (fId == null) return "You are not in a Dimension Army.";
        if (!isLeader(leader, fId)) return "Only your Dimension Leader can set the Army Rally Point.";
        Location l = leader.getLocation();
        if (l.getWorld() == null) return "Invalid world.";
        String sql = db.isMysql()
                ? "INSERT INTO faction_rallies (faction_id, world, x, y, z, yaw, pitch) VALUES (?, ?, ?, ?, ?, ?, ?) ON DUPLICATE KEY UPDATE world=VALUES(world), x=VALUES(x), y=VALUES(y), z=VALUES(z), yaw=VALUES(yaw), pitch=VALUES(pitch)"
                : "INSERT INTO faction_rallies (faction_id, world, x, y, z, yaw, pitch) VALUES (?, ?, ?, ?, ?, ?, ?) ON CONFLICT(faction_id) DO UPDATE SET world=excluded.world, x=excluded.x, y=excluded.y, z=excluded.z, yaw=excluded.yaw, pitch=excluded.pitch";
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, fId);
            ps.setString(2, l.getWorld().getName());
            ps.setDouble(3, l.getX());
            ps.setDouble(4, l.getY());
            ps.setDouble(5, l.getZ());
            ps.setFloat(6, l.getYaw());
            ps.setFloat(7, l.getPitch());
            ps.executeUpdate();
            rallies.put(fId, l.clone());
            for (Player m : getOnlineMembers(fId)) {
                m.sendMessage(GuiTheme.mm(getFaction(fId).tag() + " " + GuiTheme.GOLD + "Army Rally Point updated! Run <white>/faction rally" + GuiTheme.GOLD + " to deploy."));
            }
            return null;
        } catch (SQLException e) {
            return "Database error: " + e.getMessage();
        }
    }

    public Location getRally(String factionId) {
        if (factionId == null) return null;
        Location l = rallies.get(factionId.toLowerCase(Locale.ROOT));
        return l == null ? null : l.clone();
    }

    public void sendFactionChat(Player sender, String msg) {
        String fId = getPlayerFactionId(sender.getUniqueId());
        if (fId == null) {
            sender.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Join a Dimension Army (/faction) to use Army Chat."));
            return;
        }
        FactionDef def = getFaction(fId);
        String line = GuiTheme.DARK + "[Army] " + def.tag() + " <white>" + sender.getName() + GuiTheme.DARK + " » " + GuiTheme.ACCENT + msg;
        for (Player m : getOnlineMembers(fId)) {
            m.sendMessage(GuiTheme.mm(line));
        }
    }

    public void recordWarStats(String factionId, int addWins, int addKills) {
        String key = factionId.toLowerCase(Locale.ROOT);
        FactionStats cur = getStats(key);
        FactionStats next = new FactionStats(cur.warWins() + addWins, cur.warKills() + addKills);
        stats.put(key, next);
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            String sql = db.isMysql()
                    ? "INSERT INTO faction_stats (faction_id, war_wins, war_kills) VALUES (?, ?, ?) ON DUPLICATE KEY UPDATE war_wins=VALUES(war_wins), war_kills=VALUES(war_kills)"
                    : "INSERT INTO faction_stats (faction_id, war_wins, war_kills) VALUES (?, ?, ?) ON CONFLICT(faction_id) DO UPDATE SET war_wins=excluded.war_wins, war_kills=excluded.war_kills";
            try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
                ps.setString(1, key);
                ps.setInt(2, next.warWins());
                ps.setInt(3, next.warKills());
                ps.executeUpdate();
            } catch (SQLException ignored) {}
        });
    }

    private void saveMember(UUID uuid, String factionId, String rank) {
        String sql = db.isMysql()
                ? "INSERT INTO faction_members (uuid, faction_id, rank, joined_at) VALUES (?, ?, ?, ?) ON DUPLICATE KEY UPDATE faction_id=VALUES(faction_id), rank=VALUES(rank)"
                : "INSERT INTO faction_members (uuid, faction_id, rank, joined_at) VALUES (?, ?, ?, ?) ON CONFLICT(uuid) DO UPDATE SET faction_id=excluded.faction_id, rank=excluded.rank";
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, uuid.toString());
            ps.setString(2, factionId);
            ps.setString(3, rank);
            ps.setLong(4, System.currentTimeMillis());
            ps.executeUpdate();
            memberFaction.put(uuid, factionId);
            memberRank.put(uuid, rank);
        } catch (SQLException ignored) {}
    }

    private void applyDimensionHomeBuffs() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            FactionDef def = getPlayerFaction(p.getUniqueId());
            if (def == null || def.homeBuff() == null) continue;
            if (p.getWorld().getName().equalsIgnoreCase(def.dimensionWorld())) {
                p.addPotionEffect(new PotionEffect(def.homeBuff(), 120, def.buffAmp(), true, false, false));
            }
        }
    }

    @EventHandler
    public void onLeaderAutoAssign(PlayerJoinEvent event) {
        Player p = event.getPlayer();
        if (memberFaction.containsKey(p.getUniqueId())) return;
        for (FactionDef def : factions.values()) {
            if (!def.leaderIgn().isBlank() && def.leaderIgn().equalsIgnoreCase(p.getName())) {
                saveMember(p.getUniqueId(), def.id(), "LEADER");
                p.sendMessage(GuiTheme.mm(def.tag() + " " + GuiTheme.GOLD + "Welcome back, " + def.leaderTitle() + GuiTheme.GOLD + "! (" + def.dimensionName() + ")"));
                break;
            }
        }
    }
}
