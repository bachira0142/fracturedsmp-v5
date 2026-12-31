package com.fracturedsmp.util;

import com.fracturedsmp.core.config.Theme;
import java.util.Locale;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

/** Central text helpers. All visible text is parsed with MiniMessage. */
public final class Text {
  private static final MiniMessage MINI = MiniMessage.miniMessage();
  private static final PlainTextComponentSerializer PLAIN =
      PlainTextComponentSerializer.plainText();

  private Text() {}

  public static MiniMessage mini() {
    return MINI;
  }

  public static Component parse(String input) {
    if (input == null || input.isEmpty()) {
      return Component.empty();
    }
    return MINI.deserialize(Theme.apply(input));
  }

  /** Escapes MiniMessage tags in untrusted user input before inserting it into a template. */
  public static String escape(String input) {
    if (input == null) {
      return "";
    }
    return MINI.escapeTags(input);
  }

  /**
   * Strips control characters and caps the length of plain user input. Use this for names, search
   * queries and other data that is not parsed as MiniMessage.
   */
  public static String sanitizePlain(String input, int maxLength) {
    if (input == null) {
      return "";
    }
    String cleaned =
        input
            .codePoints()
            .filter(cp -> !Character.isISOControl(cp))
            .collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append)
            .toString()
            .trim();
    if (cleaned.length() > maxLength) {
      cleaned = cleaned.substring(0, maxLength);
    }
    return cleaned;
  }

  /** Sanitizes and lower-cases an identifier such as a warp or home name. */
  public static String sanitizeIdentifier(String input, int maxLength) {
    String cleaned = sanitizePlain(input, maxLength).toLowerCase(Locale.ROOT);
    return cleaned.replaceAll("[^a-z0-9_-]", "");
  }

  public static boolean isValidIdentifier(String input, int maxLength) {
    if (input == null || input.isEmpty() || input.length() > maxLength) {
      return false;
    }
    return input.matches("[a-zA-Z0-9_-]+");
  }

  /** Area names may contain spaces so commands such as '/area create lobby 1 lobby' work. */
  public static boolean isValidAreaName(String input, int maxLength) {
    if (input == null || input.isEmpty() || input.length() > maxLength) {
      return false;
    }
    if (!input.equals(input.trim())) {
      return false;
    }
    return input.matches("[a-zA-Z0-9_-]+(?: [a-zA-Z0-9_-]+)*");
  }

  public static String plain(Component component) {
    return PLAIN.serialize(component);
  }

  public static String plain(String miniMessage) {
    return PLAIN.serialize(parse(miniMessage));
  }

  public static Component componentOrText(String value) {
    if (value == null) {
      return Component.empty();
    }
    return Component.text(value);
  }
}
