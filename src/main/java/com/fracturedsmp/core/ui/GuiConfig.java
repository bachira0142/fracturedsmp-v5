package com.fracturedsmp.core.ui;

import com.fracturedsmp.FracturedSMPPlugin;
import org.bukkit.Material;

/** Small helpers for config-driven GUI button items. */
public final class GuiConfig {
  private GuiConfig() {}

  public static Material material(FracturedSMPPlugin plugin, String path, Material fallback) {
    String raw = plugin.config().getString(path, fallback.name());
    if (raw == null || raw.isBlank()) {
      return fallback;
    }
    try {
      return Material.valueOf(raw.trim().toUpperCase(java.util.Locale.ROOT));
    } catch (IllegalArgumentException exception) {
      return fallback;
    }
  }
}
