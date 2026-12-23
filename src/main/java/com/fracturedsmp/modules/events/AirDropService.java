package com.fracturedsmp.modules.events;

import com.fracturedsmp.core.bossbar.BossBarAnnouncer;
import com.fracturedsmp.core.integrations.CoreProtectBridge;
import com.fracturedsmp.core.integrations.DiscordBridge;
import com.fracturedsmp.core.integrations.WorldGuardBridge;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.economy.EconomyService;
import com.fracturedsmp.economy.MoneyUtil;
import com.fracturedsmp.modules.zones.ZoneService;
import net.kyori.adventure.bossbar.BossBar;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.Random;

public final class AirDropService implements Listener {
    private final Plugin plugin;
    private final ZoneService zones;
    private final EconomyService economy;
    private final BossBarAnnouncer announcer;
    private WorldGuardBridge worldGuard;
    private CoreProtectBridge coreProtect;
    private DiscordBridge discord;
    private final Random random = new Random();

    private volatile Location activeDrop;
    private BukkitTask autoTask;
    private BukkitTask beaconTask;

    public AirDropService(Plugin plugin, ZoneService zones, EconomyService economy, BossBarAnnouncer announcer) {
        this.plugin = plugin;
        this.zones = zones;
        this.economy = economy;
        this.announcer = announcer;
    }

    public void setIntegrations(WorldGuardBridge worldGuard, CoreProtectBridge coreProtect, DiscordBridge discord) {
        this.worldGuard = worldGuard;
        this.coreProtect = coreProtect;
        this.discord = discord;
    }

    public void start() {
        long mins = Math.max(5L, plugin.getConfig().getLong("airdrops.interval-minutes", 45));
        autoTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (!plugin.getConfig().getBoolean("airdrops.enabled", true)) return;
            int minOnline = plugin.getConfig().getInt("airdrops.min-players-online", 2);
            if (Bukkit.getOnlinePlayers().size() >= minOnline) {
                spawnAirDrop(null);
            }
        }, mins * 1200L, mins * 1200L);

        beaconTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            Location drop = activeDrop;
            if (drop == null || drop.getWorld() == null) return;
            if (drop.getBlock().getType() != Material.CHEST) {
                activeDrop = null;
                return;
            }
            for (double y = 1.0; y <= 24.0; y += 2.0) {
                drop.getWorld().spawnParticle(Particle.END_ROD, drop.clone().add(0.5, y, 0.5), 1, 0.05, 0.05, 0.05, 0.01);
            }
        }, 20L, 20L);
    }

    public void shutdown() {
        if (autoTask != null) { autoTask.cancel(); autoTask = null; }
        if (beaconTask != null) { beaconTask.cancel(); beaconTask = null; }
    }

    public Location getActiveDrop() {
        return activeDrop;
    }

    public Location spawnAirDrop(Location forcedCenter) {
        Location target = forcedCenter;
        if (target == null) {
            ZoneService.Zone warzone = zones.getWarZone();
            World w = warzone != null ? Bukkit.getWorld(warzone.world()) : (Bukkit.getWorlds().isEmpty() ? null : Bukkit.getWorlds().getFirst());
            if (w == null) return null;
            double cx = warzone != null ? warzone.centerX() : w.getSpawnLocation().getX();
            double cz = warzone != null ? warzone.centerZ() : w.getSpawnLocation().getZ();
            double maxR = warzone != null ? Math.max(40.0, warzone.radius() - 8.0) : 400.0;
            double minR = Math.min(40.0, maxR * 0.4);

            for (int tries = 0; tries < 20; tries++) {
                double angle = random.nextDouble() * Math.PI * 2.0;
                double dist = minR + random.nextDouble() * (maxR - minR);
                int x = (int) Math.round(cx + Math.cos(angle) * dist);
                int z = (int) Math.round(cz + Math.sin(angle) * dist);
                int y = w.getHighestBlockYAt(x, z);
                Location cand = new Location(w, x, y + 1, z);
                if (zones.getZoneTypeAt(cand) == ZoneService.ZoneType.SAFEZONE) continue;
                if (worldGuard != null && !worldGuard.isPvpAllowed(cand)) continue;
                target = cand;
                break;
            }
        }
        if (target == null || target.getWorld() == null) return null;

        Block b = target.getBlock();
        b.setType(Material.CHEST, true);
        if (coreProtect != null) coreProtect.logPlacement("#airdrop", b.getLocation(), Material.CHEST, b.getBlockData());
        if (b.getState() instanceof Chest chest) {
            Inventory inv = chest.getBlockInventory();
            inv.setItem(11, new ItemStack(Material.TOTEM_OF_UNDYING, 1));
            inv.setItem(12, new ItemStack(Material.DIAMOND, 6 + random.nextInt(10)));
            inv.setItem(13, new ItemStack(Material.GOLDEN_APPLE, 4 + random.nextInt(5)));
            inv.setItem(14, new ItemStack(Material.END_CRYSTAL, 2 + random.nextInt(4)));
            inv.setItem(15, new ItemStack(Material.NETHERITE_SCRAP, 1 + random.nextInt(2)));
            inv.setItem(22, new ItemStack(Material.WIND_CHARGE, 16));
        }

        target.getWorld().strikeLightningEffect(target);
        target.getWorld().playSound(target, Sound.ENTITY_ENDER_DRAGON_GROWL, 1.5f, 0.9f);
        this.activeDrop = target.clone();

        String coords = target.getBlockX() + ", " + target.getBlockY() + ", " + target.getBlockZ();
        Bukkit.broadcast(GuiTheme.mm(GuiTheme.UNSTABLE + "<bold>📦 SUPPLY AIRDROP!</bold> "
                + GuiTheme.MUTED + "A high-tier crate dropped at <white>" + coords + GuiTheme.MUTED + " (" + target.getWorld().getName() + ")!"));
        announcer.broadcastTimed(GuiTheme.UNSTABLE + "<bold>📦 AIRDROP AT " + coords + "</bold>", BossBar.Color.YELLOW, 15);
        if (discord != null) discord.sendEmbed(DiscordBridge.Channel.EVENTS, "Supply AirDrop Landed!", "High-tier loot crate dropped at **" + coords + "** (" + target.getWorld().getName() + ")!", 16753920);
        return target;
    }

    @EventHandler
    public void onOpenDrop(PlayerInteractEvent event) {
        Location drop = activeDrop;
        if (drop == null || event.getClickedBlock() == null) return;
        if (!event.getClickedBlock().getLocation().equals(drop.getBlock().getLocation())) return;

        activeDrop = null;
        Player p = event.getPlayer();
        long bonus = MoneyUtil.parseCents(plugin.getConfig().getString("airdrops.cash-bonus", "25000.00"));
        if (bonus > 0) {
            economy.deposit(p.getUniqueId(), bonus, "airdrop:claim");
            Bukkit.broadcast(GuiTheme.mm(GuiTheme.GOLD + "📦 <white>" + p.getName() + GuiTheme.MUTED
                    + " reached the Supply AirDrop first and claimed " + GuiTheme.SUCCESS + MoneyUtil.format(economy.symbol(), bonus) + GuiTheme.MUTED + "!"));
        }
    }
}
