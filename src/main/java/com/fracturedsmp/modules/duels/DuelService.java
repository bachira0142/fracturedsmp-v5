package com.fracturedsmp.modules.duels;

import com.fracturedsmp.core.combat.CombatTagService;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.economy.EconomyService;
import com.fracturedsmp.economy.MoneyUtil;
import com.fracturedsmp.storage.DatabaseManager;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class DuelService implements Listener {
    public record DuelInvite(UUID challenger, String challengerName, long wagerCents, long expiresAt) {}
    public static final class ActiveDuel {
        public final UUID p1;
        public final UUID p2;
        public final Location ret1;
        public final Location ret2;
        public final long wagerCents;
        public final long startedAt;

        public ActiveDuel(UUID p1, UUID p2, Location ret1, Location ret2, long wagerCents) {
            this.p1 = p1;
            this.p2 = p2;
            this.ret1 = ret1;
            this.ret2 = ret2;
            this.wagerCents = wagerCents;
            this.startedAt = System.currentTimeMillis();
        }
    }

    private final Plugin plugin;
    private final DatabaseManager db;
    private final EconomyService economy;
    private final CombatTagService combat;

    private final Map<String, Location> arenaSpots = new ConcurrentHashMap<>();
    private final Map<UUID, DuelInvite> invites = new ConcurrentHashMap<>();
    private final Map<UUID, Location> spectatorReturns = new ConcurrentHashMap<>();
    private volatile ActiveDuel activeDuel;
    private BukkitTask timeoutTask;

    public DuelService(Plugin plugin, DatabaseManager db, EconomyService economy, CombatTagService combat) {
        this.plugin = plugin;
        this.db = db;
        this.economy = economy;
        this.combat = combat;
    }

    public void reload() {
        arenaSpots.clear();
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("SELECT slot_name, world, x, y, z, yaw, pitch FROM duel_arenas");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                World w = Bukkit.getWorld(rs.getString(2));
                if (w != null) {
                    arenaSpots.put(rs.getString(1).toLowerCase(Locale.ROOT),
                            new Location(w, rs.getDouble(3), rs.getDouble(4), rs.getDouble(5), rs.getFloat(6), rs.getFloat(7)));
                }
            }
        } catch (SQLException ignored) {}
    }

    public void shutdown() {
        if (activeDuel != null) {
            finishDuel(null, "Server shutting down — wagers refunded.");
        }
        for (UUID specId : Set.copyOf(spectatorReturns.keySet())) {
            Player p = Bukkit.getPlayer(specId);
            if (p != null) leaveSpectate(p);
        }
    }

    public boolean setArenaSpot(String slot, Location loc) {
        String key = slot.toLowerCase(Locale.ROOT);
        if (!key.equals("1") && !key.equals("2") && !key.equals("spec")) return false;
        if (loc.getWorld() == null) return false;
        String sql = db.isMysql()
                ? "INSERT INTO duel_arenas (slot_name, world, x, y, z, yaw, pitch) VALUES (?, ?, ?, ?, ?, ?, ?) ON DUPLICATE KEY UPDATE world=VALUES(world), x=VALUES(x), y=VALUES(y), z=VALUES(z), yaw=VALUES(yaw), pitch=VALUES(pitch)"
                : "INSERT INTO duel_arenas (slot_name, world, x, y, z, yaw, pitch) VALUES (?, ?, ?, ?, ?, ?, ?) ON CONFLICT(slot_name) DO UPDATE SET world=excluded.world, x=excluded.x, y=excluded.y, z=excluded.z, yaw=excluded.yaw, pitch=excluded.pitch";
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, key);
            ps.setString(2, loc.getWorld().getName());
            ps.setDouble(3, loc.getX());
            ps.setDouble(4, loc.getY());
            ps.setDouble(5, loc.getZ());
            ps.setFloat(6, loc.getYaw());
            ps.setFloat(7, loc.getPitch());
            ps.executeUpdate();
            arenaSpots.put(key, loc.clone());
            return true;
        } catch (SQLException e) {
            return false;
        }
    }

    public boolean isInDuel(UUID uuid) {
        ActiveDuel d = activeDuel;
        return d != null && (d.p1.equals(uuid) || d.p2.equals(uuid));
    }

    public String challenge(Player challenger, Player target, long wagerCents) {
        if (!plugin.getConfig().getBoolean("duels.enabled", true)) return "Duels are currently disabled.";
        if (!arenaSpots.containsKey("1") || !arenaSpots.containsKey("2")) {
            return "Duel Arena is not set up yet! Ask an admin to run /duel setarena 1, 2, and spec.";
        }
        if (challenger.equals(target)) return "You cannot duel yourself.";
        if (activeDuel != null) return "Another duel is currently in progress! Watch it with /duel spectate.";
        if (combat.isInCombat(challenger.getUniqueId()) || combat.isInCombat(target.getUniqueId())) {
            return "Neither player can be in PvP combat when starting a duel.";
        }
        long maxWager = MoneyUtil.parseCents(plugin.getConfig().getString("duels.max-wager", "5000000.00"));
        if (wagerCents < 0 || (maxWager > 0 && wagerCents > maxWager)) {
            return "Invalid wager amount (max " + MoneyUtil.format(economy.symbol(), maxWager) + ").";
        }
        if (wagerCents > 0 && economy.getBalance(challenger.getUniqueId()) < wagerCents) {
            return "You do not have enough money for that wager.";
        }

        invites.put(target.getUniqueId(), new DuelInvite(challenger.getUniqueId(), challenger.getName(), wagerCents, System.currentTimeMillis() + 60_000L));
        String wagerLabel = wagerCents > 0 ? MoneyUtil.format(economy.symbol(), wagerCents) : "Friendly ($0)";
        challenger.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "Sent a <white>" + wagerLabel + GuiTheme.SUCCESS + " duel challenge to <white>" + target.getName() + GuiTheme.SUCCESS + "!"));
        target.sendMessage(GuiTheme.mm(
                GuiTheme.GOLD + "<bold>⚔ DUEL CHALLENGE!</bold> <white>" + challenger.getName()
                + GuiTheme.MUTED + " challenged you for " + GuiTheme.SUCCESS + wagerLabel + GuiTheme.MUTED + "! "
                + "<#4ade80><click:run_command:'/duel accept'>[Accept]</click></#4ade80> "
                + "<#f87171><click:run_command:'/duel deny'>[Deny]</click></#f87171>"
        ));
        return null;
    }

    public String respond(Player target, boolean accept) {
        DuelInvite inv = invites.remove(target.getUniqueId());
        if (inv == null || System.currentTimeMillis() > inv.expiresAt()) {
            return "No active duel invite found.";
        }
        Player challenger = Bukkit.getPlayer(inv.challenger());
        if (!accept) {
            if (challenger != null) challenger.sendMessage(GuiTheme.mm(GuiTheme.DANGER + target.getName() + " declined your duel."));
            target.sendMessage(GuiTheme.mm(GuiTheme.GOLD + "Declined duel from " + inv.challengerName() + "."));
            return null;
        }
        if (challenger == null || !challenger.isOnline()) return "Challenger is no longer online.";
        if (activeDuel != null) return "Another duel just started — try again shortly!";

        long wager = inv.wagerCents();
        if (wager > 0) {
            if (!economy.withdraw(challenger.getUniqueId(), wager, "duel:escrow")) {
                return challenger.getName() + " no longer has enough funds for the wager.";
            }
            if (!economy.withdraw(target.getUniqueId(), wager, "duel:escrow")) {
                economy.deposit(challenger.getUniqueId(), wager, "duel:refund");
                return "You need " + MoneyUtil.format(economy.symbol(), wager) + " to accept this wager!";
            }
        }

        Location s1 = arenaSpots.get("1");
        Location s2 = arenaSpots.get("2");
        this.activeDuel = new ActiveDuel(challenger.getUniqueId(), target.getUniqueId(),
                challenger.getLocation().clone(), target.getLocation().clone(), wager);

        prepareFighter(challenger, s1);
        prepareFighter(target, s2);

        String potStr = wager > 0 ? MoneyUtil.format(economy.symbol(), wager * 2L) : "Bragging Rights";
        Bukkit.broadcast(GuiTheme.mm(
                GuiTheme.UNSTABLE + "<bold>⚔ WAGER DUEL LIVE!</bold> <white>" + challenger.getName()
                + GuiTheme.DARK + " vs <white>" + target.getName() + GuiTheme.MUTED + " for " + GuiTheme.GOLD + potStr
                + GuiTheme.MUTED + " — Watch with <#38bdf8><click:run_command:'/duel spectate'>[/duel spectate]</click></#38bdf8>"
        ));

        long timeoutSecs = Math.max(60L, plugin.getConfig().getLong("duels.match-timeout-seconds", 300L));
        timeoutTask = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (activeDuel != null) finishDuel(null, "Match timed out — wagers refunded!");
        }, timeoutSecs * 20L);
        return null;
    }

    private void prepareFighter(Player p, Location spot) {
        p.teleport(spot);
        var maxHp = p.getAttribute(Attribute.MAX_HEALTH);
        p.setHealth(maxHp != null ? maxHp.getValue() : 20.0);
        p.setFoodLevel(20);
        p.setFireTicks(0);
        p.playSound(spot, Sound.ENTITY_ENDER_DRAGON_GROWL, 0.7f, 1.2f);
        p.showTitle(Title.title(
                GuiTheme.mm(GuiTheme.UNSTABLE + "<bold>⚔ FIGHT! ⚔</bold>"),
                GuiTheme.mm(GuiTheme.GOLD + "May the best PvPer win!"),
                Title.Times.times(Duration.ofMillis(150), Duration.ofSeconds(2), Duration.ofMillis(300))
        ));
    }

    public String spectate(Player viewer) {
        if (activeDuel == null) return "No duel is currently active to spectate.";
        if (isInDuel(viewer.getUniqueId())) return "You are already fighting in this duel!";
        Location spec = arenaSpots.getOrDefault("spec", arenaSpots.get("1"));
        if (spec == null) return "Arena spectator spot not configured.";
        spectatorReturns.putIfAbsent(viewer.getUniqueId(), viewer.getLocation().clone());
        viewer.setGameMode(GameMode.SPECTATOR);
        viewer.teleport(spec);
        viewer.sendMessage(GuiTheme.mm(GuiTheme.ACCENT + "Now spectating the duel! Run <white>/duel leave" + GuiTheme.ACCENT + " to return."));
        return null;
    }

    public boolean leaveSpectate(Player viewer) {
        Location ret = spectatorReturns.remove(viewer.getUniqueId());
        if (ret == null) return false;
        viewer.setGameMode(GameMode.SURVIVAL);
        viewer.teleport(ret);
        viewer.sendMessage(GuiTheme.mm(GuiTheme.GOLD + "Returned from duel spectating."));
        return true;
    }

    private void finishDuel(UUID winnerId, String reason) {
        ActiveDuel d = activeDuel;
        if (d == null) return;
        activeDuel = null;
        if (timeoutTask != null) { timeoutTask.cancel(); timeoutTask = null; }

        Player p1 = Bukkit.getPlayer(d.p1);
        Player p2 = Bukkit.getPlayer(d.p2);

        if (winnerId == null) {
            if (d.wagerCents > 0) {
                economy.deposit(d.p1, d.wagerCents, "duel:refund");
                economy.deposit(d.p2, d.wagerCents, "duel:refund");
            }
            Bukkit.broadcast(GuiTheme.mm(GuiTheme.GOLD + "⚔ Duel ended in a draw: " + reason));
        } else {
            long pot = d.wagerCents * 2L;
            if (pot > 0) economy.deposit(winnerId, pot, "duel:win");
            Player winner = Bukkit.getPlayer(winnerId);
            String wName = winner != null ? winner.getName() : Bukkit.getOfflinePlayer(winnerId).getName();
            Bukkit.broadcast(GuiTheme.mm(
                    GuiTheme.SUCCESS + "<bold>🏆 DUEL WINNER!</bold> <white>" + wName
                    + GuiTheme.MUTED + " won the duel"
                    + (pot > 0 ? " and claimed " + GuiTheme.GOLD + MoneyUtil.format(economy.symbol(), pot) : "") + GuiTheme.MUTED + "!"
            ));
        }

        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (p1 != null && p1.isOnline() && !p1.isDead()) {
                p1.teleport(d.ret1);
                var mh = p1.getAttribute(Attribute.MAX_HEALTH);
                p1.setHealth(mh != null ? mh.getValue() : 20.0);
            }
            if (p2 != null && p2.isOnline() && !p2.isDead()) {
                p2.teleport(d.ret2);
                var mh = p2.getAttribute(Attribute.MAX_HEALTH);
                p2.setHealth(mh != null ? mh.getValue() : 20.0);
            }
            for (UUID specId : Set.copyOf(spectatorReturns.keySet())) {
                Player sp = Bukkit.getPlayer(specId);
                if (sp != null && sp.isOnline()) leaveSpectate(sp);
            }
        }, 20L);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDuelDeath(PlayerDeathEvent event) {
        ActiveDuel d = activeDuel;
        if (d == null) return;
        UUID victimId = event.getEntity().getUniqueId();
        if (!d.p1.equals(victimId) && !d.p2.equals(victimId)) return;

        if (plugin.getConfig().getBoolean("duels.keep-inventory", true)) {
            event.setKeepInventory(true);
            event.getDrops().clear();
            event.setKeepLevel(true);
            event.setDroppedExp(0);
        }
        UUID winnerId = d.p1.equals(victimId) ? d.p2 : d.p1;
        finishDuel(winnerId, "Elimination");
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        leaveSpectate(event.getPlayer());
        ActiveDuel d = activeDuel;
        if (d != null && (d.p1.equals(id) || d.p2.equals(id))) {
            UUID winnerId = d.p1.equals(id) ? d.p2 : d.p1;
            finishDuel(winnerId, "Opponent disconnected (forfeit)");
        }
    }
}
