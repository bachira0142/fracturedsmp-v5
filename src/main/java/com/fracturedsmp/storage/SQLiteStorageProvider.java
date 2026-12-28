package com.fracturedsmp.storage;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * SQLite backend with exactly one cached connection. Every statement runs on the base class's
 * single worker thread, which removes SQLITE_BUSY contention and keeps writes ordered.
 */
public final class SQLiteStorageProvider extends AbstractStorageProvider {
  private final Path databaseFile;
  private final Logger logger;
  private final boolean inMemory;
  private Connection connection;

  public SQLiteStorageProvider(Path databaseFile, Logger logger) {
    super("FracturedSMP-SQLite", 1, logger);
    String normalized = databaseFile == null ? "" : databaseFile.toString().trim();
    this.inMemory = normalized.equals(":memory:") || normalized.equalsIgnoreCase("memory:");
    this.databaseFile = databaseFile;
    this.logger = logger;
  }

  @Override
  public StorageType type() {
    return StorageType.SQLITE;
  }

  @Override
  public void initialize() throws StorageException {
    startExecutor();
    try {
      Class.forName("org.sqlite.JDBC");
      if (inMemory) {
        connection = DriverManager.getConnection("jdbc:sqlite::memory:");
      } else {
        Path parent = databaseFile.toAbsolutePath().getParent();
        if (parent != null) {
          Files.createDirectories(parent);
        }
        connection = DriverManager.getConnection("jdbc:sqlite:" + databaseFile.toAbsolutePath());
      }
      try (Statement statement = connection.createStatement()) {
        statement.execute("PRAGMA foreign_keys = ON");
        statement.execute("PRAGMA journal_mode = WAL");
        statement.execute("PRAGMA synchronous = NORMAL");
        statement.execute("PRAGMA busy_timeout = 5000");
      }
      SchemaInitializer.initializeSqlite(connection);
      markHealthy();
      logger.info("SQLite storage ready at " + databaseFile.toAbsolutePath());
    } catch (Exception exception) {
      closeResourcesQuietly();
      throw new StorageException("Could not initialise SQLite storage", exception);
    }
  }

  private void closeResourcesQuietly() {
    if (connection != null) {
      try {
        connection.close();
      } catch (SQLException e) {
        logger.warning("Could not close SQLite connection: " + e.getMessage());
      }
    }
  }

  @Override
  protected Connection acquire() {
    return connection;
  }

  @Override
  protected void release(Connection acquired) {
    // The single connection lives for the provider lifetime.
  }

  @Override
  protected void closeResources() {
    if (connection != null) {
      try {
        connection.close();
      } catch (SQLException exception) {
        logger.log(Level.WARNING, "Could not close SQLite connection", exception);
      }
    }
  }
}
