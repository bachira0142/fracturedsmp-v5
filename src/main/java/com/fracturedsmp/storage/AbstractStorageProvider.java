package com.fracturedsmp.storage;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Shared async storage machinery. Each backend owns how connections are acquired and released, and
 * how its thread pool is sized; query, transaction and execute semantics live here so both backends
 * behave the same way.
 */
public abstract class AbstractStorageProvider implements StorageProvider {
  private final String threadPrefix;
  private final Logger logger;
  private final int threadCount;
  private ExecutorService executor;
  private volatile boolean healthy;
  private volatile boolean closed;

  protected AbstractStorageProvider(String threadPrefix, int threadCount, Logger logger) {
    this.threadPrefix = threadPrefix;
    this.threadCount = Math.max(1, threadCount);
    this.logger = logger;
  }

  protected final void startExecutor() {
    AtomicInteger counter = new AtomicInteger();
    executor =
        Executors.newFixedThreadPool(
            threadCount,
            runnable -> {
              Thread thread = new Thread(runnable, threadPrefix + "-" + counter.incrementAndGet());
              thread.setDaemon(true);
              thread.setUncaughtExceptionHandler(
                  (failedThread, error) ->
                      logger.log(Level.SEVERE, threadPrefix + " worker failed", error));
              return thread;
            });
  }

  protected abstract Connection acquire() throws SQLException;

  protected abstract void release(Connection connection);

  protected abstract void closeResources();

  protected final void markHealthy() {
    healthy = true;
  }

  protected final boolean isClosed() {
    return closed;
  }

  @Override
  public <T> CompletableFuture<T> query(SqlFunction<T> work) {
    return submit(
        () -> {
          Connection connection = null;
          try {
            connection = acquire();
            return work.apply(connection);
          } catch (SQLException exception) {
            throw new StorageException("Storage query failed", exception);
          } finally {
            release(connection);
          }
        });
  }

  @Override
  public <T> CompletableFuture<T> transaction(SqlFunction<T> work) {
    return submit(
        () -> {
          Connection connection = null;
          try {
            connection = acquire();
            connection.setAutoCommit(false);
            try {
              T result = work.apply(connection);
              connection.commit();
              return result;
            } catch (Exception exception) {
              try {
                connection.rollback();
              } catch (SQLException rollbackFailure) {
                exception.addSuppressed(rollbackFailure);
              }
              if (exception instanceof StorageException storageException) {
                throw storageException;
              }
              throw new StorageException("Storage transaction failed", exception);
            } finally {
              try {
                connection.setAutoCommit(true);
              } catch (SQLException e) {
                logger.log(Level.SEVERE, "Failed to reset auto-commit on storage connection", e);
              }
            }
          } catch (SQLException exception) {
            throw new StorageException("Could not manage storage transaction", exception);
          } finally {
            release(connection);
          }
        });
  }

  @Override
  public CompletableFuture<Void> execute(SqlConsumer work) {
    return transaction(
        connection -> {
          work.accept(connection);
          return null;
        });
  }

  private <T> CompletableFuture<T> submit(Supplier<T> supplier) {
    if (closed) {
      return CompletableFuture.failedFuture(new StorageException("Storage is closed"));
    }
    return CompletableFuture.supplyAsync(
        () -> {
          try {
            return supplier.get();
          } catch (CompletionException exception) {
            throw exception;
          } catch (RuntimeException exception) {
            if (exception instanceof StorageException storageException) {
              throw storageException;
            }
            throw new CompletionException(exception);
          }
        },
        executor);
  }

  @Override
  public boolean isHealthy() {
    return healthy && !closed;
  }

  @Override
  public void close() {
    if (closed) {
      return;
    }
    closed = true;
    healthy = false;
    try {
      executor.submit(this::closeResources).get(5, TimeUnit.SECONDS);
    } catch (Exception exception) {
      logger.log(Level.WARNING, "Could not close " + threadPrefix + " resources", exception);
    }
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
