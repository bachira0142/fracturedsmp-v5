package com.fracturedsmp.modules.zones;

import com.fracturedsmp.core.combat.CombatTagService;
import com.fracturedsmp.modules.combat.FracturePitService;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.economy.EconomyService;
import com.fracturedsmp.economy.MoneyUtil;
import com.fracturedsmp.storage.DatabaseManager;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.entity.Monster;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class ZoneService implements Listener {
    public enum ZoneType { SAFEZONE, WARZONE, FRACTUREZONE, WILDERNESS }

    public record Zone(String name, ZoneType type, String world, double centerX, double centerZ, double radius) {
        public boolean contains(String w, double x, double z) {
            if (w == null || !w.equalsIgnoreCase(world)) return false;
            double dx = x - centerX;
            double dz = z - centerZ;
            return (dx * dx + dz * dz) <= (radius * radius);
        }
    }

    private static final Set<Material> REGEN_ORES = EnumSet.of(
            Material.DIAMOND_ORE, Material.DEEPSLATE_DIAMOND_ORE,
            Material.EMERALD_ORE, Material.DEEPSLATE_EMERALD_ORE,
            Material.ANCIENT_DEBRIS, Material.GOLD_ORE, Material.DEEPSLATE_GOLD_ORE,
            Material.IRON_ORE, Material.DEEPSLATE_IRON_ORE,
            Material.REDSTONE_ORE, Material.DEEPSLATE_REDSTONE_ORE,
            Material.LAPIS_ORE, Material.DEEPSLATE_LAPIS_ORE
    );

    private final Plugin plugin;
    private final DatabaseManager db;
    private final EconomyService economy;
    private CombatTagService combat;
    private FracturePitService fracturePit;
    private final Random random = new Random();

    private final Map<String, Zone> zones = new ConcurrentHashMap<>();
    private final Map<UUID, ZoneType> lastZone = new ConcurrentHashMap<>();
    private BukkitTask fractureChestTask;

    public ZoneService(Plugin plugin, DatabaseManager db, EconomyService economy) {
        this.plugin = plugin;
        this.db = db;
        this.economy = economy;
    }

    public void setCombatTagService(CombatTagService combat) {
        this.combat = combat;
    }

    public void setFracturePit(FracturePitService fracturePit) {
        this.fracturePit = fracturePit;
    }

    public void start() {
        long mins = Math.max(5L, plugin.getConfig().getLong("zones.fracturezone-chest-interval-minutes", 15L));
        fractureChestTask = Bukkit.getScheduler().runTaskTimer(plugin, this::spawnFractureLootChest, mins * 1200L, mins * 1200L);
    }

    public void shutdown() {
        if (fractureChestTask != null) { fractureChestTask.cancel(); fractureChestTask = null; }
    }

    public void reload() {
        zones.clear();
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("SELECT name, zone_type, world, center_x, center_z, radius FROM zones");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                ZoneType type = ZoneType.valueOf(rs.getString(2).toUpperCase(Locale.ROOT));
                Zone z = new Zone(rs.getString(1).toLowerCase(Locale.ROOT), type, rs.getString(3), rs.getDouble(4), rs.getDouble(5), rs.getDouble(6));
                zones.put(z.name(), z);
            }
        } catch (Exception ignored) {}
    }

    public boolean saveZone(String name, ZoneType type, Location center, double radius) {
        if (type == ZoneType.WILDERNESS || center.getWorld() == null || radius < 4.0) return false;
        String key = name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_-]", "");
        if (key.isEmpty()) return false;
        Zone z = new Zone(key, type, center.getWorld().getName(), center.getX(), center.getZ(), radius);
        String sql = db.isMysql()
                ? "INSERT INTO zones (name, zone_type, world, center_x, center_z, radius) VALUES (?, ?, ?, ?, ?, ?) ON DUPLICATE KEY UPDATE zone_type=VALUES(zone_type), world=VALUES(world), center_x=VALUES(center_x), center_z=VALUES(center_z), radius=VALUES(radius)"
                : "INSERT INTO zones (name, zone_type, world, center_x, center_z, radius) VALUES (?, ?, ?, ?, ?, ?) ON CONFLICT(name) DO UPDATE SET zone_type=excluded.zone_type, world=excluded.world, center_x=excluded.center_x, center_z=excluded.center_z, radius=excluded.radius";
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, z.name());
            ps.setString(2, z.type().name());
            ps.setString(3, z.world());
            ps.setDouble(4, z.centerX());
            ps.setDouble(5, z.centerZ());
            ps.setDouble(6, z.radius());
            ps.executeUpdate();
            zones.put(z.name(), z);
            return true;
        } catch (SQLException e) {
            return false;
        }
    }

    public boolean deleteZone(String name) {
        String key = name.toLowerCase(Locale.ROOT);
        if (!zones.containsKey(key)) return false;
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("DELETE FROM zones WHERE name = ?")) {
            ps.setString(1, key);
            ps.executeUpdate();
            zones.remove(key);
            return true;
        } catch (SQLException e) {
            return false;
        }
    }

    public Collection<Zone> getZones() { return new ArrayList<>(zones.values()); }

    public Zone getWarZone() {
        for (Zone z : zones.values()) if (z.type() == ZoneType.WARZONE) return z;
        return null;
    }

    public Zone getFractureZone() {
        for (Zone z : zones.values()) if (z.type() == ZoneType.FRACTUREZONE) return z;
        return null;
    }

    /** Priority: SAFEZONE > FRACTUREZONE > WARZONE > WILDERNESS */
    public Zone getZoneAt(Location loc) {
        if (loc == null || loc.getWorld() == null) return null;
        String w = loc.getWorld().getName();
        double x = loc.getX();
        double z = loc.getZ();
        Zone fracHit = null;
        Zone warHit = null;
        for (Zone zone : zones.values()) {
            if (!zone.contains(w, x, z)) continue;
            if (zone.type() == ZoneType.SAFEZONE) return zone;
            if (zone.type() == ZoneType.FRACTUREZONE && fracHit == null) fracHit = zone;
            if (zone.type() == ZoneType.WARZONE && warHit == null) warHit = zone;
        }
        return fracHit != null ? fracHit : warHit;
    }

    public ZoneType getZoneTypeAt(Location loc) {
        if (fracturePit != null && fracturePit.isInPit(loc)) return ZoneType.WARZONE;
        Zone z = getZoneAt(loc);
        return z != null ? z.type() : ZoneType.WILDERNESS;
    }

    public String getFormattedZoneLabel(Location loc) {
        if (fracturePit != null && fracturePit.isInPit(loc)) return GuiTheme.DANGER + "Fracture Pit ⚔";
        return switch (getZoneTypeAt(loc)) {
            case SAFEZONE -> GuiTheme.SUCCESS + "SafeZone";
            case FRACTUREZONE -> GuiTheme.UNSTABLE + "FractureZone ⚡";
            case WARZONE -> GuiTheme.DANGER + "WarZone ⚔";
            case WILDERNESS -> GuiTheme.MUTED + "Wilderness";
        };
    }

    private void spawnFractureLootChest() {
        if (Bukkit.getOnlinePlayers().isEmpty()) return;
        Zone fz = getFractureZone();
        if (fz == null) return;
        World w = Bukkit.getWorld(fz.world());
        if (w == null) return;

        double angle = random.nextDouble() * Math.PI * 2.0;
        double dist = random.nextDouble() * Math.max(4.0, fz.radius() - 3.0);
        int x = (int) Math.round(fz.centerX() + Math.cos(angle) * dist);
        int z = (int) Math.round(fz.centerZ() + Math.sin(angle) * dist);
        int y = w.getHighestBlockYAt(x, z);
        Location loc = new Location(w, x, y + 1, z);
        if (getZoneTypeAt(loc) != ZoneType.FRACTUREZONE) return;

        Block b = loc.getBlock();
        b.setType(Material.CHEST, true);
        if (b.getState() instanceof Chest ch) {
            Inventory inv = ch.getBlockInventory();
            inv.setItem(12, new ItemStack(Material.DIAMOND, 4 + random.nextInt(6)));
            inv.setItem(13, new ItemStack(Material.GOLDEN_APPLE, 2 + random.nextInt(4)));
            inv.setItem(14, new ItemStack(Material.ANCIENT_DEBRIS, 1 + random.nextInt(2)));
        }
        w.strikeLightningEffect(loc);
        Bukkit.broadcast(GuiTheme.mm(GuiTheme.UNSTABLE + "<bold>⚡ FRACTURE CHEST!</bold> "
                + GuiTheme.MUTED + "A rare loot chest spawned inside FractureZone at <white>" + x + ", " + (y + 1) + ", " + z + GuiTheme.MUTED + "!"));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        if (event.getFrom().getBlockX() == event.getTo().getBlockX()
                && event.getFrom().getBlockZ() == event.getTo().getBlockZ()) return;
        Player p = event.getPlayer();
        ZoneType toType = getZoneTypeAt(event.getTo());

        if (toType == ZoneType.SAFEZONE
                && combat != null
                && combat.isInCombat(p.getUniqueId())
                && plugin.getConfig().getBoolean("combat.block-safezone-entry", true)
                && !p.hasPermission("fractured.combat.bypass")) {
            Zone safe = getZoneAt(event.getTo());
            if (safe != null) {
                Vector push = event.getFrom().toVector().subtract(new Vector(safe.centerX(), event.getFrom().getY(), safe.centerZ())).setY(0.18);
                if (push.lengthSquared() < 0.01) push = new Vector(0.6, 0.2, 0.6);
                p.setVelocity(push.normalize().multiply(0.75).setY(0.22));
                p.spawnParticle(Particle.FLAME, event.getTo().clone().add(0, 1.0, 0), 8, 0.3, 0.5, 0.3, 0.02);
                p.sendActionBar(GuiTheme.mm(GuiTheme.DANGER + "⚔ You cannot enter SafeZone while in combat (" + combat.remainingSeconds(p.getUniqueId()) + "s)!"));
                event.setCancelled(true);
                return;
            }
        }

        ZoneType prev = lastZone.put(p.getUniqueId(), toType);
        if (prev != null && prev != toType) {
            String title = switch (toType) {
                case SAFEZONE -> GuiTheme.SUCCESS + "<bold>SAFEZONE</bold>";
                case FRACTUREZONE -> GuiTheme.UNSTABLE + "<bold>⚡ FRACTURE ZONE ⚡</bold>";
                case WARZONE -> GuiTheme.DANGER + "<bold>⚔ WARZONE ⚔</bold>";
                case WILDERNESS -> GuiTheme.MUTED + "<bold>WILDERNESS</bold>";
            };
            String sub = switch (toType) {
                case SAFEZONE -> GuiTheme.MUTED + "PvP & Mob Damage Disabled";
                case FRACTUREZONE -> GuiTheme.GOLD + "Respawning Ores · 2x Mob Cash · No Elytras · PvP ON!";
                case WARZONE -> GuiTheme.GOLD + "PvP Active · Building Disabled · Kill Bonuses ON";
                case WILDERNESS -> GuiTheme.MUTED + "Unclaimed Territory · Build & Raid Freely";
            };
            p.showTitle(Title.title(GuiTheme.mm(title), GuiTheme.mm(sub),
                    Title.Times.times(Duration.ofMillis(150), Duration.ofMillis(1400), Duration.ofMillis(350))));
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamageByEntity(EntityDamageByEntityEvent event) {
        if (getZoneTypeAt(event.getEntity().getLocation()) == ZoneType.SAFEZONE) {
            event.setCancelled(true);
            return;
        }
        Player attacker = null;
        if (event.getDamager() instanceof Player p) attacker = p;
        else if (event.getDamager() instanceof Projectile proj && proj.getShooter() instanceof Player p) attacker = p;
        if (attacker != null && getZoneTypeAt(attacker.getLocation()) == ZoneType.SAFEZONE && event.getEntity() instanceof Player) {
            event.setCancelled(true);
            attacker.sendActionBar(GuiTheme.mm(GuiTheme.DANGER + "PvP is disabled inside SafeZone!"));
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onAnyDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player p)) return;
        if (getZoneTypeAt(p.getLocation()) != ZoneType.SAFEZONE) return;
        if (event.getCause() == EntityDamageEvent.DamageCause.VOID) return;
        if (event.getCause() == EntityDamageEvent.DamageCause.FALL && !plugin.getConfig().getBoolean("zones.safezone-disable-fall-damage", true)) return;
        event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onHunger(FoodLevelChangeEvent event) {
        if (!plugin.getConfig().getBoolean("zones.safezone-disable-hunger", true)) return;
        if (event.getEntity() instanceof Player p && getZoneTypeAt(p.getLocation()) == ZoneType.SAFEZONE) {
            if (event.getFoodLevel() < p.getFoodLevel()) event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        Player p = event.getPlayer();
        Block b = event.getBlock();
        ZoneType zt = getZoneTypeAt(b.getLocation());

        // Inside FRACTUREZONE, players can mine ores and they auto-regenerate after 45s!
        if (zt == ZoneType.FRACTUREZONE && REGEN_ORES.contains(b.getType())) {
            Material original = b.getType();
            Location loc = b.getLocation().clone();
            long regenSecs = Math.max(10L, plugin.getConfig().getLong("zones.fracturezone-ore-respawn-seconds", 45L));
            Bukkit.getScheduler().runTask(plugin, () -> loc.getBlock().setType(Material.BEDROCK, false));
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (loc.getBlock().getType() == Material.BEDROCK) {
                    loc.getBlock().setType(original, false);
                    loc.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, loc.clone().add(0.5, 0.5, 0.5), 6, 0.3, 0.3, 0.3, 0.01);
                }
            }, regenSecs * 20L);
            return;
        }

        if (p.hasPermission("fractured.zones.bypass")) return;
        if (zt == ZoneType.SAFEZONE || zt == ZoneType.FRACTUREZONE
                || (zt == ZoneType.WARZONE && !plugin.getConfig().getBoolean("zones.warzone-allow-building", false))) {
            event.setCancelled(true);
            p.sendActionBar(GuiTheme.mm(GuiTheme.DANGER + "You cannot break blocks in " + zt.name() + "!"));
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) {
        if (event.getPlayer().hasPermission("fractured.zones.bypass")) return;
        ZoneType zt = getZoneTypeAt(event.getBlock().getLocation());
        if (zt == ZoneType.SAFEZONE || zt == ZoneType.FRACTUREZONE
                || (zt == ZoneType.WARZONE && !plugin.getConfig().getBoolean("zones.warzone-allow-building", false))) {
            event.setCancelled(true);
            event.getPlayer().sendActionBar(GuiTheme.mm(GuiTheme.DANGER + "You cannot place blocks in " + zt.name() + "!"));
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onExplode(EntityExplodeEvent event) {
        event.blockList().removeIf(b -> {
            ZoneType zt = getZoneTypeAt(b.getLocation());
            return zt == ZoneType.SAFEZONE || zt == ZoneType.FRACTUREZONE
                    || (zt == ZoneType.WARZONE && !plugin.getConfig().getBoolean("zones.warzone-allow-building", false));
        });
    }

    @EventHandler(ignoreCancelled = true)
    public void onMobSpawn(CreatureSpawnEvent event) {
        if (event.getEntity() instanceof Monster && getZoneTypeAt(event.getLocation()) == ZoneType.SAFEZONE) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onFractureZoneMobKill(EntityDeathEvent event) {
        if (!(event.getEntity() instanceof Monster)) return;
        Player killer = event.getEntity().getKiller();
        if (killer == null) return;
        if (getZoneTypeAt(event.getEntity().getLocation()) != ZoneType.FRACTUREZONE) return;
        long cash = MoneyUtil.parseCents(plugin.getConfig().getString("zones.fracturezone-mob-cash", "250.00"));
        if (cash > 0) {
            economy.deposit(killer.getUniqueId(), cash, "fracturezone:mob");
            killer.sendActionBar(GuiTheme.mm(GuiTheme.UNSTABLE + "⚡ FractureZone 2x Mob Cash: " + GuiTheme.SUCCESS + "+" + MoneyUtil.format(economy.symbol(), cash)));
        }
    }

    @EventHandler
    public void onWarZoneKill(PlayerDeathEvent event) {
        Player victim = event.getEntity();
        Player killer = victim.getKiller();
        if (killer == null || killer.equals(victim)) return;
        ZoneType zt = getZoneTypeAt(victim.getLocation());
        if (zt != ZoneType.WARZONE && zt != ZoneType.FRACTUREZONE) return;
        long bonus = MoneyUtil.parseCents(plugin.getConfig().getString("zones.warzone-pvp-kill-bonus", "1500.00"));
        if (zt == ZoneType.FRACTUREZONE) bonus *= 2L;
        if (bonus > 0) {
            economy.deposit(killer.getUniqueId(), bonus, "warzone:kill:" + victim.getName());
            killer.sendMessage(GuiTheme.mm(GuiTheme.GOLD + "⚔ " + zt.name() + " Kill Bonus: " + GuiTheme.SUCCESS + "+" + MoneyUtil.format(economy.symbol(), bonus)));
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        lastZone.remove(e.getPlayer().getUniqueId());
    }
}
