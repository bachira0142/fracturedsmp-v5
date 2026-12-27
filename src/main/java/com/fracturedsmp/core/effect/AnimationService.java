package com.fracturedsmp.core.effect;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.util.Text;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

/**
 * Minimal animation helpers: teleport countdown titles/action bars. Each animation is bounded to a
 * small number of ticks to avoid MSPT impact.
 */
public final class AnimationService {
  private final FracturedSMPPlugin plugin;

  public AnimationService(FracturedSMPPlugin plugin) {
    this.plugin = plugin;
  }

  /**
   * Plays a teleport countdown: title + actionbar each second, then runs onSuccess. Returns a
   * BukkitTask (the last scheduled syncLater) that can be cancelled if the player moves or takes
   * damage.
   */
  public org.bukkit.scheduler.BukkitTask teleportCountdown(
      Player player, int seconds, Component title, Component subtitle, Runnable onSuccess) {
    if (seconds <= 0 || !player.isOnline()) {
      plugin.scheduler().sync(onSuccess);
      return null;
    }
    return countdown(player, seconds, title, subtitle, onSuccess);
  }

  private org.bukkit.scheduler.BukkitTask countdown(
      Player player, int remaining, Component title, Component subtitle, Runnable onSuccess) {
    if (!player.isOnline()) {
      return null;
    }
    player.sendTitle(Text.plain(title), Text.plain(subtitle), 0, 20, 0);
    player.sendActionBar(Component.text("Teleporting in " + remaining + "s · do not move"));
    if (remaining <= 1) {
      plugin.scheduler().sync(onSuccess);
      return null;
    }
    return plugin
        .scheduler()
        .syncLater(() -> countdown(player, remaining - 1, title, subtitle, onSuccess), 20L);
  }
}
