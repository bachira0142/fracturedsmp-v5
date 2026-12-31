package com.fracturedsmp.util;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

/** Thin, safe wrapper around the Bukkit scheduler with enabled checks. */
public final class Scheduler {
  private final Plugin plugin;

  public Scheduler(Plugin plugin) {
    this.plugin = plugin;
  }

  public void sync(Runnable runnable) {
    if (!plugin.isEnabled()) {
      return;
    }
    if (Bukkit.isPrimaryThread()) {
      runnable.run();
    } else {
      Bukkit.getScheduler().runTask(plugin, runnable);
    }
  }

  public BukkitTask syncLater(Runnable runnable, long delayTicks) {
    if (!plugin.isEnabled()) {
      return null;
    }
    return Bukkit.getScheduler().runTaskLater(plugin, runnable, Math.max(0, delayTicks));
  }

  public BukkitTask timer(Runnable runnable, long delayTicks, long periodTicks) {
    if (!plugin.isEnabled()) {
      return null;
    }
    return Bukkit.getScheduler()
        .runTaskTimer(plugin, runnable, Math.max(0, delayTicks), Math.max(1, periodTicks));
  }

  public BukkitTask timerAsync(Runnable runnable, long delayTicks, long periodTicks) {
    if (!plugin.isEnabled()) {
      return null;
    }
    return Bukkit.getScheduler()
        .runTaskTimerAsynchronously(
            plugin, runnable, Math.max(0, delayTicks), Math.max(1, periodTicks));
  }

  public void cancel(BukkitTask task) {
    if (task != null) {
      task.cancel();
    }
  }
}
