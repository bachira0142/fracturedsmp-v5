package com.fracturedsmp.modules.auth;

import com.fracturedsmp.storage.DatabaseManager;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.security.spec.InvalidKeySpecException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;

/** PBKDF2-HMAC-SHA256 player authentication backed by the player_auth table (ported from v3). */
public final class AuthService {
    private static final int ITERATIONS = 120_000;
    private static final int KEY_BITS = 256;
    private static final int SALT_BYTES = 16;

    public record AuthRecord(
            String passwordHash, String salt, long registeredAt, String lastIp, long lastLoginAt) {}

    private final DatabaseManager db;
    private final SecureRandom random = new SecureRandom();

    public AuthService(DatabaseManager db) {
        this.db = db;
    }

    public Optional<AuthRecord> load(UUID uuid) throws SQLException {
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement(
                     "SELECT password_hash, salt, registered_at, last_ip, last_login_at FROM player_auth WHERE uuid = ?")) {
            ps.setString(1, uuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return Optional.empty();
                }
                return Optional.of(new AuthRecord(
                        rs.getString("password_hash"),
                        rs.getString("salt"),
                        rs.getLong("registered_at"),
                        rs.getString("last_ip"),
                        rs.getLong("last_login_at")));
            }
        }
    }

    public AuthRecord register(UUID uuid, String password, String ip) throws SQLException {
        String salt = newSaltHex();
        String hash = hash(password, salt);
        long now = System.currentTimeMillis();
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement(
                     "INSERT INTO player_auth (uuid, password_hash, salt, registered_at, last_ip, last_login_at) VALUES (?, ?, ?, ?, ?, ?)")) {
            ps.setString(1, uuid.toString());
            ps.setString(2, hash);
            ps.setString(3, salt);
            ps.setLong(4, now);
            ps.setString(5, ip);
            ps.setLong(6, now);
            ps.executeUpdate();
        }
        return new AuthRecord(hash, salt, now, ip, now);
    }

    public void recordLogin(UUID uuid, String ip) throws SQLException {
        long now = System.currentTimeMillis();
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement(
                     "UPDATE player_auth SET last_ip = ?, last_login_at = ? WHERE uuid = ?")) {
            ps.setString(1, ip);
            ps.setLong(2, now);
            ps.setString(3, uuid.toString());
            ps.executeUpdate();
        }
    }

    public boolean resetAccount(UUID uuid) throws SQLException {
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("DELETE FROM player_auth WHERE uuid = ?")) {
            ps.setString(1, uuid.toString());
            return ps.executeUpdate() > 0;
        }
    }

    public boolean verify(String password, AuthRecord record) {
        if (password == null || record == null || record.salt() == null || record.passwordHash() == null) {
            return false;
        }
        String candidate = hash(password, record.salt());
        return MessageDigest.isEqual(
                candidate.getBytes(StandardCharsets.UTF_8),
                record.passwordHash().getBytes(StandardCharsets.UTF_8));
    }

    public String hash(String password, String saltHex) {
        byte[] salt = HexFormat.of().parseHex(saltHex);
        try {
            PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, ITERATIONS, KEY_BITS);
            byte[] derived = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
            return HexFormat.of().formatHex(derived);
        } catch (NoSuchAlgorithmException | InvalidKeySpecException e) {
            throw new IllegalStateException("PBKDF2WithHmacSHA256 is unavailable", e);
        }
    }

    public String newSaltHex() {
        byte[] salt = new byte[SALT_BYTES];
        random.nextBytes(salt);
        return HexFormat.of().formatHex(salt);
    }
}
