package com.fracturedsmp.modules.servercontrol;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.permission.PermissionNodes;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.bukkit.Chunk;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.BlockRedstoneEvent;
import org.bukkit.event.entity.EntitySpawnEvent;

/**
 * Configurable lag protections: redstone clocks, rapid block updates and excessive entities. All
 * thresholds, actions and notifications come from config.yml -> performance.
 */
public final class LagProtection implements Listener {
  private final FracturedSMPPlugin plugin;
  private final AtomicInteger redstoneCount = new AtomicInteger();
  private volatile long redstoneWindowStart = 0L;
  private volatile long redstoneCooldownUntil = 0L;
  private final Map<UUID, AtomicInteger> blockCounts = new ConcurrentHashMap<>();
  private final Map<UUID, Long> blockWindowStart = new ConcurrentHashMap<>();
  private final Map<String, Long> lastLogAt = new ConcurrentHashMap<>();

  public LagProtection(FracturedSMPPlugin plugin) {
    this.plugin = plugin;
  }

  private boolean enabled(String path, boolean fallback) {
    return plugin.config().getBoolean(path, fallback);
  }

  private boolean bypass(Player player) {
    if (player == null) {
      return false;
    }
    String node =
        plugin
            .config()
            .getString("performance.bypass-permission", PermissionNodes.PERFORMANCE_BYPASS);
    return plugin.permissions().has(player, node);
  }

  private boolean shouldLog(String key) {
    long cooldown =
        Math.max(1, plugin.config().getLong("performance.notifications.log-cooldown-seconds", 30L));
    long now = System.currentTimeMillis();
    Long last = lastLogAt.get(key);
    if (last != null && now - last < cooldown * 1000L) {
      return false;
    }
    lastLogAt.put(key, now);
    return true;
  }

  @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
  public void onRedstone(BlockRedstoneEvent event) {
    if (!enabled("performance.redstone.enabled", true)) {
      return;
    }
    long now = System.currentTimeMillis();
    if (now < redstoneCooldownUntil) {
      event.setNewCurrent(event.getOldCurrent());
      return;
    }
    if (now - redstoneWindowStart >= 1000L) {
      redstoneWindowStart = now;
      redstoneCount.set(0);
    }
    int count = redstoneCount.incrementAndGet();
    int max =
        Math.max(1, plugin.config().getInt("performance.redstone.max-events-per-second", 300));
    if (count <= max) {
      return;
    }
    int cooldown = Math.max(1, plugin.config().getInt("performance.redstone.cooldown-seconds", 5));
    redstoneCooldownUntil = now + cooldown * 1000L;
    event.setNewCurrent(event.getOldCurrent());
    String world = event.getBlock().getWorld().getName();
    if (shouldLog("redstone")) {
      if (plugin.config().getBoolean("performance.notifications.console-log", true)) {
        plugin
            .getLogger()
            .info(
                plugin
                    .messages()
                    .raw("performance.redstone-log")
                    .replace("{world}", world)
                    .replace("{count}", String.valueOf(count))
                    .replace("{cooldown}", String.valueOf(cooldown)));
      }
      if (plugin.config().getBoolean("performance.notifications.staff-alert", true)) {
        plugin.alerts().alert("performance.redstone", "world", world, "count", count);
      }
    }
  }

  private boolean checkBlockRate(Player player, String type) {
    if (!enabled("performance.block-updates.enabled", true) || bypass(player)) {
      return true;
    }
    long now = System.currentTimeMillis();
    Long start = blockWindowStart.get(player.getUniqueId());
    AtomicInteger counter = blockCounts.get(player.getUniqueId());
    if (start == null || counter == null || now - start >= 1000L) {
      blockWindowStart.put(player.getUniqueId(), now);
      counter = new AtomicInteger();
      blockCounts.put(player.getUniqueId(), counter);
    }
    int count = counter.incrementAndGet();
    int max =
        Math.max(
            1, plugin.config().getInt("performance.block-updates.max-per-player-per-second", 40));
    if (count <= max) {
      return true;
    }
    if (shouldLog("block-rate")) {
      if (plugin.config().getBoolean("performance.notifications.console-log", true)) {
        plugin
            .getLogger()
            .info(
                plugin
                    .messages()
                    .raw("performance.block-rate-log")
                    .replace("{player}", player.getName())
                    .replace("{limit}", String.valueOf(max)));
      }
      if (plugin.config().getBoolean("performance.notifications.staff-alert", true)) {
        plugin.alerts().alert("performance.block-rate", "player", player.getName());
      }
    }
    return false;
  }

  @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
  public void onBlockPlace(BlockPlaceEvent event) {
    if (!checkBlockRate(event.getPlayer(), "place")) {
      event.setCancelled(true);
      plugin
          .messages()
          .sendActionBar(
              event.getPlayer(), "performance.block-rate", "player", event.getPlayer().getName());
    }
  }

  @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
  public void onBlockBreak(BlockBreakEvent event) {
    if (!checkBlockRate(event.getPlayer(), "break")) {
      event.setCancelled(true);
      plugin
          .messages()
          .sendActionBar(
              event.getPlayer(), "performance.block-rate", "player", event.getPlayer().getName());
    }
  }

  @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
  public void onEntitySpawn(EntitySpawnEvent event) {
    if (!enabled("performance.entities.enabled", true)) {
      return;
    }
    if (event.getEntity() instanceof Player) {
      return;
    }
    int max = Math.max(1, plugin.config().getInt("performance.entities.max-per-chunk", 200));
    Chunk chunk = event.getLocation().getChunk();
    if (chunk.getEntities().length < max) {
      return;
    }
    event.setCancelled(true);
    String key = chunk.getWorld().getName() + ":" + chunk.getX() + ":" + chunk.getZ();
    if (shouldLog("entities:" + key)) {
      if (plugin.config().getBoolean("performance.notifications.console-log", true)) {
        plugin
            .getLogger()
            .info(
                plugin
                    .messages()
                    .raw("performance.entities-log")
                    .replace("{x}", String.valueOf(chunk.getX() * 16))
                    .replace("{z}", String.valueOf(chunk.getZ() * 16))
                    .replace("{world}", chunk.getWorld().getName())
                    .replace("{limit}", String.valueOf(max)));
      }
      if (plugin.config().getBoolean("performance.notifications.staff-alert", true)) {
        plugin
            .alerts()
            .alert(
                "performance.entities",
                "x",
                chunk.getX() * 16,
                "z",
                chunk.getZ() * 16,
                "world",
                chunk.getWorld().getName());
      }
    }
  }
}
