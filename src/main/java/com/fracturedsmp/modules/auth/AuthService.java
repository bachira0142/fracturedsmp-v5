package com.fracturedsmp.modules.auth;

import com.fracturedsmp.storage.StorageProvider;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.security.spec.InvalidKeySpecException;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/** Password registration and verification backed by the player_auth table. */
public final class AuthService {
  private static final int ITERATIONS = 120_000;
  private static final int KEY_BITS = 256;
  private static final int SALT_BYTES = 16;

  public record AuthRecord(
      String passwordHash, String salt, long registeredAt, String lastIp, long lastLoginAt) {}

  private final StorageProvider storage;
  private final com.fracturedsmp.util.AsyncExecutor async;
  private final SecureRandom random = new SecureRandom();

  public AuthService(StorageProvider storage) {
    this(storage, null);
  }

  public AuthService(StorageProvider storage, com.fracturedsmp.util.AsyncExecutor async) {
    this.storage = storage;
    this.async = async;
  }

  private <T> CompletableFuture<T> compute(java.util.function.Supplier<T> supplier) {
    return async == null ? CompletableFuture.supplyAsync(supplier) : async.supply(supplier);
  }

  public CompletableFuture<Optional<AuthRecord>> load(UUID uuid) {
    return storage.query(
        connection -> {
          try (PreparedStatement statement =
              connection.prepareStatement(
                  "SELECT password_hash, salt, registered_at, last_ip, last_login_at "
                      + "FROM player_auth WHERE uuid = ?")) {
            statement.setString(1, uuid.toString());
            try (ResultSet result = statement.executeQuery()) {
              if (!result.next()) {
                return Optional.<AuthRecord>empty();
              }
              return Optional.of(
                  new AuthRecord(
                      result.getString("password_hash"),
                      result.getString("salt"),
                      result.getLong("registered_at"),
                      result.getString("last_ip"),
                      result.getLong("last_login_at")));
            }
          }
        });
  }

  public CompletableFuture<Optional<AuthRecord>> register(UUID uuid, String password, String ip) {
    String salt = newSaltHex();
    long now = System.currentTimeMillis();
    return compute(() -> hash(password, salt))
        .thenCompose(
            hash ->
                storage.transaction(
                    connection -> {
                      try (PreparedStatement check =
                          connection.prepareStatement("SELECT 1 FROM player_auth WHERE uuid = ?")) {
                        check.setString(1, uuid.toString());
                        try (ResultSet result = check.executeQuery()) {
                          if (result.next()) {
                            return Optional.<AuthRecord>empty();
                          }
                        }
                      }
                      try (PreparedStatement statement =
                          connection.prepareStatement(
                              "INSERT INTO player_auth "
                                  + "(uuid, password_hash, salt, registered_at, last_ip, "
                                  + "last_login_at) VALUES (?, ?, ?, ?, ?, ?)")) {
                        statement.setString(1, uuid.toString());
                        statement.setString(2, hash);
                        statement.setString(3, salt);
                        statement.setLong(4, now);
                        statement.setString(5, ip);
                        statement.setLong(6, now);
                        try {
                          statement.executeUpdate();
                        } catch (SQLException exception) {
                          if (isDuplicateKey(exception)) {
                            return Optional.<AuthRecord>empty();
                          }
                          throw exception;
                        }
                      }
                      return Optional.of(new AuthRecord(hash, salt, now, ip, now));
                    }));
  }

  private static boolean isDuplicateKey(SQLException exception) {
    if (exception == null) {
      return false;
    }
    String state = exception.getSQLState();
    return (state != null && state.startsWith("23"))
        || exception.getErrorCode() == 1062
        || exception.getErrorCode() == 19;
  }

  public CompletableFuture<Void> recordLogin(UUID uuid, String ip) {
    long now = System.currentTimeMillis();
    return storage.execute(
        connection -> {
          try (PreparedStatement statement =
              connection.prepareStatement(
                  "UPDATE player_auth SET last_ip = ?, last_login_at = ? WHERE uuid = ?")) {
            statement.setString(1, ip);
            statement.setLong(2, now);
            statement.setString(3, uuid.toString());
            statement.executeUpdate();
          }
        });
  }

  public boolean verify(String password, AuthRecord record) {
    String candidate = hash(password, record.salt());
    return MessageDigest.isEqual(
        candidate.getBytes(StandardCharsets.UTF_8),
        record.passwordHash().getBytes(StandardCharsets.UTF_8));
  }

  public CompletableFuture<Boolean> verifyAsync(String password, AuthRecord record) {
    return compute(() -> verify(password, record));
  }

  public String hash(String password, String saltHex) {
    byte[] salt = HexFormat.of().parseHex(saltHex);
    try {
      PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, ITERATIONS, KEY_BITS);
      byte[] derived =
          SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
      return HexFormat.of().formatHex(derived);
    } catch (NoSuchAlgorithmException | InvalidKeySpecException exception) {
      throw new IllegalStateException("PBKDF2WithHmacSHA256 is unavailable", exception);
    }
  }

  private String newSaltHex() {
    byte[] salt = new byte[SALT_BYTES];
    random.nextBytes(salt);
    return HexFormat.of().formatHex(salt);
  }
}
