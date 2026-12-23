package com.fracturedsmp.core.perf;

import com.fracturedsmp.core.config.SoundProfile;
import com.fracturedsmp.core.ui.GuiTheme;
import org.bukkit.Chunk;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Hopper;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Minecart;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.BlockRedstoneEvent;
import org.bukkit.event.entity.EntityPlaceEvent;
import org.bukkit.event.vehicle.VehicleCreateEvent;
import org.bukkit.plugin.Plugin;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class ChunkLimiterService implements Listener {
    private static final class PulseWindow {
        long secondBucket;
        int count;
    }

    private final Plugin plugin;
    private final SoundProfile sounds;
    private final Map<Long, PulseWindow> redstonePulses = new ConcurrentHashMap<>();

    public ChunkLimiterService(Plugin plugin, SoundProfile sounds) {
        this.plugin = plugin;
        this.sounds = sounds;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) {
        if (!plugin.getConfig().getBoolean("chunk-limits.enabled", true)) return;
        Player p = event.getPlayer();
        if (p.hasPermission("fractured.chunklimits.bypass")) return;

        Material m = event.getBlockPlaced().getType();
        Chunk chunk = event.getBlockPlaced().getChunk();

        if (m == Material.HOPPER) {
            int max = Math.max(1, plugin.getConfig().getInt("chunk-limits.max-hoppers-per-chunk", 24));
            int count = 0;
            for (BlockState tile : chunk.getTileEntities()) {
                if (tile instanceof Hopper) count++;
            }
            if (count > max) {
                event.setCancelled(true);
                sounds.play(p, SoundProfile.Cue.ERROR);
                p.sendActionBar(GuiTheme.mm(GuiTheme.DANGER + "⚠ Chunk limit reached: Max <white>" + max + " Hoppers</white> per chunk!"));
            }
            return;
        }

        if (m == Material.PISTON || m == Material.STICKY_PISTON) {
            int max = Math.max(1, plugin.getConfig().getInt("chunk-limits.max-pistons-per-chunk", 16));
            int count = countBlocksInChunk(chunk, Material.PISTON, Material.STICKY_PISTON);
            if (count > max) {
                event.setCancelled(true);
                sounds.play(p, SoundProfile.Cue.ERROR);
                p.sendActionBar(GuiTheme.mm(GuiTheme.DANGER + "⚠ Chunk limit reached: Max <white>" + max + " Pistons</white> per chunk!"));
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityPlace(EntityPlaceEvent event) {
        if (!plugin.getConfig().getBoolean("chunk-limits.enabled", true)) return;
        Player p = event.getPlayer();
        if (p != null && p.hasPermission("fractured.chunklimits.bypass")) return;

        Entity placed = event.getEntity();
        Chunk chunk = placed.getLocation().getChunk();

        if (placed instanceof ArmorStand) {
            int max = Math.max(1, plugin.getConfig().getInt("chunk-limits.max-armor-stands-per-chunk", 12));
            int count = 0;
            for (Entity e : chunk.getEntities()) if (e instanceof ArmorStand) count++;
            if (count >= max) {
                event.setCancelled(true);
                if (p != null) {
                    sounds.play(p, SoundProfile.Cue.ERROR);
                    p.sendActionBar(GuiTheme.mm(GuiTheme.DANGER + "⚠ Chunk limit reached: Max <white>" + max + " Armor Stands</white> per chunk!"));
                }
            }
        } else if (placed instanceof Minecart) {
            int max = Math.max(1, plugin.getConfig().getInt("chunk-limits.max-minecarts-per-chunk", 12));
            int count = 0;
            for (Entity e : chunk.getEntities()) if (e instanceof Minecart) count++;
            if (count >= max) {
                event.setCancelled(true);
                if (p != null) {
                    sounds.play(p, SoundProfile.Cue.ERROR);
                    p.sendActionBar(GuiTheme.mm(GuiTheme.DANGER + "⚠ Chunk limit reached: Max <white>" + max + " Minecarts</white> per chunk!"));
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onVehicleCreate(VehicleCreateEvent event) {
        if (!plugin.getConfig().getBoolean("chunk-limits.enabled", true)) return;
        if (!(event.getVehicle() instanceof Minecart)) return;
        int max = Math.max(1, plugin.getConfig().getInt("chunk-limits.max-minecarts-per-chunk", 12));
        int count = 0;
        for (Entity e : event.getVehicle().getLocation().getChunk().getEntities()) {
            if (e instanceof Minecart) count++;
        }
        if (count >= max) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onRedstonePulse(BlockRedstoneEvent event) {
        if (!plugin.getConfig().getBoolean("chunk-limits.enabled", true)) return;
        if (event.getNewCurrent() == event.getOldCurrent()) return;
        int maxPerSec = plugin.getConfig().getInt("chunk-limits.max-redstone-pulses-per-sec", 40);
        if (maxPerSec <= 0) return;

        Chunk c = event.getBlock().getChunk();
        long key = (((long) c.getX()) << 32) ^ (c.getZ() & 0xffffffffL);
        long nowSec = System.currentTimeMillis() / 1000L;

        PulseWindow w = redstonePulses.computeIfAbsent(key, k -> new PulseWindow());
        if (w.secondBucket != nowSec) {
            w.secondBucket = nowSec;
            w.count = 1;
            return;
        }
        w.count++;
        if (w.count > maxPerSec) {
            event.setNewCurrent(0);
        }
    }

    private static int countBlocksInChunk(Chunk chunk, Material m1, Material m2) {
        int count = 0;
        int minY = chunk.getWorld().getMinHeight();
        int maxY = chunk.getWorld().getMaxHeight();
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                for (int y = minY; y < maxY; y++) {
                    Block b = chunk.getBlock(x, y, z);
                    Material t = b.getType();
                    if (t == m1 || t == m2) count++;
                }
            }
        }
        return count;
    }
}
