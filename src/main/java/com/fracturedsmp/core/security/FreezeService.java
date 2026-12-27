package com.fracturedsmp.core.security;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.player.PlayerService;
import com.fracturedsmp.util.Text;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;

/** Persistent freeze state. Frozen players cannot run commands except the configured allowlist. */
public final class FreezeService implements Listener {
  private final FracturedSMPPlugin plugin;
  private final PlayerService players;
  private final AuditService audit;
  private final AlertService alerts;
  private final Map<UUID, String> reasons = new ConcurrentHashMap<>();

  public FreezeService(
      FracturedSMPPlugin plugin, PlayerService players, AuditService audit, AlertService alerts) {
    this.plugin = plugin;
    this.players = players;
    this.audit = audit;
    this.alerts = alerts;
    plugin.getServer().getPluginManager().registerEvents(this, plugin);
  }

  public boolean isFrozen(UUID uuid) {
    return players.isFrozen(uuid);
  }

  public String reason(UUID uuid) {
    return reasons.getOrDefault(uuid, "No reason supplied");
  }

  public CompletableFuture<Boolean> setFrozen(
      Player target, boolean frozen, String reason, org.bukkit.command.CommandSender actor) {
    return players
        .setFrozen(target.getUniqueId(), frozen)
        .thenApply(
            result -> {
              if (frozen) {
                reasons.put(target.getUniqueId(), Text.sanitizePlain(reason, 120));
              } else {
                reasons.remove(target.getUniqueId());
              }
              plugin
                  .scheduler()
                  .sync(
                      () -> {
                        if (frozen) {
                          plugin.messages().send(target, "freeze.frozen", "reason", reason(reason));
                        } else {
                          plugin.messages().send(target, "freeze.unfrozen");
                        }
                        plugin
                            .sounds()
                            .play(
                                target,
                                frozen
                                    ? com.fracturedsmp.core.config.SoundProfile.Event.ERROR
                                    : com.fracturedsmp.core.config.SoundProfile.Event.SUCCESS);
                        alerts.alert(
                            frozen ? "freeze.staff-frozen" : "freeze.staff-unfrozen",
                            "staff",
                            actor.getName(),
                            "player",
                            target.getName());
                      });
              audit.record(
                  actor,
                  frozen ? "freeze" : "unfreeze",
                  target.getName(),
                  reason == null ? "" : reason);
              return result;
            });
  }

  private String reason(String supplied) {
    return supplied == null || supplied.isBlank()
        ? "No reason supplied"
        : Text.sanitizePlain(supplied, 120);
  }

  @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
  public void onMove(PlayerMoveEvent event) {
    if (!plugin.config().freezePreventMovement() || !isFrozen(event.getPlayer().getUniqueId())) {
      return;
    }
    Location from = event.getFrom();
    Location to = event.getTo();
    if (to == null) {
      return;
    }
    if (from.getX() != to.getX() || from.getY() != to.getY() || from.getZ() != to.getZ()) {
      to.setX(from.getX());
      to.setY(from.getY());
      to.setZ(from.getZ());
      event.setTo(to);
    }
  }

  @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
  public void onBlockBreak(org.bukkit.event.block.BlockBreakEvent event) {
    if (isFrozen(event.getPlayer().getUniqueId())) {
      event.setCancelled(true);
    }
  }

  @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
  public void onBlockPlace(org.bukkit.event.block.BlockPlaceEvent event) {
    if (isFrozen(event.getPlayer().getUniqueId())) {
      event.setCancelled(true);
    }
  }

  @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
  public void onDrop(org.bukkit.event.player.PlayerDropItemEvent event) {
    if (isFrozen(event.getPlayer().getUniqueId())) {
      event.setCancelled(true);
    }
  }

  @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
  public void onPickup(org.bukkit.event.entity.EntityPickupItemEvent event) {
    if (event.getEntity() instanceof Player player && isFrozen(player.getUniqueId())) {
      event.setCancelled(true);
    }
  }

  @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
  public void onInteract(org.bukkit.event.player.PlayerInteractEvent event) {
    if (isFrozen(event.getPlayer().getUniqueId())) {
      event.setCancelled(true);
    }
  }

  @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
  public void onDamage(org.bukkit.event.entity.EntityDamageEvent event) {
    if (event.getEntity() instanceof Player player && isFrozen(player.getUniqueId())) {
      event.setCancelled(true);
    }
  }

  @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
  public void onDamageByEntity(org.bukkit.event.entity.EntityDamageByEntityEvent event) {
    if (event.getDamager() instanceof Player player && isFrozen(player.getUniqueId())) {
      event.setCancelled(true);
    }
  }

  @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
  public void onInventoryClick(org.bukkit.event.inventory.InventoryClickEvent event) {
    if (event.getWhoClicked() instanceof Player player && isFrozen(player.getUniqueId())) {
      event.setCancelled(true);
    }
  }

  @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
  public void onInventoryDrag(org.bukkit.event.inventory.InventoryDragEvent event) {
    if (event.getWhoClicked() instanceof Player player && isFrozen(player.getUniqueId())) {
      event.setCancelled(true);
    }
  }

  @EventHandler
  public void onJoin(PlayerJoinEvent event) {
    Player player = event.getPlayer();
    plugin
        .scheduler()
        .syncLater(
            () -> {
              if (!isFrozen(player.getUniqueId())) {
                return;
              }
              plugin
                  .messages()
                  .send(player, "freeze.still-frozen", "reason", reason(player.getUniqueId()));
              alerts.alert("freeze.staff-rejoined", "player", player.getName());
            },
            20L);
  }
}
