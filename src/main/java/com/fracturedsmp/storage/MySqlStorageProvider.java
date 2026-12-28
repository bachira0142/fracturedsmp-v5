package com.fracturedsmp.storage;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * MySQL backend backed by a HikariCP connection pool. Connections are borrowed per operation and
 * closed on release; the base class serializes work on a small fixed executor.
 */
public final class MySqlStorageProvider extends AbstractStorageProvider {
  private HikariDataSource dataSource;
  private final Logger logger;
  private final String username;
  private final String password;
  private final String host;
  private final int port;
  private final String database;
  private final boolean useSsl;
  private final boolean allowPublicKeyRetrieval;

  public MySqlStorageProvider(
      String host, int port, String database, String username, String password) {
    this(host, port, database, username, password, false, true);
  }

  public MySqlStorageProvider(
      String host,
      int port,
      String database,
      String username,
      String password,
      boolean useSsl,
      boolean allowPublicKeyRetrieval) {
    super("FracturedSMP-MySQL", 4, Logger.getLogger("FracturedSMP-MySQL"));
    this.host = host;
    this.port = port;
    this.database = database;
    this.username = username;
    this.password = password;
    this.useSsl = useSsl;
    this.allowPublicKeyRetrieval = allowPublicKeyRetrieval && !useSsl;
    this.logger = Logger.getLogger("FracturedSMP-MySQL");
  }

  private String jdbcUrl(String path) {
    StringBuilder url = new StringBuilder("jdbc:mysql://").append(host).append(':').append(port);
    if (path != null && !path.isBlank()) {
      url.append('/').append(path);
    }
    url.append("?useSSL=").append(useSsl);
    url.append("&allowPublicKeyRetrieval=").append(allowPublicKeyRetrieval);
    if (useSsl) {
      url.append("&sslMode=REQUIRED");
    }
    return url.toString();
  }

  @Override
  public StorageType type() {
    return StorageType.MYSQL;
  }

  @Override
  public void initialize() throws StorageException {
    startExecutor();
    try {
      Class.forName("com.mysql.cj.jdbc.Driver");
    } catch (ClassNotFoundException exception) {
      throw new StorageException("MySQL JDBC driver is missing from the plugin jar", exception);
    }
    // Create the database first, using a server-level connection (no database selected).
    try (Connection connection =
            java.sql.DriverManager.getConnection(jdbcUrl(null), username, password);
        Statement statement = connection.createStatement()) {
      statement.execute("CREATE DATABASE IF NOT EXISTS `" + database + "`");
    } catch (SQLException exception) {
      throw new StorageException("Could not create MySQL database", exception);
    }
    // Now create the pool against the database.
    HikariConfig config = new HikariConfig();
    config.setJdbcUrl(jdbcUrl(database));
    config.setUsername(username);
    config.setPassword(password);
    config.setMaximumPoolSize(8);
    config.setMinimumIdle(2);
    config.setConnectionTimeout(10_000);
    config.setIdleTimeout(600_000);
    config.setMaxLifetime(1_800_000);
    config.setConnectionTestQuery("SELECT 1");
    config.setPoolName("FracturedSMP-MySQL");
    this.dataSource = new HikariDataSource(config);
    try (Connection connection = dataSource.getConnection();
        Statement statement = connection.createStatement()) {
      statement.execute("USE `" + database + "`");
      SchemaInitializer.initializeMySql(connection);
      markHealthy();
      logger.info("MySQL storage ready at " + username + "@" + host + ":" + port + "/" + database);
    } catch (SQLException exception) {
      closeResourcesQuietly();
      throw new StorageException("Could not initialise MySQL storage", exception);
    }
  }

  private void closeResourcesQuietly() {
    try {
      if (dataSource != null && !dataSource.isClosed()) {
        dataSource.close();
      }
    } catch (Exception e) {
      logger.warning("Could not close data source: " + e.getMessage());
    }
  }

  @Override
  protected Connection acquire() throws SQLException {
    return dataSource.getConnection();
  }

  @Override
  protected void release(Connection connection) {
    if (connection == null) {
      return;
    }
    try {
      connection.close();
    } catch (SQLException e) {
      logger.log(Level.WARNING, "Could not close connection in release(): " + e.getMessage(), e);
    }
  }

  @Override
  protected void closeResources() {
    if (dataSource != null && !dataSource.isClosed()) {
      dataSource.close();
    }
  }
}
