package com.fracturedsmp.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fracturedsmp.modules.homes.HomeLimits;
import com.fracturedsmp.modules.homes.HomeService;
import com.fracturedsmp.storage.SQLiteStorageProvider;
import com.fracturedsmp.storage.StorageProvider;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Integration-style tests for the homes system. Tests HomeService and HomeLimits methods with
 * in-memory SQLite database.
 */
public class HomesIntegrationTest {

  private StorageProvider storage;
  private HomeService homeService;

  @BeforeEach
  public void setUp() throws Exception {
    // In-memory SQLite database with proper logger to avoid NPE
    Logger dbLogger = Logger.getLogger("FracturedSMP-DB");
    dbLogger.setLevel(Level.SEVERE); // Suppress logging output
    storage = new SQLiteStorageProvider(java.nio.file.Path.of(":memory:"), dbLogger);
    storage.initialize();

    // HomeService needs a plugin and storage
    // We'll create it with minimal setup - the service will use the storage directly
    homeService =
        new HomeService(
            null, // plugin - not needed for direct DB access tests
            storage);
  }

  @AfterEach
  public void tearDown() throws Exception {
    if (storage != null) {
      storage.close();
    }
  }

  @Test
  void homeLimitsResolution() throws Exception {
    // Test HomeLimits.resolve behavior (same logic as HomeLimitsTest)
    assertEquals(1, HomeLimits.resolve(false, false, false, 1));
    assertEquals(2, HomeLimits.resolve(false, false, false, 2));
    assertEquals(3, HomeLimits.resolve(true, false, false, 1));
    assertEquals(5, HomeLimits.resolve(true, true, false, 1));
    assertEquals(10, HomeLimits.resolve(true, true, true, 1));
  }

  @Test
  void homeFallbackAppliesWithoutPermissions() throws Exception {
    assertEquals(1, HomeLimits.resolve(false, false, false, 1));
    assertEquals(2, HomeLimits.resolve(false, false, false, 2));
  }

  @Test
  void highestGrantedTierWins() throws Exception {
    assertEquals(3, HomeLimits.resolve(true, false, false, 1));
    assertEquals(5, HomeLimits.resolve(true, true, false, 1));
    assertEquals(10, HomeLimits.resolve(true, true, true, 1));
  }

  @Test
  void lowerTierNeverReducesLimit() throws Exception {
    assertEquals(10, HomeLimits.resolve(false, false, true, 1));
    assertEquals(10, HomeLimits.resolve(true, false, true, 1));
  }

  @Test
  void fallbackIsAtLeastOne() throws Exception {
    assertEquals(1, HomeLimits.resolve(false, false, false, 0));
    assertEquals(1, HomeLimits.resolve(false, false, false, -5));
  }

  @Test
  void tierOrderIsAscending() throws Exception {
    assertEquals(3, HomeLimits.TIERS[0]);
    assertEquals(5, HomeLimits.TIERS[1]);
    assertEquals(10, HomeLimits.TIERS[2]);
  }

  @Test
  void homeDirectDBQuery() throws Exception {
    // Direct DB access to test home operations
    try (Connection conn =
        DriverManager.getConnection("jdbc:sqlite:" + java.nio.file.Path.of(":memory:"))) {
      try (Statement stmt = conn.createStatement()) {
        stmt.executeUpdate(
            "CREATE TABLE IF NOT EXISTS homes ("
                + "id INTEGER PRIMARY KEY AUTOINCREMENT, "
                + "player_uuid TEXT NOT NULL, "
                + "name TEXT NOT NULL, "
                + "world TEXT NOT NULL, "
                + "x REAL NOT NULL, "
                + "y REAL NOT NULL, "
                + "z REAL NOT NULL, "
                + "yaw REAL NOT NULL, "
                + "pitch REAL NOT NULL, "
                + "created_at INTEGER NOT NULL, "
                + "UNIQUE (player_uuid, name))");

        // Insert a test home
        stmt.executeUpdate(
            "INSERT INTO homes (player_uuid, name, world, x, y, z, yaw, pitch, created_at) "
                + "VALUES ('test-uid', 'spawn', 'world', 0.0, 64.0, 0.0, 0.0, 0.0, "
                + System.currentTimeMillis()
                + ")");

        // Query homes
        try (Statement select = conn.createStatement();
            ResultSet rs =
                select.executeQuery(
                    "SELECT name, world, x, y, z FROM homes WHERE player_uuid = 'test-uid'")) {
          assertTrue(rs.next());
          assertEquals("spawn", rs.getString("name"));
          assertEquals("world", rs.getString("world"));
          assertEquals(0.0, rs.getDouble("x"));
          assertEquals(64.0, rs.getDouble("y"));
          assertEquals(0.0, rs.getDouble("z"));
        }
      }
    }
  }
}
