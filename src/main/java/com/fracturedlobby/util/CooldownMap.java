package com.fracturedlobby.util;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Thread-safe per-player cooldown tracker.
 */
public final class CooldownMap {

    private final ConcurrentHashMap<UUID, Long> lastActionMs = new ConcurrentHashMap<>();

    public boolean tryAcquire(UUID playerId, long cooldownMillis) {
        return tryAcquire(playerId, cooldownMillis, System.currentTimeMillis());
    }

    public boolean tryAcquire(UUID playerId, long cooldownMillis, long nowMs) {
        if (cooldownMillis <= 0) {
            lastActionMs.put(playerId, nowMs);
            return true;
        }
        final boolean[] acquired = {false};
        lastActionMs.compute(playerId, (id, prev) -> {
            if (prev == null || (nowMs - prev) >= cooldownMillis) {
                acquired[0] = true;
                return nowMs;
            }
            return prev;
        });
        return acquired[0];
    }

    public long remainingMillis(UUID playerId, long cooldownMillis) {
        return remainingMillis(playerId, cooldownMillis, System.currentTimeMillis());
    }

    public long remainingMillis(UUID playerId, long cooldownMillis, long nowMs) {
        if (cooldownMillis <= 0) {
            return 0L;
        }
        Long prev = lastActionMs.get(playerId);
        if (prev == null) {
            return 0L;
        }
        long elapsed = nowMs - prev;
        return Math.max(0L, cooldownMillis - elapsed);
    }

    public void clear(UUID playerId) {
        lastActionMs.remove(playerId);
    }

    public void clearAll() {
        lastActionMs.clear();
    }
}
