package com.fracturedsmp.util;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;

/**
 * Money is stored as integer cents everywhere to avoid floating point duplication and rounding
 * issues. This class converts between player input, stored cents and display text.
 */
public final class Money {
  private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
  private static final BigDecimal THOUSAND = BigDecimal.valueOf(1_000);
  private static final BigDecimal MILLION = BigDecimal.valueOf(1_000_000);
  private static final BigDecimal BILLION = BigDecimal.valueOf(1_000_000_000);

  private Money() {}

  public static long parseCents(String input) {
    if (input == null) {
      throw new IllegalArgumentException("Amount is missing");
    }
    String raw = input.trim().replace(",", "").replace("$", "").toUpperCase(Locale.ROOT);
    if (raw.isEmpty()) {
      throw new IllegalArgumentException("Amount is missing");
    }
    BigDecimal multiplier = BigDecimal.ONE;
    if (raw.endsWith("K")) {
      multiplier = THOUSAND;
      raw = raw.substring(0, raw.length() - 1);
    } else if (raw.endsWith("M")) {
      multiplier = MILLION;
      raw = raw.substring(0, raw.length() - 1);
    } else if (raw.endsWith("B")) {
      multiplier = BILLION;
      raw = raw.substring(0, raw.length() - 1);
    }
    BigDecimal value = new BigDecimal(raw);
    if (value.signum() < 0) {
      throw new IllegalArgumentException("Amount must be positive");
    }
    BigDecimal cents = value.multiply(multiplier).multiply(HUNDRED);
    try {
      return cents.setScale(0, RoundingMode.DOWN).longValueExact();
    } catch (ArithmeticException exception) {
      throw new IllegalArgumentException("Amount is too large", exception);
    }
  }

  public static long requirePositiveCents(String input) {
    long cents = parseCents(input);
    if (cents <= 0) {
      throw new IllegalArgumentException("Amount must be greater than zero");
    }
    return cents;
  }

  public static long requireNonNegativeCents(String input) {
    long cents = parseCents(input);
    if (cents < 0) {
      throw new IllegalArgumentException("Amount cannot be negative");
    }
    return cents;
  }

  /**
   * Parses a whole-number count (for shard amounts). No decimal, no K/M/B suffix, no x100 scaling.
   */
  public static long parseWholeUnits(String input) {
    if (input == null) {
      throw new IllegalArgumentException("Amount is missing");
    }
    String raw = input.trim().replace(",", "");
    if (raw.isEmpty()) {
      throw new IllegalArgumentException("Amount is missing");
    }
    if (!raw.matches("\\d+")) {
      throw new IllegalArgumentException("Amount must be a whole number");
    }
    try {
      return Long.parseLong(raw);
    } catch (NumberFormatException exception) {
      throw new IllegalArgumentException("Amount is too large", exception);
    }
  }

  public static long requirePositiveWhole(String input) {
    long value = parseWholeUnits(input);
    if (value <= 0) {
      throw new IllegalArgumentException("Amount must be greater than zero");
    }
    return value;
  }

  public static long requireNonNegativeWhole(String input) {
    long value = parseWholeUnits(input);
    if (value < 0) {
      throw new IllegalArgumentException("Amount cannot be negative");
    }
    return value;
  }

  public static BigDecimal toUnits(long cents) {
    return BigDecimal.valueOf(cents, 2);
  }

  public static boolean canAdd(long left, long right) {
    if (right > 0 && left > Long.MAX_VALUE - right) {
      return false;
    }
    return right >= 0 || left >= Long.MIN_VALUE - right;
  }

  public static long clampToLong(BigDecimal value) {
    try {
      return value.setScale(0, RoundingMode.DOWN).longValueExact();
    } catch (ArithmeticException exception) {
      return value.signum() < 0 ? 0 : Long.MAX_VALUE;
    }
  }

  public static String format(long cents, String symbol) {
    String sign = cents < 0 ? "-" : "";
    long absolute = cents == Long.MIN_VALUE ? Long.MAX_VALUE : Math.abs(cents);
    double units = absolute / 100.0;
    String suffix = "";
    double display = units;
    if (units >= 1_000_000_000D) {
      display = units / 1_000_000_000D;
      suffix = "B";
    } else if (units >= 1_000_000D) {
      display = units / 1_000_000D;
      suffix = "M";
    } else if (units >= 1_000D) {
      display = units / 1_000D;
      suffix = "K";
    }
    String number;
    if (suffix.isEmpty()) {
      number =
          absolute % 100 == 0
              ? Long.toString(absolute / 100)
              : String.format(Locale.ROOT, "%.2f", display);
    } else {
      number = String.format(Locale.ROOT, "%.1f", display);
      if (number.endsWith(".0")) {
        number = number.substring(0, number.length() - 2);
      }
    }
    return sign + symbol + number + suffix;
  }
}
