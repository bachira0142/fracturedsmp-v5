package com.fracturedsmp.modules.world;

import com.fracturedsmp.core.integrations.DiscordBridge;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.modules.events.FractureDealerService;
import com.fracturedsmp.storage.DatabaseManager;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.TextDisplay;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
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
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;

public final class LootShrineService {
    public static final class Shrine {
        public final String name;
        public final String world;
        public final int x;
        public final int y;
        public final int z;
        public long nextRefill;

        public Shrine(String name, String world, int x, int y, int z, long nextRefill) {
            this.name = name;
            this.world = world;
            this.x = x;
            this.y = y;
            this.z = z;
            this.nextRefill = nextRefill;
        }
    }

    private final Plugin plugin;
    private final DatabaseManager db;
    private final FractureDealerService dealer;
    private final DiscordBridge discord;
    private final NamespacedKey shrineHoloKey;
    private final Random random = new Random();
    private final Map<String, Shrine> shrines = new ConcurrentHashMap<>();
    private BukkitTask ticker;

    public LootShrineService(Plugin plugin, DatabaseManager db, FractureDealerService dealer, DiscordBridge discord) {
        this.plugin = plugin;
        this.db = db;
        this.dealer = dealer;
        this.discord = discord;
        this.shrineHoloKey = new NamespacedKey(plugin, "loot_shrine_holo");
    }

    public void reload() {
        shrines.clear();
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("SELECT name, world, x, y, z, next_refill FROM loot_shrines");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                Shrine s = new Shrine(rs.getString(1).toLowerCase(Locale.ROOT), rs.getString(2), rs.getInt(3), rs.getInt(4), rs.getInt(5), rs.getLong(6));
                shrines.put(s.name, s);
            }
        } catch (SQLException ignored) {}
    }

    public void start() {
        ticker = Bukkit.getScheduler().runTaskTimer(plugin, this::tickShrines, 200L, 400L);
    }

    public void shutdown() {
        if (ticker != null) { ticker.cancel(); ticker = null; }
    }

    public List<Shrine> listShrines() { return new ArrayList<>(shrines.values()); }

    /** Builds a custom mini obsidian/amethyst Fracture Ruin at loc and registers its auto-refilling Shrine chest! */
    public String buildAndCreateShrine(String rawName, Location center) {
        if (center.getWorld() == null) return "Invalid world.";
        World w = center.getWorld();
        int bx = center.getBlockX();
        int by = center.getBlockY();
        int bz = center.getBlockZ();

        // 5x5 Ruined Obsidian Platform + 4 Crying Obsidian / Amethyst Pillars
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                Material floor = (Math.abs(dx) == 2 || Math.abs(dz) == 2) ? Material.CRYING_OBSIDIAN : Material.DEEPSLATE_BRICKS;
                w.getBlockAt(bx + dx, by - 1, bz + dz).setType(floor);
                for (int dy = 0; dy <= 3; dy++) w.getBlockAt(bx + dx, by + dy, bz + dz).setType(Material.AIR);
            }
        }
        int[][] corners = {{-2, -2}, {2, -2}, {-2, 2}, {2, 2}};
        for (int[] c : corners) {
            w.getBlockAt(bx + c[0], by, bz + c[1]).setType(Material.OBSIDIAN);
            w.getBlockAt(bx + c[0], by + 1, bz + c[1]).setType(Material.CRYING_OBSIDIAN);
            w.getBlockAt(bx + c[0], by + 2, bz + c[1]).setType(Material.AMETHYST_BLOCK);
        }
        w.getBlockAt(bx, by, bz).setType(Material.CHEST);
        return registerShrine(rawName, new Location(w, bx, by, bz));
    }

    public String registerShrine(String rawName, Location chestLoc) {
        String key = rawName.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_-]", "");
        if (key.isEmpty() || chestLoc.getWorld() == null) return "Invalid shrine name.";
        if (chestLoc.getBlock().getType() != Material.CHEST) chestLoc.getBlock().setType(Material.CHEST);

        long intervalMs = Math.max(10L, plugin.getConfig().getLong("shrines.refill-interval-minutes", 120L)) * 60_000L;
        Shrine s = new Shrine(key, chestLoc.getWorld().getName(), chestLoc.getBlockX(), chestLoc.getBlockY(), chestLoc.getBlockZ(), System.currentTimeMillis() + intervalMs);
        shrines.put(key, s);
        saveShrine(s);
        refillSingleShrine(s, false);
        updateShrineHologram(s);
        return null;
    }

    public boolean deleteShrine(String rawName) {
        String key = rawName.toLowerCase(Locale.ROOT);
        Shrine removed = shrines.remove(key);
        if (removed == null) return false;
        removeShrineHologram(removed);
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("DELETE FROM loot_shrines WHERE name = ?")) {
            ps.setString(1, key);
            ps.executeUpdate();
        } catch (SQLException ignored) {}
        return true;
    }

    public int refillAllNow(boolean announce) {
        long intervalMs = Math.max(10L, plugin.getConfig().getLong("shrines.refill-interval-minutes", 120L)) * 60_000L;
        int count = 0;
        for (Shrine s : shrines.values()) {
            s.nextRefill = System.currentTimeMillis() + intervalMs;
            saveShrine(s);
            if (refillSingleShrine(s, false)) count++;
            updateShrineHologram(s);
        }
        if (announce && count > 0) {
            Bukkit.broadcast(GuiTheme.mm(
                    GuiTheme.UNSTABLE + "<bold>🏛 LOOT SHRINES REFILLED!</bold> "
                    + GuiTheme.MUTED + "<white>" + count + " Fracture Ruin Shrine(s)</white> across the map just restocked PvP consumables! Run <white>/shrine list" + GuiTheme.MUTED + "!"
            ));
            if (discord != null) {
                discord.sendEmbed(DiscordBridge.Channel.EVENTS,
                        "🏛 Fracture Loot Shrines Refilled!",
                        "**" + count + " Loot Shrines** just restocked Golden Apples, Ender Pearls, Wind Charges & Relic Loot across `fracturedsmp.mcsh.gg`!",
                        10181046);
            }
        }
        return count;
    }

    private void tickShrines() {
        if (!plugin.getConfig().getBoolean("shrines.enabled", true) || shrines.isEmpty()) return;
        long now = System.currentTimeMillis();
        long intervalMs = Math.max(10L, plugin.getConfig().getLong("shrines.refill-interval-minutes", 120L)) * 60_000L;
        int refilled = 0;

        for (Shrine s : shrines.values()) {
            if (now >= s.nextRefill) {
                s.nextRefill = now + intervalMs;
                saveShrine(s);
                if (refillSingleShrine(s, false)) refilled++;
            }
            updateShrineHologram(s);
        }

        if (refilled > 0 && !Bukkit.getOnlinePlayers().isEmpty()) {
            Bukkit.broadcast(GuiTheme.mm(
                    GuiTheme.UNSTABLE + "<bold>🏛 LOOT SHRINES REFILLED!</bold> "
                    + GuiTheme.MUTED + "<white>" + refilled + " Loot Shrine(s)</white> restocked! Check <white>/shrine list</white> to hunt them!"
            ));
        }
    }

    private boolean refillSingleShrine(Shrine s, boolean announceSingle) {
        World w = Bukkit.getWorld(s.world);
        if (w == null) return false;
        Block b = w.getBlockAt(s.x, s.y, s.z);
        if (b.getType() != Material.CHEST) b.setType(Material.CHEST);
        if (!(b.getState() instanceof Chest chest)) return false;

        Inventory inv = chest.getBlockInventory();
        inv.clear();

        List<ItemStack> pool = List.of(
                new ItemStack(Material.GOLDEN_APPLE, 3 + random.nextInt(5)),
                new ItemStack(Material.ENDER_PEARL, 4 + random.nextInt(8)),
                new ItemStack(Material.WIND_CHARGE, 8 + random.nextInt(12)),
                new ItemStack(Material.EXPERIENCE_BOTTLE, 12 + random.nextInt(16)),
                new ItemStack(Material.OBSIDIAN, 8 + random.nextInt(12)),
                new ItemStack(Material.END_CRYSTAL, 2 + random.nextInt(4)),
                new ItemStack(Material.DIAMOND, 3 + random.nextInt(5)),
                new ItemStack(Material.TOTEM_OF_UNDYING, 1)
        );
        int rolls = 4 + random.nextInt(3);
        for (int i = 0; i < rolls; i++) {
            ItemStack pick = pool.get(random.nextInt(pool.size())).clone();
            inv.setItem(random.nextInt(inv.getSize()), pick);
        }
        // 20% chance to include a Fracture Relic Crate Key inside the shrine!
        if (random.nextDouble() < 0.20) {
            inv.setItem(13, dealer.createCrateKey(1));
        }

        Location fx = b.getLocation().add(0.5, 1.2, 0.5);
        w.spawnParticle(Particle.END_ROD, fx, 20, 0.6, 0.6, 0.6, 0.04);
        if (announceSingle) {
            Bukkit.broadcast(GuiTheme.mm(GuiTheme.UNSTABLE + "🏛 Loot Shrine <white>" + s.name + GuiTheme.MUTED + " refilled at <white>" + s.x + ", " + s.y + ", " + s.z));
        }
        return true;
    }

    private void updateShrineHologram(Shrine s) {
        World w = Bukkit.getWorld(s.world);
        if (w == null || !w.isChunkLoaded(s.x >> 4, s.z >> 4)) return;
        Location holoLoc = new Location(w, s.x + 0.5, s.y + 1.85, s.z + 0.5);
        long remSec = Math.max(0L, (s.nextRefill - System.currentTimeMillis()) / 1000L);
        String timeStr = (remSec / 3600) + "h " + ((remSec % 3600) / 60) + "m";
        var comp = GuiTheme.mm(
                GuiTheme.UNSTABLE + "<bold>🏛 LOOT SHRINE: " + s.name.toUpperCase(Locale.ROOT) + "</bold>\n"
                + GuiTheme.GOLD + "Next Refill: <white>" + timeStr
        );

        for (Entity e : w.getNearbyEntities(holoLoc, 1.5, 2.0, 1.5)) {
            if (e instanceof TextDisplay td && s.name.equals(td.getPersistentDataContainer().get(shrineHoloKey, PersistentDataType.STRING))) {
                td.text(comp);
                return;
            }
        }
        w.spawn(holoLoc, TextDisplay.class, td -> {
            td.text(comp);
            td.setBillboard(Display.Billboard.CENTER);
            td.setShadowed(true);
            td.setBackgroundColor(Color.fromARGB(150, 20, 14, 42));
            td.getPersistentDataContainer().set(shrineHoloKey, PersistentDataType.STRING, s.name);
        });
    }

    private void removeShrineHologram(Shrine s) {
        World w = Bukkit.getWorld(s.world);
        if (w == null) return;
        Location holoLoc = new Location(w, s.x + 0.5, s.y + 1.85, s.z + 0.5);
        for (Entity e : w.getNearbyEntities(holoLoc, 2.0, 2.5, 2.0)) {
            if (e instanceof TextDisplay td && s.name.equals(td.getPersistentDataContainer().get(shrineHoloKey, PersistentDataType.STRING))) {
                td.remove();
            }
        }
    }

    private void saveShrine(Shrine s) {
        String sql = db.isMysql()
                ? "INSERT INTO loot_shrines (name, world, x, y, z, next_refill) VALUES (?, ?, ?, ?, ?, ?) ON DUPLICATE KEY UPDATE world=VALUES(world), x=VALUES(x), y=VALUES(y), z=VALUES(z), next_refill=VALUES(next_refill)"
                : "INSERT INTO loot_shrines (name, world, x, y, z, next_refill) VALUES (?, ?, ?, ?, ?, ?) ON CONFLICT(name) DO UPDATE SET world=excluded.world, x=excluded.x, y=excluded.y, z=excluded.z, next_refill=excluded.next_refill";
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, s.name);
            ps.setString(2, s.world);
            ps.setInt(3, s.x);
            ps.setInt(4, s.y);
            ps.setInt(5, s.z);
            ps.setLong(6, s.nextRefill);
            ps.executeUpdate();
        } catch (SQLException ignored) {}
    }
}
