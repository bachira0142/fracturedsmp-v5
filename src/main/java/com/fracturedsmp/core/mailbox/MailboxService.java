package com.fracturedsmp.core.mailbox;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.storage.StorageProvider;
import com.fracturedsmp.util.InventoryUtil;
import com.fracturedsmp.util.ItemSerializer;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/**
 * Durable delivery inbox. Item rows are written inside the same transaction that moves money, so a
 * failed purchase cannot leave an item or a balance behind. Claiming is a conditional delete, which
 * makes duplicate claim clicks harmless.
 */
public final class MailboxService {
  public record StoredItem(UUID id, String itemData, String source, String note, long createdAt) {
    public ItemStack item() {
      return ItemSerializer.deserializeOrNull(itemData);
    }
  }

  public enum ClaimResult {
    SUCCESS,
    NO_SPACE,
    MISSING,
    ERROR
  }

  private final FracturedSMPPlugin plugin;
  private final StorageProvider storage;
  private final Map<UUID, Boolean> claiming = new ConcurrentHashMap<>();

  public MailboxService(FracturedSMPPlugin plugin, StorageProvider storage) {
    this.plugin = plugin;
    this.storage = storage;
  }

  public UUID addInTransaction(
      Connection connection, UUID owner, ItemStack item, String source, String note)
      throws SQLException {
    String encoded = ItemSerializer.serialize(item);
    UUID id = UUID.randomUUID();
    try (PreparedStatement statement =
        connection.prepareStatement(
            "INSERT INTO mailbox_items (id, owner_uuid, item_data, source, note, created_at, claimed) "
                + "VALUES (?, ?, ?, ?, ?, ?, 0)")) {
      statement.setString(1, id.toString());
      statement.setString(2, owner.toString());
      statement.setString(3, encoded);
      statement.setString(4, source);
      statement.setString(5, note);
      statement.setLong(6, System.currentTimeMillis());
      statement.executeUpdate();
    }
    return id;
  }

  public CompletableFuture<UUID> add(UUID owner, ItemStack item, String source, String note) {
    return storage.transaction(
        connection -> addInTransaction(connection, owner, item, source, note));
  }

  public CompletableFuture<List<StoredItem>> list(
      UUID owner, String source, int page, int pageSize) {
    int offset = (Math.max(1, page) - 1) * Math.max(1, pageSize);
    return storage.query(
        connection -> {
          String sql =
              "SELECT id, item_data, source, note, created_at FROM mailbox_items "
                  + "WHERE owner_uuid = ? AND claimed = 0"
                  + (source == null ? "" : " AND source = ?")
                  + " ORDER BY created_at DESC LIMIT ? OFFSET ?";
          try (PreparedStatement statement = connection.prepareStatement(sql)) {
            int index = 1;
            statement.setString(index++, owner.toString());
            if (source != null) {
              statement.setString(index++, source);
            }
            statement.setInt(index++, pageSize);
            statement.setInt(index, offset);
            List<StoredItem> items = new ArrayList<>();
            try (ResultSet result = statement.executeQuery()) {
              while (result.next()) {
                items.add(
                    new StoredItem(
                        UUID.fromString(result.getString("id")),
                        result.getString("item_data"),
                        result.getString("source"),
                        result.getString("note"),
                        result.getLong("created_at")));
              }
            }
            return items;
          }
        });
  }

  public CompletableFuture<Integer> count(UUID owner, String source) {
    return storage.query(
        connection -> {
          String sql =
              "SELECT COUNT(*) FROM mailbox_items WHERE owner_uuid = ? AND claimed = 0"
                  + (source == null ? "" : " AND source = ?");
          try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, owner.toString());
            if (source != null) {
              statement.setString(2, source);
            }
            try (ResultSet result = statement.executeQuery()) {
              return result.next() ? result.getInt(1) : 0;
            }
          }
        });
  }

  private record ClaimRead(String encoded, ClaimResult failure) {}

  public CompletableFuture<ClaimResult> claimAndDeliver(Player player, UUID itemId) {
    UUID owner = player.getUniqueId();
    if (claiming.putIfAbsent(itemId, Boolean.TRUE) != null) {
      return CompletableFuture.completedFuture(ClaimResult.MISSING);
    }
    CompletableFuture<ClaimResult> outcome = new CompletableFuture<>();
    storage
        .transaction(
            connection -> {
              String encoded = null;
              try (PreparedStatement statement =
                  connection.prepareStatement(
                      "SELECT item_data FROM mailbox_items WHERE id = ? AND owner_uuid = ? "
                          + "AND claimed = 0")) {
                statement.setString(1, itemId.toString());
                statement.setString(2, owner.toString());
                try (ResultSet result = statement.executeQuery()) {
                  if (result.next()) {
                    encoded = result.getString("item_data");
                  }
                }
              }
              if (encoded == null) {
                return new ClaimRead(null, ClaimResult.MISSING);
              }
              // Validate the stored payload before claiming the row.
              if (ItemSerializer.deserializeOrNull(encoded) == null) {
                return new ClaimRead(null, ClaimResult.ERROR);
              }
              try (PreparedStatement statement =
                  connection.prepareStatement(
                      "UPDATE mailbox_items SET claimed = 1 WHERE id = ? AND owner_uuid = ? "
                          + "AND claimed = 0")) {
                statement.setString(1, itemId.toString());
                statement.setString(2, owner.toString());
                if (statement.executeUpdate() != 1) {
                  return new ClaimRead(null, ClaimResult.MISSING);
                }
              }
              return new ClaimRead(encoded, ClaimResult.SUCCESS);
            })
        .whenComplete(
            (read, error) -> {
              if (error != null) {
                claiming.remove(itemId);
                plugin.getLogger().warning("Mailbox claim failed: " + error.getMessage());
                outcome.complete(ClaimResult.ERROR);
                return;
              }
              if (read == null || read.failure() != ClaimResult.SUCCESS) {
                claiming.remove(itemId);
                outcome.complete(read == null ? ClaimResult.ERROR : read.failure());
                return;
              }
              ItemStack item = ItemSerializer.deserializeOrNull(read.encoded());
              if (item == null) {
                releaseClaim(itemId, owner);
                claiming.remove(itemId);
                outcome.complete(ClaimResult.ERROR);
                return;
              }
              if (!plugin.isEnabled()) {
                releaseClaim(itemId, owner);
                claiming.remove(itemId);
                outcome.complete(ClaimResult.ERROR);
                return;
              }
              plugin
                  .scheduler()
                  .sync(
                      () -> {
                        try {
                          if (!player.isOnline()) {
                            releaseClaim(itemId, owner);
                            claiming.remove(itemId);
                            outcome.complete(ClaimResult.MISSING);
                            return;
                          }
                          if (!hasSpaceFor(player, item)) {
                            releaseClaim(itemId, owner);
                            plugin.messages().send(player, "mailbox.inventory-full");
                            claiming.remove(itemId);
                            outcome.complete(ClaimResult.NO_SPACE);
                            return;
                          }
                          Map<Integer, ItemStack> leftover = player.getInventory().addItem(item);
                          if (!leftover.isEmpty()) {
                            for (ItemStack remaining : leftover.values()) {
                              enqueue(owner, remaining, "mailbox", "Inventory full during claim");
                            }
                            finalizeClaim(itemId, owner);
                            plugin.messages().send(player, "mailbox.inventory-full");
                            claiming.remove(itemId);
                            outcome.complete(ClaimResult.SUCCESS);
                            return;
                          }
                          finalizeClaim(itemId, owner);
                          plugin.messages().send(player, "mailbox.claimed");
                          plugin
                              .sounds()
                              .play(
                                  player, com.fracturedsmp.core.config.SoundProfile.Event.SUCCESS);
                          claiming.remove(itemId);
                          outcome.complete(ClaimResult.SUCCESS);
                        } catch (RuntimeException exception) {
                          plugin
                              .getLogger()
                              .warning("Mailbox delivery failed: " + exception.getMessage());
                          releaseClaim(itemId, owner);
                          claiming.remove(itemId);
                          outcome.complete(ClaimResult.ERROR);
                        }
                      });
            });
    return outcome;
  }

  private void finalizeClaim(UUID itemId, UUID owner) {
    storage
        .execute(
            connection -> {
              try (PreparedStatement statement =
                  connection.prepareStatement(
                      "DELETE FROM mailbox_items WHERE id = ? AND owner_uuid = ? AND claimed = 1")) {
                statement.setString(1, itemId.toString());
                statement.setString(2, owner.toString());
                statement.executeUpdate();
              }
            })
        .exceptionally(
            error -> {
              plugin
                  .getLogger()
                  .severe("Could not finalize mailbox claim " + itemId + ": " + error.getMessage());
              return null;
            });
  }

  private void releaseClaim(UUID itemId, UUID owner) {
    storage
        .execute(
            connection -> {
              try (PreparedStatement statement =
                  connection.prepareStatement(
                      "UPDATE mailbox_items SET claimed = 0 WHERE id = ? AND owner_uuid = ? "
                          + "AND claimed = 1")) {
                statement.setString(1, itemId.toString());
                statement.setString(2, owner.toString());
                statement.executeUpdate();
              }
            })
        .exceptionally(
            error -> {
              plugin
                  .getLogger()
                  .severe("Could not release mailbox claim " + itemId + ": " + error.getMessage());
              return null;
            });
  }

  /** Delivers directly when possible, otherwise stores the remainder without losing it. */
  public void deliverOrMail(Player player, ItemStack item, String source, String note) {
    if (!player.isOnline()) {
      add(player.getUniqueId(), item, source, note);
      return;
    }
    Map<Integer, ItemStack> leftover = player.getInventory().addItem(item);
    if (leftover.isEmpty()) {
      return;
    }
    for (ItemStack remaining : leftover.values()) {
      add(player.getUniqueId(), remaining, source, note);
    }
    plugin.messages().send(player, "mailbox.inventory-full");
  }

  public void enqueue(UUID owner, ItemStack item, String source, String note) {
    add(owner, item, source, note)
        .exceptionally(
            error -> {
              plugin.getLogger().severe("Could not store mailbox item: " + error.getMessage());
              return null;
            });
  }

  public void notifyPending(Player player) {
    count(player.getUniqueId(), null)
        .thenAccept(
            count -> {
              if (count > 0) {
                plugin
                    .scheduler()
                    .sync(() -> plugin.messages().send(player, "mailbox.pending", "count", count));
              }
            });
  }

  public boolean hasSpaceFor(Player player, ItemStack item) {
    return InventoryUtil.hasSpace(player.getInventory(), item);
  }

  public Optional<StoredItem> deserialize(
      UUID id, String itemData, String source, String note, long createdAt) {
    if (ItemSerializer.deserializeOrNull(itemData) == null) {
      return Optional.empty();
    }
    return Optional.of(new StoredItem(id, itemData, source, note, createdAt));
  }
}
