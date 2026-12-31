package com.fracturedsmp.modules.clans;

import java.util.Locale;

public enum ClanColor {
  BLACK("black"),
  DARK_BLUE("dark_blue"),
  DARK_GREEN("dark_green"),
  DARK_AQUA("dark_aqua"),
  DARK_RED("dark_red"),
  DARK_PURPLE("dark_purple"),
  GOLD("gold"),
  GRAY("gray"),
  DARK_GRAY("dark_gray"),
  BLUE("blue"),
  GREEN("green"),
  AQUA("aqua"),
  RED("red"),
  LIGHT_PURPLE("light_purple"),
  YELLOW("yellow"),
  WHITE("white"),
  ORANGE("#FF8C00"),
  AMBER("#FFBF00"),
  LIME("#B6FF00"),
  MINT("#7FFFD4"),
  TEAL("#008080"),
  CYAN("#00E5FF"),
  SKY("#87CEEB"),
  NAVY("#001F5C"),
  INDIGO("#4B0082"),
  VIOLET("#8A2BE2"),
  PURPLE("#9B30FF"),
  MAGENTA("#FF00FF"),
  PINK("#FF69B4"),
  ROSE("#FF4D6D"),
  CRIMSON("#DC143C"),
  MAROON("#800000"),
  CORAL("#FF7F50"),
  BROWN("#8B4513"),
  OLIVE("#808000"),
  LAVENDER("#B57EDC"),
  PALE_YELLOW("#FFFACD");

  private final String value;

  ClanColor(String value) {
    this.value = value;
  }

  /** MiniMessage colour value: a named colour or a {@code #RRGGBB} hex code. */
  public String value() {
    return value;
  }

  /** Full MiniMessage opening tag, e.g. {@code <color:gold>} or {@code <color:#FF8C00>}. */
  public String openTag() {
    return "<color:" + value + ">";
  }

  /** Closing tag for {@link #openTag()}. */
  public String closeTag() {
    return "</color>";
  }

  /** Full MiniMessage colour tag, e.g. {@code <color:gold>}. */
  public String miniMessage() {
    return openTag();
  }

  /** Name used in config files, commands and tab completion. */
  public String id() {
    return name().toLowerCase(Locale.ROOT);
  }

  public static ClanColor parse(String raw, ClanColor fallback) {
    if (raw == null || raw.isBlank()) {
      return fallback;
    }
    String cleaned = raw.trim();
    if (cleaned.startsWith("<") && cleaned.endsWith(">")) {
      cleaned = cleaned.substring(1, cleaned.length() - 1);
    }
    if (cleaned.regionMatches(true, 0, "color:", 0, 6)) {
      cleaned = cleaned.substring(6);
    }
    if (cleaned.matches("(?i)[0-9a-f]{6}")) {
      cleaned = "#" + cleaned;
    }
    for (ClanColor colour : values()) {
      if (colour.id().equalsIgnoreCase(cleaned)
          || colour.name().equalsIgnoreCase(cleaned)
          || colour.value.equalsIgnoreCase(cleaned)) {
        return colour;
      }
    }
    return fallback;
  }
}
