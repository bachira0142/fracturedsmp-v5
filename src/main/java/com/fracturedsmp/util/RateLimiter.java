package com.fracturedsmp.util;

import java.util.ArrayDeque;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/**
 * Small in-memory sliding-window rate limiter. Keys are namespaced strings such as {@code
 * pay:<uuid>} or {@code cmd:<uuid>}. State is intentionally not persisted.
 */
public final class RateLimiter {
  private final Map<String, ArrayDeque<Long>> windows = new ConcurrentHashMap<>();
  private volatile long lastCleanup = System.nanoTime();

  public boolean tryAcquire(String key, int limit, long windowMillis) {
    if (limit <= 0 || windowMillis <= 0) {
      return true;
    }
    long now = System.currentTimeMillis();
    ArrayDeque<Long> timestamps = windows.computeIfAbsent(key, ignored -> new ArrayDeque<>());
    synchronized (timestamps) {
      long cutoff = now - windowMillis;
      while (!timestamps.isEmpty() && timestamps.peekFirst() <= cutoff) {
        timestamps.pollFirst();
      }
      if (timestamps.size() >= limit) {
        return false;
      }
      timestamps.addLast(now);
      return true;
    }
  }

  public long remainingWindowMillis(String key, long windowMillis) {
    ArrayDeque<Long> timestamps = windows.get(key);
    if (timestamps == null || timestamps.isEmpty()) {
      return 0;
    }
    synchronized (timestamps) {
      Long first = timestamps.peekFirst();
      return first == null ? 0 : Math.max(0, first + windowMillis - System.currentTimeMillis());
    }
  }

  public void clear(String key) {
    windows.remove(key);
  }

  /** Removes empty windows occasionally so a busy server does not leak map entries. */
  public void cleanup() {
    long now = System.nanoTime();
    if (TimeUnit.NANOSECONDS.toSeconds(now - lastCleanup) < 300) {
      return;
    }
    lastCleanup = now;
    long cutoff = System.currentTimeMillis() - TimeUnit.MINUTES.toMillis(10);
    Iterator<Map.Entry<String, ArrayDeque<Long>>> iterator = windows.entrySet().iterator();
    while (iterator.hasNext()) {
      ArrayDeque<Long> values = iterator.next().getValue();
      synchronized (values) {
        Long last = values.peekLast();
        if (last == null || last < cutoff) {
          iterator.remove();
        }
      }
    }
  }
}
