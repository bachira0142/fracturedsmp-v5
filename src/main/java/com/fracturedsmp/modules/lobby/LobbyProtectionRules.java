package com.fracturedsmp.modules.lobby;

import org.bukkit.Material;
import org.bukkit.Tag;

/** Pure helper for identifying interactive blocks protected in the lobby world. */
public final class LobbyProtectionRules {
  private LobbyProtectionRules() {}

  /** Returns true when right-clicking the given material should be blocked by lobby no-interact. */
  public static boolean isProtectedInteractionBlock(Material type) {
    if (type == null || type.isAir()) {
      return false;
    }
    if (Tag.DOORS.isTagged(type)
        || Tag.TRAPDOORS.isTagged(type)
        || Tag.FENCE_GATES.isTagged(type)
        || Tag.BUTTONS.isTagged(type)
        || Tag.SHULKER_BOXES.isTagged(type)
        || Tag.BEDS.isTagged(type)
        || Tag.ANVIL.isTagged(type)
        || Tag.CANDLES.isTagged(type)
        || Tag.CAMPFIRES.isTagged(type)
        || Tag.FLOWER_POTS.isTagged(type)) {
      return true;
    }
    String name = type.name();
    if (name.endsWith("_BUTTON") || name.endsWith("_SIGN") || name.endsWith("_HANGING_SIGN")) {
      return true;
    }
    return switch (type) {
      case CHEST,
          TRAPPED_CHEST,
          BARREL,
          ENDER_CHEST,
          FURNACE,
          BLAST_FURNACE,
          SMOKER,
          HOPPER,
          DROPPER,
          DISPENSER,
          CRAFTER,
          CRAFTING_TABLE,
          BREWING_STAND,
          ENCHANTING_TABLE,
          GRINDSTONE,
          STONECUTTER,
          CARTOGRAPHY_TABLE,
          LOOM,
          SMITHING_TABLE,
          LECTERN,
          LEVER,
          NOTE_BLOCK,
          JUKEBOX,
          REPEATER,
          COMPARATOR,
          DAYLIGHT_DETECTOR,
          DRAGON_EGG,
          CAKE,
          BEACON,
          BELL,
          COMPOSTER,
          RESPAWN_ANCHOR,
          DECORATED_POT,
          CHISELED_BOOKSHELF,
          VAULT -> true;
      default -> false;
    };
  }
}
