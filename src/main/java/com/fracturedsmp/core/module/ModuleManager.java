package com.fracturedsmp.core.module;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.util.PluginLog;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Enables, disables and reloads modules based on config.yml. */
public final class ModuleManager {
  public record ModuleStatus(ModuleInfo info, boolean enabled, String error) {}

  private final FracturedSMPPlugin plugin;
  private final Map<String, Module> modules = new LinkedHashMap<>();
  private final Map<String, Boolean> enabled = new LinkedHashMap<>();
  private final Map<String, String> errors = new LinkedHashMap<>();

  public ModuleManager(FracturedSMPPlugin plugin) {
    this.plugin = plugin;
  }

  public void register(Module module) {
    String id = module.info().id();
    if (modules.putIfAbsent(id, module) != null) {
      throw new IllegalStateException("Duplicate module id: " + id);
    }
    enabled.put(id, false);
  }

  public void startAll() {
    for (Module module : modules.values()) {
      if (plugin.config().moduleEnabled(module.info().id(), module.info().defaultEnabled())) {
        enableModule(module.info().id());
      } else {
        PluginLog.info(
            plugin.getLogger(), "Module " + module.info().id() + " is disabled in config.yml");
      }
    }
  }

  public boolean enableModule(String id) {
    Module module = modules.get(id);
    if (module == null || enabled.getOrDefault(id, false)) {
      return false;
    }
    try {
      module.enable();
      enabled.put(id, true);
      errors.remove(id);
      PluginLog.info(plugin.getLogger(), "Module " + id + " enabled");
      return true;
    } catch (Throwable error) {
      errors.put(
          id, error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage());
      enabled.put(id, false);
      PluginLog.error(
          plugin.getLogger(), "Module " + id + " failed to enable", error, plugin.config().debug());
      try {
        module.disable();
      } catch (RuntimeException cleanupError) {
        PluginLog.warn(
            plugin.getLogger(),
            "Module " + id + " cleanup also failed: " + cleanupError.getMessage());
      }
      return false;
    }
  }

  public boolean disableModule(String id) {
    Module module = modules.get(id);
    if (module == null || !enabled.getOrDefault(id, false)) {
      return false;
    }
    try {
      module.disable();
      PluginLog.info(plugin.getLogger(), "Module " + id + " disabled");
    } catch (RuntimeException error) {
      PluginLog.warn(
          plugin.getLogger(), "Module " + id + " failed to disable cleanly: " + error.getMessage());
    } finally {
      enabled.put(id, false);
      errors.remove(id);
    }
    return true;
  }

  public void reloadAll() {
    List<Module> ordered = new ArrayList<>(modules.values());
    for (int index = ordered.size() - 1; index >= 0; index--) {
      Module module = ordered.get(index);
      String id = module.info().id();
      boolean desired = plugin.config().moduleEnabled(id, module.info().defaultEnabled());
      if (enabled.getOrDefault(id, false) && !desired) {
        disableModule(id);
      }
    }
    for (Module module : ordered) {
      String id = module.info().id();
      boolean desired = plugin.config().moduleEnabled(id, module.info().defaultEnabled());
      if (!enabled.getOrDefault(id, false) && desired) {
        enableModule(id);
      } else if (enabled.getOrDefault(id, false) && desired) {
        try {
          module.reload();
          errors.remove(id);
        } catch (RuntimeException error) {
          errors.put(id, error.getMessage());
          PluginLog.error(
              plugin.getLogger(),
              "Module " + id + " failed to reload",
              error,
              plugin.config().debug());
        }
      }
    }
  }

  public void disableAll() {
    List<Module> ordered = new ArrayList<>(modules.values());
    for (int index = ordered.size() - 1; index >= 0; index--) {
      Module module = ordered.get(index);
      if (enabled.getOrDefault(module.info().id(), false)) {
        disableModule(module.info().id());
      }
    }
  }

  public boolean isEnabled(String id) {
    return enabled.getOrDefault(id, false);
  }

  public Optional<Module> module(String id) {
    return Optional.ofNullable(modules.get(id));
  }

  public List<ModuleStatus> statuses() {
    List<ModuleStatus> statuses = new ArrayList<>();
    for (Module module : modules.values()) {
      String id = module.info().id();
      statuses.add(new ModuleStatus(module.info(), isEnabled(id), errors.get(id)));
    }
    return statuses;
  }

  public Map<String, Module> modules() {
    return Map.copyOf(modules);
  }
}
