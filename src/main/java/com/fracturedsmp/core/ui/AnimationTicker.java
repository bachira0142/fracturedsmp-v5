package com.fracturedsmp.core.ui;

import com.fracturedsmp.FracturedSMPPlugin;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import org.bukkit.scheduler.BukkitTask;

/** One shared server ticker that runs only while at least one animation is active. */
public final class AnimationTicker {
  private final FracturedSMPPlugin plugin;
  private final List<BooleanSupplier> running = new ArrayList<>();
  private BukkitTask task;

  public AnimationTicker(FracturedSMPPlugin plugin) {
    this.plugin = plugin;
  }

  /** Adds a tick task that returns true when it is finished. */
  public void add(BooleanSupplier animation) {
    running.add(animation);
    if (task == null) {
      task = plugin.scheduler().timer(this::tick, 1L, 1L);
    }
  }

  public boolean active() {
    return !running.isEmpty();
  }

  private void tick() {
    running.removeIf(
        animation -> {
          try {
            return animation.getAsBoolean();
          } catch (RuntimeException exception) {
            plugin.getLogger().warning("Animation failed: " + exception.getMessage());
            return true;
          }
        });
    if (running.isEmpty() && task != null) {
      task.cancel();
      task = null;
    }
  }
}
