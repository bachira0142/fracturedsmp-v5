package com.fracturedsmp.core.security;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.config.SoundProfile;
import com.fracturedsmp.core.permission.PermissionNodes;
import com.fracturedsmp.core.permission.PermissionRegistry;
import com.fracturedsmp.core.player.PlayerData;
import com.fracturedsmp.core.player.PlayerService;
import com.fracturedsmp.core.role.Role;
import com.fracturedsmp.util.Text;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.EntityTargetLivingEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;

/**
 * Persistent vanish with instant visibility sync, staff priority handling, vanish-aware tab
 * completion helpers, silent/no-collision mode, mob/pickup/pressure-plate protection, and
 * action-bar reminders.
 */
public final class VanishService implements Listener {
  private final FracturedSMPPlugin plugin;
  private final PlayerService players;
  private final PermissionRegistry permissions;
  private final AuditService audit;
  private final AlertService alerts;
  private final Set<UUID> vanishedPlayers = ConcurrentHashMap.newKeySet();

  public VanishService(
      FracturedSMPPlugin plugin,
      PlayerService players,
      PermissionRegistry permissions,
      AuditService audit,
      AlertService alerts) {
    this.plugin = plugin;
    this.players = players;
    this.permissions = permissions;
    this.audit = audit;
    this.alerts = alerts;
    plugin.getServer().getPluginManager().registerEvents(this, plugin);
    plugin.scheduler().timer(this::sendActionBarReminders, 40L, 40L);
  }

  public boolean isVanished(Player player) {
    if (player == null) {
      return false;
    }
    return isVanished(player.getUniqueId());
  }

  public boolean isVanished(UUID uuid) {
    if (uuid == null) {
      return false;
    }
    if (vanishedPlayers.contains(uuid)) {
      return true;
    }
    return players.get(uuid).map(PlayerData::vanished).orElse(false);
  }

  /** True when viewer is allowed to see target even if target is vanished. */
  public boolean canSee(Player viewer, Player target) {
    if (viewer == null || target == null) {
      return true;
    }
    if (viewer.equals(target) || !isVanished(target)) {
      return true;
    }
    boolean hideFromStaff = plugin.config().getBoolean("vanish.hide-from-staff", false);
    if (hideFromStaff) {
      return permissions.isLeader(viewer)
          || permissions.has(viewer, PermissionNodes.STAFF_VANISH_SEE);
    }
    if (!permissions.isStaff(viewer)) {
      return false;
    }
    Role viewerRole = plugin.roles().primaryRole(viewer.getUniqueId());
    Role targetRole = plugin.roles().primaryRole(target.getUniqueId());
    int viewerPriority = plugin.roles().config().priority(viewerRole);
    int targetPriority = plugin.roles().config().priority(targetRole);
    return viewerPriority >= targetPriority
        || permissions.has(viewer, PermissionNodes.STAFF_VANISH_SEE);
  }

  public boolean canSee(CommandSender viewer, Player target) {
    if (target == null) {
      return false;
    }
    if (!(viewer instanceof Player player)) {
      return true;
    }
    return canSee(player, target);
  }

  /** Online player names visible to the given sender (hides vanished staff from non-staff). */
  public List<String> visibleOnlineNames(CommandSender viewer) {
    List<String> names = new ArrayList<>();
    for (Player online : Bukkit.getOnlinePlayers()) {
      if (canSee(viewer, online)) {
        names.add(online.getName());
      }
    }
    names.sort(String.CASE_INSENSITIVE_ORDER);
    return names;
  }

  /** Finds an online player by exact name only if visible to the given sender. */
  public Player findVisiblePlayer(CommandSender viewer, String name) {
    if (name == null || name.isBlank()) {
      return null;
    }
    Player target = Bukkit.getPlayerExact(name);
    if (target == null || !canSee(viewer, target)) {
      return null;
    }
    return target;
  }

  public int visibleOnlineCount(Player viewer) {
    int count = 0;
    for (Player online : Bukkit.getOnlinePlayers()) {
      if (canSee(viewer, online)) {
        count++;
      }
    }
    return count;
  }

  public CompletableFuture<Boolean> toggle(Player player, CommandSender actor) {
    return setVanished(player, !isVanished(player), actor);
  }

  public CompletableFuture<Boolean> setVanished(Player player, boolean next, CommandSender actor) {
    UUID uuid = player.getUniqueId();
    if (next) {
      vanishedPlayers.add(uuid);
    } else {
      vanishedPlayers.remove(uuid);
    }
    players.get(uuid).ifPresent(data -> data.vanished(next));

    plugin
        .scheduler()
        .sync(
            () -> {
              applyPlayerState(player, next);
              applyAll();
              plugin.messages().send(player, next ? "vanish.enabled" : "vanish.disabled");
              plugin.sounds().play(player, SoundProfile.Event.SUCCESS);
              alerts.alert(
                  next ? "vanish.staff-enabled" : "vanish.staff-disabled",
                  "player",
                  player.getName(),
                  "staff",
                  actor.getName());
            });
    audit.record(actor, next ? "vanish" : "unvanish", player.getName(), "");

    return players
        .setVanished(uuid, next)
        .exceptionally(
            error -> {
              plugin
                  .getLogger()
                  .warning(
                      "Could not persist vanish state for "
                          + player.getName()
                          + ": "
                          + error.getMessage());
              return next;
            });
  }

  private void applyPlayerState(Player player, boolean vanished) {
    if (player == null || !player.isOnline()) {
      return;
    }
    player.setSilent(vanished);
    player.setCollidable(!vanished);
    if (vanished) {
      player.sendActionBar(
          Text.parse(
              "<gray>✦ <green>Vanished</green> <dark_gray>·</dark_gray> <gray>Hidden</gray>"));
    }
  }

  public void applyAll() {
    for (Player viewer : Bukkit.getOnlinePlayers()) {
      for (Player other : Bukkit.getOnlinePlayers()) {
        if (viewer.equals(other)) {
          continue;
        }
        if (canSee(viewer, other)) {
          viewer.showPlayer(plugin, other);
        } else {
          viewer.hidePlayer(plugin, other);
        }
      }
    }
  }

  private void sendActionBarReminders() {
    if (!plugin.isEnabled()) {
      return;
    }
    for (Player player : Bukkit.getOnlinePlayers()) {
      if (isVanished(player)) {
        player.sendActionBar(
            Text.parse(
                "<gray>✦ <green>Vanished</green> <dark_gray>·</dark_gray> <gray>Hidden</gray>"));
      }
    }
  }

  @EventHandler(priority = EventPriority.HIGH)
  public void onJoin(PlayerJoinEvent event) {
    Player joining = event.getPlayer();
    boolean persistedVanish =
        players.get(joining.getUniqueId()).map(PlayerData::vanished).orElse(false);
    if (persistedVanish) {
      vanishedPlayers.add(joining.getUniqueId());
      event.joinMessage(null);
      applyPlayerState(joining, true);
    } else {
      vanishedPlayers.remove(joining.getUniqueId());
    }
    applyAll();
    plugin
        .scheduler()
        .syncLater(
            () -> {
              if (!plugin.isEnabled() || !joining.isOnline()) {
                return;
              }
              applyAll();
              if (isVanished(joining)) {
                applyPlayerState(joining, true);
                plugin.messages().send(joining, "vanish.still-vanished");
              }
            },
            25L);
  }

  @EventHandler(priority = EventPriority.HIGH)
  public void onQuit(PlayerQuitEvent event) {
    Player player = event.getPlayer();
    if (isVanished(player)) {
      event.quitMessage(null);
    }
    vanishedPlayers.remove(player.getUniqueId());
  }

  @EventHandler(priority = EventPriority.HIGH)
  public void onDeath(PlayerDeathEvent event) {
    if (isVanished(event.getEntity())) {
      event.deathMessage(null);
    }
  }

  @EventHandler
  public void onWorldChange(PlayerChangedWorldEvent event) {
    Player player = event.getPlayer();
    if (isVanished(player)) {
      applyPlayerState(player, true);
    }
    plugin.scheduler().syncLater(this::applyAll, 1L);
  }

  @EventHandler
  public void onRespawn(PlayerRespawnEvent event) {
    Player player = event.getPlayer();
    if (isVanished(player)) {
      plugin
          .scheduler()
          .syncLater(
              () -> {
                applyPlayerState(player, true);
                applyAll();
              },
              1L);
    }
  }

  @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void onMobTarget(EntityTargetLivingEntityEvent event) {
    if (event.getTarget() instanceof Player player && isVanished(player)) {
      event.setCancelled(true);
    }
  }

  @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void onPickup(EntityPickupItemEvent event) {
    if (event.getEntity() instanceof Player player && isVanished(player)) {
      event.setCancelled(true);
    }
  }

  @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void onPhysicalInteract(PlayerInteractEvent event) {
    if (event.getAction() == Action.PHYSICAL && isVanished(event.getPlayer())) {
      event.setCancelled(true);
    }
  }
}
