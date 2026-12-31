package com.fracturedsmp.core.security;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/** Safe UUID helpers for config entries and the /uuid lookup command. */
public final class PlayerUuid {
  private PlayerUuid() {}

  /** Parses a UUID with dashes or 32 hex digits. Returns empty for anything else. */
  public static Optional<UUID> parse(String raw) {
    if (raw == null) {
      return Optional.empty();
    }
    String cleaned = raw.trim();
    if (cleaned.matches(
        "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")) {
      return parseCanonical(cleaned);
    }
    if (cleaned.matches("[0-9a-fA-F]{32}")) {
      String dashed =
          cleaned.substring(0, 8)
              + "-"
              + cleaned.substring(8, 12)
              + "-"
              + cleaned.substring(12, 16)
              + "-"
              + cleaned.substring(16, 20)
              + "-"
              + cleaned.substring(20);
      return parseCanonical(dashed);
    }
    return Optional.empty();
  }

  private static Optional<UUID> parseCanonical(String dashed) {
    try {
      return Optional.of(UUID.fromString(dashed.toLowerCase(Locale.ROOT)));
    } catch (IllegalArgumentException exception) {
      return Optional.empty();
    }
  }

  /** The UUID Minecraft uses for a name in offline mode. */
  public static UUID offlineUuid(String playerName) {
    return UUID.nameUUIDFromBytes(("OfflinePlayer:" + playerName).getBytes(StandardCharsets.UTF_8));
  }

  /** True for a name shape Minecraft accepts: 1-16 letters, digits or underscore. */
  public static boolean validPlayerName(String name) {
    return name != null && name.matches("[A-Za-z0-9_]{1,16}");
  }
}
