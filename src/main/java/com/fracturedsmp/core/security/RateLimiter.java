package com.fracturedsmp.core.security;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class RateLimiter {
    private final int maxActions;
    private final long windowMs;
    private final Map<UUID, Deque<Long>> buckets = new ConcurrentHashMap<>();

    public RateLimiter(int maxActions, long windowMs) {
        this.maxActions = Math.max(1, maxActions);
        this.windowMs = Math.max(100L, windowMs);
    }

    public boolean allow(UUID actor) {
        return allowAt(actor, System.currentTimeMillis());
    }

    public boolean allowAt(UUID actor, long nowMs) {
        Deque<Long> q = buckets.computeIfAbsent(actor, k -> new ArrayDeque<>());
        synchronized (q) {
            while (!q.isEmpty() && nowMs - q.peekFirst() >= windowMs) {
                q.pollFirst();
            }
            if (q.size() >= maxActions) return false;
            q.addLast(nowMs);
            return true;
        }
    }

    public void clear(UUID actor) {
        buckets.remove(actor);
    }
}
