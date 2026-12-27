package com.fracturedsmp.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.HashSet;
import java.util.Set;
import java.util.logging.Logger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SchemaInitializerTest {
  @TempDir Path tempDir;

  @Test
  void migratesLegacySqliteTableAndIsIdempotent() throws Exception {
    try (Connection connection = DriverManager.getConnection("jdbc:sqlite::memory:")) {
      try (Statement statement = connection.createStatement()) {
        statement.execute(
            "CREATE TABLE players (uuid TEXT PRIMARY KEY, name TEXT NOT NULL, "
                + "balance_cents INTEGER NOT NULL DEFAULT 0, shards INTEGER NOT NULL DEFAULT 0, "
                + "frozen INTEGER NOT NULL DEFAULT 0, vanished INTEGER NOT NULL DEFAULT 0, "
                + "first_seen INTEGER NOT NULL, last_seen INTEGER NOT NULL)");
        statement.execute("CREATE TABLE schema_meta (key TEXT PRIMARY KEY, value TEXT NOT NULL)");
        statement.execute("INSERT INTO schema_meta (key, value) VALUES ('version', '0')");
        statement.execute(
            "INSERT INTO players (uuid, name, balance_cents, shards, frozen, vanished, first_seen,"
                + " last_seen) VALUES ('00000000-0000-0000-0000-000000000001', 'KeepMe', 1234, 5,"
                + " 0, 0, 1, 2)");
      }
      SchemaInitializer.initializeSqlite(connection);
      assertEquals(Integer.toString(SchemaInitializer.schemaVersion()), readVersion(connection));
      Set<String> columns = new HashSet<>();
      try (Statement statement = connection.createStatement();
          ResultSet result = statement.executeQuery("PRAGMA table_info(players)")) {
        while (result.next()) {
          columns.add(result.getString("name"));
        }
      }
      assertTrue(columns.containsAll(Set.of("kills", "deaths", "playtime_seconds")));
      // Re-running initialization must not fail, duplicate migrations or lose data.
      SchemaInitializer.initializeSqlite(connection);
      assertEquals(Integer.toString(SchemaInitializer.schemaVersion()), readVersion(connection));
      try (Statement statement = connection.createStatement();
          ResultSet result =
              statement.executeQuery(
                  "SELECT balance_cents, shards FROM players WHERE name = 'KeepMe'")) {
        assertTrue(result.next(), "existing player row must be kept");
        assertEquals(1234, result.getLong(1));
        assertEquals(5, result.getLong(2));
      }
    }
  }

  @Test
  void reopeningDatabaseSkipsAppliedMigrations() throws Exception {
    Path database = tempDir.resolve("reopen.db");
    Logger logger = Logger.getAnonymousLogger();
    SQLiteStorageProvider first = new SQLiteStorageProvider(database, logger);
    first.initialize();
    first.close();
    SQLiteStorageProvider second = new SQLiteStorageProvider(database, logger);
    second.initialize();
    try {
      assertTrue(second.isHealthy());
      String version =
          second
              .query(
                  connection -> {
                    try (Statement statement = connection.createStatement();
                        ResultSet result =
                            statement.executeQuery(
                                "SELECT value FROM schema_meta WHERE key = 'version'")) {
                      return result.next() ? result.getString(1) : null;
                    }
                  })
              .get();
      assertEquals(Integer.toString(SchemaInitializer.schemaVersion()), version);
    } finally {
      second.close();
    }
  }

  private String readVersion(Connection connection) throws Exception {
    try (Statement statement = connection.createStatement();
        ResultSet result =
            statement.executeQuery("SELECT value FROM schema_meta WHERE key = 'version'")) {
      return result.next() ? result.getString(1) : null;
    }
  }
}
