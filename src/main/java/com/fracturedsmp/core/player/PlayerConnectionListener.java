package com.fracturedsmp.core.player;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.util.PluginLog;
import java.util.concurrent.TimeUnit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/** Preloads account data off the main thread and wires permissions on join. */
public final class PlayerConnectionListener implements Listener {
  private final FracturedSMPPlugin plugin;

  public PlayerConnectionListener(FracturedSMPPlugin plugin) {
    this.plugin = plugin;
  }

  @EventHandler(priority = EventPriority.LOWEST)
  public void onPreLogin(AsyncPlayerPreLoginEvent event) {
    long start = System.nanoTime();
    try {
      plugin
          .playerService()
          .preload(event.getUniqueId(), event.getName())
          .get(10, TimeUnit.SECONDS);
      plugin.timings().record("prelogin.load", System.nanoTime() - start);
    } catch (Exception exception) {
      PluginLog.error(
          plugin.getLogger(),
          "Could not preload player data for " + event.getName(),
          exception,
          plugin.config().debug());
      event.disallow(
          AsyncPlayerPreLoginEvent.Result.KICK_OTHER, plugin.messages().get("general.data-error"));
    }
  }

  @EventHandler(priority = EventPriority.LOW)
  public void onJoin(PlayerJoinEvent event) {
    Player player = event.getPlayer();
    plugin.permissions().refresh(player);
    plugin
        .scheduler()
        .syncLater(
            () -> {
              if (!player.isOnline()) {
                return;
              }
              plugin.mailbox().notifyPending(player);
            },
            40L);
  }

  @EventHandler
  public void onQuit(PlayerQuitEvent event) {
    plugin.permissions().clear(event.getPlayer());
    plugin.playerService().handleQuit(event.getPlayer().getUniqueId());
  }

  @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void onPlayerDeath(PlayerDeathEvent event) {
    Player victim = event.getEntity();
    plugin.playerService().incrementDeaths(victim.getUniqueId());
    if (victim.getKiller() != null && victim.getKiller() instanceof Player killer) {
      if (!killer.getUniqueId().equals(victim.getUniqueId())) {
        plugin.playerService().incrementKills(killer.getUniqueId());
      }
    }
  }
}
