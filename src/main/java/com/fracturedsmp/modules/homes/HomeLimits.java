package com.fracturedsmp.modules.homes;

/** Pure home-limit resolution; kept Bukkit-free so it can be unit tested. */
public final class HomeLimits {
  public static final int[] TIERS = {3, 5, 10};

  private HomeLimits() {}

  public static int resolve(boolean hasThree, boolean hasFive, boolean hasTen, int fallbackLimit) {
    int limit = Math.max(1, fallbackLimit);
    if (hasThree) {
      limit = Math.max(limit, 3);
    }
    if (hasFive) {
      limit = Math.max(limit, 5);
    }
    if (hasTen) {
      limit = Math.max(limit, 10);
    }
    return limit;
  }
}
