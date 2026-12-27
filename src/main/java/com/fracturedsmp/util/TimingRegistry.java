package com.fracturedsmp.util;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;

/** Lightweight timing counters used by /lagreport for this plugin's own hot paths. */
public final class TimingRegistry {
  public record Snapshot(String name, long count, long totalNanos, long maxNanos) {
    public double averageMillis() {
      return count == 0 ? 0 : (totalNanos / 1_000_000.0) / count;
    }

    public double totalMillis() {
      return totalNanos / 1_000_000.0;
    }
  }

  private static final class Counter {
    private final LongAdder count = new LongAdder();
    private final LongAdder totalNanos = new LongAdder();
    private volatile long maxNanos;
  }

  private final Map<String, Counter> counters = new ConcurrentHashMap<>();
  private final long startedAt = System.currentTimeMillis();

  public void record(String name, long nanos) {
    Counter counter = counters.computeIfAbsent(name, ignored -> new Counter());
    counter.count.increment();
    counter.totalNanos.add(Math.max(0, nanos));
    long current = counter.maxNanos;
    if (nanos > current) {
      counter.maxNanos = nanos;
    }
  }

  public void record(String name, Runnable action) {
    long start = System.nanoTime();
    try {
      action.run();
    } finally {
      record(name, System.nanoTime() - start);
    }
  }

  public <T> T record(String name, java.util.function.Supplier<T> action) {
    long start = System.nanoTime();
    try {
      return action.get();
    } finally {
      record(name, System.nanoTime() - start);
    }
  }

  public List<Snapshot> snapshots() {
    List<Snapshot> snapshots = new ArrayList<>(counters.size());
    counters.forEach(
        (name, counter) ->
            snapshots.add(
                new Snapshot(
                    name, counter.count.sum(), counter.totalNanos.sum(), counter.maxNanos)));
    snapshots.sort(Comparator.comparingDouble(Snapshot::totalMillis).reversed());
    return snapshots;
  }

  public long uptimeMillis() {
    return System.currentTimeMillis() - startedAt;
  }

  public void reset() {
    counters.clear();
  }
}
