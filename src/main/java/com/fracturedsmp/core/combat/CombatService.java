package com.fracturedsmp.core.combat;

import com.fracturedsmp.FracturedSMPPlugin;
import java.util.ArrayList;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

/**
 * PvP combat tag. Teleports and commands ask this service whether a player is in combat. Tagged
 * players who quit drop their items and die.
 */
public final class CombatService implements Listener {
  private final FracturedSMPPlugin plugin;
  private final Map<UUID, Long> taggedUntil = new ConcurrentHashMap<>();

  public CombatService(FracturedSMPPlugin plugin) {
    this.plugin = plugin;
    plugin.getServer().getPluginManager().registerEvents(this, plugin);
    plugin.scheduler().timer(this::tick, 20L, 20L);
  }

  public void tag(Player attacker, Player victim) {
    if (attacker == null || victim == null) {
      return;
    }
    if (!plugin.config().getBoolean("combat.log.enabled", true)) {
      return;
    }
    int seconds = Math.max(1, plugin.config().getInt("combat.log.duration-seconds", 10));
    long until = System.currentTimeMillis() + seconds * 1000L;
    taggedUntil.merge(attacker.getUniqueId(), until, Math::max);
    taggedUntil.merge(victim.getUniqueId(), until, Math::max);
  }

  public boolean isInCombat(UUID uuid) {
    if (uuid == null) {
      return false;
    }
    Long until = taggedUntil.get(uuid);
    return until != null && until > System.currentTimeMillis();
  }

  public void clear(UUID uuid) {
    if (uuid != null) {
      taggedUntil.remove(uuid);
    }
  }

  private void tick() {
    if (!plugin.config().getBoolean("combat.log.enabled", true)) {
      taggedUntil.clear();
      return;
    }
    long now = System.currentTimeMillis();
    taggedUntil.entrySet().removeIf(entry -> entry.getValue() <= now);
    for (Map.Entry<UUID, Long> entry : new ArrayList<>(taggedUntil.entrySet())) {
      Player player = plugin.getServer().getPlayer(entry.getKey());
      if (player == null || !player.isOnline()) {
        continue;
      }
      long seconds = Math.max(1L, (entry.getValue() - now + 999L) / 1000L);
      plugin.messages().sendActionBar(player, "clan.combat-log-active", "seconds", seconds);
    }
  }

  @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void onQuit(PlayerQuitEvent event) {
    Player player = event.getPlayer();
    Long until = taggedUntil.remove(player.getUniqueId());
    if (until == null || until <= System.currentTimeMillis()) {
      return;
    }
    if (!plugin.config().getBoolean("combat.log.enabled", true)) {
      return;
    }
    Location location = player.getLocation();
    PlayerInventory inventory = player.getInventory();
    for (ItemStack item : inventory.getContents()) {
      if (item != null && item.getType() != Material.AIR) {
        location.getWorld().dropItemNaturally(location, item.clone());
      }
    }
    inventory.clear();
    player.setHealth(0.0D);
  }

  @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void onDeath(PlayerDeathEvent event) {
    clear(event.getEntity().getUniqueId());
  }
}
