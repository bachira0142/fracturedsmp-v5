package com.fracturedsmp.util;

import java.util.Base64;
import org.bukkit.inventory.ItemStack;

/** Serializes item stacks for storage in SQLite/MySQL. Uses Paper's binary item format. */
public final class ItemSerializer {
  public static final int MAX_SERIALIZED_BYTES = 262_144;

  private ItemSerializer() {}

  public static String serialize(ItemStack itemStack) {
    if (itemStack == null || itemStack.getType().isAir()) {
      throw new IllegalArgumentException("Cannot store an empty item stack");
    }
    byte[] bytes = itemStack.serializeAsBytes();
    if (bytes.length > MAX_SERIALIZED_BYTES) {
      throw new IllegalArgumentException("Item stack is too large to store safely");
    }
    return Base64.getEncoder().encodeToString(bytes);
  }

  public static ItemStack deserialize(String encoded) {
    if (encoded == null || encoded.isBlank()) {
      throw new IllegalArgumentException("Stored item data is empty");
    }
    byte[] bytes = Base64.getDecoder().decode(encoded);
    if (bytes.length > MAX_SERIALIZED_BYTES) {
      throw new IllegalArgumentException("Stored item data exceeds the safety limit");
    }
    return ItemStack.deserializeBytes(bytes);
  }

  public static ItemStack deserializeOrNull(String encoded) {
    try {
      return deserialize(encoded);
    } catch (RuntimeException exception) {
      return null;
    }
  }
}
