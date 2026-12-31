package com.fracturedsmp.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fracturedsmp.storage.LedgerService;
import com.fracturedsmp.storage.SQLiteStorageProvider;
import java.nio.file.Path;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Integration tests for LedgerService balance mutations using a temp SQLite database. */
public class LedgerIntegrationTest {
  @TempDir Path tempDir;

  private final LedgerService ledger = new LedgerService();

  private SQLiteStorageProvider newProvider() {
    return new SQLiteStorageProvider(
        tempDir.resolve("ledger.db"), java.util.logging.Logger.getAnonymousLogger());
  }

  @Test
  void debitCreditAndSetUpdateBalances() throws Exception {
    SQLiteStorageProvider provider = newProvider();
    provider.initialize();
    try {
      UUID account = UUID.randomUUID();
      UUID correlation = UUID.randomUUID();

      // Insert account row
      provider
          .execute(
              connection -> {
                java.sql.PreparedStatement statement =
                    connection.prepareStatement(
                        "INSERT INTO players (uuid, name, balance_cents, shards, frozen, vanished, first_seen, last_seen) "
                            + "VALUES (?, ?, ?, ?, ?, ?, ?, ?)");
                statement.setString(1, account.toString());
                statement.setString(2, "ledgertest");
                statement.setLong(3, 1000);
                statement.setLong(4, 0);
                statement.setInt(5, 0);
                statement.setInt(6, 0);
                statement.setLong(7, System.currentTimeMillis());
                statement.setLong(8, System.currentTimeMillis());
                statement.executeUpdate();
              })
          .get();

      // Credit 500
      long creditResult =
          provider
              .transaction(
                  connection ->
                      ledger
                          .credit(
                              connection,
                              LedgerService.Currency.MONEY,
                              account,
                              500,
                              "test_credit",
                              correlation,
                              null,
                              "Test credit")
                          .balanceAfter())
              .get();
      assertEquals(1500, creditResult);

      // Debit 300
      long debitResult =
          provider
              .transaction(
                  connection ->
                      ledger
                          .debit(
                              connection,
                              LedgerService.Currency.MONEY,
                              account,
                              300,
                              "test_debit",
                              correlation,
                              null,
                              "Test debit")
                          .orElseThrow()
                          .balanceAfter())
              .get();
      assertEquals(1200, debitResult);

      // Verify final balance
      Long balance =
          provider
              .query(
                  connection -> ledger.balance(connection, LedgerService.Currency.MONEY, account))
              .get();
      assertEquals(1200, balance);
    } finally {
      provider.close();
    }
  }

  @Test
  void debitRejectsInsufficientFunds() throws Exception {
    SQLiteStorageProvider provider = newProvider();
    provider.initialize();
    try {
      UUID account = UUID.randomUUID();
      UUID correlation = UUID.randomUUID();

      provider
          .execute(
              connection -> {
                java.sql.PreparedStatement statement =
                    connection.prepareStatement(
                        "INSERT INTO players (uuid, name, balance_cents, shards, frozen, vanished, first_seen, last_seen) "
                            + "VALUES (?, ?, ?, ?, ?, ?, ?, ?)");
                statement.setString(1, account.toString());
                statement.setString(2, "ledgertest2");
                statement.setLong(3, 100);
                statement.setLong(4, 0);
                statement.setInt(5, 0);
                statement.setInt(6, 0);
                statement.setLong(7, System.currentTimeMillis());
                statement.setLong(8, System.currentTimeMillis());
                statement.executeUpdate();
              })
          .get();

      boolean debitFailed =
          provider
              .transaction(
                  connection ->
                      ledger.debit(
                          connection,
                          LedgerService.Currency.MONEY,
                          account,
                          1000,
                          "test_debit",
                          correlation,
                          null,
                          "Test insufficient debit"))
              .get()
              .isEmpty();
      assertTrue(debitFailed);
    } finally {
      provider.close();
    }
  }
}
