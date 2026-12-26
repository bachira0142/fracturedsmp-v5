package com.fracturedsmp.economy;

import com.fracturedsmp.storage.DatabaseManager;
import org.bukkit.plugin.Plugin;

/**
 * Pure Player-Driven Economy Boost Engine (Admin Server Shop removed in v4.1).
 * Controls server-wide Order Fill Cash Multipliers & Zero-Tax Events for /orders and /ah.
 */
public final class DynamicMarketEngine {
    private final Plugin plugin;
    private final DatabaseManager db;

    private volatile double eventOrderMultiplier = 1.0;
    private volatile boolean eventZeroTax = false;
    private volatile double globalBoostMultiplier = 1.0;
    private volatile long globalBoostUntil = 0L;

    public DynamicMarketEngine(Plugin plugin, DatabaseManager db) {
        this.plugin = plugin;
        this.db = db;
    }

    public void start() {
        // Event-driven boost engine; zero periodic DB polling overhead.
    }

    public void shutdown() {
        clearEconomicFractureBoost();
        this.globalBoostMultiplier = 1.0;
        this.globalBoostUntil = 0L;
    }

    public void setEconomicFractureBoost(double multiplier, boolean zeroTax) {
        this.eventOrderMultiplier = Math.max(1.0, multiplier);
        this.eventZeroTax = zeroTax;
    }

    public void clearEconomicFractureBoost() {
        this.eventOrderMultiplier = 1.0;
        this.eventZeroTax = false;
    }

    public void setGlobalSellBoost(double multiplier, long durationMs) {
        this.globalBoostMultiplier = Math.max(1.0, multiplier);
        this.globalBoostUntil = System.currentTimeMillis() + Math.max(60_000L, durationMs);
    }

    public boolean isGlobalBoostActive() {
        return globalBoostMultiplier > 1.0 && System.currentTimeMillis() < globalBoostUntil;
    }

    public boolean isZeroTaxActive() {
        return eventZeroTax || isGlobalBoostActive();
    }

    public double getOrderFillBonusMultiplier() {
        double m = eventOrderMultiplier;
        if (isGlobalBoostActive()) {
            m = Math.max(m, globalBoostMultiplier);
        }
        return m;
    }

    public String getActiveBoostSummary() {
        double mult = getOrderFillBonusMultiplier();
        if (mult > 1.0 && isZeroTaxActive()) {
            return String.format("%.2fx Order Bonus + 0%% Tax", mult);
        }
        if (isZeroTaxActive()) {
            return "0% Market Tax Active";
        }
        return "Standard Player Economy";
    }
}
