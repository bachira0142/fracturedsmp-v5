package com.fracturedsmp.economy;

import com.fracturedsmp.modules.market.ShopCatalog;
import com.fracturedsmp.storage.DatabaseManager;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class DynamicMarketEngine {
    private final Plugin plugin;
    private final DatabaseManager db;
    private final Map<String, Double> multipliers = new ConcurrentHashMap<>();
    private final Set<String> volatileDealKeys = ConcurrentHashMap.newKeySet();
    private final Map<String, Long> dailySellEarnings = new ConcurrentHashMap<>();

    private volatile String economicFractureCategoryId = null;
    private volatile double economicFractureMultiplier = 1.0;
    private volatile double globalSellBoostMultiplier = 1.0;
    private volatile long globalSellBoostUntil = 0L;

    private BukkitTask reversionTask;
    private BukkitTask volatileTask;

    public DynamicMarketEngine(Plugin plugin, DatabaseManager db) {
        this.plugin = plugin;
        this.db = db;
    }

    public void start(ShopCatalog catalog) {
        loadFromDb();
        rotateVolatileDeals(catalog);
        reversionTask = Bukkit.getScheduler().runTaskTimerAsynchronously(plugin, this::rebalanceTick, 6000L, 6000L);
        long rotTicks = Math.max(1200L, plugin.getConfig().getLong("dynamic-market.volatile-rotation-minutes", 60) * 1200L);
        volatileTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> rotateVolatileDeals(catalog), rotTicks, rotTicks);
    }

    public void shutdown() {
        if (reversionTask != null) { reversionTask.cancel(); reversionTask = null; }
        if (volatileTask != null) { volatileTask.cancel(); volatileTask = null; }
    }

    public void setEconomicFractureBoost(String categoryId, double multiplier) {
        this.economicFractureCategoryId = categoryId == null ? null : categoryId.toLowerCase(Locale.ROOT);
        this.economicFractureMultiplier = Math.max(1.0, multiplier);
    }

    public void setGlobalSellBoost(double multiplier, long durationMs) {
        this.globalSellBoostMultiplier = Math.max(1.0, multiplier);
        this.globalSellBoostUntil = System.currentTimeMillis() + Math.max(60_000L, durationMs);
    }

    public boolean isGlobalSellBoostActive() {
        return globalSellBoostMultiplier > 1.0 && System.currentTimeMillis() < globalSellBoostUntil;
    }

    public void clearEconomicFractureBoost() {
        this.economicFractureCategoryId = null;
        this.economicFractureMultiplier = 1.0;
    }

    public boolean isEconomicFractured(String itemKey) {
        String cat = economicFractureCategoryId;
        if (cat == null || itemKey == null) return false;
        return itemKey.toLowerCase(Locale.ROOT).startsWith(cat + ".");
    }

    /** Anti-Rich-Get-Richer daily shop sell cap (returns remaining cap or -1 if unlimited). */
    public long getDailySellCapCents() {
        return Math.max(0L, MoneyUtil.parseCents(plugin.getConfig().getString("economy.daily-sell-cap", "250000.00")));
    }

    public long getRemainingDailySellCap(Player player) {
        long cap = getDailySellCapCents();
        if (cap <= 0L || player.hasPermission("fractured.economy.nocap")) return Long.MAX_VALUE;
        String dayKey = player.getUniqueId() + ":" + LocalDate.now(ZoneOffset.UTC);
        long used = dailySellEarnings.getOrDefault(dayKey, 0L);
        return Math.max(0L, cap - used);
    }

    public boolean consumeDailySellCap(Player player, long payoutCents) {
        long cap = getDailySellCapCents();
        if (cap <= 0L || player.hasPermission("fractured.economy.nocap")) return true;
        String dayKey = player.getUniqueId() + ":" + LocalDate.now(ZoneOffset.UTC);
        long used = dailySellEarnings.getOrDefault(dayKey, 0L);
        if (used + payoutCents > cap) return false;
        dailySellEarnings.put(dayKey, used + payoutCents);
        return true;
    }

    public void rotateVolatileDeals(ShopCatalog catalog) {
        volatileDealKeys.clear();
        List<String> allKeys = new ArrayList<>();
        for (ShopCatalog.Category cat : catalog.getCategories()) {
            for (ShopCatalog.ShopItem item : cat.items()) allKeys.add(item.key());
        }
        Collections.shuffle(allKeys);
        int count = Math.min(plugin.getConfig().getInt("dynamic-market.volatile-deals-count", 3), allKeys.size());
        for (int i = 0; i < count; i++) volatileDealKeys.add(allKeys.get(i));
    }

    public boolean isVolatileDeal(String itemKey) { return volatileDealKeys.contains(itemKey); }

    private void loadFromDb() {
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("SELECT item_key, multiplier FROM dynamic_market");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) multipliers.put(rs.getString(1), rs.getDouble(2));
        } catch (SQLException ignored) {}
    }

    public double getMultiplier(String itemKey) {
        if (!plugin.getConfig().getBoolean("dynamic-market.enabled", true)) return 1.0;
        return multipliers.getOrDefault(itemKey, 1.0);
    }

    public long adjustedBuyPrice(String itemKey, long baseBuyCents) {
        double m = getMultiplier(itemKey);
        if (isVolatileDeal(itemKey)) m *= plugin.getConfig().getDouble("dynamic-market.volatile-buy-discount", 0.75);
        return Math.max(1L, Math.round(baseBuyCents * m));
    }

    public long adjustedSellPrice(String itemKey, long baseSellCents) {
        double m = getMultiplier(itemKey);
        if (isVolatileDeal(itemKey)) m *= plugin.getConfig().getDouble("dynamic-market.volatile-sell-bonus", 1.65);
        if (isEconomicFractured(itemKey)) m *= economicFractureMultiplier;
        if (isGlobalSellBoostActive()) m *= globalSellBoostMultiplier;
        return Math.max(1L, Math.round(baseSellCents * m));
    }

    public String trendTag(String itemKey) {
        if (isEconomicFractured(itemKey)) return "<gradient:#4ade80:#fbbf24><bold>⚡ 3x FRACTURE BOOST</bold></gradient>";
        if (isGlobalSellBoostActive()) return "<gradient:#3fe0d0:#4ade80><bold>★ 2x COMMUNITY BOOST</bold></gradient>";
        if (isVolatileDeal(itemKey)) return "<gradient:#fbbf24:#f97316><bold>★ VOLATILE DEAL</bold></gradient>";
        int pct = (int) Math.round((getMultiplier(itemKey) - 1.0) * 100.0);
        if (pct > 0) return "<#4ade80>▲ +" + pct + "%";
        if (pct < 0) return "<#f87171>▼ " + pct + "%";
        return "<#94a3b8>▬ 0%";
    }

    public void recordBuy(String itemKey, int batches) { shift(itemKey, +batches); }
    public void recordSell(String itemKey, int batches) { shift(itemKey, -batches); }

    private void shift(String itemKey, int signedBatches) {
        if (!plugin.getConfig().getBoolean("dynamic-market.enabled", true)) return;
        double elasticity = plugin.getConfig().getDouble("dynamic-market.elasticity", 0.015);
        double min = plugin.getConfig().getDouble("dynamic-market.min-multiplier", 0.40);
        double max = plugin.getConfig().getDouble("dynamic-market.max-multiplier", 2.50);
        double next = Math.max(min, Math.min(max, multipliers.getOrDefault(itemKey, 1.0) + (signedBatches * elasticity)));
        multipliers.put(itemKey, next);
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> saveMultiplier(itemKey, next, signedBatches));
    }

    private void rebalanceTick() {
        double rate = plugin.getConfig().getDouble("dynamic-market.mean-reversion-rate", 0.05);
        for (Map.Entry<String, Double> entry : multipliers.entrySet()) {
            double cur = entry.getValue();
            double next = cur + (1.0 - cur) * rate;
            if (Math.abs(next - 1.0) < 0.005) next = 1.0;
            multipliers.put(entry.getKey(), next);
            saveMultiplier(entry.getKey(), next, 0);
        }
    }

    private void saveMultiplier(String key, double mult, long deltaVol) {
        String sql = db.isMysql()
                ? "INSERT INTO dynamic_market (item_key, multiplier, net_volume, updated_at) VALUES (?, ?, ?, ?) ON DUPLICATE KEY UPDATE multiplier = VALUES(multiplier), net_volume = net_volume + VALUES(net_volume), updated_at = VALUES(updated_at)"
                : "INSERT INTO dynamic_market (item_key, multiplier, net_volume, updated_at) VALUES (?, ?, ?, ?) ON CONFLICT(item_key) DO UPDATE SET multiplier = excluded.multiplier, net_volume = net_volume + excluded.net_volume, updated_at = excluded.updated_at";
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, key);
            ps.setDouble(2, mult);
            ps.setLong(3, deltaVol);
            ps.setLong(4, System.currentTimeMillis());
            ps.executeUpdate();
        } catch (SQLException ignored) {}
    }
}
