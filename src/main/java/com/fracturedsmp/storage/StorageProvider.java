package com.fracturedsmp.storage;

import java.util.concurrent.CompletableFuture;

/**
 * Storage abstraction. Implementations serialize JDBC access on their own worker thread; callers
 * receive futures and must never run blocking JDBC work on the server thread.
 */
public interface StorageProvider extends AutoCloseable {
  StorageType type();

  void initialize() throws StorageException;

  <T> CompletableFuture<T> query(SqlFunction<T> work);

  <T> CompletableFuture<T> transaction(SqlFunction<T> work);

  CompletableFuture<Void> execute(SqlConsumer work);

  boolean isHealthy();

  @Override
  void close();
}
