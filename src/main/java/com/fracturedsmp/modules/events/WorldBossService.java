package com.fracturedsmp.modules.events;

import com.fracturedsmp.core.config.SoundProfile;
import com.fracturedsmp.core.integrations.DiscordBridge;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.economy.EconomyService;
import com.fracturedsmp.economy.MoneyUtil;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Warden;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class WorldBossService implements Listener {
    private final Plugin plugin;
    private final EconomyService economy;
    private final FractureDealerService dealer;
    private final DiscordBridge discord;
    private final SoundProfile sounds;
    private final NamespacedKey bossKey;

    private volatile UUID activeBossUuid;
    private volatile double bossMaxHp = 1200.0;
    private final Map<UUID, Double> damageMap = new ConcurrentHashMap<>();
    private BossBar bossBar;
    private BukkitTask abilityTask;

    public WorldBossService(Plugin plugin, EconomyService economy, FractureDealerService dealer, DiscordBridge discord, SoundProfile sounds) {
        this.plugin = plugin;
        this.economy = economy;
        this.dealer = dealer;
        this.discord = discord;
        this.sounds = sounds;
        this.bossKey = new NamespacedKey(plugin, "fractured_world_boss");
    }

    public void shutdown() {
        despawnBoss(false);
    }

    public boolean isBossActive() {
        return activeBossUuid != null && Bukkit.getEntity(activeBossUuid) != null;
    }

    public String getStatusLine() {
        if (!isBossActive()) return "Dormant";
        Entity e = Bukkit.getEntity(activeBossUuid);
        if (e instanceof LivingEntity le) {
            Location l = le.getLocation();
            return String.format("ALIVE (%.0f/%.0f HP) @ %d, %d, %d (%s)",
                    le.getHealth(), bossMaxHp, l.getBlockX(), l.getBlockY(), l.getBlockZ(), l.getWorld().getName());
        }
        return "Dormant";
    }

    public String spawnWorldBoss(Location loc) {
        if (isBossActive()) return "The Fractured Warden is already alive! Check /boss status.";
        if (loc == null || loc.getWorld() == null) return "Invalid spawn location.";

        this.bossMaxHp = Math.max(200.0, plugin.getConfig().getDouble("world-boss.boss-max-health", 1200.0));
        this.damageMap.clear();

        Warden boss = loc.getWorld().spawn(loc, Warden.class, w -> {
            w.customName(GuiTheme.mm("<gradient:#ef4444:#a855f7><bold>☠ THE FRACTURED WARDEN ☠</bold></gradient>"));
            w.setCustomNameVisible(true);
            w.setGlowing(true);
            w.setPersistent(true);
            w.setRemoveWhenFarAway(false);
            var mh = w.getAttribute(Attribute.MAX_HEALTH);
            if (mh != null) mh.setBaseValue(bossMaxHp);
            w.setHealth(bossMaxHp);
            var dmg = w.getAttribute(Attribute.ATTACK_DAMAGE);
            if (dmg != null) dmg.setBaseValue(16.0);
            w.getPersistentDataContainer().set(bossKey, PersistentDataType.BYTE, (byte) 1);
        });

        this.activeBossUuid = boss.getUniqueId();
        loc.getWorld().strikeLightningEffect(loc);
        String coords = loc.getBlockX() + ", " + loc.getBlockY() + ", " + loc.getBlockZ();

        this.bossBar = BossBar.bossBar(
                GuiTheme.mm("<gradient:#ef4444:#a855f7><bold>☠ THE FRACTURED WARDEN</bold></gradient> " + GuiTheme.DARK + "| <white>" + (int) bossMaxHp + " HP"),
                1.0f,
                BossBar.Color.PURPLE,
                BossBar.Overlay.NOTCHED_12
        );
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.showBossBar(bossBar);
            sounds.play(p, SoundProfile.Cue.MAJOR_EVENT);
            p.showTitle(Title.title(
                    GuiTheme.mm("<gradient:#ef4444:#a855f7><bold>☠ WORLD BOSS SPAWNED ☠</bold></gradient>"),
                    GuiTheme.mm(GuiTheme.GOLD + "The Fractured Warden @ " + coords + " — Massive Loot Piñata!"),
                    Title.Times.times(Duration.ofMillis(250), Duration.ofSeconds(4), Duration.ofMillis(500))
            ));
        }

        Bukkit.broadcast(GuiTheme.mm(
                GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━\n"
                + "<gradient:#ef4444:#a855f7><bold>☠ WORLD BOSS: THE FRACTURED WARDEN HAS AWAKENED!</bold></gradient>\n"
                + GuiTheme.MUTED + "Location: <white>" + coords + " (" + loc.getWorld().getName() + ")\n"
                + GuiTheme.GOLD + "Top 3 Damage Dealers split $250,000 + Loot Piñata + Crate Keys!\n"
                + GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"
        ));
        if (discord != null) {
            discord.sendEmbed(DiscordBridge.Channel.EVENTS,
                    "☠ WORLD BOSS: The Fractured Warden!",
                    "A **" + (int) bossMaxHp + " HP Fractured Warden** has spawned at `" + coords + "` (" + loc.getWorld().getName() + ")!\nRally your team on `fracturedsmp.mcsh.gg` for the Loot Piñata!",
                    10181046);
        }

        abilityTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickBossAbilities, 100L, 160L);
        return null;
    }

    public boolean despawnBoss(boolean announce) {
        if (abilityTask != null) { abilityTask.cancel(); abilityTask = null; }
        if (bossBar != null) {
            for (Player p : Bukkit.getOnlinePlayers()) p.hideBossBar(bossBar);
            bossBar = null;
        }
        UUID id = activeBossUuid;
        activeBossUuid = null;
        if (id != null) {
            Entity e = Bukkit.getEntity(id);
            if (e != null) e.remove();
            if (announce) Bukkit.broadcast(GuiTheme.mm(GuiTheme.GOLD + "☠ The Fractured Warden was banished back to the Void."));
            return true;
        }
        return false;
    }

    private void tickBossAbilities() {
        if (!isBossActive()) {
            despawnBoss(false);
            return;
        }
        Entity ent = Bukkit.getEntity(activeBossUuid);
        if (!(ent instanceof Warden boss) || boss.isDead()) {
            despawnBoss(false);
            return;
        }
        // Periodic Fracture Shockwave slamming nearby fighters
        Location center = boss.getLocation();
        center.getWorld().spawnParticle(Particle.SONIC_BOOM, center.clone().add(0, 1.5, 0), 6, 2.0, 0.5, 2.0, 0.01);
        center.getWorld().playSound(center, Sound.ENTITY_WARDEN_SONIC_BOOM, 0.9f, 0.8f);
        for (Entity near : boss.getNearbyEntities(9.0, 5.0, 9.0)) {
            if (near instanceof Player p) {
                Vector push = p.getLocation().toVector().subtract(center.toVector()).normalize().multiply(0.95).setY(0.45);
                p.setVelocity(push);
                p.sendActionBar(GuiTheme.mm(GuiTheme.UNSTABLE + "☠ The Fractured Warden unleashed a Shockwave!"));
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBossDamaged(EntityDamageByEntityEvent event) {
        if (!event.getEntity().getUniqueId().equals(activeBossUuid)) return;
        Player attacker = null;
        if (event.getDamager() instanceof Player p) attacker = p;
        else if (event.getDamager() instanceof Projectile proj && proj.getShooter() instanceof Player p) attacker = p;
        if (attacker != null) {
            damageMap.merge(attacker.getUniqueId(), event.getFinalDamage(), Double::sum);
        }
        if (event.getEntity() instanceof LivingEntity le && bossBar != null) {
            double rem = Math.max(0.0, le.getHealth() - event.getFinalDamage());
            bossBar.progress(Math.clamp((float) (rem / Math.max(1.0, bossMaxHp)), 0f, 1f));
            bossBar.name(GuiTheme.mm("<gradient:#ef4444:#a855f7><bold>☠ THE FRACTURED WARDEN</bold></gradient> "
                    + GuiTheme.DARK + "| <white>" + (int) rem + " / " + (int) bossMaxHp + " HP"));
        }
    }

    @EventHandler
    public void onBossDeath(EntityDeathEvent event) {
        if (!event.getEntity().getUniqueId().equals(activeBossUuid)) return;
        Location dropLoc = event.getEntity().getLocation();
        despawnBoss(false);

        event.getDrops().clear();
        event.setDroppedExp(500);

        // Massive Loot Piñata fountain!
        ItemStack[] pinata = {
                new ItemStack(Material.NETHERITE_INGOT, 3),
                new ItemStack(Material.DIAMOND_BLOCK, 4),
                new ItemStack(Material.TOTEM_OF_UNDYING, 3),
                new ItemStack(Material.ENCHANTED_GOLDEN_APPLE, 3),
                new ItemStack(Material.END_CRYSTAL, 16),
                dealer.createCrateKey(2)
        };
        dropLoc.getWorld().strikeLightningEffect(dropLoc);
        dropLoc.getWorld().spawnParticle(Particle.FIREWORK, dropLoc.clone().add(0, 1.5, 0), 40, 1.2, 1.0, 1.2, 0.15);
        for (ItemStack loot : pinata) {
            dropLoc.getWorld().dropItemNaturally(dropLoc, loot);
        }

        // Payout Top 3 Damage Dealers (50% / 30% / 20%)
        List<Map.Entry<UUID, Double>> top = new ArrayList<>(damageMap.entrySet());
        top.sort(Map.Entry.<UUID, Double>comparingByValue(Comparator.reverseOrder()));
        long totalCash = Math.max(10_000L, MoneyUtil.parseCents(plugin.getConfig().getString("world-boss.total-cash-reward", "250000.00")));
        double[] shares = {0.50, 0.30, 0.20};
        StringBuilder recap = new StringBuilder();
        String sym = economy.symbol();

        for (int i = 0; i < Math.min(3, top.size()); i++) {
            UUID uid = top.get(i).getKey();
            String name = Bukkit.getOfflinePlayer(uid).getName();
            if (name == null) name = "Fighter";
            long payout = Math.round(totalCash * shares[i]);
            economy.deposit(uid, payout, "worldboss:top" + (i + 1));
            recap.append("\n ").append(GuiTheme.GOLD).append("#").append(i + 1).append(" <white>").append(name)
                 .append(GuiTheme.MUTED).append(" (").append(String.format("%.0f", top.get(i).getValue())).append(" dmg) → ")
                 .append(GuiTheme.SUCCESS).append(MoneyUtil.format(sym, payout));
        }

        Bukkit.broadcast(GuiTheme.mm(
                GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━\n"
                + GuiTheme.SUCCESS + "<bold>🏆 THE FRACTURED WARDEN HAS FALLEN!</bold>"
                + recap + "\n"
                + GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"
        ));
        if (discord != null) {
            String mvp = top.isEmpty() ? "Server Heroes" : Bukkit.getOfflinePlayer(top.getFirst().getKey()).getName();
            discord.sendEmbed(DiscordBridge.Channel.EVENTS,
                    "🏆 World Boss Slain!",
                    "**The Fractured Warden** was defeated on `fracturedsmp.mcsh.gg`!\nTop Damage MVP: **" + mvp + "**",
                    3066993);
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        if (isBossActive() && bossBar != null) {
            event.getPlayer().showBossBar(bossBar);
        }
    }
}
