package com.fracturedsmp.modules.areas;

import com.fracturedsmp.core.config.SoundProfile;
import com.fracturedsmp.core.module.ModuleManager;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.storage.DatabaseManager;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.bukkit.projectiles.ProjectileSource;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Cuboid Lobby & World areas ported from FracturedSMP v3.
 * Works alongside v5's radius-based ZoneService with configurable per-area protections and Area Shard wand.
 */
public final class AreasModule implements Listener {
    private record Corner(String world, int x, int y, int z) {}

    private final Plugin plugin;
    private final ModuleManager modules;
    private final AreaService areas;
    private final SoundProfile sounds;
    private final Map<UUID, Corner> firstCorner = new ConcurrentHashMap<>();
    private final Map<UUID, Corner> secondCorner = new ConcurrentHashMap<>();

    private volatile boolean lobbyNoDamage = true;
    private volatile boolean lobbyNoHunger = true;
    private volatile boolean lobbyNoPvp = true;
    private volatile boolean lobbyNoBlockPlace = true;
    private volatile boolean lobbyNoBlockBreak = true;
    private volatile boolean lobbyNoDrop = true;
    private volatile boolean worldPvp = true;
    private volatile boolean worldDamage = true;

    public AreasModule(Plugin plugin, DatabaseManager db, ModuleManager modules, SoundProfile sounds) {
        this.plugin = plugin;
        this.modules = modules;
        this.areas = new AreaService(plugin, db);
        this.sounds = sounds;
    }

    public void reload() {
        var cfg = plugin.getConfig();
        lobbyNoDamage = cfg.getBoolean("areas.lobby.no-damage", true);
        lobbyNoHunger = cfg.getBoolean("areas.lobby.no-hunger", true);
        lobbyNoPvp = cfg.getBoolean("areas.lobby.no-pvp", true);
        lobbyNoBlockPlace = cfg.getBoolean("areas.lobby.no-block-place", true);
        lobbyNoBlockBreak = cfg.getBoolean("areas.lobby.no-block-break", true);
        lobbyNoDrop = cfg.getBoolean("areas.lobby.no-drop", true);
        worldPvp = cfg.getBoolean("areas.world.pvp", true);
        worldDamage = cfg.getBoolean("areas.world.damage", true);
        areas.reload();
    }

    public AreaService service() {
        return areas;
    }

    public String getAreaLabel(Location location) {
        return areas.at(location).map(a -> a.name() + " (" + a.type().name() + ")").orElse("Wilderness");
    }

    public void giveWand(Player player) {
        player.getInventory().addItem(AreaCustomItems.areaShard());
        sounds.play(player, SoundProfile.Cue.SUCCESS);
        player.sendMessage(GuiTheme.mm(GuiTheme.PRIMARY + "<bold>AREA WAND</bold> <#475569>» "
                + GuiTheme.SUCCESS + "Given Area Shard! Left-click Corner 1, Right-click Corner 2, then run <white>/area create <name> <lobby|world></white>."));
    }

    public String createFromSelection(Player player, String rawName, String rawType) {
        if (rawName == null || !rawName.matches("[a-zA-Z0-9_-]{2,28}")) {
            return "Area name must be 2-28 alphanumeric characters (- or _ allowed).";
        }
        Optional<Area.Type> typeOpt = Area.Type.fromString(rawType);
        if (typeOpt.isEmpty()) {
            return "Area type must be 'lobby' or 'world'.";
        }
        Corner c1 = firstCorner.get(player.getUniqueId());
        Corner c2 = secondCorner.get(player.getUniqueId());
        if (c1 == null || c2 == null) {
            return "Select both corners first using the Area Shard (/area wand).";
        }
        if (!c1.world().equalsIgnoreCase(c2.world())) {
            return "Both corners must be in the same world.";
        }
        Area area = new Area(
                rawName,
                typeOpt.get(),
                c1.world(),
                Math.min(c1.x(), c2.x()),
                Math.min(c1.y(), c2.y()),
                Math.min(c1.z(), c2.z()),
                Math.max(c1.x(), c2.x()),
                Math.max(c1.y(), c2.y()),
                Math.max(c1.z(), c2.z()),
                System.currentTimeMillis());
        if (!areas.save(area)) {
            return "Database error while saving area.";
        }
        sounds.play(player, SoundProfile.Cue.SUCCESS);
        return null;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onWandInteract(PlayerInteractEvent event) {
        if (!modules.isEnabled("areas")) return;
        ItemStack item = event.getItem();
        if (!AreaCustomItems.isAreaShard(item)) return;
        Player player = event.getPlayer();
        if (!player.hasPermission("fractured.areas.manage")) return;
        Block block = event.getClickedBlock();
        if (block == null) return;

        if (event.getAction() == Action.LEFT_CLICK_BLOCK) {
            event.setCancelled(true);
            Corner c = new Corner(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
            firstCorner.put(player.getUniqueId(), c);
            sounds.play(player, SoundProfile.Cue.CLICK);
            player.sendMessage(GuiTheme.mm(GuiTheme.ACCENT + "Corner 1 set at <white>" + c.x() + ", " + c.y() + ", " + c.z() + "</white> (" + c.world() + ")."));
        } else if (event.getAction() == Action.RIGHT_CLICK_BLOCK) {
            event.setCancelled(true);
            Corner c = new Corner(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
            secondCorner.put(player.getUniqueId(), c);
            sounds.play(player, SoundProfile.Cue.CLICK);
            player.sendMessage(GuiTheme.mm(GuiTheme.ACCENT + "Corner 2 set at <white>" + c.x() + ", " + c.y() + ", " + c.z() + "</white> (" + c.world() + ")."));
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        if (!modules.isEnabled("areas")) return;
        Player player = event.getPlayer();
        if (player.hasPermission("fractured.areas.bypass")) return;
        Optional<Area> area = areas.at(event.getBlock().getLocation());
        if (area.isPresent() && area.get().type() == Area.Type.LOBBY && lobbyNoBlockBreak) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) {
        if (!modules.isEnabled("areas")) return;
        Player player = event.getPlayer();
        if (player.hasPermission("fractured.areas.bypass")) return;
        Optional<Area> area = areas.at(event.getBlock().getLocation());
        if (area.isPresent() && area.get().type() == Area.Type.LOBBY && lobbyNoBlockPlace) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent event) {
        if (!modules.isEnabled("areas")) return;
        Player player = event.getPlayer();
        if (player.hasPermission("fractured.areas.bypass")) return;
        Optional<Area> area = areas.at(player.getLocation());
        if (area.isPresent() && area.get().type() == Area.Type.LOBBY && lobbyNoDrop) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHunger(FoodLevelChangeEvent event) {
        if (!modules.isEnabled("areas")) return;
        if (!(event.getEntity() instanceof Player player)) return;
        Optional<Area> area = areas.at(player.getLocation());
        if (area.isPresent() && area.get().type() == Area.Type.LOBBY && lobbyNoHunger && event.getFoodLevel() < player.getFoodLevel()) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        if (!modules.isEnabled("areas")) return;
        if (!(event.getEntity() instanceof Player player)) return;
        Optional<Area> area = areas.at(player.getLocation());
        if (area.isEmpty()) return;
        if (area.get().type() == Area.Type.LOBBY && lobbyNoDamage) {
            event.setCancelled(true);
        } else if (area.get().type() == Area.Type.WORLD && !worldDamage) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPvp(EntityDamageByEntityEvent event) {
        if (!modules.isEnabled("areas")) return;
        if (!(event.getEntity() instanceof Player victim)) return;
        Player attacker = null;
        if (event.getDamager() instanceof Player p) {
            attacker = p;
        } else if (event.getDamager() instanceof Projectile proj) {
            ProjectileSource src = proj.getShooter();
            if (src instanceof Player p) attacker = p;
        }
        if (attacker == null || attacker.equals(victim)) return;

        Optional<Area> victimArea = areas.at(victim.getLocation());
        Optional<Area> attackerArea = areas.at(attacker.getLocation());
        if ((victimArea.isPresent() && victimArea.get().type() == Area.Type.LOBBY && lobbyNoPvp)
                || (attackerArea.isPresent() && attackerArea.get().type() == Area.Type.LOBBY && lobbyNoPvp)) {
            event.setCancelled(true);
            return;
        }
        if (victimArea.isPresent() && victimArea.get().type() == Area.Type.WORLD && !worldPvp) {
            event.setCancelled(true);
        }
    }
}
