package com.fracturedsmp.modules.lobby;

import java.util.Locale;

/** Pure block classification for lobby interaction protection. */
public final class LobbyProtectionRules {
  private LobbyProtectionRules() {}

  /**
   * Decides whether a lobby damage event is cancelled. PvP hits follow only no-pvp; other damage
   * follows only no-damage. A bypassing player is never blocked.
   */
  public static boolean shouldBlockDamage(
      boolean noPvp, boolean noDamage, boolean byEntity, boolean bypass) {
    if (bypass) {
      return false;
    }
    return byEntity ? noPvp : noDamage;
  }

  /**
   * True for doors, trapdoors, fence gates, buttons and levers. Pressure plates are intentionally
   * excluded because lobby launchpads use them.
   */
  public static boolean isProtectedInteractionBlock(String materialName) {
    if (materialName == null || materialName.isBlank()) {
      return false;
    }
    String name = materialName.trim().toUpperCase(Locale.ROOT);
    return name.equals("LEVER")
        || name.endsWith("_DOOR")
        || name.endsWith("_TRAPDOOR")
        || name.endsWith("_FENCE_GATE")
        || name.endsWith("_BUTTON");
  }
}
