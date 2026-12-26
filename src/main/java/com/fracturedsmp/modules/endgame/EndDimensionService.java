package com.fracturedsmp.modules.endgame;

import com.fracturedsmp.core.bossbar.BossBarAnnouncer;
import com.fracturedsmp.core.integrations.DiscordBridge;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.modules.events.CommunityMilestoneService;
import com.fracturedsmp.modules.factions.FactionService;
import com.fracturedsmp.storage.DatabaseManager;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerPortalEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;

public final class EndDimensionService implements Listener {
    private static final String KV_UNLOCK_AT = "end_unlock_at";

    private final Plugin plugin;
    private final DatabaseManager db;
    private final BossBarAnnouncer announcer;
    private final DiscordBridge discord;
    private CommunityMilestoneService milestones;
    private FactionService factions;

    private volatile long unlockAtMillis = 0L; // 0 = unlocked
    private BukkitTask eggBuffTask;
    private BukkitTask eggBroadcastTask;
    private BukkitTask unlockCheckTask;

    public EndDimensionService(Plugin plugin, DatabaseManager db, BossBarAnnouncer announcer, DiscordBridge discord) {
        this.plugin = plugin;
        this.db = db;
        this.announcer = announcer;
        this.discord = discord;
    }

    public void setMilestones(CommunityMilestoneService milestones) {
        this.milestones = milestones;
    }

    public void setFactions(FactionService factions) {
        this.factions = factions;
    }

    private boolean canBypassEndLock(Player p) {
        if (p.hasPermission("fractured.end.bypass")) return true;
        return plugin.getConfig().getBoolean("end-dimension.allow-voidborn-home", true)
                && factions != null && factions.isInClan(p.getUniqueId(), "voidborn");
    }

    public void reload() {
        String saved = loadKv(KV_UNLOCK_AT);
        if (saved != null) {
            try { this.unlockAtMillis = Long.parseLong(saved); } catch (NumberFormatException ignored) {}
        } else if (plugin.getConfig().getBoolean("end-dimension.locked-by-default", true)) {
            long days = Math.max(1L, plugin.getConfig().getLong("end-dimension.default-lock-days", 7L));
            this.unlockAtMillis = System.currentTimeMillis() + (days * 86_400_000L);
            saveKv(KV_UNLOCK_AT, String.valueOf(this.unlockAtMillis));
        } else {
            this.unlockAtMillis = 0L;
        }
    }

    public void start() {
        eggBuffTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickDragonEggBuffs, 60L, 80L);
        long bMins = Math.max(5L, plugin.getConfig().getLong("end-dimension.egg-broadcast-minutes", 30L));
        eggBroadcastTask = Bukkit.getScheduler().runTaskTimer(plugin, this::broadcastEggHolder, bMins * 1200L, bMins * 1200L);
        unlockCheckTask = Bukkit.getScheduler().runTaskTimer(plugin, this::checkAutoUnlock, 100L, 200L);
    }

    public void shutdown() {
        if (eggBuffTask != null) { eggBuffTask.cancel(); eggBuffTask = null; }
        if (eggBroadcastTask != null) { eggBroadcastTask.cancel(); eggBroadcastTask = null; }
        if (unlockCheckTask != null) { unlockCheckTask.cancel(); unlockCheckTask = null; }
    }

    public boolean isEndLocked() {
        return plugin.getConfig().getBoolean("end-dimension.enabled", true)
                && unlockAtMillis > 0L
                && System.currentTimeMillis() < unlockAtMillis;
    }

    public long remainingSeconds() {
        if (!isEndLocked()) return 0L;
        return Math.max(0L, (unlockAtMillis - System.currentTimeMillis()) / 1000L);
    }

    public String formattedCountdown() {
        long s = remainingSeconds();
        if (s <= 0) return "OPEN";
        long d = s / 86400L;
        long h = (s % 86400L) / 3600L;
        long m = (s % 3600L) / 60L;
        if (d > 0) return d + "d " + h + "h " + m + "m";
        if (h > 0) return h + "h " + m + "m";
        return m + "m " + (s % 60L) + "s";
    }

    public void lockForMillis(long durationMs) {
        this.unlockAtMillis = System.currentTimeMillis() + Math.max(60_000L, durationMs);
        saveKv(KV_UNLOCK_AT, String.valueOf(this.unlockAtMillis));
        Bukkit.broadcast(GuiTheme.mm(GuiTheme.UNSTABLE + "<bold>🐉 THE END IS LOCKED!</bold> "
                + GuiTheme.MUTED + "End Opening countdown set to <white>" + formattedCountdown() + GuiTheme.MUTED + "!"));
    }

    public void unlockEnd(boolean announce) {
        this.unlockAtMillis = 0L;
        saveKv(KV_UNLOCK_AT, "0");
        if (!announce) return;

        for (Player p : Bukkit.getOnlinePlayers()) {
            p.playSound(p.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 1.0f, 0.85f);
            p.showTitle(Title.title(
                    GuiTheme.mm("<gradient:#a855f7:#f43f5e><bold>🐉 THE END HAS OPENED! 🐉</bold></gradient>"),
                    GuiTheme.mm(GuiTheme.GOLD + "Claim the Buffed Dragon Egg (+2 Hearts & Speed I)!"),
                    Title.Times.times(Duration.ofMillis(300), Duration.ofSeconds(4), Duration.ofMillis(600))
            ));
        }
        Bukkit.broadcast(GuiTheme.mm(
                GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━\n"
                + "<gradient:#a855f7:#f43f5e><bold>🐉 END OPENING EVENT — THE END IS NOW UNLOCKED!</bold></gradient>\n"
                + GuiTheme.MUTED + "Rush the Stronghold! Carrying the <white>Dragon Egg</white> grants <green>+2 Hearts & Speed I</green> — and reveals your approx coords every 30m!\n"
                + GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"
        ));
        announcer.broadcastTimed("<gradient:#a855f7:#f43f5e><bold>🐉 THE END DIMENSION IS NOW OPEN!</bold></gradient>", BossBar.Color.PURPLE, 18);
        if (discord != null) {
            discord.sendEmbed(DiscordBridge.Channel.EVENTS,
                    "🐉 THE END DIMENSION HAS OPENED!",
                    "Jump onto `fracturedsmp.mcsh.gg` right now for the Dragon Fight!\nCarrying the **Dragon Egg** grants **+2 Hearts & Speed I** and broadcasts your approximate location every 30m!",
                    10181046);
        }
    }

    private void checkAutoUnlock() {
        if (unlockAtMillis > 0L && System.currentTimeMillis() >= unlockAtMillis) {
            unlockEnd(true);
        }
    }

    public Player findOnlineEggHolder() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.getInventory().contains(Material.DRAGON_EGG)
                    || p.getInventory().getItemInOffHand().getType() == Material.DRAGON_EGG) {
                return p;
            }
        }
        return null;
    }

    public String getEggApproxLocationString() {
        Player holder = findOnlineEggHolder();
        if (holder == null) return GuiTheme.MUTED + "No online player is currently carrying the Dragon Egg.";
        Location l = holder.getLocation();
        int ax = (int) (Math.round(l.getX() / 50.0) * 50);
        int az = (int) (Math.round(l.getZ() / 50.0) * 50);
        return "<gradient:#c084fc:#f43f5e><bold>🐉 DRAGON EGG HOLDER:</bold></gradient> <white>" + holder.getName()
                + GuiTheme.MUTED + " near <white>~" + ax + ", ~" + l.getBlockY() + ", ~" + az
                + GuiTheme.MUTED + " (" + l.getWorld().getName() + ")";
    }

    private void tickDragonEggBuffs() {
        if (!plugin.getConfig().getBoolean("end-dimension.egg-buff-enabled", true)) return;
        Player holder = findOnlineEggHolder();
        if (holder == null) return;
        // +2 Hearts (Health Boost I = +4 HP) + Speed I while carrying the Dragon Egg!
        holder.addPotionEffect(new PotionEffect(PotionEffectType.HEALTH_BOOST, 140, 0, true, false, false));
        holder.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 140, 0, true, false, false));
        if (milestones != null) milestones.unlockDragonTamer(holder);
    }

    private void broadcastEggHolder() {
        Player holder = findOnlineEggHolder();
        if (holder == null) return;
        String line = getEggApproxLocationString();
        Bukkit.broadcast(GuiTheme.mm(line + GuiTheme.GOLD + " — Hunt them down!"));
        if (discord != null) {
            Location l = holder.getLocation();
            int ax = (int) (Math.round(l.getX() / 50.0) * 50);
            int az = (int) (Math.round(l.getZ() / 50.0) * 50);
            discord.sendEmbed(DiscordBridge.Channel.EVENTS,
                    "🐉 Dragon Egg Radar Ping!",
                    "**" + holder.getName() + "** is carrying the Buffed Dragon Egg near `~" + ax + ", ~" + l.getBlockY() + ", ~" + az + "` (" + l.getWorld().getName() + ")!",
                    12745742);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEndPortal(PlayerPortalEvent event) {
        if (!isEndLocked()) return;
        if (event.getTo() != null && event.getTo().getWorld() != null
                && event.getTo().getWorld().getEnvironment() == World.Environment.THE_END
                && !canBypassEndLock(event.getPlayer())) {
            event.setCancelled(true);
            event.getPlayer().sendActionBar(GuiTheme.mm(GuiTheme.UNSTABLE + "🐉 The End is LOCKED! Opens in <white>" + formattedCountdown()));
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEndTeleport(PlayerTeleportEvent event) {
        if (!isEndLocked()) return;
        if (event.getTo() != null && event.getTo().getWorld() != null
                && event.getTo().getWorld().getEnvironment() == World.Environment.THE_END
                && !canBypassEndLock(event.getPlayer())) {
            event.setCancelled(true);
            event.getPlayer().sendMessage(GuiTheme.mm(GuiTheme.UNSTABLE + "🐉 The End Dimension is locked! Opening countdown: <white>" + formattedCountdown()));
        }
    }

    // Prevent hiding the Dragon Egg inside an Ender Chest or Shulker Box!
    @EventHandler(ignoreCancelled = true)
    public void onEggStoreAttempt(InventoryClickEvent event) {
        if (!plugin.getConfig().getBoolean("end-dimension.block-egg-in-enderchest", true)) return;
        InventoryType topType = event.getView().getTopInventory().getType();
        if (topType != InventoryType.ENDER_CHEST && topType != InventoryType.SHULKER_BOX) return;
        ItemStack cur = event.getCurrentItem();
        ItemStack cursor = event.getCursor();
        boolean isEgg = (cur != null && cur.getType() == Material.DRAGON_EGG)
                || (cursor != null && cursor.getType() == Material.DRAGON_EGG);
        if (isEgg) {
            event.setCancelled(true);
            if (event.getWhoClicked() instanceof Player p) {
                p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "🐉 The Dragon Egg cannot be hidden in Ender Chests or Shulker Boxes!"));
            }
        }
    }

    private String loadKv(String key) {
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("SELECT v FROM server_kv WHERE k = ?")) {
            ps.setString(1, key);
            try (ResultSet rs = ps.executeQuery()) { if (rs.next()) return rs.getString(1); }
        } catch (SQLException ignored) {}
        return null;
    }

    private void saveKv(String key, String value) {
        String sql = db.isMysql()
                ? "INSERT INTO server_kv (k, v) VALUES (?, ?) ON DUPLICATE KEY UPDATE v = VALUES(v)"
                : "INSERT INTO server_kv (k, v) VALUES (?, ?) ON CONFLICT(k) DO UPDATE SET v = excluded.v";
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, key);
            ps.setString(2, value);
            ps.executeUpdate();
        } catch (SQLException ignored) {}
    }
}
