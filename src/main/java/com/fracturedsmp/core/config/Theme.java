package com.fracturedsmp.core.config;

import org.bukkit.configuration.file.YamlConfiguration;

/**
 * Fracture palette loaded from theme.yml. Replaces the named tags (brand, accent, money, good, bad,
 * muted) with MiniMessage colour tags before text is parsed, so one file recolours the server.
 */
public final class Theme {
  private static volatile String brandStart = "#3FE0D0";
  private static volatile String brandEnd = "#7C5CFF";
  private static volatile String accent = "#3FE0D0";
  private static volatile String money = "#FFD166";
  private static volatile String good = "#6EE7A0";
  private static volatile String bad = "#FF6B7A";
  private static volatile String muted = "#8A8FA3";

  private Theme() {}

  public static void load(YamlConfiguration config) {
    if (config == null) {
      return;
    }
    brandStart = color(config, "brand.start", brandStart);
    brandEnd = color(config, "brand.end", brandEnd);
    accent = color(config, "accent", accent);
    money = color(config, "money", money);
    good = color(config, "good", good);
    bad = color(config, "bad", bad);
    muted = color(config, "muted", muted);
  }

  public static String apply(String input) {
    if (input == null || input.indexOf('<') < 0) {
      return input;
    }
    return input
        .replace("<brand>", "<gradient:" + brandStart + ":" + brandEnd + ">")
        .replace("</brand>", "</gradient>")
        .replace("<accent>", "<" + accent + ">")
        .replace("</accent>", "</" + accent + ">")
        .replace("<money>", "<" + money + ">")
        .replace("</money>", "</" + money + ">")
        .replace("<good>", "<" + good + ">")
        .replace("</good>", "</" + good + ">")
        .replace("<bad>", "<" + bad + ">")
        .replace("</bad>", "</" + bad + ">")
        .replace("<muted>", "<" + muted + ">")
        .replace("</muted>", "</" + muted + ">");
  }

  private static String color(YamlConfiguration config, String path, String fallback) {
    String raw = config.getString(path);
    if (raw == null) {
      return fallback;
    }
    String trimmed = raw.trim();
    if (!trimmed.matches("#?[0-9a-fA-F]{6}")) {
      return fallback;
    }
    return trimmed.startsWith("#") ? trimmed : "#" + trimmed;
  }
}
