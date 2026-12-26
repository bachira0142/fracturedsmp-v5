package com.fracturedsmp.modules.factions;

import com.fracturedsmp.core.config.SoundProfile;
import com.fracturedsmp.core.integrations.BedrockBridge;
import com.fracturedsmp.core.integrations.DiscordBridge;
import com.fracturedsmp.core.integrations.LuckPermsIntegration;
import com.fracturedsmp.core.ui.DialogMenuService;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.core.ui.MenuManager;
import com.fracturedsmp.modules.auth.AuthModule;
import com.fracturedsmp.modules.rules.RulesAgreementService;
import com.fracturedsmp.modules.settings.SettingsService;
import com.fracturedsmp.storage.DatabaseManager;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 3-Dimension Clan System (Completely separate from player Teams /team!):
 *  - 🏮 VoidBorn (The End · Leader: Voidwalkerz7)
 *  - 👻 Vsaders  (Overworld · Leader: vsad_)
 *  - ⚔️ Arcs     (The Nether · Leader: _Ryftt_)
 * Prompts newcomers to pick their Clan (Max: 1 role only), spawns them safely inside
 * their Clan's dimension, and syncs exclusive LuckPerms/DiscordSRV clan roles.
 */
public final class FactionService implements Listener {
    public record FactionDef(
            String id,
            String display,
            String emoji,
            String tag,
            String leaderIgn,
            String leaderTitle,
            String dimensionName,
            String dimensionWorld,
            Material icon,
            String luckPermsGroup,
            String discordRoleName,
            PotionEffectType homeBuff,
            int buffAmp,
            String description
    ) {}

    public record FactionStats(int warWins, int warKills) {}

    private final Plugin plugin;
    private final DatabaseManager db;

    private LuckPermsIntegration luckPerms;
    private DiscordBridge discord;
    private SoundProfile sounds;
    private BedrockBridge bedrock;
    private SettingsService settings;
    private MenuManager menuManager;
    private DialogMenuService dialogMenus;
    private AuthModule authModule;
    private RulesAgreementService rules;

    private YamlConfiguration cfg;
    private final Map<String, FactionDef> factions = new LinkedHashMap<>();
    private final Map<UUID, String> memberFaction = new ConcurrentHashMap<>();
    private final Map<UUID, String> memberRank = new ConcurrentHashMap<>();
    private final Map<UUID, String> pendingRecruits = new ConcurrentHashMap<>();
    private final Map<String, Set<String>> allies = new ConcurrentHashMap<>();
    private final Map<String, Location> rallies = new ConcurrentHashMap<>();
    private final Map<String, Location> dimensionSpawns = new ConcurrentHashMap<>();
    private final Map<String, FactionStats> stats = new ConcurrentHashMap<>();
    private final Map<UUID, Long> promptCooldown = new ConcurrentHashMap<>();
    private BukkitTask buffTask;

    public FactionService(Plugin plugin, DatabaseManager db) {
        this.plugin = plugin;
        this.db = db;
    }

    public void setIntegrations(
            LuckPermsIntegration luckPerms,
            DiscordBridge discord,
            SoundProfile sounds,
            BedrockBridge bedrock,
            SettingsService settings,
            MenuManager menuManager,
            DialogMenuService dialogMenus,
            AuthModule authModule,
            RulesAgreementService rules
    ) {
        this.luckPerms = luckPerms;
        this.discord = discord;
        this.sounds = sounds;
        this.bedrock = bedrock;
        this.settings = settings;
        this.menuManager = menuManager;
        this.dialogMenus = dialogMenus;
        this.authModule = authModule;
        this.rules = rules;
    }

    public void start() {
        buffTask = Bukkit.getScheduler().runTaskTimer(plugin, this::applyDimensionHomeBuffs, 80L, 80L);
    }

    public void shutdown() {
        if (buffTask != null) { buffTask.cancel(); buffTask = null; }
    }

    public boolean isRequireClanOnJoin() {
        return cfg == null || cfg.getBoolean("clan-settings.require-clan-on-join", true);
    }

    public boolean isLockedAfterChoice() {
        return cfg == null || cfg.getBoolean("clan-settings.lock-after-choice", true);
    }

    public boolean isTeleportToDimensionOnJoin() {
        return cfg == null || cfg.getBoolean("clan-settings.teleport-to-dimension-on-join", true);
    }

    public boolean isRespawnAtClanDimension() {
        return cfg == null || cfg.getBoolean("clan-settings.respawn-at-clan-dimension", true);
    }

    public void reload() {
        factions.clear();
        File f = new File(plugin.getDataFolder(), "factions.yml");
        if (!f.exists()) plugin.saveResource("factions.yml", false);
        this.cfg = YamlConfiguration.loadConfiguration(f);

        ConfigurationSection root = cfg.getConfigurationSection("factions");
        if (root != null) {
            for (String id : root.getKeys(false)) {
                ConfigurationSection s = root.getConfigurationSection(id);
                if (s == null) continue;
                String key = id.toLowerCase(Locale.ROOT);
                Material icon = Material.matchMaterial(s.getString("icon", "NETHER_STAR"));
                if (icon == null) icon = Material.NETHER_STAR;
                factions.put(key, new FactionDef(
                        key,
                        s.getString("display", id),
                        s.getString("emoji", "⚑"),
                        s.getString("tag", "[" + id + "]"),
                        s.getString("leader-ign", ""),
                        s.getString("leader-title", "Clan Leader"),
                        s.getString("dimension-name", "Overworld"),
                        s.getString("dimension-world", "world"),
                        icon,
                        s.getString("luckperms-group", "clan_" + key),
                        s.getString("discord-role-name", "@" + s.getString("display", id) + " - Clan"),
                        resolveBuff(s.getString("home-buff", "SPEED")),
                        s.getInt("home-buff-amplifier", 0),
                        s.getString("description", "Select to join the " + s.getString("display", id) + " clan.")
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
        dimensionSpawns.clear();
        stats.clear();

        try (Connection c = db.getConnection()) {
            try (PreparedStatement ps = c.prepareStatement("SELECT uuid, faction_id, rank FROM faction_members");
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    UUID id = UUID.fromString(rs.getString(1));
                    String fid = rs.getString(2).toLowerCase(Locale.ROOT);
                    // Clean migration if an old database still has "executors" -> "voidborn"
                    if ("executors".equals(fid)) fid = "voidborn";
                    memberFaction.put(id, fid);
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
            try (PreparedStatement ps = c.prepareStatement("SELECT faction_id, world, x, y, z, yaw, pitch FROM faction_spawns");
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    World w = Bukkit.getWorld(rs.getString(2));
                    if (w != null) {
                        dimensionSpawns.put(rs.getString(1).toLowerCase(Locale.ROOT),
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
    public String getPlayerRank(UUID uuid) { return memberRank.getOrDefault(uuid, "MEMBER"); }
    public FactionStats getStats(String factionId) { return stats.getOrDefault(factionId.toLowerCase(Locale.ROOT), new FactionStats(0, 0)); }
    public boolean hasClan(UUID uuid) { return getPlayerFaction(uuid) != null; }

    public boolean isInClan(UUID uuid, String clanId) {
        String cur = getPlayerFactionId(uuid);
        return cur != null && cur.equalsIgnoreCase(clanId);
    }

    public List<String> getAllLuckPermsGroups() {
        List<String> groups = new ArrayList<>();
        for (FactionDef d : factions.values()) groups.add(d.luckPermsGroup());
        return groups;
    }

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

    /** Opens the Clan Selection prompt for a newcomer (Dialog on Java, Chest GUI on Bedrock/Inv). */
    public void promptClanSelection(Player player, boolean mandatory) {
        if (player == null || !player.isOnline()) return;
        if (hasClan(player.getUniqueId())) return;
        if (authModule != null && authModule.isEnabled() && !authModule.isAuthenticated(player)) return;
        if (rules != null && !rules.hasAccepted(player.getUniqueId())) return;

        boolean useDialog = dialogMenus != null
                && (bedrock == null || !bedrock.isBedrockPlayer(player))
                && (settings == null || settings.getUiMode(player.getUniqueId()) == SettingsService.UiMode.DIALOG);
        if (useDialog) {
            dialogMenus.openClanSelectionDialog(player, mandatory);
        } else if (menuManager != null) {
            menuManager.openRoot(player, new ClanSelectMenu(menuManager, this));
        }
    }

    public String joinFaction(Player player, String factionId) {
        FactionDef def = getFaction(factionId);
        if (def == null) return "Unknown Clan '" + factionId + "'. Choose: voidborn, vsaders, or arcs.";
        String cur = getPlayerFactionId(player.getUniqueId());
        if (def.id().equals(cur)) return "You are already in the " + def.display() + " Clan!";
        if (cur != null && isLockedAfterChoice() && !player.hasPermission("fractured.war.admin")) {
            FactionDef curDef = getFaction(cur);
            return "Max 1 Clan role only! You are already in " + (curDef != null ? curDef.display() : cur)
                    + ". Ask an Admin to run /clan reset " + player.getName() + " to switch.";
        }

        String rank = def.leaderIgn().equalsIgnoreCase(player.getName()) ? "LEADER" : "MEMBER";
        saveMember(player.getUniqueId(), def.id(), rank);
        if (luckPerms != null) {
            luckPerms.syncExclusiveClanGroupAsync(player.getUniqueId(), def.luckPermsGroup(), getAllLuckPermsGroups());
        }

        if (isTeleportToDimensionOnJoin()) {
            teleportToClanDimensionSpawn(player, def, true);
        }

        if (sounds != null) sounds.play(player, SoundProfile.Cue.MAJOR_EVENT);
        player.showTitle(Title.title(
                GuiTheme.mm(def.tag()),
                GuiTheme.mm(GuiTheme.MUTED + "Welcome to <white>" + def.dimensionName() + GuiTheme.MUTED + " · Leader: <white>" + def.leaderIgn()),
                Title.Times.times(Duration.ofMillis(250), Duration.ofSeconds(3), Duration.ofMillis(500))
        ));

        Bukkit.broadcast(GuiTheme.mm(def.tag() + " <white>" + player.getName()
                + GuiTheme.MUTED + " joined the <white>" + def.display() + " Clan</white> (" + def.dimensionName() + ")!"));
        if (discord != null) {
            discord.sendEmbed(DiscordBridge.Channel.EVENTS,
                    def.emoji() + " New " + def.display() + " Clan Member!",
                    "**" + player.getName() + "** joined **" + def.display() + "** (" + def.dimensionName() + " · " + def.discordRoleName() + ")!",
                    clanEmbedColor(def.id()));
        }
        return null;
    }

    public String leaveFaction(Player player) {
        String cur = getPlayerFactionId(player.getUniqueId());
        if (cur == null) return "You are not currently in any Clan.";
        if (isLockedAfterChoice() && !player.hasPermission("fractured.war.admin")) {
            return "Clan selection is locked (Max: 1 role only). Ask an Admin to run /clan reset " + player.getName() + ".";
        }
        return forceResetClan(player.getUniqueId()) ? null : "Failed to leave clan.";
    }

    public boolean forceResetClan(UUID uuid) {
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("DELETE FROM faction_members WHERE uuid = ?")) {
            ps.setString(1, uuid.toString());
            ps.executeUpdate();
            memberFaction.remove(uuid);
            memberRank.remove(uuid);
            if (luckPerms != null) {
                luckPerms.syncExclusiveClanGroupAsync(uuid, null, getAllLuckPermsGroups());
            }
            return true;
        } catch (SQLException e) {
            return false;
        }
    }

    /** Saves a custom Dimension Spawn for VoidBorn, Vsaders, or Arcs (/clan setspawn <clan>). */
    public String setDimensionSpawn(String clanId, Location loc) {
        FactionDef def = getFaction(clanId);
        if (def == null) return "Unknown clan. Choose: voidborn, vsaders, or arcs.";
        if (loc == null || loc.getWorld() == null) return "Invalid location.";
        String sql = db.isMysql()
                ? "INSERT INTO faction_spawns (faction_id, world, x, y, z, yaw, pitch) VALUES (?, ?, ?, ?, ?, ?, ?) ON DUPLICATE KEY UPDATE world=VALUES(world), x=VALUES(x), y=VALUES(y), z=VALUES(z), yaw=VALUES(yaw), pitch=VALUES(pitch)"
                : "INSERT INTO faction_spawns (faction_id, world, x, y, z, yaw, pitch) VALUES (?, ?, ?, ?, ?, ?, ?) ON CONFLICT(faction_id) DO UPDATE SET world=excluded.world, x=excluded.x, y=excluded.y, z=excluded.z, yaw=excluded.yaw, pitch=excluded.pitch";
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, def.id());
            ps.setString(2, loc.getWorld().getName());
            ps.setDouble(3, loc.getX());
            ps.setDouble(4, loc.getY());
            ps.setDouble(5, loc.getZ());
            ps.setFloat(6, loc.getYaw());
            ps.setFloat(7, loc.getPitch());
            ps.executeUpdate();
            dimensionSpawns.put(def.id(), loc.clone());
            return null;
        } catch (SQLException e) {
            return "Database error: " + e.getMessage();
        }
    }

    /** Resolves a 100% safe spawn inside the Clan's home dimension (Overworld, Nether, or The End). */
    public Location resolveClanDimensionSpawn(FactionDef def) {
        if (def == null) return null;
        Location saved = dimensionSpawns.get(def.id());
        if (saved != null && saved.getWorld() != null) return saved.clone();

        World world = Bukkit.getWorld(def.dimensionWorld());
        if (world == null) {
            // Match by environment if custom world name differs
            World.Environment env = switch (def.id()) {
                case "arcs" -> World.Environment.NETHER;
                case "voidborn" -> World.Environment.THE_END;
                default -> World.Environment.NORMAL;
            };
            for (World w : Bukkit.getWorlds()) {
                if (w.getEnvironment() == env) { world = w; break; }
            }
        }
        if (world == null) return null;

        if (world.getEnvironment() == World.Environment.NORMAL) {
            Location ws = world.getSpawnLocation();
            int y = world.getHighestBlockYAt(ws.getBlockX(), ws.getBlockZ());
            return new Location(world, ws.getBlockX() + 0.5, y + 1.0, ws.getBlockZ() + 0.5);
        }

        if (world.getEnvironment() == World.Environment.NETHER) {
            Location safe = findSafeNetherSpawn(world);
            dimensionSpawns.put(def.id(), safe.clone());
            return safe;
        }

        // THE_END (VoidBorn home dimension)
        Location safe = findOrBuildSafeEndSpawn(world);
        dimensionSpawns.put(def.id(), safe.clone());
        return safe;
    }

    private Location findSafeNetherSpawn(World nether) {
        for (int r = 0; r <= 24; r += 4) {
            for (int y = 40; y <= 105; y++) {
                Block floor = nether.getBlockAt(r, y, r);
                Block body = nether.getBlockAt(r, y + 1, r);
                Block head = nether.getBlockAt(r, y + 2, r);
                if (floor.getType().isSolid() && floor.getType() != Material.MAGMA_BLOCK
                        && floor.getType() != Material.LAVA && floor.getType() != Material.FIRE
                        && body.getType().isAir() && head.getType().isAir()) {
                    return new Location(nether, r + 0.5, y + 1.0, r + 0.5);
                }
            }
        }
        // Build a guaranteed safe 5x5 Nether Brick sanctuary platform at (0, 72, 0)
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                nether.getBlockAt(dx, 71, dz).setType(Material.RED_NETHER_BRICKS, false);
                for (int dy = 72; dy <= 75; dy++) nether.getBlockAt(dx, dy, dz).setType(Material.AIR, false);
            }
        }
        return new Location(nether, 0.5, 72.0, 0.5);
    }

    private Location findOrBuildSafeEndSpawn(World end) {
        int[] candidates = {0, 100};
        for (int cx : candidates) {
            int y = end.getHighestBlockYAt(cx, 0);
            if (y > 40) {
                Block top = end.getBlockAt(cx, y, 0);
                if (top.getType().isSolid()) {
                    return new Location(end, cx + 0.5, y + 1.0, 0.5);
                }
            }
        }
        // Build a safe 5x5 End Stone + Purpur VoidBorn Sanctuary platform at (100, 50, 0)
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                Material mat = (Math.abs(dx) == 2 || Math.abs(dz) == 2) ? Material.PURPUR_BLOCK : Material.END_STONE_BRICKS;
                end.getBlockAt(100 + dx, 49, dz).setType(mat, false);
                for (int dy = 50; dy <= 53; dy++) end.getBlockAt(100 + dx, dy, dz).setType(Material.AIR, false);
            }
        }
        return new Location(end, 100.5, 50.0, 0.5);
    }

    public boolean teleportToClanDimensionSpawn(Player player, FactionDef def, boolean grantSpawnSafety) {
        Location dest = resolveClanDimensionSpawn(def);
        if (dest == null) return false;
        player.teleport(dest);
        if (player.getRespawnLocation(false) == null) {
            try { player.setRespawnLocation(dest, true); } catch (Throwable ignored) {}
        }
        if (grantSpawnSafety) {
            player.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 120, 2, true, false, false));
            player.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_FALLING, 100, 0, true, false, false));
            if (def.id().equals("arcs")) {
                player.addPotionEffect(new PotionEffect(PotionEffectType.FIRE_RESISTANCE, 200, 0, true, false, false));
            }
        }
        player.playSound(dest, Sound.ENTITY_ENDERMAN_TELEPORT, 0.8f, 1.1f);
        player.sendMessage(GuiTheme.mm(def.tag() + " " + GuiTheme.SUCCESS + "Spawned in your Clan's home dimension: <white>" + def.dimensionName() + GuiTheme.SUCCESS + "!"));
        return true;
    }

    public String recruitPlayer(Player recruiter, Player target) {
        String fId = getPlayerFactionId(recruiter.getUniqueId());
        if (fId == null) return "Join a Clan first before recruiting!";
        FactionDef def = getFaction(fId);
        if (def == null) return "Invalid clan.";
        if (!isLeader(recruiter, fId) && !recruiter.hasPermission("fractured.faction.lead")) {
            return "Only the Clan Leader can recruit players.";
        }
        pendingRecruits.put(target.getUniqueId(), fId);
        target.sendMessage(GuiTheme.mm(
                def.tag() + " <white>" + recruiter.getName() + GuiTheme.MUTED + " recruited you to join <white>" + def.display() + " (" + def.dimensionName() + ")" + GuiTheme.MUTED + "! "
                + "<#4ade80><click:run_command:'/clan accept'>[Accept & Join]</click></#4ade80>"
        ));
        return null;
    }

    public String acceptRecruit(Player player) {
        String fId = pendingRecruits.remove(player.getUniqueId());
        if (fId == null) return "You do not have any pending Clan recruitment invites.";
        return joinFaction(player, fId);
    }

    public boolean areAllied(String fA, String fB) {
        if (fA == null || fB == null) return false;
        if (fA.equalsIgnoreCase(fB)) return true;
        return allies.getOrDefault(fA.toLowerCase(Locale.ROOT), Set.of()).contains(fB.toLowerCase(Locale.ROOT));
    }

    public String toggleAlly(Player actor, String targetFactionId) {
        String myId = getPlayerFactionId(actor.getUniqueId());
        if (myId == null) return "You are not in a Clan.";
        if (!isLeader(actor, myId)) return "Only your Clan Leader can forge or break alliances.";
        FactionDef target = getFaction(targetFactionId);
        if (target == null || target.id().equals(myId)) return "Specify another clan (voidborn, vsaders, or arcs).";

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
            Bukkit.broadcast(GuiTheme.mm(GuiTheme.SUCCESS + "🤝 CLAN ALLIANCE! " + getFaction(myId).tag() + GuiTheme.MUTED + " forged an alliance with " + target.tag() + GuiTheme.MUTED + "!"));
            return "ALLIED";
        }
    }

    public String setRally(Player leader) {
        String fId = getPlayerFactionId(leader.getUniqueId());
        if (fId == null) return "You are not in a Clan.";
        if (!isLeader(leader, fId)) return "Only your Clan Leader can set the Clan Rally Point.";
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
                m.sendMessage(GuiTheme.mm(getFaction(fId).tag() + " " + GuiTheme.GOLD + "Clan Rally Point updated! Run <white>/clan rally" + GuiTheme.GOLD + " to deploy."));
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
            sender.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Join a Clan (/clan) to use Clan Chat."));
            return;
        }
        FactionDef def = getFaction(fId);
        String line = GuiTheme.DARK + "[Clan] " + def.tag() + " <white>" + sender.getName() + GuiTheme.DARK + " » " + GuiTheme.ACCENT + msg;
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
    public void onJoin(PlayerJoinEvent event) {
        Player p = event.getPlayer();
        // Auto-assign the 3 official Clan Leaders (vsad_, _Ryftt_, Voidwalkerz7) on login!
        for (FactionDef def : factions.values()) {
            if (!def.leaderIgn().isBlank() && def.leaderIgn().equalsIgnoreCase(p.getName())) {
                boolean wasAssigned = def.id().equals(memberFaction.get(p.getUniqueId()));
                saveMember(p.getUniqueId(), def.id(), "LEADER");
                if (luckPerms != null) {
                    luckPerms.syncExclusiveClanGroupAsync(p.getUniqueId(), def.luckPermsGroup(), getAllLuckPermsGroups());
                }
                if (!wasAssigned && isTeleportToDimensionOnJoin()) {
                    Bukkit.getScheduler().runTaskLater(plugin, () -> {
                        if (p.isOnline()) teleportToClanDimensionSpawn(p, def, true);
                    }, 15L);
                }
                p.sendMessage(GuiTheme.mm(def.tag() + " " + GuiTheme.GOLD + "Welcome back, " + def.leaderTitle() + GuiTheme.GOLD + "! (" + def.dimensionName() + ")"));
                return;
            }
        }

        // Re-sync existing member's LuckPerms/Discord clan role cleanly
        FactionDef existing = getPlayerFaction(p.getUniqueId());
        if (existing != null) {
            if (luckPerms != null) {
                luckPerms.syncExclusiveClanGroupAsync(p.getUniqueId(), existing.luckPermsGroup(), getAllLuckPermsGroups());
            }
            return;
        }

        // Prompt newcomers without a Clan to choose VoidBorn, Vsaders, or Arcs!
        if (isRequireClanOnJoin()) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (p.isOnline() && !hasClan(p.getUniqueId())) {
                    promptClanSelection(p, true);
                }
            }, 40L);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMoveBeforeClanChosen(PlayerMoveEvent event) {
        if (!isRequireClanOnJoin()) return;
        if (event.getFrom().getBlockX() == event.getTo().getBlockX() && event.getFrom().getBlockZ() == event.getTo().getBlockZ()) return;
        Player p = event.getPlayer();
        if (hasClan(p.getUniqueId()) || p.hasPermission("fractured.staff.menu")) return;
        if (authModule != null && authModule.isEnabled() && !authModule.isAuthenticated(p)) return;
        if (rules != null && !rules.hasAccepted(p.getUniqueId())) return;

        event.setCancelled(true);
        long now = System.currentTimeMillis();
        if (now - promptCooldown.getOrDefault(p.getUniqueId(), 0L) >= 4000L) {
            promptCooldown.put(p.getUniqueId(), now);
            p.sendActionBar(GuiTheme.mm(GuiTheme.GOLD + "⚑ Choose your Dimension Clan first! Run <white>/clan choose"));
            promptClanSelection(p, true);
        }
    }

    private static int clanEmbedColor(String id) {
        return switch (id) {
            case "voidborn" -> 0xb47edb;
            case "vsaders" -> 0xe2e8f0;
            case "arcs" -> 0xdc2626;
            default -> 0x38bdf8;
        };
    }
}
