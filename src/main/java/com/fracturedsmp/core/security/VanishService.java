package com.fracturedsmp.core.security;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.permission.PermissionRegistry;
import com.fracturedsmp.core.player.PlayerService;
import java.util.concurrent.CompletableFuture;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

/** Persistent vanish with staff visibility. */
public final class VanishService implements Listener {
  private final FracturedSMPPlugin plugin;
  private final PlayerService players;
  private final PermissionRegistry permissions;
  private final AuditService audit;
  private final AlertService alerts;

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
  }

  public boolean isVanished(Player player) {
    return players.get(player.getUniqueId()).map(data -> data.vanished()).orElse(false);
  }

  public CompletableFuture<Boolean> toggle(Player player, org.bukkit.command.CommandSender actor) {
    boolean next = !isVanished(player);
    return players
        .setVanished(player.getUniqueId(), next)
        .thenApply(
            result -> {
              plugin
                  .scheduler()
                  .sync(
                      () -> {
                        applyAll();
                        plugin
                            .messages()
                            .send(player, result ? "vanish.enabled" : "vanish.disabled");
                        plugin
                            .sounds()
                            .play(player, com.fracturedsmp.core.config.SoundProfile.Event.SUCCESS);
                        alerts.alert(
                            result ? "vanish.staff-enabled" : "vanish.staff-disabled",
                            "player",
                            player.getName(),
                            "staff",
                            actor.getName());
                      });
              audit.record(actor, result ? "vanish" : "unvanish", player.getName(), "");
              return result;
            });
  }

  public void applyAll() {
    for (Player viewer : Bukkit.getOnlinePlayers()) {
      for (Player other : Bukkit.getOnlinePlayers()) {
        if (viewer.equals(other)) {
          continue;
        }
        if (isVanished(other) && !permissions.isStaff(viewer)) {
          viewer.hidePlayer(plugin, other);
        } else {
          viewer.showPlayer(plugin, other);
        }
      }
    }
  }

  @EventHandler
  public void onJoin(PlayerJoinEvent event) {
    Player joining = event.getPlayer();
    plugin
        .scheduler()
        .syncLater(
            () -> {
              if (!plugin.isEnabled()) {
                return;
              }
              for (Player other : Bukkit.getOnlinePlayers()) {
                if (other.equals(joining)) {
                  continue;
                }
                if (isVanished(other) && !permissions.isStaff(joining)) {
                  joining.hidePlayer(plugin, other);
                }
              }
              if (isVanished(joining)) {
                for (Player viewer : Bukkit.getOnlinePlayers()) {
                  if (!viewer.equals(joining) && !permissions.isStaff(viewer)) {
                    viewer.hidePlayer(plugin, joining);
                  }
                }
                plugin.messages().send(joining, "vanish.still-vanished");
              }
            },
            20L);
  }
}
