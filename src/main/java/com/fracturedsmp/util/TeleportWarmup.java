package com.fracturedsmp.util;

import com.fracturedsmp.FracturedSMPPlugin;

/**
 * Centralized teleport warmup delay configuration for all modules.
 *
 * <p>All teleport features use this single source of truth to avoid code duplication and ensure
 * consistent behavior across the application.
 *
 * @see com.fracturedsmp.modules.clans.ClanModule
 * @see com.fracturedsmp.modules.homes.HomesModule
 * @see com.fracturedsmp.modules.warps.WarpsModule
 */
public final class TeleportWarmup {

  private static final int DEFAULT_DELAY_SECONDS = 3;

  /** Warmup delay in seconds for teleport warmup (configurable). */
  public static int getDelay(FracturedSMPPlugin plugin) {
    return getDelay(plugin, "homes.teleport-warmup-seconds");
  }

  public static int getDelay(FracturedSMPPlugin plugin, String configPath) {
    return plugin.config().getInt(configPath, DEFAULT_DELAY_SECONDS);
  }

  private TeleportWarmup() {}
}
