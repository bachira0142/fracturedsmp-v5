package com.fracturedsmp.modules.combat;

import com.fracturedsmp.core.combat.CombatTagService;
import com.fracturedsmp.core.config.SoundProfile;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.storage.DatabaseManager;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.Vector;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Spawn "Fracture Pit" — drop-down instant PvP arena directly beneath Spawn
 * with Jump Pads back up that automatically lock out while Combat-Tagged!
 */
public final class FracturePitService implements Listener {
    public record PitBounds(String world, double cx, double cy, double cz, double radius) {
        public boolean contains(Location loc) {
            if (loc == null || loc.getWorld() == null || !loc.getWorld().getName().equalsIgnoreCase(world)) return false;
            double dx = loc.getX() - cx;
            double dz = loc.getZ() - cz;
            return (dx * dx + dz * dz) <= (radius * radius) && loc.getY() <= (cy + 8.0);
        }
    }

    private final Plugin plugin;
    private final DatabaseManager db;
    private final CombatTagService combat;
    private final SoundProfile sounds;

    private volatile PitBounds pit;
    private final Set<String> jumpPads = ConcurrentHashMap.newKeySet();
    private final Map<UUID, Long> padCooldown = new ConcurrentHashMap<>();

    public FracturePitService(Plugin plugin, DatabaseManager db, CombatTagService combat, SoundProfile sounds) {
        this.plugin = plugin;
        this.db = db;
        this.combat = combat;
        this.sounds = sounds;
    }

    public void reload() {
        jumpPads.clear();
        pit = null;
        try (Connection c = db.getConnection()) {
            try (PreparedStatement ps = c.prepareStatement("SELECT v FROM server_kv WHERE k = 'fracture_pit'");
                 ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    String[] p = rs.getString(1).split(",");
                    if (p.length == 5) {
                        pit = new PitBounds(p[0], Double.parseDouble(p[1]), Double.parseDouble(p[2]), Double.parseDouble(p[3]), Double.parseDouble(p[4]));
                    }
                }
            }
            try (PreparedStatement ps = c.prepareStatement("SELECT loc_key FROM fracture_pit_pads");
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) jumpPads.add(rs.getString(1));
            }
        } catch (Exception ignored) {}
    }

    public PitBounds getPit() { return pit; }
    public int padCount() { return jumpPads.size(); }

    public boolean isInPit(Location loc) {
        PitBounds b = pit;
        return plugin.getConfig().getBoolean("fracture-pit.enabled", true) && b != null && b.contains(loc);
    }

    public boolean setPit(Location center, double radius) {
        if (center.getWorld() == null || radius < 4.0) return false;
        PitBounds b = new PitBounds(center.getWorld().getName(), center.getX(), center.getY(), center.getZ(), radius);
        this.pit = b;
        String val = b.world() + "," + b.cx() + "," + b.cy() + "," + b.cz() + "," + b.radius();
        String sql = db.isMysql()
                ? "INSERT INTO server_kv (k, v) VALUES ('fracture_pit', ?) ON DUPLICATE KEY UPDATE v = VALUES(v)"
                : "INSERT INTO server_kv (k, v) VALUES ('fracture_pit', ?) ON CONFLICT(k) DO UPDATE SET v = excluded.v";
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, val);
            ps.executeUpdate();
            return true;
        } catch (SQLException e) {
            return false;
        }
    }

    public void clearPit() {
        pit = null;
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("DELETE FROM server_kv WHERE k = 'fracture_pit'")) {
            ps.executeUpdate();
        } catch (SQLException ignored) {}
    }

    public boolean addJumpPad(Location loc) {
        if (loc.getWorld() == null) return false;
        String key = blockKey(loc);
        // Visually mark the jump pad with an Emerald Block + Gold Pressure Plate
        loc.clone().subtract(0, 1, 0).getBlock().setType(Material.EMERALD_BLOCK);
        loc.getBlock().setType(Material.LIGHT_WEIGHTED_PRESSURE_PLATE);
        jumpPads.add(key);
        String sql = db.isMysql()
                ? "INSERT IGNORE INTO fracture_pit_pads (loc_key, world, x, y, z) VALUES (?, ?, ?, ?, ?)"
                : "INSERT OR IGNORE INTO fracture_pit_pads (loc_key, world, x, y, z) VALUES (?, ?, ?, ?, ?)";
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, key);
            ps.setString(2, loc.getWorld().getName());
            ps.setInt(3, loc.getBlockX());
            ps.setInt(4, loc.getBlockY());
            ps.setInt(5, loc.getBlockZ());
            ps.executeUpdate();
            return true;
        } catch (SQLException e) {
            return false;
        }
    }

    public int clearJumpPads() {
        int n = jumpPads.size();
        jumpPads.clear();
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("DELETE FROM fracture_pit_pads")) {
            ps.executeUpdate();
        } catch (SQLException ignored) {}
        return n;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        if (!plugin.getConfig().getBoolean("fracture-pit.enabled", true)) return;
        if (event.getFrom().getBlockX() == event.getTo().getBlockX()
                && event.getFrom().getBlockY() == event.getTo().getBlockY()
                && event.getFrom().getBlockZ() == event.getTo().getBlockZ()) return;

        Player p = event.getPlayer();
        Location to = event.getTo();
        boolean isPad = jumpPads.contains(blockKey(to))
                || (isInPit(to) && to.getBlock().getType() == Material.LIGHT_WEIGHTED_PRESSURE_PLATE
                && to.clone().subtract(0, 1, 0).getBlock().getType() == Material.EMERALD_BLOCK);
        if (!isPad) return;

        long now = System.currentTimeMillis();
        if (now < padCooldown.getOrDefault(p.getUniqueId(), 0L)) return;

        if (combat.isInCombat(p.getUniqueId()) && !p.hasPermission("fractured.combat.bypass")) {
            padCooldown.put(p.getUniqueId(), now + 1200L);
            sounds.play(p, SoundProfile.Cue.ERROR);
            p.sendActionBar(GuiTheme.mm(GuiTheme.DANGER + "⚔ Jump Pads are LOCKED while Combat-Tagged (" + combat.remainingSeconds(p.getUniqueId()) + "s)!"));
            return;
        }

        padCooldown.put(p.getUniqueId(), now + 1500L);
        double vy = plugin.getConfig().getDouble("fracture-pit.jump-pad-boost-y", 1.55);
        double vf = plugin.getConfig().getDouble("fracture-pit.jump-pad-forward", 0.65);
        Vector dir = p.getLocation().getDirection().setY(0);
        if (dir.lengthSquared() > 0.01) dir.normalize().multiply(vf);
        p.setVelocity(dir.setY(vy));
        p.getWorld().spawnParticle(Particle.CLOUD, to.clone().add(0, 0.2, 0), 14, 0.35, 0.1, 0.35, 0.06);
        p.playSound(to, Sound.ENTITY_WIND_CHARGE_WIND_BURST, 0.9f, 1.25f);
        p.sendActionBar(GuiTheme.mm(GuiTheme.SUCCESS + "▲ Launched back toward Spawn!"));
    }

    private static String blockKey(Location l) {
        return (l.getWorld() == null ? "world" : l.getWorld().getName()) + ":" + l.getBlockX() + ":" + l.getBlockY() + ":" + l.getBlockZ();
    }
}
