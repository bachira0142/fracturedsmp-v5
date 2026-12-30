package com.fracturedbot;

import java.util.Locale;

public enum BotMode {
  FOLLOW,
  HOLD,
  GUARD,
  CHARGE,
  PATROL,
  ASSIST,
  RETREAT;

  public static BotMode parse(String raw) {
    if (raw == null || raw.isBlank()) {
      return null;
    }
    try {
      return valueOf(raw.trim().toUpperCase(Locale.ROOT));
    } catch (IllegalArgumentException ignored) {
      return null;
    }
  }

  public BotMode next() {
    BotMode[] all = values();
    return all[(ordinal() + 1) % all.length];
  }
}
