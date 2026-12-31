package com.fracturedsmp.core.player;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.security.NameGuard;
import com.fracturedsmp.util.PluginLog;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import net.kyori.adventure.text.Component;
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

  private final boolean offlineMode;
  private final Set<String> onlineNames = ConcurrentHashMap.newKeySet();

  public PlayerConnectionListener(FracturedSMPPlugin plugin) {
    this.plugin = plugin;
    this.offlineMode = !plugin.getServer().getOnlineMode();
  }

  @EventHandler(priority = EventPriority.LOWEST)
  public void onPreLogin(AsyncPlayerPreLoginEvent event) {
    long start = System.nanoTime();
    try {
      Component refusal = offlineMode ? refusalFor(event) : null;
      if (refusal != null) {
        event.disallow(AsyncPlayerPreLoginEvent.Result.KICK_OTHER, refusal);
        return;
      }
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

  /** Must run before preload, which creates the account row. */
  private Component refusalFor(AsyncPlayerPreLoginEvent event) throws Exception {
    String name = event.getName();
    String ip = event.getAddress().getHostAddress();
    if (onlineNames.contains(name.toLowerCase(Locale.ROOT))) {
      return plugin.messages().get("auth.already-online");
    }
    boolean knownAccount =
        plugin.playerService().findName(event.getUniqueId()).get(5, TimeUnit.SECONDS).isPresent();
    if (!knownAccount) {
      Optional<String> required =
          NameGuard.requiredSpelling(
              name,
              plugin.playerService().findNamesIgnoringCase(name).get(5, TimeUnit.SECONDS),
              plugin.config().roles().configuredAssignments().keySet());
      if (required.isPresent()) {
        return plugin.messages().get("auth.name-case", "name", required.get());
      }
      if (plugin.config().getBoolean("economy.anti-alt.enabled", true)) {
        int max = Math.max(1, plugin.config().getInt("economy.anti-alt.max-accounts-per-ip", 3));
        int accounts =
            plugin.playerService().accountsOnIp(ip, event.getUniqueId()).get(5, TimeUnit.SECONDS);
        if (accounts >= max) {
          return plugin.messages().get("auth.too-many-accounts", "max", max);
        }
      }
    }
    plugin.playerService().recordIp(event.getUniqueId(), ip).get(5, TimeUnit.SECONDS);
    return null;
  }

  @EventHandler
  public void onJoin(PlayerJoinEvent event) {
    Player player = event.getPlayer();
    onlineNames.add(player.getName().toLowerCase(Locale.ROOT));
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
    onlineNames.remove(event.getPlayer().getName().toLowerCase(Locale.ROOT));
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
