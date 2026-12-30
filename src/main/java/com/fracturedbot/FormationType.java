package com.fracturedbot;

import java.util.Locale;

public enum FormationType {
  NONE,
  LINE,
  COLUMN,
  WEDGE,
  CIRCLE,
  PHALANX,
  SCATTER;

  public static FormationType parse(String raw) {
    if (raw == null || raw.isBlank()) {
      return null;
    }
    try {
      return valueOf(raw.trim().toUpperCase(Locale.ROOT));
    } catch (IllegalArgumentException ignored) {
      return null;
    }
  }

  public FormationType next() {
    FormationType[] all = values();
    return all[(ordinal() + 1) % all.length];
  }
}
