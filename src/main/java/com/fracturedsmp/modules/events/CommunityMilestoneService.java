package com.fracturedsmp.modules.events;

import com.fracturedsmp.core.bossbar.BossBarAnnouncer;
import com.fracturedsmp.core.integrations.DiscordBridge;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.economy.DynamicMarketEngine;
import com.fracturedsmp.modules.cosmetics.CosmeticsService;
import com.fracturedsmp.storage.DatabaseManager;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.block.data.Ageable;
import org.bukkit.entity.Monster;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

public final class CommunityMilestoneService implements Listener {
    public enum GoalType {
        MINE_ORES("Mine Ores", "Mine %s Ores server-wide"),
        SLAY_MOBS("Slay Mobs", "Slay %s Hostile Mobs server-wide"),
        HARVEST_CROPS("Harvest Crops", "Harvest %s Mature Crops server-wide");

        public final String display;
        public final String template;
        GoalType(String display, String template) { this.display = display; this.template = template; }
    }

    private static final Set<Material> ORES = EnumSet.of(
            Material.COAL_ORE, Material.DEEPSLATE_COAL_ORE,
            Material.IRON_ORE, Material.DEEPSLATE_IRON_ORE,
            Material.COPPER_ORE, Material.DEEPSLATE_COPPER_ORE,
            Material.GOLD_ORE, Material.DEEPSLATE_GOLD_ORE,
            Material.REDSTONE_ORE, Material.DEEPSLATE_REDSTONE_ORE,
            Material.LAPIS_ORE, Material.DEEPSLATE_LAPIS_ORE,
            Material.DIAMOND_ORE, Material.DEEPSLATE_DIAMOND_ORE,
            Material.EMERALD_ORE, Material.DEEPSLATE_EMERALD_ORE,
            Material.NETHER_GOLD_ORE, Material.NETHER_QUARTZ_ORE, Material.ANCIENT_DEBRIS
    );

    private static final Set<Material> CROPS = EnumSet.of(
            Material.WHEAT, Material.CARROTS, Material.POTATOES, Material.BEETROOTS, Material.NETHER_WART, Material.SUGAR_CANE
    );

    private final Plugin plugin;
    private final DatabaseManager db;
    private final DynamicMarketEngine dynamicMarket;
    private final CosmeticsService cosmetics;
    private final BossBarAnnouncer announcer;
    private final DiscordBridge discord;

    private volatile GoalType currentGoal = GoalType.MINE_ORES;
    private final AtomicLong progress = new AtomicLong(0L);
    private BukkitTask flushTask;

    public CommunityMilestoneService(
            Plugin plugin, DatabaseManager db, DynamicMarketEngine dynamicMarket,
            CosmeticsService cosmetics, BossBarAnnouncer announcer, DiscordBridge discord
    ) {
        this.plugin = plugin;
        this.db = db;
        this.dynamicMarket = dynamicMarket;
        this.cosmetics = cosmetics;
        this.announcer = announcer;
        this.discord = discord;
    }

    public void reload() {
        String g = loadKv("milestone_type");
        if (g != null) {
            try { currentGoal = GoalType.valueOf(g); } catch (IllegalArgumentException ignored) {}
        }
        String p = loadKv("milestone_progress");
        if (p != null) {
            try { progress.set(Long.parseLong(p)); } catch (NumberFormatException ignored) {}
        }
    }

    public void start() {
        flushTask = Bukkit.getScheduler().runTaskTimerAsynchronously(plugin, this::saveGlobalState, 600L, 600L);
    }

    public void shutdown() {
        if (flushTask != null) { flushTask.cancel(); flushTask = null; }
        saveGlobalState();
    }

    public GoalType getCurrentGoal() { return currentGoal; }
    public long getProgress() { return progress.get(); }

    public long getTarget() {
        return switch (currentGoal) {
            case MINE_ORES -> Math.max(100L, plugin.getConfig().getLong("community-milestones.ore-goal", 250_000L));
            case SLAY_MOBS -> Math.max(100L, plugin.getConfig().getLong("community-milestones.mob-goal", 10_000L));
            case HARVEST_CROPS -> Math.max(100L, plugin.getConfig().getLong("community-milestones.crop-goal", 100_000L));
        };
    }

    public int getPercent() {
        return (int) Math.min(100L, Math.round((getProgress() * 100.0) / Math.max(1L, getTarget())));
    }

    public String buildProgressBar() {
        int filled = getPercent() / 10;
        StringBuilder sb = new StringBuilder("<#475569>[<#4ade80>");
        for (int i = 0; i < 10; i++) {
            if (i == filled) sb.append("<#475569>");
            sb.append("█");
        }
        sb.append("<#475569>] <white>").append(getPercent()).append("%");
        return sb.toString();
    }

    public String getStatusSummary() {
        return GuiTheme.PRIMARY + "<bold>" + currentGoal.display + ":</bold> <white>"
                + String.format(Locale.US, "%,d / %,d", getProgress(), getTarget()) + " " + buildProgressBar();
    }

    public void addGlobalProgress(long delta) {
        if (!plugin.getConfig().getBoolean("community-milestones.enabled", true)) return;
        long now = progress.addAndGet(delta);
        if (now >= getTarget()) {
            completeCurrentMilestone();
        }
    }

    public void completeCurrentMilestone() {
        GoalType finished = currentGoal;
        double mult = plugin.getConfig().getDouble("community-milestones.reward-sell-multiplier", 2.0);
        long mins = Math.max(10L, plugin.getConfig().getLong("community-milestones.reward-duration-minutes", 120L));
        dynamicMarket.setGlobalSellBoost(mult, mins * 60_000L);

        // Rotate to next milestone cleanly
        GoalType[] all = GoalType.values();
        currentGoal = all[(finished.ordinal() + 1) % all.length];
        progress.set(0L);
        saveGlobalState();

        for (Player p : Bukkit.getOnlinePlayers()) {
            p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 1.0f);
            p.showTitle(Title.title(
                    GuiTheme.mm(GuiTheme.SUCCESS + "<bold>★ COMMUNITY GOAL HIT! ★</bold>"),
                    GuiTheme.mm(GuiTheme.GOLD + String.format(Locale.US, "%.1fx Order Bonus + 0% Tax for %d mins!", mult, mins)),
                    Title.Times.times(Duration.ofMillis(250), Duration.ofSeconds(4), Duration.ofMillis(500))
            ));
        }
        Bukkit.broadcast(GuiTheme.mm(
                GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━\n"
                + GuiTheme.SUCCESS + "<bold>★ COMMUNITY MILESTONE COMPLETED: " + finished.display.toUpperCase(Locale.ROOT) + "!</bold>\n"
                + GuiTheme.GOLD + "Server-Wide " + String.format(Locale.US, "%.1fx", mult) + " Order Fill Bonus + 0% Tax unlocked for <white>" + mins + " minutes</white>!\n"
                + GuiTheme.MUTED + "Next Goal: <white>" + currentGoal.display + " (" + String.format(Locale.US, "%,d", getTarget()) + ")\n"
                + GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"
        ));
        announcer.broadcastTimed(GuiTheme.SUCCESS + "<bold>★ 0% TAX + ORDER BOOST ACTIVE (" + mins + "m)!</bold>", BossBar.Color.GREEN, 15);
        if (discord != null) {
            discord.sendEmbed(DiscordBridge.Channel.EVENTS,
                    "★ Community Milestone Reached!",
                    "The server completed **" + finished.display + "** and unlocked a **" + String.format(Locale.US, "%.1fx", mult)
                            + " Sell Multiplier** for **" + mins + " minutes**!\nNext Goal: **" + currentGoal.display + "**.",
                    3066993);
        }
    }

    // -------------------------------------------------------------------------
    // PERSONAL UNLOCKABLE CHAT TITLES ([Bounty Hunter], [Tycoon], [Survivor], [Dragon Tamer])
    // -------------------------------------------------------------------------
    public void recordBountyClaim(Player killer) {
        if (killer == null) return;
        UUID id = killer.getUniqueId();
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            int count = incrementPlayerColumn(id, "bounties_claimed");
            if (count >= 10) unlockTitleSync(killer, "bounty_hunter", "Claimed 10 PvP Bounties");
        });
    }

    public void checkTycoon(Player player, long balanceCents) {
        if (player == null || balanceCents < 100_000_000L) return; // $1,000,000.00
        if (!cosmetics.get(player.getUniqueId()).unlockedTags().contains("tycoon")) {
            unlockTitleSync(player, "tycoon", "Reached $1,000,000 Balance");
        }
    }

    public void recordFractureSurvived(Player player) {
        if (player == null) return;
        UUID id = player.getUniqueId();
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            int count = incrementPlayerColumn(id, "fracture_events_survived");
            if (count >= 5) unlockTitleSync(player, "survivor", "Survived 5 Fracture Events");
        });
    }

    public void unlockDragonTamer(Player player) {
        if (player == null) return;
        if (!cosmetics.get(player.getUniqueId()).unlockedTags().contains("dragon_tamer")) {
            unlockTitleSync(player, "dragon_tamer", "Wielded the Buffed Dragon Egg");
        }
    }

    private void unlockTitleSync(Player player, String tagId, String reason) {
        if (cosmetics.get(player.getUniqueId()).unlockedTags().contains(tagId)) return;
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!player.isOnline()) return;
            cosmetics.grantSpecialTag(player.getUniqueId(), tagId);
            CosmeticsService.SpecialTag tag = cosmetics.getSpecialTag(tagId);
            String disp = tag != null ? tag.display() : "[" + tagId + "]";
            player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 1.2f);
            Bukkit.broadcast(GuiTheme.mm(GuiTheme.GOLD + "<bold>★ TITLE UNLOCKED!</bold> <white>" + player.getName()
                    + GuiTheme.MUTED + " unlocked " + disp + GuiTheme.MUTED + " (" + reason + ")!"));
        });
    }

    private int incrementPlayerColumn(UUID uuid, String col) {
        String sql = db.isMysql()
                ? "INSERT INTO player_milestones (uuid, " + col + ") VALUES (?, 1) ON DUPLICATE KEY UPDATE " + col + " = " + col + " + 1"
                : "INSERT INTO player_milestones (uuid, " + col + ") VALUES (?, 1) ON CONFLICT(uuid) DO UPDATE SET " + col + " = " + col + " + 1";
        try (Connection c = db.getConnection()) {
            try (PreparedStatement ps = c.prepareStatement(sql)) {
                ps.setString(1, uuid.toString());
                ps.executeUpdate();
            }
            try (PreparedStatement sel = c.prepareStatement("SELECT " + col + " FROM player_milestones WHERE uuid = ?")) {
                sel.setString(1, uuid.toString());
                try (ResultSet rs = sel.executeQuery()) { if (rs.next()) return rs.getInt(1); }
            }
        } catch (SQLException ignored) {}
        return 0;
    }

    @EventHandler(ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        Material m = event.getBlock().getType();
        if (currentGoal == GoalType.MINE_ORES && ORES.contains(m)) {
            addGlobalProgress(1L);
        } else if (currentGoal == GoalType.HARVEST_CROPS && CROPS.contains(m)) {
            if (event.getBlock().getBlockData() instanceof Ageable age && age.getAge() < age.getMaximumAge()) return;
            addGlobalProgress(1L);
        }
    }

    @EventHandler
    public void onMobDeath(EntityDeathEvent event) {
        if (currentGoal == GoalType.SLAY_MOBS && event.getEntity() instanceof Monster && event.getEntity().getKiller() != null) {
            addGlobalProgress(1L);
        }
    }

    private void saveGlobalState() {
        saveKv("milestone_type", currentGoal.name());
        saveKv("milestone_progress", String.valueOf(progress.get()));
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
