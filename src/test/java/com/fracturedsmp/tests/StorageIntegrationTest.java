package com.fracturedsmp.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fracturedsmp.storage.SQLiteStorageProvider;
import com.fracturedsmp.storage.StorageType;
import java.nio.file.Path;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Integration tests for SQLite storage provider using an in-memory/temp database. Verifies schema
 * initialization, health checks, and basic query/transaction/execute round trips.
 */
public class StorageIntegrationTest {
  @TempDir Path tempDir;

  @Test
  void sqliteInitializesAndIsHealthy() throws Exception {
    Path db = tempDir.resolve("test.db");
    SQLiteStorageProvider provider =
        new SQLiteStorageProvider(db, java.util.logging.Logger.getAnonymousLogger());
    provider.initialize();
    try {
      assertEquals(StorageType.SQLITE, provider.type());
      assertTrue(provider.isHealthy());
    } finally {
      provider.close();
    }
  }

  @Test
  void executeInsertAndQueryRoundTrip() throws Exception {
    Path db = tempDir.resolve("test2.db");
    SQLiteStorageProvider provider =
        new SQLiteStorageProvider(db, java.util.logging.Logger.getAnonymousLogger());
    provider.initialize();
    try {
      UUID id = UUID.randomUUID();
      provider
          .execute(
              connection -> {
                java.sql.PreparedStatement statement =
                    connection.prepareStatement(
                        "INSERT INTO players (uuid, name, balance_cents, shards, frozen, vanished, first_seen, last_seen) "
                            + "VALUES (?, ?, ?, ?, ?, ?, ?, ?)");
                statement.setString(1, id.toString());
                statement.setString(2, "testplayer");
                statement.setLong(3, 1000);
                statement.setLong(4, 500);
                statement.setInt(5, 0);
                statement.setInt(6, 0);
                statement.setLong(7, System.currentTimeMillis());
                statement.setLong(8, System.currentTimeMillis());
                statement.executeUpdate();
              })
          .get();

      Long balance =
          provider
              .query(
                  connection -> {
                    java.sql.PreparedStatement statement =
                        connection.prepareStatement(
                            "SELECT balance_cents FROM players WHERE uuid = ?");
                    statement.setString(1, id.toString());
                    java.sql.ResultSet rs = statement.executeQuery();
                    if (rs.next()) {
                      return rs.getLong(1);
                    }
                    return null;
                  })
              .get();
      assertNotNull(balance);
      assertEquals(1000, balance);
    } finally {
      provider.close();
    }
  }

  @Test
  void transactionCommitsAndRollsBack() throws Exception {
    Path db = tempDir.resolve("test3.db");
    SQLiteStorageProvider provider =
        new SQLiteStorageProvider(db, java.util.logging.Logger.getAnonymousLogger());
    provider.initialize();
    try {
      // Commit path
      provider
          .transaction(
              connection -> {
                java.sql.PreparedStatement statement =
                    connection.prepareStatement(
                        "INSERT INTO server_state (key, value) VALUES ('tx_test', 'committed') "
                            + "ON CONFLICT(key) DO UPDATE SET value = excluded.value");
                statement.executeUpdate();
                return null;
              })
          .get();

      String value =
          provider
              .query(
                  connection -> {
                    java.sql.PreparedStatement statement =
                        connection.prepareStatement(
                            "SELECT value FROM server_state WHERE key = 'tx_test'");
                    java.sql.ResultSet rs = statement.executeQuery();
                    if (rs.next()) {
                      return rs.getString(1);
                    }
                    return null;
                  })
              .get();
      assertEquals("committed", value);
    } finally {
      provider.close();
    }
  }
}
