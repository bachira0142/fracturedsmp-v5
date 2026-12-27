package com.fracturedsmp.util;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import org.bukkit.plugin.Plugin;

/** Bounded async worker used for work that is not already serialized by the storage layer. */
public final class AsyncExecutor implements AutoCloseable {
  private final ExecutorService executor;
  private final Plugin plugin;

  public AsyncExecutor(Plugin plugin, int threads) {
    this.plugin = plugin;
    AtomicInteger counter = new AtomicInteger();
    ThreadFactory factory =
        runnable -> {
          Thread thread = new Thread(runnable, "FracturedSMP-Async-" + counter.incrementAndGet());
          thread.setDaemon(true);
          thread.setUncaughtExceptionHandler(
              (failedThread, error) ->
                  plugin
                      .getLogger()
                      .severe("Async task failed on " + failedThread.getName() + ": " + error));
          return thread;
        };
    this.executor = Executors.newFixedThreadPool(Math.max(1, threads), factory);
  }

  public CompletableFuture<Void> run(Runnable runnable) {
    return CompletableFuture.runAsync(runnable, executor);
  }

  public <T> CompletableFuture<T> supply(Supplier<T> supplier) {
    return CompletableFuture.supplyAsync(supplier, executor);
  }

  public ExecutorService executor() {
    return executor;
  }

  @Override
  public void close() {
    executor.shutdown();
    try {
      if (!executor.awaitTermination(5, TimeUnit.SECONDS)) {
        executor.shutdownNow();
      }
    } catch (InterruptedException exception) {
      Thread.currentThread().interrupt();
      executor.shutdownNow();
    }
  }
}
