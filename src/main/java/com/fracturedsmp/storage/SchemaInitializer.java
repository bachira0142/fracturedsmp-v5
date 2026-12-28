package com.fracturedsmp.storage;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;

/**
 * Owns the complete database schema for both backends. SQLite and MySQL differ in column types and
 * syntax, but every table lives here so a schema change lands in one file.
 */
public final class SchemaInitializer {
  private static final int SCHEMA_VERSION = 1;

  private static final List<String> SQLITE_STATEMENTS =
      List.of(
          """
                    CREATE TABLE IF NOT EXISTS players (
                        uuid TEXT PRIMARY KEY,
                        name TEXT NOT NULL COLLATE NOCASE,
                        balance_cents INTEGER NOT NULL DEFAULT 0 CHECK (balance_cents >= 0),
                        shards INTEGER NOT NULL DEFAULT 0 CHECK (shards >= 0),
                        kills INTEGER NOT NULL DEFAULT 0 CHECK (kills >= 0),
                        deaths INTEGER NOT NULL DEFAULT 0 CHECK (deaths >= 0),
                        frozen INTEGER NOT NULL DEFAULT 0,
                        vanished INTEGER NOT NULL DEFAULT 0,
                        playtime_seconds INTEGER NOT NULL DEFAULT 0 CHECK (playtime_seconds >= 0),
                        first_seen INTEGER NOT NULL,
                        last_seen INTEGER NOT NULL
                    )
                    """,
          "CREATE INDEX IF NOT EXISTS idx_players_name ON players(name)",
          "CREATE INDEX IF NOT EXISTS idx_players_balance ON players(balance_cents DESC)",
          "CREATE INDEX IF NOT EXISTS idx_players_shards ON players(shards DESC)",
          """
                    CREATE TABLE IF NOT EXISTS player_settings (
                        uuid TEXT PRIMARY KEY,
                        scoreboard INTEGER NOT NULL DEFAULT 1,
                        sounds INTEGER NOT NULL DEFAULT 1,
                        private_messages INTEGER NOT NULL DEFAULT 1,
                        teleport_requests INTEGER NOT NULL DEFAULT 1,
                        auction_notifications INTEGER NOT NULL DEFAULT 1,
                        show_other_chat INTEGER NOT NULL DEFAULT 1
                    )
                    """,
          """
                    CREATE TABLE IF NOT EXISTS player_roles (
                        uuid TEXT NOT NULL,
                        role TEXT NOT NULL,
                        granted_by TEXT,
                        granted_at INTEGER NOT NULL,
                        PRIMARY KEY (uuid, role)
                    )
                    """,
          "CREATE INDEX IF NOT EXISTS idx_player_roles_role ON player_roles(role)",
          """
                    CREATE TABLE IF NOT EXISTS homes (
                        id INTEGER PRIMARY KEY AUTOINCREMENT,
                        player_uuid TEXT NOT NULL,
                        name TEXT NOT NULL,
                        world TEXT NOT NULL,
                        x REAL NOT NULL,
                        y REAL NOT NULL,
                        z REAL NOT NULL,
                        yaw REAL NOT NULL,
                        pitch REAL NOT NULL,
                        created_at INTEGER NOT NULL,
                        UNIQUE (player_uuid, name)
                    )
                    """,
          "CREATE INDEX IF NOT EXISTS idx_homes_player ON homes(player_uuid)",
          """
                    CREATE TABLE IF NOT EXISTS warps (
                        name TEXT PRIMARY KEY COLLATE NOCASE,
                        world TEXT NOT NULL,
                        x REAL NOT NULL,
                        y REAL NOT NULL,
                        z REAL NOT NULL,
                        yaw REAL NOT NULL,
                        pitch REAL NOT NULL,
                        cost_cents INTEGER NOT NULL DEFAULT 0,
                        cooldown_seconds INTEGER NOT NULL DEFAULT 0,
                        display_name TEXT,
                        created_by TEXT,
                        created_at INTEGER NOT NULL
                    )
                    """,
          """
                    CREATE TABLE IF NOT EXISTS auction_listings (
                        id TEXT PRIMARY KEY,
                        seller_uuid TEXT NOT NULL,
                        seller_name TEXT NOT NULL,
                        item_data TEXT NOT NULL,
                        item_name TEXT NOT NULL,
                        category TEXT NOT NULL,
                        price_cents INTEGER NOT NULL CHECK (price_cents >= 0),
                        status TEXT NOT NULL,
                        created_at INTEGER NOT NULL,
                        expires_at INTEGER NOT NULL,
                        buyer_uuid TEXT,
                        buyer_name TEXT,
                        sold_at INTEGER
                    )
                    """,
          "CREATE INDEX IF NOT EXISTS idx_auction_browse ON auction_listings(status, category, created_at DESC)",
          "CREATE INDEX IF NOT EXISTS idx_auction_seller ON auction_listings(seller_uuid, status)",
          "CREATE INDEX IF NOT EXISTS idx_auction_expiry ON auction_listings(status, expires_at)",
          """
                    CREATE TABLE IF NOT EXISTS mailbox_items (
                        id TEXT PRIMARY KEY,
                        owner_uuid TEXT NOT NULL,
                        item_data TEXT NOT NULL,
                        source TEXT NOT NULL,
                        note TEXT,
                        created_at INTEGER NOT NULL,
                        claimed INTEGER NOT NULL DEFAULT 0
                    )
                    """,
          "CREATE INDEX IF NOT EXISTS idx_mailbox_owner ON mailbox_items(owner_uuid, claimed, created_at)",
          """
                    CREATE TABLE IF NOT EXISTS orders (
                        id TEXT PRIMARY KEY,
                        owner_uuid TEXT NOT NULL,
                        owner_name TEXT NOT NULL,
                        item_data TEXT NOT NULL,
                        item_name TEXT NOT NULL,
                        amount INTEGER NOT NULL CHECK (amount > 0),
                        filled INTEGER NOT NULL DEFAULT 0 CHECK (filled >= 0),
                        price_per_unit_cents INTEGER NOT NULL CHECK (price_per_unit_cents > 0),
                        escrow_cents INTEGER NOT NULL CHECK (escrow_cents >= 0),
                        status TEXT NOT NULL,
                        created_at INTEGER NOT NULL,
                        expires_at INTEGER NOT NULL
                    )
                    """,
          "CREATE INDEX IF NOT EXISTS idx_orders_browse ON orders(status, created_at DESC)",
          "CREATE INDEX IF NOT EXISTS idx_orders_owner ON orders(owner_uuid, status)",
          "CREATE INDEX IF NOT EXISTS idx_orders_expiry ON orders(status, expires_at)",
          """
                    CREATE TABLE IF NOT EXISTS player_auth (
                        uuid TEXT PRIMARY KEY,
                        password_hash TEXT NOT NULL,
                        salt TEXT NOT NULL,
                        registered_at INTEGER NOT NULL,
                        last_ip TEXT,
                        last_login_at INTEGER NOT NULL DEFAULT 0
                    )
                    """,
          """
                    CREATE TABLE IF NOT EXISTS kit_usage (
                        player_uuid TEXT NOT NULL,
                        kit TEXT NOT NULL,
                        last_used INTEGER NOT NULL,
                        uses INTEGER NOT NULL DEFAULT 1,
                        PRIMARY KEY (player_uuid, kit)
                    )
                    """,
          """
                    CREATE TABLE IF NOT EXISTS transactions (
                        id TEXT PRIMARY KEY,
                        correlation_id TEXT NOT NULL,
                        currency TEXT NOT NULL,
                        type TEXT NOT NULL,
                        actor_uuid TEXT,
                        target_uuid TEXT,
                        amount_cents INTEGER NOT NULL,
                        balance_after_cents INTEGER,
                        reason TEXT,
                        created_at INTEGER NOT NULL
                    )
                    """,
          "CREATE INDEX IF NOT EXISTS idx_transactions_created ON transactions(created_at DESC)",
          "CREATE INDEX IF NOT EXISTS idx_transactions_actor ON transactions(actor_uuid, created_at DESC)",
          "CREATE INDEX IF NOT EXISTS idx_transactions_correlation ON transactions(correlation_id)",
          """
                    CREATE TABLE IF NOT EXISTS audit_log (
                        id TEXT PRIMARY KEY,
                        actor_uuid TEXT,
                        actor_name TEXT NOT NULL,
                        action TEXT NOT NULL,
                        target TEXT,
                        details TEXT,
                        created_at INTEGER NOT NULL
                    )
                    """,
          "CREATE INDEX IF NOT EXISTS idx_audit_created ON audit_log(created_at DESC)",
          "CREATE INDEX IF NOT EXISTS idx_audit_actor ON audit_log(actor_uuid, created_at DESC)",
          """
                    CREATE TABLE IF NOT EXISTS server_state (
                        key TEXT PRIMARY KEY,
                        value TEXT NOT NULL
                    )
                    """,
          """
                    CREATE TABLE IF NOT EXISTS schema_meta (
                        key TEXT PRIMARY KEY,
                        value TEXT NOT NULL
                    )
                    """,
          """
                    CREATE TABLE IF NOT EXISTS clans (
                        name TEXT PRIMARY KEY COLLATE NOCASE,
                        display_name TEXT NOT NULL,
                        prefix TEXT NOT NULL DEFAULT '',
                        suffix TEXT NOT NULL DEFAULT '',
                        color TEXT NOT NULL DEFAULT 'WHITE',
                        members TEXT NOT NULL DEFAULT '',
                        ranks TEXT NOT NULL DEFAULT '',
                        created_by TEXT NOT NULL,
                        created_at INTEGER NOT NULL
                    )
                    """,
          "CREATE INDEX IF NOT EXISTS idx_clans_created_by ON clans(created_by)",
          """
                    CREATE TABLE IF NOT EXISTS clan_homes (
                        clan_name TEXT NOT NULL,
                        home_name TEXT NOT NULL,
                        world TEXT NOT NULL,
                        x REAL NOT NULL,
                        y REAL NOT NULL,
                        z REAL NOT NULL,
                        yaw REAL NOT NULL,
                        pitch REAL NOT NULL,
                        created_at INTEGER NOT NULL,
                        PRIMARY KEY (clan_name, home_name)
                    )
                    """,
          "CREATE INDEX IF NOT EXISTS idx_clan_homes_clan ON clan_homes(clan_name)",
          """
                    CREATE TABLE IF NOT EXISTS clan_wars (
                        clan_a TEXT NOT NULL,
                        clan_b TEXT NOT NULL,
                        score_a INTEGER NOT NULL DEFAULT 0,
                        score_b INTEGER NOT NULL DEFAULT 0,
                        started_at INTEGER NOT NULL,
                        ends_at INTEGER NOT NULL,
                        PRIMARY KEY (clan_a, clan_b)
                    )
                    """,
          """
                    CREATE TABLE IF NOT EXISTS clan_capitals (
                        clan_name TEXT PRIMARY KEY COLLATE NOCASE,
                        world TEXT NOT NULL,
                        x REAL NOT NULL,
                        y REAL NOT NULL,
                        z REAL NOT NULL,
                        yaw REAL NOT NULL DEFAULT 0,
                        pitch REAL NOT NULL DEFAULT 0,
                        updated_at INTEGER NOT NULL
                    )
                    """,
          """
                    CREATE TABLE IF NOT EXISTS lobby_spawn (
                        id INTEGER PRIMARY KEY CHECK (id = 1),
                        world TEXT NOT NULL,
                        x REAL NOT NULL,
                        y REAL NOT NULL,
                        z REAL NOT NULL,
                        yaw REAL NOT NULL DEFAULT 0,
                        pitch REAL NOT NULL DEFAULT 0,
                        updated_at INTEGER NOT NULL
                    )
                    """,
          """
                    CREATE TABLE IF NOT EXISTS areas (
                        name TEXT PRIMARY KEY COLLATE NOCASE,
                        type TEXT NOT NULL,
                        world TEXT NOT NULL,
                        min_x INTEGER NOT NULL,
                        min_y INTEGER NOT NULL,
                        min_z INTEGER NOT NULL,
                        max_x INTEGER NOT NULL,
                        max_y INTEGER NOT NULL,
                        max_z INTEGER NOT NULL,
                        created_at INTEGER NOT NULL
                    )
                    """);

  private static final List<String> MYSQL_STATEMENTS =
      List.of(
          """
                  CREATE TABLE IF NOT EXISTS players (
                      uuid VARCHAR(36) PRIMARY KEY,
                      name VARCHAR(64) NOT NULL COLLATE utf8mb4_general_ci,
                      balance_cents BIGINT NOT NULL DEFAULT 0 CHECK (balance_cents >= 0),
                      shards BIGINT NOT NULL DEFAULT 0 CHECK (shards >= 0),
                      kills INT NOT NULL DEFAULT 0 CHECK (kills >= 0),
                      deaths INT NOT NULL DEFAULT 0 CHECK (deaths >= 0),
                      frozen TINYINT(1) NOT NULL DEFAULT 0,
                      vanished TINYINT(1) NOT NULL DEFAULT 0,
                      playtime_seconds BIGINT NOT NULL DEFAULT 0 CHECK (playtime_seconds >= 0),
                      first_seen BIGINT NOT NULL,
                      last_seen BIGINT NOT NULL
                  )
                  """,
          "CREATE INDEX IF NOT EXISTS idx_players_name ON players(name)",
          "CREATE INDEX IF NOT EXISTS idx_players_balance ON players(balance_cents DESC)",
          "CREATE INDEX IF NOT EXISTS idx_players_shards ON players(shards DESC)",
          """
                  CREATE TABLE IF NOT EXISTS player_settings (
                      uuid VARCHAR(36) PRIMARY KEY,
                      scoreboard TINYINT(1) NOT NULL DEFAULT 1,
                      sounds TINYINT(1) NOT NULL DEFAULT 1,
                      private_messages TINYINT(1) NOT NULL DEFAULT 1,
                      teleport_requests TINYINT(1) NOT NULL DEFAULT 1,
                      auction_notifications TINYINT(1) NOT NULL DEFAULT 1,
                      show_other_chat TINYINT(1) NOT NULL DEFAULT 1
                  )
                  """,
          """
                  CREATE TABLE IF NOT EXISTS player_roles (
                      uuid VARCHAR(36) NOT NULL,
                      role VARCHAR(64) NOT NULL,
                      granted_by VARCHAR(36),
                      granted_at BIGINT NOT NULL,
                      PRIMARY KEY (uuid, role)
                  )
                  """,
          "CREATE INDEX IF NOT EXISTS idx_player_roles_role ON player_roles(role)",
          """
                  CREATE TABLE IF NOT EXISTS homes (
                      id BIGINT PRIMARY KEY AUTO_INCREMENT,
                      player_uuid VARCHAR(36) NOT NULL,
                      name VARCHAR(64) NOT NULL,
                      world VARCHAR(64) NOT NULL,
                      x DOUBLE NOT NULL,
                      y DOUBLE NOT NULL,
                      z DOUBLE NOT NULL,
                      yaw DOUBLE NOT NULL,
                      pitch DOUBLE NOT NULL,
                      created_at BIGINT NOT NULL,
                      UNIQUE KEY uniq_homes_player_name (player_uuid, name)
                  )
                  """,
          "CREATE INDEX IF NOT EXISTS idx_homes_player ON homes(player_uuid)",
          """
                  CREATE TABLE IF NOT EXISTS warps (
                      name VARCHAR(64) PRIMARY KEY COLLATE utf8mb4_general_ci,
                      world VARCHAR(64) NOT NULL,
                      x DOUBLE NOT NULL,
                      y DOUBLE NOT NULL,
                      z DOUBLE NOT NULL,
                      yaw DOUBLE NOT NULL,
                      pitch DOUBLE NOT NULL,
                      cost_cents BIGINT NOT NULL DEFAULT 0,
                      cooldown_seconds INT NOT NULL DEFAULT 0,
                      display_name VARCHAR(128),
                      created_by VARCHAR(36),
                      created_at BIGINT NOT NULL
                  )
                  """,
          """
                  CREATE TABLE IF NOT EXISTS auction_listings (
                      id CHAR(36) PRIMARY KEY,
                      seller_uuid VARCHAR(36) NOT NULL,
                      seller_name VARCHAR(64) NOT NULL,
                      item_data LONGTEXT NOT NULL,
                      item_name VARCHAR(128) NOT NULL,
                      category VARCHAR(64) NOT NULL,
                      price_cents BIGINT NOT NULL CHECK (price_cents >= 0),
                      status VARCHAR(32) NOT NULL,
                      created_at BIGINT NOT NULL,
                      expires_at BIGINT NOT NULL,
                      buyer_uuid VARCHAR(36),
                      buyer_name VARCHAR(64),
                      sold_at BIGINT
                  )
                  """,
          "CREATE INDEX IF NOT EXISTS idx_auction_browse ON auction_listings(status, category, created_at DESC)",
          "CREATE INDEX IF NOT EXISTS idx_auction_seller ON auction_listings(seller_uuid, status)",
          "CREATE INDEX IF NOT EXISTS idx_auction_expiry ON auction_listings(status, expires_at)",
          """
                  CREATE TABLE IF NOT EXISTS mailbox_items (
                      id CHAR(36) PRIMARY KEY,
                      owner_uuid VARCHAR(36) NOT NULL,
                      item_data LONGTEXT NOT NULL,
                      source VARCHAR(64) NOT NULL,
                      note VARCHAR(255),
                      created_at BIGINT NOT NULL,
                      claimed TINYINT(1) NOT NULL DEFAULT 0
                  )
                  """,
          "CREATE INDEX IF NOT EXISTS idx_mailbox_owner ON mailbox_items(owner_uuid, claimed, created_at)",
          """
                  CREATE TABLE IF NOT EXISTS orders (
                      id CHAR(36) PRIMARY KEY,
                      owner_uuid VARCHAR(36) NOT NULL,
                      owner_name VARCHAR(64) NOT NULL,
                      item_data LONGTEXT NOT NULL,
                      item_name VARCHAR(128) NOT NULL,
                      amount INT NOT NULL CHECK (amount > 0),
                      filled INT NOT NULL DEFAULT 0 CHECK (filled >= 0),
                      price_per_unit_cents BIGINT NOT NULL CHECK (price_per_unit_cents > 0),
                      escrow_cents BIGINT NOT NULL CHECK (escrow_cents >= 0),
                      status VARCHAR(32) NOT NULL,
                      created_at BIGINT NOT NULL,
                      expires_at BIGINT NOT NULL
                  )
                  """,
          "CREATE INDEX IF NOT EXISTS idx_orders_browse ON orders(status, created_at DESC)",
          "CREATE INDEX IF NOT EXISTS idx_orders_owner ON orders(owner_uuid, status)",
          "CREATE INDEX IF NOT EXISTS idx_orders_expiry ON orders(status, expires_at)",
          """
                  CREATE TABLE IF NOT EXISTS player_auth (
                      uuid VARCHAR(36) PRIMARY KEY,
                      password_hash VARCHAR(128) NOT NULL,
                      salt VARCHAR(64) NOT NULL,
                      registered_at BIGINT NOT NULL,
                      last_ip VARCHAR(64),
                      last_login_at BIGINT NOT NULL DEFAULT 0
                  )
                  """,
          """
                  CREATE TABLE IF NOT EXISTS kit_usage (
                      player_uuid VARCHAR(36) NOT NULL,
                      kit VARCHAR(64) NOT NULL,
                      last_used BIGINT NOT NULL,
                      uses INT NOT NULL DEFAULT 1,
                      PRIMARY KEY (player_uuid, kit)
                  )
                  """,
          """
                  CREATE TABLE IF NOT EXISTS transactions (
                      id CHAR(36) PRIMARY KEY,
                      correlation_id CHAR(36) NOT NULL,
                      currency VARCHAR(16) NOT NULL,
                      type VARCHAR(32) NOT NULL,
                      actor_uuid VARCHAR(36),
                      target_uuid VARCHAR(36),
                      amount_cents BIGINT NOT NULL,
                      balance_after_cents BIGINT,
                      reason VARCHAR(255),
                      created_at BIGINT NOT NULL
                  )
                  """,
          "CREATE INDEX IF NOT EXISTS idx_transactions_created ON transactions(created_at DESC)",
          "CREATE INDEX IF NOT EXISTS idx_transactions_actor ON transactions(actor_uuid, created_at DESC)",
          "CREATE INDEX IF NOT EXISTS idx_transactions_correlation ON transactions(correlation_id)",
          """
                  CREATE TABLE IF NOT EXISTS audit_log (
                      id CHAR(36) PRIMARY KEY,
                      actor_uuid VARCHAR(36),
                      actor_name VARCHAR(64) NOT NULL,
                      action VARCHAR(128) NOT NULL,
                      target VARCHAR(128),
                      details TEXT,
                      created_at BIGINT NOT NULL
                  )
                  """,
          "CREATE INDEX IF NOT EXISTS idx_audit_created ON audit_log(created_at DESC)",
          "CREATE INDEX IF NOT EXISTS idx_audit_actor ON audit_log(actor_uuid, created_at DESC)",
          """
                  CREATE TABLE IF NOT EXISTS server_state (
                      `key` VARCHAR(128) PRIMARY KEY,
                      value TEXT NOT NULL
                  )
                  """,
          """
                  CREATE TABLE IF NOT EXISTS schema_meta (
                      `key` VARCHAR(128) PRIMARY KEY,
                      value TEXT NOT NULL
                  )
                  """,
          """
                  CREATE TABLE IF NOT EXISTS clans (
                      name VARCHAR(64) PRIMARY KEY COLLATE utf8mb4_general_ci,
                      display_name VARCHAR(64) NOT NULL,
                      prefix VARCHAR(64) NOT NULL DEFAULT '',
                      suffix VARCHAR(64) NOT NULL DEFAULT '',
                      color VARCHAR(32) NOT NULL DEFAULT 'WHITE',
                      members TEXT NOT NULL,
                      ranks TEXT NOT NULL,
                      created_by VARCHAR(36) NOT NULL,
                      created_at BIGINT NOT NULL
                  )
                  """,
          "CREATE INDEX IF NOT EXISTS idx_clans_created_by ON clans(created_by)",
          """
                  CREATE TABLE IF NOT EXISTS clan_homes (
                      clan_name VARCHAR(64) NOT NULL,
                      home_name VARCHAR(64) NOT NULL,
                      world VARCHAR(64) NOT NULL,
                      x DOUBLE NOT NULL,
                      y DOUBLE NOT NULL,
                      z DOUBLE NOT NULL,
                      yaw DOUBLE NOT NULL,
                      pitch DOUBLE NOT NULL,
                      created_at BIGINT NOT NULL,
                      PRIMARY KEY (clan_name, home_name)
                  )
                  """,
          "CREATE INDEX IF NOT EXISTS idx_clan_homes_clan ON clan_homes(clan_name)",
          """
                  CREATE TABLE IF NOT EXISTS clan_wars (
                      clan_a VARCHAR(64) NOT NULL,
                      clan_b VARCHAR(64) NOT NULL,
                      score_a INT NOT NULL DEFAULT 0,
                      score_b INT NOT NULL DEFAULT 0,
                      started_at BIGINT NOT NULL,
                      ends_at BIGINT NOT NULL,
                      PRIMARY KEY (clan_a, clan_b)
                  )
                  """,
          """
                  CREATE TABLE IF NOT EXISTS clan_capitals (
                      clan_name VARCHAR(64) PRIMARY KEY COLLATE utf8mb4_general_ci,
                      world VARCHAR(64) NOT NULL,
                      x DOUBLE NOT NULL,
                      y DOUBLE NOT NULL,
                      z DOUBLE NOT NULL,
                      yaw DOUBLE NOT NULL DEFAULT 0,
                      pitch DOUBLE NOT NULL DEFAULT 0,
                      updated_at BIGINT NOT NULL
                  )
                  """,
          """
                  CREATE TABLE IF NOT EXISTS lobby_spawn (
                      id TINYINT PRIMARY KEY,
                      world VARCHAR(64) NOT NULL,
                      x DOUBLE NOT NULL,
                      y DOUBLE NOT NULL,
                      z DOUBLE NOT NULL,
                      yaw DOUBLE NOT NULL DEFAULT 0,
                      pitch DOUBLE NOT NULL DEFAULT 0,
                      updated_at BIGINT NOT NULL
                  )
                  """,
          """
                  CREATE TABLE IF NOT EXISTS areas (
                      name VARCHAR(64) PRIMARY KEY COLLATE utf8mb4_general_ci,
                      type VARCHAR(16) NOT NULL,
                      world VARCHAR(64) NOT NULL,
                      min_x INT NOT NULL,
                      min_y INT NOT NULL,
                      min_z INT NOT NULL,
                      max_x INT NOT NULL,
                      max_y INT NOT NULL,
                      max_z INT NOT NULL,
                      created_at BIGINT NOT NULL
                  )
                  """);

  private SchemaInitializer() {}

  public static void initializeSqlite(Connection connection) throws SQLException {
    runStatements(connection, SQLITE_STATEMENTS, false);
    if (readVersion(connection, false) < SCHEMA_VERSION) {
      migrate(
          connection,
          List.of(
              "ALTER TABLE players ADD COLUMN kills INTEGER NOT NULL DEFAULT 0 CHECK (kills >= 0)",
              "ALTER TABLE players ADD COLUMN deaths INTEGER NOT NULL DEFAULT 0 CHECK (deaths >= 0)",
              "ALTER TABLE players ADD COLUMN playtime_seconds INTEGER NOT NULL DEFAULT 0"),
          false);
      writeVersion(
          connection,
          "UPDATE schema_meta SET value = ? WHERE key = 'version'",
          "INSERT INTO schema_meta (key, value) VALUES ('version', ?)");
    }
  }

  public static void initializeMySql(Connection connection) throws SQLException {
    runStatements(connection, MYSQL_STATEMENTS, true);
    if (readVersion(connection, true) < SCHEMA_VERSION) {
      migrate(
          connection,
          List.of(
              "ALTER TABLE players ADD COLUMN kills INT NOT NULL DEFAULT 0 CHECK (kills >= 0)",
              "ALTER TABLE players ADD COLUMN deaths INT NOT NULL DEFAULT 0 CHECK (deaths >= 0)",
              "ALTER TABLE players ADD COLUMN playtime_seconds BIGINT NOT NULL DEFAULT 0"),
          true);
      writeVersion(
          connection,
          "UPDATE schema_meta SET value = ? WHERE `key` = 'version'",
          "INSERT INTO schema_meta (`key`, value) VALUES ('version', ?)");
    }
  }

  public static int schemaVersion() {
    return SCHEMA_VERSION;
  }

  private static void runStatements(Connection connection, List<String> statements, boolean mysql)
      throws SQLException {
    boolean previousAutoCommit = connection.getAutoCommit();
    connection.setAutoCommit(false);
    try (Statement statement = connection.createStatement()) {
      for (String sql : statements) {
        if (mysql && sql.startsWith("CREATE INDEX IF NOT EXISTS")) {
          // MySQL has no IF NOT EXISTS for indexes; error 1061 means it already exists.
          try {
            statement.execute(sql.replace("IF NOT EXISTS ", ""));
          } catch (SQLException exception) {
            if (exception.getErrorCode() != 1061) {
              throw exception;
            }
          }
        } else {
          statement.execute(sql);
        }
      }
      connection.commit();
    } catch (SQLException exception) {
      connection.rollback();
      throw exception;
    } finally {
      connection.setAutoCommit(previousAutoCommit);
    }
  }

  private static int readVersion(Connection connection, boolean mysql) throws SQLException {
    String sql =
        mysql
            ? "SELECT value FROM schema_meta WHERE `key` = 'version'"
            : "SELECT value FROM schema_meta WHERE key = 'version'";
    try (Statement statement = connection.createStatement();
        ResultSet result = statement.executeQuery(sql)) {
      if (!result.next()) {
        return 0;
      }
      try {
        return Integer.parseInt(result.getString(1));
      } catch (NumberFormatException exception) {
        return 0;
      }
    }
  }

  private static void migrate(Connection connection, List<String> migrations, boolean mysql)
      throws SQLException {
    for (String sql : migrations) {
      try (Statement statement = connection.createStatement()) {
        statement.execute(sql);
      } catch (SQLException exception) {
        if (isDuplicateColumn(exception, mysql)) {
          continue;
        }
        throw exception;
      }
    }
  }

  private static boolean isDuplicateColumn(SQLException exception, boolean mysql) {
    if (mysql) {
      return exception.getErrorCode() == 1060 || "42S21".equals(exception.getSQLState());
    }
    String message = exception.getMessage();
    return message != null
        && message.toLowerCase(java.util.Locale.ROOT).contains("duplicate column");
  }

  private static void writeVersion(Connection connection, String updateSql, String insertSql)
      throws SQLException {
    int updated;
    try (PreparedStatement statement = connection.prepareStatement(updateSql)) {
      statement.setString(1, Integer.toString(SCHEMA_VERSION));
      updated = statement.executeUpdate();
    }
    if (updated == 0) {
      try (PreparedStatement statement = connection.prepareStatement(insertSql)) {
        statement.setString(1, Integer.toString(SCHEMA_VERSION));
        statement.executeUpdate();
      }
    }
  }
}
