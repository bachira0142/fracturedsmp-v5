package com.fracturedsmp.util;

import java.time.Duration;
import java.time.Instant;

public final class TimeUtil {
  private TimeUtil() {}

  public static String formatDuration(long milliseconds) {
    long seconds = Math.max(0L, milliseconds) / 1000L;
    if (seconds < 60) {
      return seconds + "s";
    }
    long minutes = seconds / 60;
    if (minutes < 60) {
      return minutes + "m " + (seconds % 60) + "s";
    }
    long hours = minutes / 60;
    if (hours < 24) {
      return hours + "h " + (minutes % 60) + "m";
    }
    long days = hours / 24;
    return days + "d " + (hours % 24) + "h";
  }

  public static String formatRemaining(long epochMillis) {
    long remaining = epochMillis - System.currentTimeMillis();
    if (remaining <= 0) {
      return "expired";
    }
    return formatDuration(remaining);
  }

  public static long parseDurationSeconds(String value, long fallbackSeconds) {
    if (value == null || value.isBlank()) {
      return fallbackSeconds;
    }
    String raw = value.trim().toLowerCase();
    try {
      long multiplier = 1;
      if (raw.endsWith("s")) {
        raw = raw.substring(0, raw.length() - 1);
      } else if (raw.endsWith("m")) {
        raw = raw.substring(0, raw.length() - 1);
        multiplier = 60;
      } else if (raw.endsWith("h")) {
        raw = raw.substring(0, raw.length() - 1);
        multiplier = 3_600;
      } else if (raw.endsWith("d")) {
        raw = raw.substring(0, raw.length() - 1);
        multiplier = 86_400;
      }
      return Math.multiplyExact(Long.parseLong(raw.trim()), multiplier);
    } catch (NumberFormatException | ArithmeticException exception) {
      return fallbackSeconds;
    }
  }

  public static long hoursToMillis(double hours) {
    if (hours <= 0) {
      return 0;
    }
    return (long) (hours * 3_600_000D);
  }

  public static Instant epochMillis(long millis) {
    return Instant.ofEpochMilli(millis);
  }

  public static String formatTimestamp(long epochMillis) {
    return java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
        .format(
            java.time.Instant.ofEpochMilli(epochMillis).atZone(java.time.ZoneId.systemDefault()));
  }

  public static Duration duration(long millis) {
    return Duration.ofMillis(Math.max(0, millis));
  }
}
