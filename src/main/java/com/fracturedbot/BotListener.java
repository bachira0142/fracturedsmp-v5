package com.fracturedbot;

import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.projectiles.ProjectileSource;

public final class BotListener implements Listener {
  private final FracturedBotPlugin plugin;
  private final BotManager manager;

  public BotListener(FracturedBotPlugin plugin, BotManager manager) {
    this.plugin = plugin;
    this.manager = manager;
  }

  @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void onDamage(EntityDamageByEntityEvent event) {
    Entity attacker = resolveAttacker(event.getDamager());
    Entity victim = event.getEntity();
    if (manager.isFriendly(attacker, victim)) {
      event.setCancelled(true);
      return;
    }
    if (victim instanceof Player owner && attacker instanceof LivingEntity) {
      if (!manager.getBotsOf(owner.getUniqueId()).isEmpty()) {
        manager.recordThreat(owner.getUniqueId(), attacker.getUniqueId());
      }
    }
    if (attacker instanceof Player owner && victim instanceof LivingEntity) {
      if (!manager.getBotsOf(owner.getUniqueId()).isEmpty()) {
        manager.recordAssistTarget(owner.getUniqueId(), victim.getUniqueId());
      }
    }
    Bot victimBot = manager.getBot(victim.getUniqueId());
    if (victimBot != null) {
      victimBot.markCombat();
      if (attacker instanceof LivingEntity) {
        manager.recordThreat(victimBot.getOwner(), attacker.getUniqueId());
      }
    }
  }

  @EventHandler(priority = EventPriority.MONITOR)
  public void onDeath(EntityDeathEvent event) {
    if (manager.isBot(event.getEntity())) {
      event.getDrops().clear();
      event.setDroppedExp(0);
      manager.handleBotDeath(event.getEntity().getUniqueId());
    }
  }

  @EventHandler
  public void onQuit(PlayerQuitEvent event) {
    if (plugin.getConfig().getBoolean("remove-bots-on-owner-quit", true)) {
      manager.removeBotsOf(event.getPlayer().getUniqueId());
    }
  }

  private Entity resolveAttacker(Entity damager) {
    if (damager instanceof Projectile projectile) {
      ProjectileSource shooter = projectile.getShooter();
      if (shooter instanceof Entity entity) {
        return entity;
      }
    }
    return damager;
  }
}
