package com.fracturedsmp.modules.auction;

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

/**
 * Auction listings. Listing fee, purchase payment and delivery rows are written in one storage
 * transaction, so a failure never charges a player without either an item or a stored delivery.
 */
public final class AuctionService {
  public record Listing(
      String id,
      UUID sellerUuid,
      String sellerName,
      String itemData,
      String itemName,
      long priceCents,
      long createdAt,
      long expiresAt) {
    public ItemStack item() {
      return ItemSerializer.deserializeOrNull(itemData);
    }
  }

  public record Page(List<Listing> entries, int page, int totalPages) {}

  /** Sort orders for browsing. Default is newest first. */
  public enum Sort {
    NEWEST("created_at DESC"),
    PRICE_HIGH("price_cents DESC, created_at DESC"),
    PRICE_LOW("price_cents ASC, created_at DESC");

    private final String orderBy;

    Sort(String orderBy) {
      this.orderBy = orderBy;
    }

    public String orderBy() {
      return orderBy;
    }

    public Sort next() {
      return switch (this) {
        case NEWEST -> PRICE_HIGH;
        case PRICE_HIGH -> PRICE_LOW;
        case PRICE_LOW -> NEWEST;
      };
    }
  }

  public enum Status {
    SUCCESS,
    OWN_LISTING,
    NOT_FOUND,
    LIMIT_REACHED,
    INSUFFICIENT_FUNDS
  }

  public record ListResult(Status status, String listingId, long price, long fee) {}

  public record CancelResult(Status status, String itemName, UUID mailboxItem) {}

  public record BuyResult(
      Status status,
      Listing listing,
      LedgerService.Change buyerChange,
      LedgerService.Change sellerChange,
      UUID mailboxItem) {}

  private final FracturedSMPPlugin plugin;
  private final StorageProvider storage;

  public AuctionService(FracturedSMPPlugin plugin, StorageProvider storage) {
    this.plugin = plugin;
    this.storage = storage;
  }

  public long minimumPriceCents() {
    return parseMoney("auction.minimum-price", 1L);
  }

  public long maximumPriceCents() {
    return parseMoney("auction.maximum-price", Long.MAX_VALUE);
  }

  public int feeBasisPoints() {
    return Math.max(0, plugin.config().getInt("auction.listing-fee-basis-points", 0));
  }

  public int maxListings() {
    return Math.max(1, plugin.config().getInt("auction.max-listings-per-player", 15));
  }

  private long parseMoney(String path, long fallback) {
    try {
      return com.fracturedsmp.util.Money.parseCents(plugin.config().getString(path, "0.01"));
    } catch (RuntimeException exception) {
      return fallback;
    }
  }

  public CompletableFuture<Page> browseBySeller(
      UUID seller, String status, int page, int pageSize) {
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
                  "SELECT COUNT(*) FROM auction_listings WHERE seller_uuid = ? AND status = ?")) {
            statement.setString(1, seller.toString());
            statement.setString(2, safeStatus);
            try (ResultSet result = statement.executeQuery()) {
              total = result.next() ? result.getInt(1) : 0;
            }
          }
          List<Listing> listings = new ArrayList<>();
          try (PreparedStatement statement =
              connection.prepareStatement(
                  "SELECT id, seller_uuid, seller_name, item_data, item_name, "
                      + "price_cents, created_at, expires_at FROM auction_listings "
                      + "WHERE seller_uuid = ? AND status = ? "
                      + "ORDER BY created_at DESC LIMIT ? OFFSET ?")) {
            statement.setString(1, seller.toString());
            statement.setString(2, safeStatus);
            statement.setInt(3, safeSize);
            statement.setInt(4, offset);
            try (ResultSet result = statement.executeQuery()) {
              while (result.next()) {
                listings.add(read(result));
              }
            }
          }
          int pages = com.fracturedsmp.economy.EconomyMath.pageCount(total, safeSize);
          return new Page(listings, safePage, pages);
        });
  }

  public CompletableFuture<Page> browse(String search, int page, int pageSize) {
    return browse(search, page, pageSize, Sort.NEWEST);
  }

  public CompletableFuture<Page> browse(String search, int page, int pageSize, Sort sort) {
    String orderBy = (sort == null ? Sort.NEWEST : sort).orderBy();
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
    return storage.query(
        connection -> {
          StringBuilder where = new StringBuilder("WHERE status = 'ACTIVE'");
          for (int index = 0; index < tokens.size(); index++) {
            where.append(" AND LOWER(item_name) LIKE ?");
          }
          int total;
          try (PreparedStatement statement =
              connection.prepareStatement("SELECT COUNT(*) FROM auction_listings " + where)) {
            bindFilters(statement, tokens);
            try (ResultSet result = statement.executeQuery()) {
              total = result.next() ? result.getInt(1) : 0;
            }
          }
          List<Listing> listings = new ArrayList<>();
          try (PreparedStatement statement =
              connection.prepareStatement(
                  "SELECT id, seller_uuid, seller_name, item_data, item_name, "
                      + "price_cents, created_at, expires_at FROM auction_listings "
                      + where
                      + " ORDER BY "
                      + orderBy
                      + " LIMIT ? OFFSET ?")) {
            int index = bindFilters(statement, tokens);
            statement.setInt(index++, safeSize);
            statement.setInt(index, offset);
            try (ResultSet result = statement.executeQuery()) {
              while (result.next()) {
                listings.add(read(result));
              }
            }
          }
          int pages = com.fracturedsmp.economy.EconomyMath.pageCount(total, safeSize);
          return new Page(listings, safePage, pages);
        });
  }

  private int bindFilters(PreparedStatement statement, List<String> patterns) throws SQLException {
    int index = 1;
    for (String pattern : patterns) {
      statement.setString(index++, pattern);
    }
    return index;
  }

  public CompletableFuture<Integer> countActive(UUID seller) {
    return storage.query(
        connection -> {
          try (PreparedStatement statement =
              connection.prepareStatement(
                  "SELECT COUNT(*) FROM auction_listings "
                      + "WHERE seller_uuid = ? AND status = 'ACTIVE'")) {
            statement.setString(1, seller.toString());
            try (ResultSet result = statement.executeQuery()) {
              return result.next() ? result.getInt(1) : 0;
            }
          }
        });
  }

  public CompletableFuture<CancelResult> cancel(UUID seller, String listingId) {
    return storage.transaction(
        connection -> {
          String sellerUuid;
          String itemData;
          String itemName;
          String status;
          try (PreparedStatement statement =
              connection.prepareStatement(
                  "SELECT seller_uuid, item_data, item_name, status "
                      + "FROM auction_listings WHERE id = ?")) {
            statement.setString(1, listingId);
            try (ResultSet result = statement.executeQuery()) {
              if (!result.next()) {
                return new CancelResult(Status.NOT_FOUND, null, null);
              }
              sellerUuid = result.getString("seller_uuid");
              itemData = result.getString("item_data");
              itemName = result.getString("item_name");
              status = result.getString("status");
            }
          }
          if (!seller.toString().equals(sellerUuid) || !"ACTIVE".equals(status)) {
            return new CancelResult(Status.NOT_FOUND, null, null);
          }
          ItemStack item = ItemSerializer.deserializeOrNull(itemData);
          if (item == null) {
            throw new SQLException("Stored listing item could not be deserialized");
          }
          try (PreparedStatement statement =
              connection.prepareStatement(
                  "UPDATE auction_listings SET status = 'CANCELLED' "
                      + "WHERE id = ? AND seller_uuid = ? AND status = 'ACTIVE'")) {
            statement.setString(1, listingId);
            statement.setString(2, seller.toString());
            if (statement.executeUpdate() != 1) {
              return new CancelResult(Status.NOT_FOUND, null, null);
            }
          }
          UUID mailbox =
              plugin
                  .mailbox()
                  .addInTransaction(
                      connection, seller, item, "auction", "Listing cancelled: " + itemName);
          return new CancelResult(Status.SUCCESS, itemName, mailbox);
        });
  }

  public CompletableFuture<ListResult> create(
      UUID seller, String sellerName, ItemStack item, long priceCents, int durationHours) {
    String encoded;
    String itemName;
    try {
      encoded = ItemSerializer.serialize(item);
      itemName = com.fracturedsmp.core.ui.GuiItems.plainItemName(item);
    } catch (RuntimeException exception) {
      return CompletableFuture.failedFuture(exception);
    }
    long fee = com.fracturedsmp.economy.EconomyMath.fee(priceCents, feeBasisPoints(), 0L);
    long now = System.currentTimeMillis();
    long expiresAt = AuctionPolicy.expiresAt(now, durationHours);
    String id = UUID.randomUUID().toString();
    UUID correlation = UUID.randomUUID();
    return storage
        .transaction(
            connection -> {
              int active;
              try (PreparedStatement statement =
                  connection.prepareStatement(
                      "SELECT COUNT(*) FROM auction_listings "
                          + "WHERE seller_uuid = ? AND status = 'ACTIVE'")) {
                statement.setString(1, seller.toString());
                try (ResultSet result = statement.executeQuery()) {
                  active = result.next() ? result.getInt(1) : 0;
                }
              }
              if (active >= maxListings()) {
                return new Object[] {
                  new ListResult(Status.LIMIT_REACHED, null, priceCents, fee), null
                };
              }
              LedgerService.Change feeChange = null;
              if (fee > 0) {
                Optional<LedgerService.Change> debit =
                    plugin
                        .ledger()
                        .debit(
                            connection,
                            LedgerService.Currency.MONEY,
                            seller,
                            fee,
                            "auction_fee",
                            correlation,
                            null,
                            "Listing fee for " + itemName);
                if (debit.isEmpty()) {
                  return new Object[] {
                    new ListResult(Status.INSUFFICIENT_FUNDS, null, priceCents, fee), null
                  };
                }
                feeChange = debit.get();
              }
              try (PreparedStatement statement =
                  connection.prepareStatement(
                      "INSERT INTO auction_listings (id, seller_uuid, seller_name, item_data, "
                          + "item_name, category, price_cents, status, created_at, expires_at) "
                          + "VALUES (?, ?, ?, ?, ?, ?, ?, 'ACTIVE', ?, ?)")) {
                statement.setString(1, id);
                statement.setString(2, seller.toString());
                statement.setString(3, sellerName);
                statement.setString(4, encoded);
                statement.setString(5, itemName);
                statement.setString(6, item.getType().name());
                statement.setLong(7, priceCents);
                statement.setLong(8, now);
                statement.setLong(9, expiresAt);
                statement.executeUpdate();
              }
              return new Object[] {new ListResult(Status.SUCCESS, id, priceCents, fee), feeChange};
            })
        .thenApply(
            result -> {
              ListResult outcome = (ListResult) result[0];
              if (result[1] instanceof LedgerService.Change change) {
                plugin.economy().applyChange(LedgerService.Currency.MONEY, change);
                plugin
                    .economy()
                    .publishChange(
                        LedgerService.Currency.MONEY, change, "auction_fee", seller, null, false);
              }
              return outcome;
            });
  }

  public CompletableFuture<BuyResult> buy(UUID buyer, String buyerName, String listingId) {
    UUID correlation = UUID.randomUUID();
    return storage
        .transaction(
            connection -> {
              Listing listing = findListing(connection, listingId);
              if (listing == null) {
                return new BuyResult(Status.NOT_FOUND, null, null, null, null);
              }
              if (listing.expiresAt() <= System.currentTimeMillis()) {
                // Expire atomically and return the item to the seller in the same transaction.
                ItemStack expiredItem = listing.item();
                if (expiredItem == null) {
                  throw new SQLException("Stored listing item could not be deserialized");
                }
                int updated;
                try (PreparedStatement statement =
                    connection.prepareStatement(
                        "UPDATE auction_listings SET status = 'EXPIRED' "
                            + "WHERE id = ? AND status = 'ACTIVE'")) {
                  statement.setString(1, listingId);
                  updated = statement.executeUpdate();
                }
                if (updated == 1) {
                  plugin
                      .mailbox()
                      .addInTransaction(
                          connection,
                          listing.sellerUuid(),
                          expiredItem,
                          "auction_expired",
                          "Expired listing: " + listing.itemName());
                }
                return new BuyResult(Status.NOT_FOUND, null, null, null, null);
              }
              if (listing.sellerUuid().equals(buyer)) {
                return new BuyResult(Status.OWN_LISTING, listing, null, null, null);
              }
              Optional<LedgerService.Change> debit =
                  plugin
                      .ledger()
                      .debit(
                          connection,
                          LedgerService.Currency.MONEY,
                          buyer,
                          listing.priceCents(),
                          "auction_buy",
                          correlation,
                          listing.sellerUuid(),
                          "Bought " + listing.itemName());
              if (debit.isEmpty()) {
                return new BuyResult(Status.INSUFFICIENT_FUNDS, listing, null, null, null);
              }
              LedgerService.Change credit =
                  plugin
                      .ledger()
                      .credit(
                          connection,
                          LedgerService.Currency.MONEY,
                          listing.sellerUuid(),
                          listing.priceCents(),
                          "auction_sale",
                          correlation,
                          buyer,
                          "Sold " + listing.itemName());
              try (PreparedStatement statement =
                  connection.prepareStatement(
                      "UPDATE auction_listings SET status = 'SOLD', buyer_uuid = ?, "
                          + "buyer_name = ?, sold_at = ? WHERE id = ? AND status = 'ACTIVE'")) {
                statement.setString(1, buyer.toString());
                statement.setString(2, buyerName);
                statement.setLong(3, System.currentTimeMillis());
                statement.setString(4, listingId);
                if (statement.executeUpdate() != 1) {
                  throw new SQLException("Listing was sold during checkout");
                }
              }
              ItemStack item = listing.item();
              if (item == null) {
                throw new SQLException("Stored listing item could not be deserialized");
              }
              UUID mailbox =
                  plugin
                      .mailbox()
                      .addInTransaction(
                          connection,
                          buyer,
                          item,
                          "auction",
                          "Auction purchase: " + listing.itemName());
              return new BuyResult(Status.SUCCESS, listing, debit.get(), credit, mailbox);
            })
        .thenApply(
            result -> {
              if (result.buyerChange() != null) {
                plugin.economy().applyChange(LedgerService.Currency.MONEY, result.buyerChange());
                plugin
                    .economy()
                    .publishChange(
                        LedgerService.Currency.MONEY,
                        result.buyerChange(),
                        "auction_buy",
                        buyer,
                        result.listing() == null ? null : result.listing().sellerUuid(),
                        false);
              }
              if (result.sellerChange() != null) {
                plugin.economy().applyChange(LedgerService.Currency.MONEY, result.sellerChange());
                plugin
                    .economy()
                    .publishChange(
                        LedgerService.Currency.MONEY,
                        result.sellerChange(),
                        "auction_sale",
                        buyer,
                        result.sellerChange().account(),
                        true);
              }
              return result;
            });
  }

  private Listing findListing(java.sql.Connection connection, String id) throws SQLException {
    try (PreparedStatement statement =
        connection.prepareStatement(
            "SELECT id, seller_uuid, seller_name, item_data, item_name, price_cents, "
                + "created_at, expires_at FROM auction_listings WHERE id = ? AND status = 'ACTIVE'")) {
      statement.setString(1, id);
      try (ResultSet result = statement.executeQuery()) {
        return result.next() ? read(result) : null;
      }
    }
  }

  /** Marks expired listings and stores their items back in the seller's mailbox. */
  public CompletableFuture<Integer> expireDue() {
    long now = System.currentTimeMillis();
    return storage.transaction(
        connection -> {
          List<String> ids = new ArrayList<>();
          try (PreparedStatement statement =
              connection.prepareStatement(
                  "SELECT id FROM auction_listings "
                      + "WHERE status = 'ACTIVE' AND expires_at <= ? LIMIT 100")) {
            statement.setLong(1, now);
            try (ResultSet result = statement.executeQuery()) {
              while (result.next()) {
                ids.add(result.getString(1));
              }
            }
          }
          int expired = 0;
          for (String id : ids) {
            Listing listing = findListing(connection, id);
            if (listing == null) {
              continue;
            }
            ItemStack item = listing.item();
            if (item == null) {
              continue;
            }
            int updated;
            try (PreparedStatement statement =
                connection.prepareStatement(
                    "UPDATE auction_listings SET status = 'EXPIRED' "
                        + "WHERE id = ? AND status = 'ACTIVE'")) {
              statement.setString(1, id);
              updated = statement.executeUpdate();
            }
            if (updated != 1) {
              continue;
            }
            UUID sellerId = listing.sellerUuid();
            String itemName = listing.itemName();
            plugin
                .mailbox()
                .addInTransaction(
                    connection, sellerId, item, "auction_expired", "Expired listing: " + itemName);
            expired++;
            plugin
                .scheduler()
                .sync(
                    () -> {
                      org.bukkit.entity.Player seller = org.bukkit.Bukkit.getPlayer(sellerId);
                      if (seller != null) {
                        plugin.messages().send(seller, "auction.expired", "item", itemName);
                        plugin.mailbox().notifyPending(seller);
                      }
                    });
          }
          return expired;
        });
  }

  private Listing read(ResultSet result) throws SQLException {
    return new Listing(
        result.getString("id"),
        UUID.fromString(result.getString("seller_uuid")),
        result.getString("seller_name"),
        result.getString("item_data"),
        result.getString("item_name"),
        result.getLong("price_cents"),
        result.getLong("created_at"),
        result.getLong("expires_at"));
  }
}
