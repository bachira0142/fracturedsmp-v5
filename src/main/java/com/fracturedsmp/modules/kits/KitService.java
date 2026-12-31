package com.fracturedsmp.modules.kits;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.storage.LedgerService;
import com.fracturedsmp.storage.StorageProvider;
import com.fracturedsmp.storage.StorageType;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/** Kit cooldowns, one-time flags and payment, with mailbox-backed delivery in the same txn. */
public final class KitService {
  public record Usage(long lastUsed, int uses) {}

  public enum Status {
    SUCCESS,
    NOT_FOUND,
    COOLDOWN,
    ONE_TIME,
    NO_PERMISSION,
    INSUFFICIENT_FUNDS,
    PLAYTIME
  }

  public record ClaimResult(
      Status status,
      Kit kit,
      long remainingMillis,
      List<UUID> deliveries,
      LedgerService.Change charge) {}

  private final FracturedSMPPlugin plugin;
  private final StorageProvider storage;
  private final KitCatalog catalog;

  public KitService(FracturedSMPPlugin plugin, StorageProvider storage, KitCatalog catalog) {
    this.plugin = plugin;
    this.storage = storage;
    this.catalog = catalog;
  }

  public CompletableFuture<Map<String, Usage>> usage(UUID owner) {
    return storage.query(
        connection -> {
          Map<String, Usage> usages = new HashMap<>();
          try (PreparedStatement statement =
              connection.prepareStatement(
                  "SELECT kit, last_used, uses FROM kit_usage WHERE player_uuid = ?")) {
            statement.setString(1, owner.toString());
            try (ResultSet result = statement.executeQuery()) {
              while (result.next()) {
                usages.put(
                    result.getString("kit"),
                    new Usage(result.getLong("last_used"), result.getInt("uses")));
              }
            }
          }
          return usages;
        });
  }

  /** Anti-alt gate: new accounts must play a while before claiming kits. */
  private boolean belowPlaytime(Player player) {
    if (!plugin.config().getBoolean("economy.anti-alt.enabled", true)
        || plugin.permissions().isStaff(player)) {
      return false;
    }
    int minutes = Math.max(0, plugin.config().getInt("economy.anti-alt.min-playtime-minutes", 10));
    if (minutes <= 0) {
      return false;
    }
    long playedSeconds =
        plugin
            .playerService()
            .get(player.getUniqueId())
            .map(data -> data.playtimeSeconds())
            .orElse(0L);
    return playedSeconds < minutes * 60L;
  }

  public CompletableFuture<ClaimResult> claim(Player player, String kitId) {
    Kit kit = catalog.find(kitId);
    if (kit == null) {
      return CompletableFuture.completedFuture(
          new ClaimResult(Status.NOT_FOUND, null, 0, List.of(), null));
    }
    if (!plugin.permissions().has(player, kit.permission())) {
      return CompletableFuture.completedFuture(
          new ClaimResult(Status.NO_PERMISSION, kit, 0, List.of(), null));
    }
    if (belowPlaytime(player)) {
      return CompletableFuture.completedFuture(
          new ClaimResult(Status.PLAYTIME, kit, 0, List.of(), null));
    }
    long now = System.currentTimeMillis();
    UUID correlation = UUID.randomUUID();
    return storage.transaction(
        connection -> {
          Usage usage = lockUsage(connection, player.getUniqueId(), kit.id());
          if (kit.oneTime() && usage != null && usage.uses() > 0) {
            return new ClaimResult(Status.ONE_TIME, kit, 0, List.of(), null);
          }
          if (usage != null && kit.cooldownMillis() > 0) {
            long availableAt = usage.lastUsed() + kit.cooldownMillis();
            if (availableAt > now) {
              return new ClaimResult(Status.COOLDOWN, kit, availableAt - now, List.of(), null);
            }
          }
          LedgerService.Change charge = null;
          if (kit.costCents() > 0) {
            Optional<LedgerService.Change> debit =
                plugin
                    .ledger()
                    .debit(
                        connection,
                        LedgerService.Currency.MONEY,
                        player.getUniqueId(),
                        kit.costCents(),
                        "kit",
                        correlation,
                        null,
                        "Kit " + kit.id());
            if (debit.isEmpty()) {
              return new ClaimResult(Status.INSUFFICIENT_FUNDS, kit, 0, List.of(), null);
            }
            charge = debit.get();
          }
          List<UUID> ids = new ArrayList<>();
          for (ItemStack item : kit.clonedItems()) {
            ids.add(
                plugin
                    .mailbox()
                    .addInTransaction(
                        connection, player.getUniqueId(), item, "kit", "Kit " + kit.id()));
          }
          int updated;
          try (PreparedStatement statement =
              connection.prepareStatement(
                  "UPDATE kit_usage SET last_used = ?, uses = uses + 1 "
                      + "WHERE player_uuid = ? AND kit = ?")) {
            statement.setLong(1, now);
            statement.setString(2, player.getUniqueId().toString());
            statement.setString(3, kit.id());
            updated = statement.executeUpdate();
          }
          if (updated != 1) {
            throw new SQLException("Could not update kit usage for " + kit.id());
          }
          return new ClaimResult(Status.SUCCESS, kit, 0, List.copyOf(ids), charge);
        });
  }

  public void deliver(Player player, ClaimResult result) {
    if (result.charge() != null) {
      plugin.economy().applyChange(LedgerService.Currency.MONEY, result.charge());
      plugin
          .economy()
          .publishChange(
              LedgerService.Currency.MONEY,
              result.charge(),
              "kit",
              player.getUniqueId(),
              null,
              false);
    }
    for (UUID id : result.deliveries()) {
      plugin.mailbox().claimAndDeliver(player, id);
    }
  }

  private Usage lockUsage(java.sql.Connection connection, UUID owner, String kit)
      throws SQLException {
    boolean mysql = storage.type() == StorageType.MYSQL;
    String ensureSql =
        mysql
            ? "INSERT IGNORE INTO kit_usage (player_uuid, kit, last_used, uses) "
                + "VALUES (?, ?, 0, 0)"
            : "INSERT OR IGNORE INTO kit_usage (player_uuid, kit, last_used, uses) "
                + "VALUES (?, ?, 0, 0)";
    try (PreparedStatement statement = connection.prepareStatement(ensureSql)) {
      statement.setString(1, owner.toString());
      statement.setString(2, kit);
      statement.executeUpdate();
    }
    String selectSql =
        "SELECT last_used, uses FROM kit_usage WHERE player_uuid = ? AND kit = ?"
            + (mysql ? " FOR UPDATE" : "");
    try (PreparedStatement statement = connection.prepareStatement(selectSql)) {
      statement.setString(1, owner.toString());
      statement.setString(2, kit);
      try (ResultSet result = statement.executeQuery()) {
        return result.next() ? new Usage(result.getLong("last_used"), result.getInt("uses")) : null;
      }
    }
  }

  public KitCatalog catalog() {
    return catalog;
  }
}
