package com.fracturedsmp.economy;

/** Pure money math shared by the economy module, shop, auction and orders. */
public final class EconomyMath {
  private EconomyMath() {}

  /** Fee in cents, floored, clamped to [0, amount - 1] so a transfer always delivers something. */
  public static long fee(long amountCents, int feeBasisPoints, long minimumFeeCents) {
    if (amountCents <= 0) {
      throw new IllegalArgumentException("Amount must be positive");
    }
    if (feeBasisPoints <= 0) {
      return 0;
    }
    long raw = Math.multiplyExact(amountCents, (long) feeBasisPoints) / 10_000L;
    long fee = Math.max(raw, Math.max(0, minimumFeeCents));
    return Math.min(fee, amountCents - 1);
  }

  public static long net(long amountCents, int feeBasisPoints, long minimumFeeCents) {
    return amountCents - fee(amountCents, feeBasisPoints, minimumFeeCents);
  }

  public static boolean within(long amountCents, long minimumCents, long maximumCents) {
    return amountCents >= Math.max(0, minimumCents) && amountCents <= maximumCents;
  }

  public static int pageCount(long totalEntries, int pageSize) {
    if (pageSize <= 0) {
      return 1;
    }
    return Math.max(1, (int) Math.ceil(totalEntries / (double) pageSize));
  }

  public static long clamp(long value, long minimum, long maximum) {
    return Math.max(minimum, Math.min(maximum, value));
  }
}
