package com.fracturedsmp.core.module;

import com.fracturedsmp.FracturedSMPPlugin;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.scheduler.BukkitTask;

/** Base module that tracks listeners and scheduled tasks so disable is complete. */
public abstract class AbstractModule implements Module {
  protected final FracturedSMPPlugin plugin;
  private final ModuleInfo info;
  private final List<Listener> listeners = new ArrayList<>();
  private final List<BukkitTask> tasks = new ArrayList<>();

  protected AbstractModule(FracturedSMPPlugin plugin, ModuleInfo info) {
    this.plugin = plugin;
    this.info = info;
  }

  @Override
  public final ModuleInfo info() {
    return info;
  }

  @Override
  public final void enable() {
    onEnable();
  }

  @Override
  public final void disable() {
    for (BukkitTask task : tasks) {
      if (task != null) {
        task.cancel();
      }
    }
    tasks.clear();
    for (Listener listener : listeners) {
      HandlerList.unregisterAll(listener);
    }
    listeners.clear();
    onDisable();
  }

  @Override
  public void reload() {
    onReload();
  }

  protected abstract void onEnable();

  protected void onDisable() {}

  protected void onReload() {}

  protected void listen(Listener listener) {
    listeners.add(listener);
    plugin.getServer().getPluginManager().registerEvents(listener, plugin);
  }

  protected BukkitTask schedule(Runnable runnable, long delayTicks, long periodTicks) {
    BukkitTask task = plugin.scheduler().timer(runnable, delayTicks, periodTicks);
    if (task != null) {
      tasks.add(task);
    }
    return task;
  }

  protected BukkitTask scheduleAsync(Runnable runnable, long delayTicks, long periodTicks) {
    BukkitTask task = plugin.scheduler().timerAsync(runnable, delayTicks, periodTicks);
    if (task != null) {
      tasks.add(task);
    }
    return task;
  }

  /** Registers a command tagged with this module so it is hidden and blocked when disabled. */
  protected void command(com.fracturedsmp.core.command.CommandSpec spec) {
    plugin.commands().register(spec.withModule(id()));
  }

  protected String id() {
    return info.id();
  }
}
