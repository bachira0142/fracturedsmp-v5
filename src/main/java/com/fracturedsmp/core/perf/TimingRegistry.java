package com.fracturedsmp.core.perf;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;

/** Lightweight nanosecond timing profiler ported from v3 for /lagreport and /fs timings. */
public final class TimingRegistry {
    public record Snapshot(String name, long count, long totalNanos, long maxNanos) {
        public double averageMillis() {
            return count == 0 ? 0.0 : (totalNanos / 1_000_000.0) / count;
        }
        public double totalMillis() {
            return totalNanos / 1_000_000.0;
        }
        public double maxMillis() {
            return maxNanos / 1_000_000.0;
        }
    }

    private static final class Counter {
        final LongAdder count = new LongAdder();
        final LongAdder totalNanos = new LongAdder();
        volatile long maxNanos;
    }

    private final Map<String, Counter> counters = new ConcurrentHashMap<>();
    private final long startedAt = System.currentTimeMillis();

    public void record(String name, long nanos) {
        if (name == null || name.isBlank()) return;
        Counter c = counters.computeIfAbsent(name, k -> new Counter());
        c.count.increment();
        c.totalNanos.add(Math.max(0L, nanos));
        if (nanos > c.maxNanos) c.maxNanos = nanos;
    }

    public void record(String name, Runnable action) {
        long start = System.nanoTime();
        try {
            action.run();
        } finally {
            record(name, System.nanoTime() - start);
        }
    }

    public List<Snapshot> snapshots() {
        List<Snapshot> out = new ArrayList<>(counters.size());
        counters.forEach((name, c) -> out.add(new Snapshot(name, c.count.sum(), c.totalNanos.sum(), c.maxNanos)));
        out.sort(Comparator.comparingDouble(Snapshot::totalMillis).reversed());
        return out;
    }

    public long uptimeMillis() {
        return System.currentTimeMillis() - startedAt;
    }

    public void reset() {
        counters.clear();
    }
}
