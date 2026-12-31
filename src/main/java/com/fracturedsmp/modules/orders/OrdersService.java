package com.fracturedsmp.modules.orders;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.storage.LedgerService;
import com.fracturedsmp.storage.StorageProvider;
import com.fracturedsmp.util.ItemSerializer;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.bukkit.inventory.ItemStack;

/** Escrowed buy orders: the buyer's money and the seller's items move atomically. */
public final class OrdersService {
  public record Order(
      String id,
      UUID ownerUuid,
      String ownerName,
      String itemData,
      String itemName,
      int amount,
      int filled,
      long pricePerUnitCents,
      long escrowCents,
      long createdAt,
      long expiresAt) {
    public int remaining() {
      return Math.max(0, amount - filled);
    }

    public ItemStack item() {
      return ItemSerializer.deserializeOrNull(itemData);
    }
  }

  public record Page(List<Order> entries, int page, int totalPages) {}

  public enum Status {
    SUCCESS,
    NOT_FOUND,
    OWN_ORDER,
    LIMIT_REACHED,
    INSUFFICIENT_FUNDS,
    INVALID
  }

  public record CreateResult(
      Status status, String orderId, long escrow, LedgerService.Change change) {}

  public record FillResult(
      Status status, Order order, int units, LedgerService.Change credit, List<UUID> deliveries) {}

  public record CancelResult(
      Status status, Order order, long refund, LedgerService.Change change) {}

  private final FracturedSMPPlugin plugin;
  private final StorageProvider storage;

  public OrdersService(FracturedSMPPlugin plugin, StorageProvider storage) {
    this.plugin = plugin;
    this.storage = storage;
  }

  public int maxOrders() {
    return Math.max(1, plugin.config().getInt("orders.max-orders-per-player", 10));
  }

  public CompletableFuture<Page> browse(String search, int page, int pageSize) {
    int safePage = Math.max(1, page);
    int safeSize = Math.max(1, Math.min(45, pageSize));
    int offset = (safePage - 1) * safeSize;
    List<String> tokens = new ArrayList<>();
    if (search != null) {
      for (String token : search.trim().toLowerCase(Locale.ROOT).split("\\s+")) {
        if (!token.isBlank() && tokens.size() < 5) {
          tokens.add("%" + token + "%");
        }
      }
    }
    long now = System.currentTimeMillis();
    return storage.query(
        connection -> {
          StringBuilder where = new StringBuilder("WHERE status = 'ACTIVE' AND expires_at > ?");
          for (int index = 0; index < tokens.size(); index++) {
            where.append(" AND LOWER(item_name) LIKE ?");
          }
          int total;
          try (PreparedStatement statement =
              connection.prepareStatement("SELECT COUNT(*) FROM orders " + where)) {
            int idx = 1;
            statement.setLong(idx++, now);
            for (String token : tokens) {
              statement.setString(idx++, token);
            }
            try (ResultSet result = statement.executeQuery()) {
              total = result.next() ? result.getInt(1) : 0;
            }
          }
          List<Order> orders = new ArrayList<>();
          try (PreparedStatement statement =
              connection.prepareStatement(
                  "SELECT id, owner_uuid, owner_name, item_data, item_name, amount, filled, "
                      + "price_per_unit_cents, escrow_cents, created_at, expires_at FROM orders "
                      + where
                      + " ORDER BY created_at DESC LIMIT ? OFFSET ?")) {
            int idx = 1;
            statement.setLong(idx++, now);
            for (String token : tokens) {
              statement.setString(idx++, token);
            }
            statement.setInt(idx++, safeSize);
            statement.setInt(idx, offset);
            try (ResultSet result = statement.executeQuery()) {
              while (result.next()) {
                orders.add(read(result));
              }
            }
          }
          return new Page(
              orders, safePage, com.fracturedsmp.economy.EconomyMath.pageCount(total, safeSize));
        });
  }

  public CompletableFuture<Page> browseByOwner(UUID owner, String status, int page, int pageSize) {
    int safePage = Math.max(1, page);
    int safeSize = Math.max(1, Math.min(45, pageSize));
    int offset = (safePage - 1) * safeSize;
    String safeStatus =
        (status == null || status.isBlank()) ? "ACTIVE" : status.toUpperCase(Locale.ROOT);
    return storage.query(
        connection -> {
          int total;
          try (PreparedStatement statement =
              connection.prepareStatement(
                  "SELECT COUNT(*) FROM orders WHERE owner_uuid = ? AND status = ?")) {
            statement.setString(1, owner.toString());
            statement.setString(2, safeStatus);
            try (ResultSet result = statement.executeQuery()) {
              total = result.next() ? result.getInt(1) : 0;
            }
          }
          List<Order> orders = new ArrayList<>();
          try (PreparedStatement statement =
              connection.prepareStatement(
                  "SELECT id, owner_uuid, owner_name, item_data, item_name, amount, filled, "
                      + "price_per_unit_cents, escrow_cents, created_at, expires_at FROM orders "
                      + "WHERE owner_uuid = ? AND status = ? "
                      + "ORDER BY created_at DESC LIMIT ? OFFSET ?")) {
            statement.setString(1, owner.toString());
            statement.setString(2, safeStatus);
            statement.setInt(3, safeSize);
            statement.setInt(4, offset);
            try (ResultSet result = statement.executeQuery()) {
              while (result.next()) {
                orders.add(read(result));
              }
            }
          }
          return new Page(
              orders, safePage, com.fracturedsmp.economy.EconomyMath.pageCount(total, safeSize));
        });
  }

  public CompletableFuture<CreateResult> create(
      UUID owner,
      String ownerName,
      ItemStack item,
      int amount,
      long pricePerUnitCents,
      int durationHours) {
    if (amount <= 0 || pricePerUnitCents <= 0) {
      return CompletableFuture.completedFuture(new CreateResult(Status.INVALID, null, 0, null));
    }
    long escrow;
    try {
      escrow = Math.multiplyExact((long) amount, pricePerUnitCents);
    } catch (ArithmeticException exception) {
      return CompletableFuture.completedFuture(new CreateResult(Status.INVALID, null, 0, null));
    }
    long now = System.currentTimeMillis();
    long expiresAt = now + Math.max(1, durationHours) * 3_600_000L;
    String id = UUID.randomUUID().toString();
    String encoded;
    String itemName;
    try {
      encoded = ItemSerializer.serialize(item);
      itemName = com.fracturedsmp.core.ui.GuiItems.plainItemName(item);
    } catch (RuntimeException exception) {
      return CompletableFuture.failedFuture(exception);
    }
    UUID correlation = UUID.randomUUID();
    return storage.transaction(
        connection -> {
          int active;
          try (PreparedStatement statement =
              connection.prepareStatement(
                  "SELECT COUNT(*) FROM orders WHERE owner_uuid = ? AND status = 'ACTIVE'")) {
            statement.setString(1, owner.toString());
            try (ResultSet result = statement.executeQuery()) {
              active = result.next() ? result.getInt(1) : 0;
            }
          }
          if (active >= maxOrders()) {
            return new CreateResult(Status.LIMIT_REACHED, null, escrow, null);
          }
          long balance = plugin.ledger().balance(connection, LedgerService.Currency.MONEY, owner);
          if (balance < escrow) {
            return new CreateResult(Status.INSUFFICIENT_FUNDS, null, escrow, null);
          }
          Optional<LedgerService.Change> debit =
              plugin
                  .ledger()
                  .debit(
                      connection,
                      LedgerService.Currency.MONEY,
                      owner,
                      escrow,
                      "order_escrow",
                      correlation,
                      null,
                      "Escrow for " + itemName);
          if (debit.isEmpty()) {
            throw new SQLException("Order escrow debit failed after balance check");
          }
          try (PreparedStatement statement =
              connection.prepareStatement(
                  "INSERT INTO orders (id, owner_uuid, owner_name, item_data, item_name, "
                      + "amount, filled, price_per_unit_cents, escrow_cents, status, "
                      + "created_at, expires_at) VALUES (?, ?, ?, ?, ?, ?, 0, ?, ?, "
                      + "'ACTIVE', ?, ?)")) {
            statement.setString(1, id);
            statement.setString(2, owner.toString());
            statement.setString(3, ownerName);
            statement.setString(4, encoded);
            statement.setString(5, itemName);
            statement.setInt(6, amount);
            statement.setLong(7, pricePerUnitCents);
            statement.setLong(8, escrow);
            statement.setLong(9, now);
            statement.setLong(10, expiresAt);
            statement.executeUpdate();
          }
          return new CreateResult(Status.SUCCESS, id, escrow, debit.get());
        });
  }

  public CompletableFuture<FillResult> fill(UUID seller, String orderId, int requestedUnits) {
    UUID correlation = UUID.randomUUID();
    return storage
        .transaction(
            connection -> {
              Order order = findActiveOrder(connection, orderId);
              if (order == null || order.expiresAt() <= System.currentTimeMillis()) {
                return new FillResult(Status.NOT_FOUND, null, 0, null, List.of());
              }
              if (order.ownerUuid().equals(seller)) {
                return new FillResult(Status.OWN_ORDER, order, 0, null, List.of());
              }
              int units = Math.min(Math.max(1, requestedUnits), order.remaining());
              if (units <= 0) {
                return new FillResult(Status.NOT_FOUND, order, 0, null, List.of());
              }
              ItemStack item = order.item();
              if (item == null) {
                throw new SQLException("Stored order item could not be deserialized");
              }
              long gross;
              try {
                gross = Math.multiplyExact((long) units, order.pricePerUnitCents());
              } catch (ArithmeticException overflow) {
                return new FillResult(Status.INVALID, order, 0, null, List.of());
              }
              if (gross <= 0 || gross > order.escrowCents()) {
                return new FillResult(Status.INVALID, order, 0, null, List.of());
              }
              LedgerService.Change credit =
                  plugin
                      .ledger()
                      .credit(
                          connection,
                          LedgerService.Currency.MONEY,
                          seller,
                          gross,
                          "order_fill",
                          correlation,
                          order.ownerUuid(),
                          "Filled order " + order.itemName());
              int filled = order.filled() + units;
              String status = filled >= order.amount() ? "COMPLETED" : "ACTIVE";
              long remainingEscrow = Math.max(0, order.escrowCents() - gross);
              try (PreparedStatement statement =
                  connection.prepareStatement(
                      "UPDATE orders SET filled = ?, escrow_cents = ?, status = ? "
                          + "WHERE id = ? AND status = 'ACTIVE' AND filled = ?")) {
                statement.setInt(1, filled);
                statement.setLong(2, remainingEscrow);
                statement.setString(3, status);
                statement.setString(4, order.id());
                statement.setInt(5, order.filled());
                if (statement.executeUpdate() != 1) {
                  throw new SQLException("Order changed during fill");
                }
              }
              List<UUID> deliveries = new ArrayList<>();
              int remaining = units;
              int max = Math.max(1, item.getMaxStackSize());
              while (remaining > 0) {
                int stackAmount = Math.min(max, remaining);
                ItemStack delivery = item.clone();
                delivery.setAmount(stackAmount);
                deliveries.add(
                    plugin
                        .mailbox()
                        .addInTransaction(
                            connection,
                            order.ownerUuid(),
                            delivery,
                            "order",
                            "Order fill: " + order.itemName()));
                remaining -= stackAmount;
              }
              Order updated =
                  new Order(
                      order.id(),
                      order.ownerUuid(),
                      order.ownerName(),
                      order.itemData(),
                      order.itemName(),
                      order.amount(),
                      filled,
                      order.pricePerUnitCents(),
                      remainingEscrow,
                      order.createdAt(),
                      order.expiresAt());
              return new FillResult(
                  Status.SUCCESS, updated, units, credit, List.copyOf(deliveries));
            })
        .thenApply(
            result -> {
              if (result.credit() != null) {
                plugin.economy().applyChange(LedgerService.Currency.MONEY, result.credit());
                plugin
                    .economy()
                    .publishChange(
                        LedgerService.Currency.MONEY,
                        result.credit(),
                        "order_fill",
                        seller,
                        result.order() == null ? null : result.order().ownerUuid(),
                        true);
              }
              return result;
            });
  }

  public CompletableFuture<CancelResult> cancel(UUID owner, String orderId) {
    UUID correlation = UUID.randomUUID();
    return storage.transaction(
        connection -> {
          Order order = findActiveOrder(connection, orderId);
          if (order == null || !order.ownerUuid().equals(owner)) {
            return new CancelResult(Status.NOT_FOUND, order, 0, null);
          }
          try (PreparedStatement statement =
              connection.prepareStatement(
                  "UPDATE orders SET status = 'CANCELLED', escrow_cents = 0 "
                      + "WHERE id = ? AND owner_uuid = ? AND status = 'ACTIVE'")) {
            statement.setString(1, order.id());
            statement.setString(2, owner.toString());
            if (statement.executeUpdate() != 1) {
              return new CancelResult(Status.NOT_FOUND, order, 0, null);
            }
          }
          long refund = order.escrowCents();
          LedgerService.Change change = null;
          if (refund > 0) {
            change =
                plugin
                    .ledger()
                    .credit(
                        connection,
                        LedgerService.Currency.MONEY,
                        owner,
                        refund,
                        "order_refund",
                        correlation,
                        null,
                        "Cancelled order " + order.itemName());
          }
          return new CancelResult(Status.SUCCESS, order, refund, change);
        });
  }

  public CompletableFuture<Integer> expireDue() {
    record ExpiryNotice(UUID owner, String itemName, long refund) {}

    record ExpirySweep(
        int expired, List<LedgerService.Change> changes, List<ExpiryNotice> notices) {}

    long now = System.currentTimeMillis();
    return storage
        .transaction(
            connection -> {
              List<Order> due = new ArrayList<>();
              try (PreparedStatement statement =
                  connection.prepareStatement(
                      "SELECT id, owner_uuid, owner_name, item_data, item_name, amount, filled, "
                          + "price_per_unit_cents, escrow_cents, created_at, expires_at "
                          + "FROM orders WHERE status = 'ACTIVE' AND expires_at <= ? LIMIT 100")) {
                statement.setLong(1, now);
                try (ResultSet result = statement.executeQuery()) {
                  while (result.next()) {
                    due.add(read(result));
                  }
                }
              }
              int expired = 0;
              List<LedgerService.Change> changes = new ArrayList<>();
              List<ExpiryNotice> notices = new ArrayList<>();
              for (Order order : due) {
                int updated;
                try (PreparedStatement statement =
                    connection.prepareStatement(
                        "UPDATE orders SET status = 'EXPIRED', escrow_cents = 0 "
                            + "WHERE id = ? AND status = 'ACTIVE'")) {
                  statement.setString(1, order.id());
                  updated = statement.executeUpdate();
                }
                if (updated != 1) {
                  continue;
                }
                if (order.escrowCents() > 0) {
                  changes.add(
                      plugin
                          .ledger()
                          .credit(
                              connection,
                              LedgerService.Currency.MONEY,
                              order.ownerUuid(),
                              order.escrowCents(),
                              "order_refund",
                              UUID.randomUUID(),
                              null,
                              "Expired order " + order.itemName()));
                }
                expired++;
                notices.add(
                    new ExpiryNotice(order.ownerUuid(), order.itemName(), order.escrowCents()));
              }
              return new ExpirySweep(expired, changes, notices);
            })
        .thenApply(
            sweep -> {
              for (LedgerService.Change change : sweep.changes()) {
                plugin.economy().applyChange(LedgerService.Currency.MONEY, change);
                plugin
                    .economy()
                    .publishChange(
                        LedgerService.Currency.MONEY,
                        change,
                        "order_refund",
                        change.account(),
                        null,
                        true);
              }
              if (!sweep.notices().isEmpty()) {
                plugin
                    .scheduler()
                    .sync(
                        () -> {
                          for (ExpiryNotice notice : sweep.notices()) {
                            org.bukkit.entity.Player owner =
                                org.bukkit.Bukkit.getPlayer(notice.owner());
                            if (owner != null) {
                              plugin
                                  .messages()
                                  .send(
                                      owner,
                                      "orders.expired",
                                      "item",
                                      notice.itemName(),
                                      "refund",
                                      plugin.config().formatMoney(notice.refund()));
                            }
                          }
                        });
              }
              return sweep.expired();
            });
  }

  private Order findActiveOrder(java.sql.Connection connection, String id) throws SQLException {
    try (PreparedStatement statement =
        connection.prepareStatement(
            "SELECT id, owner_uuid, owner_name, item_data, item_name, amount, filled, "
                + "price_per_unit_cents, escrow_cents, created_at, expires_at FROM orders "
                + "WHERE id = ? AND status = 'ACTIVE'")) {
      statement.setString(1, id);
      try (ResultSet result = statement.executeQuery()) {
        return result.next() ? read(result) : null;
      }
    }
  }

  private Order read(ResultSet result) throws SQLException {
    return new Order(
        result.getString("id"),
        UUID.fromString(result.getString("owner_uuid")),
        result.getString("owner_name"),
        result.getString("item_data"),
        result.getString("item_name"),
        result.getInt("amount"),
        result.getInt("filled"),
        result.getLong("price_per_unit_cents"),
        result.getLong("escrow_cents"),
        result.getLong("created_at"),
        result.getLong("expires_at"));
  }
}
