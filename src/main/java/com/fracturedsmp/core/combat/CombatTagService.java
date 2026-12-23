package com.fracturedsmp.core.combat;

import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.modules.bounty.BountyService;
import com.fracturedsmp.modules.zones.ZoneService;
import com.fracturedsmp.storage.DatabaseManager;
import net.kyori.adventure.bossbar.BossBar;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Zombie;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityToggleGlideEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class CombatTagService implements Listener {
    private record CombatState(long expiresAt, long durationMs, UUID lastAttacker, String lastAttackerName) {}
    private static final class CombatClone {
        final UUID playerUuid;
        final String playerName;
        final UUID entityUuid;
        final UUID lastAttacker;
        final List<ItemStack> savedLoot;
        final BukkitTask despawnTask;

        CombatClone(UUID playerUuid, String playerName, UUID entityUuid, UUID lastAttacker, List<ItemStack> savedLoot, BukkitTask despawnTask) {
            this.playerUuid = playerUuid;
            this.playerName = playerName;
            this.entityUuid = entityUuid;
            this.lastAttacker = lastAttacker;
            this.savedLoot = savedLoot;
            this.despawnTask = despawnTask;
        }
    }

    private final Plugin plugin;
    private final DatabaseManager db;
    private final ZoneService zones;
    private BountyService bounties;
    private final NamespacedKey cloneKey;

    private final Map<UUID, CombatState> states = new ConcurrentHashMap<>();
    private final Map<UUID, BossBar> bars = new ConcurrentHashMap<>();
    private final Map<UUID, Long> pearlCooldowns = new ConcurrentHashMap<>();
    private final Map<UUID, CombatClone> clonesByPlayer = new ConcurrentHashMap<>();
    private final Map<UUID, CombatClone> clonesByEntity = new ConcurrentHashMap<>();
    private BukkitTask ticker;
    private volatile boolean restartSafeMode = false;

    public CombatTagService(Plugin plugin, DatabaseManager db, ZoneService zones) {
        this.plugin = plugin;
        this.db = db;
        this.zones = zones;
        this.cloneKey = new NamespacedKey(plugin, "combat_log_clone");
    }

    public void setBountyService(BountyService bounties) {
        this.bounties = bounties;
    }

    public void start() {
        ticker = Bukkit.getScheduler().runTaskTimer(plugin, this::tickBars, 5L, 5L);
    }

    public void shutdown() {
        if (ticker != null) { ticker.cancel(); ticker = null; }
        for (CombatClone c : clonesByPlayer.values()) {
            c.despawnTask.cancel();
            Entity e = Bukkit.getEntity(c.entityUuid);
            if (e != null) e.remove();
        }
        clonesByPlayer.clear();
        clonesByEntity.clear();
        for (Map.Entry<UUID, BossBar> e : bars.entrySet()) {
            Player p = Bukkit.getPlayer(e.getKey());
            if (p != null) p.hideBossBar(e.getValue());
        }
        bars.clear();
        states.clear();
    }

    public void setRestartSafeMode(boolean enabled) { this.restartSafeMode = enabled; }
    public boolean isRestartSafeMode() { return restartSafeMode; }

    public void clearAllTagsForRestart() {
        for (UUID id : java.util.Set.copyOf(states.keySet())) {
            clearTag(id, Bukkit.getPlayer(id), false);
        }
    }

    public boolean isInCombat(UUID uuid) { return !restartSafeMode && remainingMillis(uuid) > 0; }

    public long remainingMillis(UUID uuid) {
        CombatState st = states.get(uuid);
        return st == null ? 0L : Math.max(0L, st.expiresAt() - System.currentTimeMillis());
    }

    public long remainingSeconds(UUID uuid) {
        long ms = remainingMillis(uuid);
        return ms > 0 ? (ms + 999L) / 1000L : 0L;
    }

    public void tag(Player victim, Player opponent) {
        if (restartSafeMode || victim.hasPermission("fractured.combat.bypass")) return;
        long secs = plugin.getConfig().getLong("combat.tag-seconds", 15);
        if (secs <= 0) return;
        long durMs = secs * 1000L;
        boolean wasTagged = isInCombat(victim.getUniqueId());
        states.put(victim.getUniqueId(), new CombatState(
                System.currentTimeMillis() + durMs, durMs,
                opponent != null ? opponent.getUniqueId() : null,
                opponent != null ? opponent.getName() : "PvP"
        ));

        if (!wasTagged) {
            victim.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "<bold>⚔ COMBAT TAGGED!</bold> "
                    + GuiTheme.MUTED + "You are in PvP combat for <white>" + secs + "s" + GuiTheme.MUTED + ". Logging out spawns a killable clone!"));
        }
        if (plugin.getConfig().getBoolean("combat.block-elytra-in-combat", true) && victim.isGliding()) {
            victim.setGliding(false);
            victim.sendActionBar(GuiTheme.mm(GuiTheme.DANGER + "Elytra disabled during PvP combat!"));
        }
    }

    private void clearTag(UUID uuid, Player p, boolean notifySafe) {
        states.remove(uuid);
        BossBar bar = bars.remove(uuid);
        if (bar != null && p != null) p.hideBossBar(bar);
        if (notifySafe && p != null && p.isOnline()) {
            p.sendActionBar(GuiTheme.mm(GuiTheme.SUCCESS + "✔ You are no longer in combat."));
        }
    }

    private void tickBars() {
        long now = System.currentTimeMillis();
        for (Map.Entry<UUID, CombatState> e : states.entrySet()) {
            UUID id = e.getKey();
            CombatState st = e.getValue();
            Player p = Bukkit.getPlayer(id);
            long rem = st.expiresAt() - now;
            if (p == null || !p.isOnline() || rem <= 0) {
                clearTag(id, p, rem <= 0);
                continue;
            }
            float progress = Math.clamp((float) rem / Math.max(1L, st.durationMs()), 0f, 1f);
            String label = GuiTheme.DANGER + "<bold>⚔ IN COMBAT</bold> " + GuiTheme.DARK + "· <white>"
                    + String.format(Locale.US, "%.1fs", rem / 1000.0) + GuiTheme.DARK + " · " + GuiTheme.GOLD + "DO NOT LOG OUT";
            BossBar bar = bars.computeIfAbsent(id, k -> {
                BossBar b = BossBar.bossBar(GuiTheme.mm(label), progress, BossBar.Color.RED, BossBar.Overlay.PROGRESS);
                p.showBossBar(b);
                return b;
            });
            bar.name(GuiTheme.mm(label));
            bar.progress(progress);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPvpDamage(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player victim)) return;
        if (zones != null && zones.getZoneTypeAt(victim.getLocation()) == ZoneService.ZoneType.SAFEZONE) return;
        Player attacker = null;
        if (e.getDamager() instanceof Player p) attacker = p;
        else if (e.getDamager() instanceof Projectile proj && proj.getShooter() instanceof Player p) attacker = p;
        if (attacker == null || attacker.equals(victim)) return;
        if (zones != null && zones.getZoneTypeAt(attacker.getLocation()) == ZoneService.ZoneType.SAFEZONE) return;
        tag(victim, attacker);
        tag(attacker, victim);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent e) {
        Player p = e.getPlayer();
        if (!isInCombat(p.getUniqueId()) || p.hasPermission("fractured.combat.bypass")) return;
        String base = e.getMessage().substring(1).split(" ")[0].toLowerCase(Locale.ROOT);
        List<String> blocked = plugin.getConfig().getStringList("combat.blocked-commands");
        if (blocked.contains(base)) {
            e.setCancelled(true);
            p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "⚔ /" + base + " is blocked while in combat (<white>" + remainingSeconds(p.getUniqueId()) + "s" + GuiTheme.DANGER + " left)!"));
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onElytraGlide(EntityToggleGlideEvent e) {
        if (!e.isGliding() || !(e.getEntity() instanceof Player p)) return;
        if (p.hasPermission("fractured.combat.bypass")) return;
        boolean inFracture = zones != null && zones.getZoneTypeAt(p.getLocation()) == ZoneService.ZoneType.FRACTUREZONE;
        if (inFracture || (plugin.getConfig().getBoolean("combat.block-elytra-in-combat", true) && isInCombat(p.getUniqueId()))) {
            e.setCancelled(true);
            p.sendActionBar(GuiTheme.mm(GuiTheme.DANGER + "⚔ Elytra gliding is disabled " + (inFracture ? "inside Fracture Zones!" : "in combat!")));
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onPearlUse(PlayerInteractEvent e) {
        if (e.getItem() == null || e.getItem().getType() != Material.ENDER_PEARL) return;
        if (!e.getAction().name().contains("RIGHT_CLICK")) return;
        Player p = e.getPlayer();
        if (p.hasPermission("fractured.combat.bypass")) return;
        boolean inFracture = zones != null && zones.getZoneTypeAt(p.getLocation()) == ZoneService.ZoneType.FRACTUREZONE;
        if (!inFracture && !isInCombat(p.getUniqueId())) return;

        long cdSec = inFracture
                ? plugin.getConfig().getLong("zones.fracturezone-pearl-cooldown-seconds", 15L)
                : plugin.getConfig().getLong("combat.ender-pearl-cooldown-seconds", 12L);
        if (cdSec <= 0) return;
        long now = System.currentTimeMillis();
        long until = pearlCooldowns.getOrDefault(p.getUniqueId(), 0L);
        if (now < until) {
            e.setCancelled(true);
            p.sendActionBar(GuiTheme.mm(GuiTheme.DANGER + "Ender Pearl cooldown: <white>" + ((until - now + 999L) / 1000L) + "s"));
        } else {
            pearlCooldowns.put(p.getUniqueId(), now + (cdSec * 1000L));
        }
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        clearTag(e.getEntity().getUniqueId(), e.getEntity(), false);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        CombatState st = states.get(p.getUniqueId());
        if (st == null || st.expiresAt() <= System.currentTimeMillis()) {
            clearTag(p.getUniqueId(), p, false);
            return;
        }
        clearTag(p.getUniqueId(), p, false);

        if (plugin.getConfig().getBoolean("combat.spawn-combat-npc", true)) {
            spawnCombatLogClone(p, st);
        } else if (plugin.getConfig().getBoolean("combat.kill-on-logout", true)) {
            Bukkit.broadcast(GuiTheme.mm(GuiTheme.DANGER + "<bold>☠ COMBAT LOG!</bold> <white>" + p.getName()
                    + GuiTheme.MUTED + " logged out in combat against <white>" + st.lastAttackerName() + GuiTheme.MUTED + " and was eliminated!"));
            if (bounties != null && st.lastAttacker() != null) {
                Player killer = Bukkit.getPlayer(st.lastAttacker());
                if (killer != null && killer.isOnline()) bounties.claimBountyFor(killer, p);
            }
            p.setHealth(0.0);
        }
    }

    private void spawnCombatLogClone(Player logger, CombatState st) {
        long secs = Math.max(5L, plugin.getConfig().getLong("combat.combat-npc-seconds", 15L));
        Location loc = logger.getLocation();
        List<ItemStack> loot = new ArrayList<>();
        for (ItemStack it : logger.getInventory().getContents()) {
            if (it != null && !it.getType().isAir()) loot.add(it.clone());
        }

        Zombie clone = loc.getWorld().spawn(loc, Zombie.class, z -> {
            z.setAdult();
            z.setAI(false);
            z.setSilent(true);
            z.setShouldBurnInDay(false);
            z.setCanPickupItems(false);
            z.setRemoveWhenFarAway(false);
            z.customName(GuiTheme.mm(GuiTheme.DANGER + "<bold>☠ [LOGGER] " + logger.getName() + "</bold> " + GuiTheme.GOLD + "(" + secs + "s)"));
            z.setCustomNameVisible(true);
            var maxHp = z.getAttribute(Attribute.MAX_HEALTH);
            double hp = Math.max(2.0, logger.getHealth());
            if (maxHp != null) maxHp.setBaseValue(Math.max(20.0, hp));
            z.setHealth(hp);

            EntityEquipment eq = z.getEquipment();
            if (eq != null) {
                ItemStack helm = logger.getInventory().getHelmet();
                if (helm == null || helm.getType().isAir()) {
                    helm = new ItemStack(Material.PLAYER_HEAD);
                    try { helm.editMeta(SkullMeta.class, sm -> sm.setPlayerProfile(logger.getPlayerProfile())); } catch (Exception ignored) {}
                }
                eq.setHelmet(helm);
                eq.setChestplate(logger.getInventory().getChestplate());
                eq.setLeggings(logger.getInventory().getLeggings());
                eq.setBoots(logger.getInventory().getBoots());
                eq.setItemInMainHand(logger.getInventory().getItemInMainHand());
                eq.setHelmetDropChance(0f);
                eq.setChestplateDropChance(0f);
                eq.setLeggingsDropChance(0f);
                eq.setBootsDropChance(0f);
                eq.setItemInMainHandDropChance(0f);
            }
            z.getPersistentDataContainer().set(cloneKey, PersistentDataType.STRING, logger.getUniqueId().toString());
        });

        BukkitTask despawn = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            CombatClone active = clonesByPlayer.remove(logger.getUniqueId());
            if (active != null) {
                clonesByEntity.remove(active.entityUuid);
                Entity ent = Bukkit.getEntity(active.entityUuid);
                if (ent != null) ent.remove();
            }
        }, secs * 20L);

        CombatClone cc = new CombatClone(logger.getUniqueId(), logger.getName(), clone.getUniqueId(), st.lastAttacker(), loot, despawn);
        clonesByPlayer.put(logger.getUniqueId(), cc);
        clonesByEntity.put(clone.getUniqueId(), cc);

        Bukkit.broadcast(GuiTheme.mm(GuiTheme.DANGER + "<bold>☠ COMBAT LOGGER!</bold> <white>" + logger.getName()
                + GuiTheme.MUTED + " disconnected mid-fight! Kill their clone within <white>" + secs + "s" + GuiTheme.MUTED + " to claim their gear!"));
    }

    @EventHandler
    public void onCloneKilled(EntityDeathEvent event) {
        CombatClone cc = clonesByEntity.remove(event.getEntity().getUniqueId());
        if (cc == null) return;
        clonesByPlayer.remove(cc.playerUuid);
        cc.despawnTask.cancel();

        event.getDrops().clear();
        Location dropLoc = event.getEntity().getLocation();
        for (ItemStack item : cc.savedLoot) {
            dropLoc.getWorld().dropItemNaturally(dropLoc, item);
        }
        dropLoc.getWorld().strikeLightningEffect(dropLoc);

        Player killer = event.getEntity().getKiller();
        String killerName = killer != null ? killer.getName() : "PvP";
        recordPendingCombatKill(cc.playerUuid, killerName);

        Bukkit.broadcast(GuiTheme.mm(GuiTheme.UNSTABLE + "<bold>☠ LOGGER EXECUTED!</bold> <white>" + killerName
                + GuiTheme.MUTED + " slew <white>" + cc.playerName + GuiTheme.MUTED + "'s combat-log clone and claimed their gear!"));
    }

    @EventHandler
    public void onRejoin(PlayerJoinEvent event) {
        Player p = event.getPlayer();
        UUID id = p.getUniqueId();

        // If clone is still alive on rejoin, despawn it and sync remaining HP!
        CombatClone active = clonesByPlayer.remove(id);
        if (active != null) {
            clonesByEntity.remove(active.entityUuid);
            active.despawnTask.cancel();
            Entity ent = Bukkit.getEntity(active.entityUuid);
            if (ent instanceof Zombie z) {
                p.setHealth(Math.clamp(z.getHealth(), 1.0, 20.0));
                z.remove();
            }
            return;
        }

        // If their clone was killed while offline, clear inventory and execute them!
        String killerName = popPendingCombatKill(id);
        if (killerName != null) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (!p.isOnline()) return;
                p.getInventory().clear();
                p.getInventory().setArmorContents(null);
                p.setHealth(0.0);
                p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "<bold>☠ YOUR COMBAT-LOG CLONE WAS KILLED!</bold> "
                        + GuiTheme.MUTED + "<white>" + killerName + GuiTheme.MUTED + " eliminated your clone and took your gear."));
            }, 2L);
        }
    }

    private void recordPendingCombatKill(UUID uuid, String killerName) {
        String sql = db.isMysql()
                ? "INSERT INTO combat_log_kills (uuid, killer_name, created_at) VALUES (?, ?, ?) ON DUPLICATE KEY UPDATE killer_name=VALUES(killer_name), created_at=VALUES(created_at)"
                : "INSERT INTO combat_log_kills (uuid, killer_name, created_at) VALUES (?, ?, ?) ON CONFLICT(uuid) DO UPDATE SET killer_name=excluded.killer_name, created_at=excluded.created_at";
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, uuid.toString());
            ps.setString(2, killerName);
            ps.setLong(3, System.currentTimeMillis());
            ps.executeUpdate();
        } catch (SQLException ignored) {}
    }

    private String popPendingCombatKill(UUID uuid) {
        try (Connection c = db.getConnection()) {
            String killer = null;
            try (PreparedStatement sel = c.prepareStatement("SELECT killer_name FROM combat_log_kills WHERE uuid = ?")) {
                sel.setString(1, uuid.toString());
                try (ResultSet rs = sel.executeQuery()) {
                    if (rs.next()) killer = rs.getString(1);
                }
            }
            if (killer != null) {
                try (PreparedStatement del = c.prepareStatement("DELETE FROM combat_log_kills WHERE uuid = ?")) {
                    del.setString(1, uuid.toString());
                    del.executeUpdate();
                }
            }
            return killer;
        } catch (SQLException ignored) {
            return null;
        }
    }
}
