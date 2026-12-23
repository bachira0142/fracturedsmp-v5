package com.fracturedsmp.economy;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;

public final class MoneyUtil {
    private MoneyUtil() {}

    public static long parseCents(String raw) {
        if (raw == null || raw.isBlank()) return -1L;
        String s = raw.trim().replace(",", "").replace("$", "").toUpperCase(Locale.ROOT);
        long mult = 1L;
        if (s.endsWith("K")) { mult = 1_000L; s = s.substring(0, s.length() - 1); }
        else if (s.endsWith("M")) { mult = 1_000_000L; s = s.substring(0, s.length() - 1); }
        else if (s.endsWith("B")) { mult = 1_000_000_000L; s = s.substring(0, s.length() - 1); }
        try {
            BigDecimal bd = new BigDecimal(s).multiply(BigDecimal.valueOf(mult)).multiply(BigDecimal.valueOf(100));
            long cents = bd.setScale(0, RoundingMode.HALF_UP).longValueExact();
            return cents < 0 ? -1L : cents;
        } catch (Exception e) {
            return -1L;
        }
    }

    public static String format(long cents) { return format("$", cents); }

    public static String format(String symbol, long cents) {
        return String.format(Locale.US, "%s%,.2f", symbol, cents / 100.0);
    }

    public static String formatCompact(String symbol, long cents) {
        double d = cents / 100.0;
        if (d >= 1_000_000_000.0) return String.format(Locale.US, "%s%.2fB", symbol, d / 1_000_000_000.0);
        if (d >= 1_000_000.0) return String.format(Locale.US, "%s%.2fM", symbol, d / 1_000_000.0);
        if (d >= 10_000.0) return String.format(Locale.US, "%s%.1fK", symbol, d / 1_000.0);
        return String.format(Locale.US, "%s%,.2f", symbol, d);
    }
}
