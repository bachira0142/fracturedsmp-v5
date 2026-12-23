package com.fracturedsmp.core.cache;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.stats.CacheStats;

import java.time.Duration;
import java.util.UUID;
import java.util.function.Function;

public final class CacheService {
    private final Cache<UUID, Long> balanceCache;
    private final Cache<UUID, String> prefixCache;
    private final Cache<String, Object> genericCache;

    public CacheService(long maxEntries, long expireMinutes) {
        long cap = Math.max(100L, maxEntries);
        Duration ttl = Duration.ofMinutes(Math.max(1L, expireMinutes));

        this.balanceCache = Caffeine.newBuilder()
                .maximumSize(cap)
                .expireAfterAccess(ttl)
                .recordStats()
                .build();

        this.prefixCache = Caffeine.newBuilder()
                .maximumSize(cap)
                .expireAfterWrite(Duration.ofSeconds(30))
                .recordStats()
                .build();

        this.genericCache = Caffeine.newBuilder()
                .maximumSize(cap)
                .expireAfterWrite(Duration.ofSeconds(45))
                .recordStats()
                .build();
    }

    public Long getBalance(UUID uuid) { return balanceCache.getIfPresent(uuid); }
    public void putBalance(UUID uuid, long cents) { balanceCache.put(uuid, cents); }
    public void invalidateBalance(UUID uuid) { balanceCache.invalidate(uuid); }

    public String getOrLoadPrefix(UUID uuid, Function<UUID, String> loader) {
        return prefixCache.get(uuid, loader);
    }

    public void invalidatePrefix(UUID uuid) { prefixCache.invalidate(uuid); }

    @SuppressWarnings("unchecked")
    public <T> T getOrCompute(String key, Function<String, T> loader) {
        return (T) genericCache.get(key, loader);
    }

    public void invalidateAll() {
        balanceCache.invalidateAll();
        prefixCache.invalidateAll();
        genericCache.invalidateAll();
    }

    public long estimatedSize() {
        return balanceCache.estimatedSize() + prefixCache.estimatedSize() + genericCache.estimatedSize();
    }

    public double hitRatePercent() {
        CacheStats b = balanceCache.stats();
        CacheStats p = prefixCache.stats();
        CacheStats g = genericCache.stats();
        long hits = b.hitCount() + p.hitCount() + g.hitCount();
        long total = b.requestCount() + p.requestCount() + g.requestCount();
        if (total == 0L) return 100.0;
        return (hits * 100.0) / total;
    }

    public String summary() {
        return String.format("Caffeine L1: %d entries | %.1f%% hit rate", estimatedSize(), hitRatePercent());
    }
}
