package com.fracturedsmp.core.security;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.storage.StorageProvider;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/** Append-only audit trail for staff actions and high-value economic events. */
public final class AuditService {
  public record AuditEntry(
      String id, String actorName, String action, String target, String details, long createdAt) {}

  private final FracturedSMPPlugin plugin;
  private final StorageProvider storage;

  public AuditService(FracturedSMPPlugin plugin, StorageProvider storage) {
    this.plugin = plugin;
    this.storage = storage;
  }

  public void record(CommandSender actor, String action, String target, String details) {
    UUID actorId = actor instanceof Player player ? player.getUniqueId() : null;
    record(actorId, actor.getName(), action, target, details);
  }

  public void record(UUID actorId, String actorName, String action, String target, String details) {
    String safeAction = sanitize(action, 64);
    String safeTarget = sanitize(target, 128);
    String safeDetails = sanitize(details, 512);
    String safeActor = sanitize(actorName, 64);
    storage
        .execute(
            connection -> {
              try (PreparedStatement statement =
                  connection.prepareStatement(
                      "INSERT INTO audit_log (id, actor_uuid, actor_name, action, target, "
                          + "details, created_at) VALUES (?, ?, ?, ?, ?, ?, ?)")) {
                statement.setString(1, UUID.randomUUID().toString());
                statement.setString(2, actorId == null ? null : actorId.toString());
                statement.setString(3, safeActor);
                statement.setString(4, safeAction);
                statement.setString(5, safeTarget);
                statement.setString(6, safeDetails);
                statement.setLong(7, System.currentTimeMillis());
                statement.executeUpdate();
              }
            })
        .exceptionally(
            error -> {
              plugin.getLogger().warning("Could not write audit entry: " + error.getMessage());
              return null;
            });
  }

  public CompletableFuture<List<AuditEntry>> page(int page, int pageSize) {
    int safePage = Math.max(1, page);
    int offset = (safePage - 1) * Math.max(1, pageSize);
    return storage.query(
        connection -> {
          try (PreparedStatement statement =
              connection.prepareStatement(
                  "SELECT id, actor_name, action, target, details, created_at FROM audit_log "
                      + "ORDER BY created_at DESC LIMIT ? OFFSET ?")) {
            statement.setInt(1, pageSize);
            statement.setInt(2, offset);
            return readEntries(statement);
          }
        });
  }

  public CompletableFuture<List<AuditEntry>> pageFor(String playerName, int page, int pageSize) {
    int offset = (Math.max(1, page) - 1) * Math.max(1, pageSize);
    return storage.query(
        connection -> {
          try (PreparedStatement statement =
              connection.prepareStatement(
                  "SELECT id, actor_name, action, target, details, created_at FROM audit_log "
                      + "WHERE LOWER(actor_name) = LOWER(?) OR LOWER(target) = LOWER(?) "
                      + "ORDER BY created_at DESC LIMIT ? OFFSET ?")) {
            statement.setString(1, playerName);
            statement.setString(2, playerName);
            statement.setInt(3, pageSize);
            statement.setInt(4, offset);
            return readEntries(statement);
          }
        });
  }

  private List<AuditEntry> readEntries(PreparedStatement statement) throws java.sql.SQLException {
    List<AuditEntry> entries = new ArrayList<>();
    try (ResultSet result = statement.executeQuery()) {
      while (result.next()) {
        entries.add(
            new AuditEntry(
                result.getString("id"),
                result.getString("actor_name"),
                result.getString("action"),
                result.getString("target"),
                result.getString("details"),
                result.getLong("created_at")));
      }
    }
    return entries;
  }

  private String sanitize(String value, int max) {
    if (value == null) {
      return "";
    }
    String cleaned = value.replaceAll("[\\r\\n\\t]", " ").trim();
    return cleaned.length() > max ? cleaned.substring(0, max) : cleaned;
  }
}
