package com.fracturedsmp.modules.auction;

/** Pure listing lifetime rules, kept free of Bukkit and SQL so they can be unit tested. */
public final class AuctionPolicy {
  public static final long HOUR_MILLIS = 3_600_000L;

  private AuctionPolicy() {}

  /** Expiry timestamp for a listing created at {@code nowMillis}, in whole hours. */
  public static long expiresAt(long nowMillis, int durationHours) {
    if (nowMillis < 0) {
      throw new IllegalArgumentException("Timestamp must not be negative");
    }
    long hours = Math.max(1, durationHours);
    return Math.addExact(nowMillis, Math.multiplyExact(hours, HOUR_MILLIS));
  }

  public static boolean isDue(long expiresAtMillis, long nowMillis) {
    return expiresAtMillis <= nowMillis;
  }
}
