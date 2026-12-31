package com.fracturedsmp.storage;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Optional;
import java.util.UUID;

/**
 * The single place that mutates stored balances. Every call is made inside a storage transaction so
 * money movement and the related listing/order/shop row change either commit together or not at
 * all. Every leg receives a correlation id, which is the operation's transaction id.
 */
public final class LedgerService {
  public enum Currency {
    MONEY("balance_cents"),
    SHARDS("shards");

    private final String column;

    Currency(String column) {
      this.column = column;
    }

    public String column() {
      return column;
    }
  }

  public record Change(UUID account, long amount, long balanceAfter) {}

  public long balance(Connection connection, Currency currency, UUID account) throws SQLException {
    try (PreparedStatement statement =
        connection.prepareStatement(
            "SELECT " + currency.column() + " FROM players WHERE uuid = ?")) {
      statement.setString(1, account.toString());
      try (ResultSet result = statement.executeQuery()) {
        if (!result.next()) {
          throw new SQLException("No account row for " + account);
        }
        return result.getLong(1);
      }
    }
  }

  /**
   * Attempts to subtract {@code amount}. Returns empty when the account is missing or has
   * insufficient funds. A successful debit is written to the transaction log.
   */
  public Optional<Change> debit(
      Connection connection,
      Currency currency,
      UUID account,
      long amount,
      String type,
      UUID correlationId,
      UUID target,
      String reason)
      throws SQLException {
    if (amount <= 0) {
      throw new SQLException("Debit amount must be positive");
    }
    try (PreparedStatement statement =
        connection.prepareStatement(
            "UPDATE players SET "
                + currency.column()
                + " = "
                + currency.column()
                + " - ? WHERE uuid = ? AND "
                + currency.column()
                + " >= ?")) {
      statement.setLong(1, amount);
      statement.setString(2, account.toString());
      statement.setLong(3, amount);
      if (statement.executeUpdate() != 1) {
        return Optional.empty();
      }
    }
    long after = balance(connection, currency, account);
    record(connection, currency, type, account, target, amount, after, correlationId, reason);
    return Optional.of(new Change(account, amount, after));
  }

  /** Adds funds and records the transaction. Throws when the account is missing. */
  public Change credit(
      Connection connection,
      Currency currency,
      UUID account,
      long amount,
      String type,
      UUID correlationId,
      UUID source,
      String reason)
      throws SQLException {
    if (amount <= 0) {
      throw new SQLException("Credit amount must be positive");
    }
    long maximum = Long.MAX_VALUE - amount;
    try (PreparedStatement statement =
        connection.prepareStatement(
            "UPDATE players SET "
                + currency.column()
                + " = "
                + currency.column()
                + " + ? WHERE uuid = ? AND "
                + currency.column()
                + " <= ?")) {
      statement.setLong(1, amount);
      statement.setString(2, account.toString());
      statement.setLong(3, maximum);
      if (statement.executeUpdate() != 1) {
        throw new SQLException("Account " + account + " is missing or would overflow");
      }
    }
    long after = balance(connection, currency, account);
    record(connection, currency, type, source, account, amount, after, correlationId, reason);
    return new Change(account, amount, after);
  }

  /** Sets an exact balance. Used only by audited administration commands. */
  public Change set(
      Connection connection,
      Currency currency,
      UUID account,
      long newBalance,
      UUID actor,
      String reason)
      throws SQLException {
    if (newBalance < 0) {
      throw new SQLException("Balance cannot be negative");
    }
    long previous = balance(connection, currency, account);
    try (PreparedStatement statement =
        connection.prepareStatement(
            "UPDATE players SET " + currency.column() + " = ? WHERE uuid = ?")) {
      statement.setLong(1, newBalance);
      statement.setString(2, account.toString());
      if (statement.executeUpdate() != 1) {
        throw new SQLException("Account " + account + " is missing");
      }
    }
    long delta = newBalance - previous;
    long absolute = Math.abs(delta);
    record(
        connection,
        currency,
        "admin_set",
        actor,
        account,
        absolute,
        newBalance,
        UUID.randomUUID(),
        reason);
    return new Change(account, delta, newBalance);
  }

  private void record(
      Connection connection,
      Currency currency,
      String type,
      UUID actor,
      UUID target,
      long amount,
      long balanceAfter,
      UUID correlationId,
      String reason)
      throws SQLException {
    try (PreparedStatement statement =
        connection.prepareStatement(
            "INSERT INTO transactions (id, correlation_id, currency, type, actor_uuid, "
                + "target_uuid, amount_cents, balance_after_cents, reason, created_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)")) {
      statement.setString(1, UUID.randomUUID().toString());
      statement.setString(2, correlationId.toString());
      statement.setString(3, currency.name());
      statement.setString(4, type);
      statement.setString(5, actor == null ? null : actor.toString());
      statement.setString(6, target == null ? null : target.toString());
      statement.setLong(7, amount);
      statement.setLong(8, balanceAfter);
      statement.setString(9, reason);
      statement.setLong(10, System.currentTimeMillis());
      statement.executeUpdate();
    }
  }
}
