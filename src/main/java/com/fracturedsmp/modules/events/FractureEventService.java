package com.fracturedsmp.modules.events;

import com.fracturedsmp.core.integrations.DiscordBridge;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.economy.DynamicMarketEngine;
import com.fracturedsmp.economy.EconomyService;
import com.fracturedsmp.economy.MoneyUtil;
import com.fracturedsmp.modules.market.ShopCatalog;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Monster;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;

public final class FractureEventService implements Listener {
    public enum EventType {
        BLOOD_MOON("Blood Moon", "Hostile mobs drop 2x loot + bonus cash!", BossBar.Color.RED),
        GRAVITY_SHIFT("Gravity Shift", "Low gravity active — Jump Boost II & Slow Falling!", BossBar.Color.PURPLE),
        FRACTURE_RIFT("Fracture Rift", "Rift Supply Beacon dropped — fight over high-tier loot!", BossBar.Color.YELLOW),
        ECONOMIC_FRACTURE("Economic Fracture", "3.0x Shop sell multiplier active on one category!", BossBar.Color.GREEN);

        public final String display;
        public final String description;
        public final BossBar.Color barColor;

        EventType(String display, String description, BossBar.Color barColor) {
            this.display = display;
            this.description = description;
            this.barColor = barColor;
        }
    }

    private final Plugin plugin;
    private final EconomyService economy;
    private final DynamicMarketEngine dynamicMarket;
    private final ShopCatalog shopCatalog;
    private final AirDropService airDrops;
    private final DiscordBridge discord;
    private CommunityMilestoneService milestones;
    private final Random random = new Random();

    private volatile EventType activeType;
    private volatile String economicCategoryId;
    private volatile String economicCategoryName;
    private volatile long startedAt;
    private volatile long endsAt;
    private volatile long nextAutoEventAt;
    private BossBar eventBar;
    private BukkitTask autoScheduler;
    private BukkitTask tickTask;

    public FractureEventService(
            Plugin plugin,
            EconomyService economy,
            DynamicMarketEngine dynamicMarket,
            ShopCatalog shopCatalog,
            AirDropService airDrops,
            DiscordBridge discord
    ) {
        this.plugin = plugin;
        this.economy = economy;
        this.dynamicMarket = dynamicMarket;
        this.shopCatalog = shopCatalog;
        this.airDrops = airDrops;
        this.discord = discord;
    }

    public void setMilestones(CommunityMilestoneService milestones) { this.milestones = milestones; }

    public void start() {
        long intervalMins = Math.max(10L, plugin.getConfig().getLong("fracture-events.auto-interval-minutes", 45L));
        this.nextAutoEventAt = System.currentTimeMillis() + (intervalMins * 60_000L);
        autoScheduler = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (!plugin.getConfig().getBoolean("fracture-events.enabled", true)) return;
            if (activeType != null) return;
            int minOnline = plugin.getConfig().getInt("fracture-events.min-players-online", 1);
            if (Bukkit.getOnlinePlayers().size() < minOnline) return;
            EventType[] all = EventType.values();
            this.nextAutoEventAt = System.currentTimeMillis() + (intervalMins * 60_000L);
            startEvent(all[random.nextInt(all.length)], (int) plugin.getConfig().getLong("fracture-events.duration-minutes", 30L));
        }, intervalMins * 1200L, intervalMins * 1200L);
    }

    public void shutdown() {
        if (autoScheduler != null) { autoScheduler.cancel(); autoScheduler = null; }
        stopEvent(false);
    }

    public EventType getActiveType() { return activeType; }
    public long getSecondsUntilNextEvent() {
        return Math.max(0L, (nextAutoEventAt - System.currentTimeMillis()) / 1000L);
    }

    public long getRemainingSeconds() {
        return activeType == null ? 0L : Math.max(0L, (endsAt - System.currentTimeMillis()) / 1000L);
    }

    public String getStatusLine() {
        if (activeType == null) return "None";
        long s = getRemainingSeconds();
        String base = activeType.display + " (" + (s / 60) + "m " + (s % 60) + "s)";
        if (activeType == EventType.ECONOMIC_FRACTURE && economicCategoryName != null) {
            return base + " [" + economicCategoryName + " 3x]";
        }
        return base;
    }

    public String startEvent(EventType type, int durationMinutes) {
        if (activeType != null) return "A Fracture Event (" + activeType.display + ") is already running. Use /fracture stop first.";
        int mins = Math.clamp(durationMinutes, 2, 120);
        this.activeType = type;
        this.startedAt = System.currentTimeMillis();
        this.endsAt = this.startedAt + (mins * 60_000L);
        this.economicCategoryId = null;
        this.economicCategoryName = null;

        String detail = type.description;
        if (type == EventType.ECONOMIC_FRACTURE) {
            List<ShopCatalog.Category> cats = shopCatalog.getCategories();
            if (!cats.isEmpty()) {
                ShopCatalog.Category chosen = cats.get(random.nextInt(cats.size()));
                this.economicCategoryId = chosen.id();
                this.economicCategoryName = chosen.display().replaceAll("<[^>]+>", "");
                double mult = plugin.getConfig().getDouble("fracture-events.economic-fracture-multiplier", 3.0);
                dynamicMarket.setEconomicFractureBoost(chosen.id(), mult);
                detail = economicCategoryName + " sells for " + String.format(Locale.US, "%.1fx", mult) + " value in /market & /sellgui!";
            }
        } else if (type == EventType.FRACTURE_RIFT) {
            airDrops.spawnAirDrop(null);
        }

        this.eventBar = BossBar.bossBar(GuiTheme.mm(buildBarLabel()), 1.0f, type.barColor, BossBar.Overlay.NOTCHED_10);
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.showBossBar(eventBar);
            p.playSound(p.getLocation(), Sound.BLOCK_END_PORTAL_SPAWN, 0.75f, 1.0f);
            p.showTitle(Title.title(
                    GuiTheme.mm(GuiTheme.UNSTABLE + "<bold>⚡ FRACTURE EVENT ⚡</bold>"),
                    GuiTheme.mm(GuiTheme.GOLD + type.display + GuiTheme.DARK + " — <white>" + detail),
                    Title.Times.times(Duration.ofMillis(250), Duration.ofSeconds(3), Duration.ofMillis(450))
            ));
        }

        Bukkit.broadcast(GuiTheme.mm(
                GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━\n"
                + GuiTheme.UNSTABLE + "<bold>⚡ FRACTURE EVENT: " + type.display.toUpperCase(Locale.ROOT) + "</bold>\n"
                + GuiTheme.MUTED + detail + " (<white>" + mins + "m" + GuiTheme.MUTED + ")\n"
                + GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"
        ));
        if (discord != null) {
            discord.sendEmbed(DiscordBridge.Channel.EVENTS,
                    "⚡ Fracture Event: " + type.display,
                    detail + "\nDuration: **" + mins + " minutes** on `fracturedsmp.mcsh.gg`",
                    10181046);
        }

        tickTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickEvent, 20L, 40L);
        return null;
    }

    public String stopEvent(boolean announce) {
        if (activeType == null) return "No Fracture Event is currently active.";
        EventType ended = activeType;
        activeType = null;
        economicCategoryId = null;
        economicCategoryName = null;
        dynamicMarket.clearEconomicFractureBoost();

        if (tickTask != null) { tickTask.cancel(); tickTask = null; }
        if (eventBar != null) {
            for (Player p : Bukkit.getOnlinePlayers()) p.hideBossBar(eventBar);
            eventBar = null;
        }
        if (announce) {
            if (milestones != null) {
                for (Player online : Bukkit.getOnlinePlayers()) milestones.recordFractureSurvived(online);
            }
            Bukkit.broadcast(GuiTheme.mm(GuiTheme.GOLD + "⚡ Fracture Event <white>" + ended.display + GuiTheme.GOLD + " has stabilized and ended!"));
        }
        return null;
    }

    private void tickEvent() {
        if (activeType == null) return;
        long rem = endsAt - System.currentTimeMillis();
        if (rem <= 0) {
            stopEvent(true);
            return;
        }
        if (eventBar != null) {
            long total = Math.max(1L, endsAt - startedAt);
            eventBar.name(GuiTheme.mm(buildBarLabel()));
            eventBar.progress(Math.clamp((float) rem / total, 0f, 1f));
        }
        if (activeType == EventType.GRAVITY_SHIFT) {
            for (Player p : Bukkit.getOnlinePlayers()) {
                p.addPotionEffect(new PotionEffect(PotionEffectType.JUMP_BOOST, 100, 1, true, false, false));
                p.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_FALLING, 100, 0, true, false, false));
            }
        }
    }

    private String buildBarLabel() {
        if (activeType == null) return "";
        long secs = getRemainingSeconds();
        String timeStr = String.format("%02d:%02d", secs / 60, secs % 60);
        String extra = (activeType == EventType.ECONOMIC_FRACTURE && economicCategoryName != null)
                ? " (" + economicCategoryName + " 3x)"
                : "";
        return GuiTheme.UNSTABLE + "<bold>⚡ " + activeType.display + extra + "</bold> " + GuiTheme.DARK + "| <white>" + timeStr;
    }

    @EventHandler(ignoreCancelled = true)
    public void onBloodMoonSpawn(CreatureSpawnEvent event) {
        if (activeType != EventType.BLOOD_MOON) return;
        if (!(event.getEntity() instanceof Monster mob)) return;
        mob.addPotionEffect(new PotionEffect(PotionEffectType.STRENGTH, 2400, 0, false, false));
        mob.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 2400, 0, false, false));
        EntityEquipment eq = mob.getEquipment();
        if (eq != null && random.nextDouble() < 0.25) {
            eq.setHelmet(new ItemStack(Material.IRON_HELMET));
        }
    }

    @EventHandler
    public void onBloodMoonKill(EntityDeathEvent event) {
        if (activeType != EventType.BLOOD_MOON) return;
        LivingEntity entity = event.getEntity();
        if (!(entity instanceof Monster)) return;
        Player killer = entity.getKiller();
        if (killer == null) return;

        // Double mob loot drops cleanly
        List<ItemStack> extras = new ArrayList<>();
        for (ItemStack drop : event.getDrops()) {
            if (drop != null && !drop.getType().isAir()) extras.add(drop.clone());
        }
        event.getDrops().addAll(extras);

        long bonus = MoneyUtil.parseCents(plugin.getConfig().getString("fracture-events.blood-moon-mob-cash-bonus", "150.00"));
        if (bonus > 0) {
            economy.deposit(killer.getUniqueId(), bonus, "bloodmoon:mob");
            killer.sendActionBar(GuiTheme.mm(GuiTheme.DANGER + "🩸 Blood Moon 2x Loot " + GuiTheme.GOLD + "+" + MoneyUtil.format(economy.symbol(), bonus)));
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        if (activeType != null && eventBar != null) {
            event.getPlayer().showBossBar(eventBar);
        }
    }
}
