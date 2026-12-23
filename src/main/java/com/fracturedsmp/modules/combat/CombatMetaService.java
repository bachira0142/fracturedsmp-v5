package com.fracturedsmp.modules.combat;

import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.modules.bounty.BountyService;
import com.fracturedsmp.modules.settings.SettingsService;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.entity.EnderCrystal;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByBlockEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 1.21.11 PvP Meta Balancing:
 *  - Caps Mace burst damage to prevent instant 1-shot deletes
 *  - Scales End Crystal & Respawn Anchor blast damage for fair extended fights
 *  - Enforces clean 10-15s Ender Pearl cooldown with Action Bar timer
 *  - Renders Kill-Streak Auras (5, 10, 25 streak particle rings + glow) respecting viewer /settings
 */
public final class CombatMetaService implements Listener {
    private final Plugin plugin;
    private final BountyService bounties;
    private final SettingsService settings;
    private final Map<UUID, Long> pearlCooldowns = new ConcurrentHashMap<>();
    private BukkitTask auraTask;
    private double ringAngle = 0.0;

    public CombatMetaService(Plugin plugin, BountyService bounties, SettingsService settings) {
        this.plugin = plugin;
        this.bounties = bounties;
        this.settings = settings;
    }

    public void start() {
        auraTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickKillStreakAuras, 20L, 6L);
    }

    public void shutdown() {
        if (auraTask != null) { auraTask.cancel(); auraTask = null; }
        pearlCooldowns.clear();
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityDamage(EntityDamageByEntityEvent event) {
        if (!plugin.getConfig().getBoolean("combat-meta.enabled", true)) return;
        if (!(event.getEntity() instanceof Player)) return;

        // 1. Mace Burst Damage Cap
        if (event.getDamager() instanceof Player attacker
                && attacker.getInventory().getItemInMainHand().getType() == Material.MACE) {
            double cap = plugin.getConfig().getDouble("combat-meta.mace-max-damage", 22.0);
            if (cap > 0.0 && event.getDamage() > cap) {
                event.setDamage(cap);
                attacker.sendActionBar(GuiTheme.mm(GuiTheme.GOLD + "⚒ Mace burst capped at " + String.format("%.1f", cap) + " dmg!"));
            }
            return;
        }

        // 2. End Crystal Blast Damage Scaling
        if (event.getDamager() instanceof EnderCrystal) {
            double mult = Math.clamp(plugin.getConfig().getDouble("combat-meta.crystal-damage-multiplier", 0.70), 0.1, 1.5);
            event.setDamage(event.getDamage() * mult);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onAnchorBlast(EntityDamageByBlockEvent event) {
        if (!plugin.getConfig().getBoolean("combat-meta.enabled", true)) return;
        if (!(event.getEntity() instanceof Player)) return;
        if (event.getCause() == EntityDamageEvent.DamageCause.BLOCK_EXPLOSION) {
            double mult = Math.clamp(plugin.getConfig().getDouble("combat-meta.anchor-damage-multiplier", 0.75), 0.1, 1.5);
            event.setDamage(event.getDamage() * mult);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPearlThrow(PlayerInteractEvent event) {
        if (!plugin.getConfig().getBoolean("combat-meta.enabled", true)) return;
        if (!plugin.getConfig().getBoolean("combat-meta.global-pearl-cooldown", true)) return;
        if (event.getItem() == null || event.getItem().getType() != Material.ENDER_PEARL) return;
        if (!event.getAction().name().contains("RIGHT_CLICK")) return;

        Player p = event.getPlayer();
        if (p.hasPermission("fractured.combat.bypass")) return;
        long cdSec = plugin.getConfig().getLong("combat-meta.pearl-cooldown-seconds", 12L);
        if (cdSec <= 0L) return;

        long now = System.currentTimeMillis();
        long until = pearlCooldowns.getOrDefault(p.getUniqueId(), 0L);
        if (now < until) {
            event.setCancelled(true);
            double left = (until - now) / 1000.0;
            p.sendActionBar(GuiTheme.mm(GuiTheme.DANGER + "🟣 Ender Pearl Cooldown: <white>" + String.format("%.1fs", left)));
        } else {
            pearlCooldowns.put(p.getUniqueId(), now + (cdSec * 1000L));
            p.setCooldown(Material.ENDER_PEARL, (int) (cdSec * 20L));
            p.sendActionBar(GuiTheme.mm(GuiTheme.ACCENT + "🟣 Ender Pearl used (" + cdSec + "s cooldown)"));
        }
    }

    private void tickKillStreakAuras() {
        if (!plugin.getConfig().getBoolean("combat-meta.kill-streak-auras", true)) return;
        ringAngle = (ringAngle + 0.55) % (Math.PI * 2.0);

        for (Player p : Bukkit.getOnlinePlayers()) {
            int streak = bounties.getKillStreak(p.getUniqueId());
            if (streak < 5) continue;

            // 10+ streak players glow subtly so hunters can spot them
            if (streak >= 10 && !p.hasPotionEffect(PotionEffectType.GLOWING)) {
                p.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 60, 0, true, false, false));
            }

            Particle particle = streak >= 25 ? Particle.END_ROD : (streak >= 10 ? Particle.SOUL_FIRE_FLAME : Particle.FLAME);
            double radius = streak >= 25 ? 0.85 : 0.70;
            double xOff = Math.cos(ringAngle) * radius;
            double zOff = Math.sin(ringAngle) * radius;
            Location p1 = p.getLocation().add(xOff, 0.25, zOff);
            Location p2 = p.getLocation().add(-xOff, 0.25, -zOff);

            for (Player viewer : p.getWorld().getPlayers()) {
                if (viewer.getLocation().distanceSquared(p1) > 1225.0) continue;
                if (settings != null && !settings.isEnabled(viewer.getUniqueId(), SettingsService.Toggle.PARTICLES)) continue;
                viewer.spawnParticle(particle, p1, 1, 0, 0, 0, 0);
                viewer.spawnParticle(particle, p2, 1, 0, 0, 0, 0);
            }
        }
    }
}
