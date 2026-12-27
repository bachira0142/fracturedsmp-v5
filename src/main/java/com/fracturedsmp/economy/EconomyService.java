package com.fracturedsmp.economy;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.event.EconomyTransactionEvent;
import com.fracturedsmp.core.event.EventBus;
import com.fracturedsmp.core.player.PlayerData;
import com.fracturedsmp.core.player.PlayerService;
import com.fracturedsmp.storage.LedgerService;
import com.fracturedsmp.storage.StorageProvider;
import com.fracturedsmp.util.Money;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/**
 * Ledger-backed currency operations. Money and shards share the same transfer and administration
 * paths; only the currency, fee and message type differ.
 */
public final class EconomyService {
  public enum Status {
    SUCCESS,
    UNKNOWN_TARGET,
    INSUFFICIENT_FUNDS,
    SELF,
    INVALID
  }

  public record PaymentOutcome(
      Status status, String targetName, long amount, long fee, long net, long balance) {}

  public record AdminOutcome(Status status, long balance) {}

  public record TopEntry(UUID uuid, String name, long balanceCents) {}

  public record TopPage(List<TopEntry> entries, int page, int totalPages) {}

  private record Transfer(
      PaymentOutcome outcome,
      LedgerService.Change debit,
      LedgerService.Change credit,
      UUID targetId) {}

  private record AdminChange(AdminOutcome outcome, LedgerService.Change change) {}

  private final FracturedSMPPlugin plugin;
  private final StorageProvider storage;
  private final PlayerService players;
  private final EventBus eventBus;

  public EconomyService(
      FracturedSMPPlugin plugin,
      StorageProvider storage,
      PlayerService players,
      EventBus eventBus) {
    this.plugin = plugin;
    this.storage = storage;
    this.players = players;
    this.eventBus = eventBus;
  }

  public long minimumPaymentCents() {
    return parseAmount(plugin.config().getString("economy.pay.minimum", "0.01"), 1L);
  }

  public long maximumPaymentCents() {
    return parseAmount(
        plugin.config().getString("economy.pay.maximum", "10000000"), Long.MAX_VALUE);
  }

  public int feeBasisPoints() {
    return Math.max(0, plugin.config().getInt("economy.pay.fee-basis-points", 0));
  }

  public long minimumFeeCents() {
    return parseAmount(plugin.config().getString("economy.pay.fee-minimum", "0"), 0L);
  }

  private long parseAmount(String raw, long fallback) {
    try {
      return Money.parseCents(raw);
    } catch (RuntimeException exception) {
      return fallback;
    }
  }

  public long cachedBalance(UUID uuid) {
    return players.get(uuid).map(PlayerData::balanceCents).orElse(0L);
  }

  public CompletableFuture<Long> balance(UUID uuid) {
    return currencyBalance(uuid, LedgerService.Currency.MONEY);
  }

  public CompletableFuture<Long> shards(UUID uuid) {
    return currencyBalance(uuid, LedgerService.Currency.SHARDS);
  }

  private CompletableFuture<Long> currencyBalance(UUID uuid, LedgerService.Currency currency) {
    Optional<PlayerData> cached = players.get(uuid);
    if (cached.isPresent()) {
      return CompletableFuture.completedFuture(
          currency == LedgerService.Currency.MONEY
              ? cached.get().balanceCents()
              : cached.get().shards());
    }
    return storage.query(
        connection -> {
          try (PreparedStatement statement =
              connection.prepareStatement(
                  "SELECT " + currency.column() + " FROM players WHERE uuid = ?")) {
            statement.setString(1, uuid.toString());
            try (ResultSet result = statement.executeQuery()) {
              return result.next() ? result.getLong(1) : 0L;
            }
          }
        });
  }

  public CompletableFuture<PaymentOutcome> pay(Player actor, String targetName, long amount) {
    if (!EconomyMath.within(amount, minimumPaymentCents(), maximumPaymentCents())) {
      return CompletableFuture.completedFuture(
          new PaymentOutcome(Status.INVALID, targetName, amount, 0, 0, 0));
    }
    long fee = EconomyMath.fee(amount, feeBasisPoints(), minimumFeeCents());
    return transfer(
        actor,
        targetName,
        amount,
        fee,
        LedgerService.Currency.MONEY,
        "pay",
        (targetId, outcome) -> notifyTarget(actor, targetId, outcome));
  }

  public CompletableFuture<PaymentOutcome> payShards(Player actor, String targetName, long amount) {
    if (amount <= 0) {
      return CompletableFuture.completedFuture(
          new PaymentOutcome(Status.INVALID, targetName, amount, 0, 0, 0));
    }
    return transfer(
        actor, targetName, amount, 0L, LedgerService.Currency.SHARDS, "shards_pay", null);
  }

  private CompletableFuture<PaymentOutcome> transfer(
      Player actor,
      String targetName,
      long amount,
      long fee,
      LedgerService.Currency currency,
      String type,
      java.util.function.BiConsumer<UUID, PaymentOutcome> onSuccess) {
    long net = amount - fee;
    UUID actorId = actor.getUniqueId();
    return players
        .findByName(targetName)
        .thenCompose(
            optionalTarget -> {
              if (optionalTarget.isEmpty()) {
                return CompletableFuture.completedFuture(
                    new PaymentOutcome(Status.UNKNOWN_TARGET, targetName, amount, fee, net, 0));
              }
              UUID targetId = optionalTarget.get();
              if (targetId.equals(actorId)) {
                return CompletableFuture.completedFuture(
                    new PaymentOutcome(Status.SELF, targetName, amount, fee, net, 0));
              }
              UUID correlation = UUID.randomUUID();
              String debitReason =
                  currency == LedgerService.Currency.MONEY
                      ? "Payment to " + targetName
                      : "Shard payment to " + targetName;
              String creditReason =
                  currency == LedgerService.Currency.MONEY
                      ? "Payment from " + actor.getName()
                      : "Shards from " + actor.getName();
              return storage
                  .transaction(
                      connection -> {
                        long balance = plugin.ledger().balance(connection, currency, actorId);
                        if (balance < amount) {
                          return new Transfer(
                              new PaymentOutcome(
                                  Status.INSUFFICIENT_FUNDS, targetName, amount, fee, net, balance),
                              null,
                              null,
                              targetId);
                        }
                        LedgerService.Change debit =
                            plugin
                                .ledger()
                                .debit(
                                    connection,
                                    currency,
                                    actorId,
                                    amount,
                                    type,
                                    correlation,
                                    targetId,
                                    debitReason)
                                .orElseThrow(
                                    () ->
                                        new IllegalStateException(
                                            "Debit failed after balance check"));
                        LedgerService.Change credit =
                            plugin
                                .ledger()
                                .credit(
                                    connection,
                                    currency,
                                    targetId,
                                    net,
                                    type,
                                    correlation,
                                    actorId,
                                    creditReason);
                        return new Transfer(
                            new PaymentOutcome(
                                Status.SUCCESS, targetName, amount, fee, net, debit.balanceAfter()),
                            debit,
                            credit,
                            targetId);
                      })
                  .thenApply(
                      transfer -> {
                        if (transfer.debit() != null) {
                          applyChange(currency, transfer.debit());
                          publishChange(currency, transfer.debit(), type, actorId, null, false);
                        }
                        if (transfer.credit() != null) {
                          applyChange(currency, transfer.credit());
                          publishChange(
                              currency,
                              transfer.credit(),
                              type,
                              actorId,
                              transfer.targetId(),
                              true);
                        }
                        if (onSuccess != null && transfer.outcome().status() == Status.SUCCESS) {
                          onSuccess.accept(transfer.targetId(), transfer.outcome());
                        }
                        return transfer.outcome();
                      });
            });
  }

  private void notifyTarget(Player actor, UUID targetId, PaymentOutcome outcome) {
    String actorName = actor.getName();
    plugin
        .scheduler()
        .sync(
            () -> {
              Player target = Bukkit.getPlayer(targetId);
              if (target == null) {
                return;
              }
              plugin
                  .messages()
                  .send(
                      target,
                      "economy.received",
                      "amount",
                      plugin.config().formatMoney(outcome.net()),
                      "player",
                      actorName);
              plugin
                  .feedback()
                  .sound(target, com.fracturedsmp.core.config.SoundProfile.Event.PURCHASE);
            });
  }

  public CompletableFuture<AdminOutcome> give(
      LedgerService.Currency currency, UUID target, long amount, UUID actor, String type) {
    return storage
        .transaction(
            connection ->
                plugin
                    .ledger()
                    .credit(
                        connection,
                        currency,
                        target,
                        amount,
                        type,
                        UUID.randomUUID(),
                        actor,
                        "Administrative credit"))
        .thenApply(
            change -> {
              applyChange(currency, change);
              publishChange(currency, change, type, actor, target);
              return new AdminOutcome(Status.SUCCESS, change.balanceAfter());
            });
  }

  public CompletableFuture<AdminOutcome> take(
      LedgerService.Currency currency, UUID target, long amount, UUID actor, String type) {
    return storage
        .transaction(
            connection -> {
              long balance = plugin.ledger().balance(connection, currency, target);
              Optional<LedgerService.Change> debit =
                  plugin
                      .ledger()
                      .debit(
                          connection,
                          currency,
                          target,
                          amount,
                          type,
                          UUID.randomUUID(),
                          actor,
                          "Administrative debit");
              if (debit.isEmpty()) {
                return new AdminChange(new AdminOutcome(Status.INSUFFICIENT_FUNDS, balance), null);
              }
              return new AdminChange(
                  new AdminOutcome(Status.SUCCESS, debit.get().balanceAfter()), debit.get());
            })
        .thenApply(
            result -> {
              if (result.change() != null) {
                applyChange(currency, result.change());
                publishChange(currency, result.change(), type, actor, target, false);
              }
              return result.outcome();
            });
  }

  public CompletableFuture<AdminOutcome> set(
      LedgerService.Currency currency, UUID target, long newBalance, UUID actor, String type) {
    return storage
        .transaction(
            connection ->
                plugin
                    .ledger()
                    .set(connection, currency, target, newBalance, actor, "Administrative set"))
        .thenApply(
            change -> {
              applyChange(currency, change);
              publishChange(currency, change, type, actor, target);
              return new AdminOutcome(Status.SUCCESS, change.balanceAfter());
            });
  }

  public CompletableFuture<TopPage> top(int page, int pageSize) {
    int safePage = Math.max(1, page);
    int safeSize = Math.max(1, Math.min(100, pageSize));
    int offset = (safePage - 1) * safeSize;
    return storage.query(
        connection -> {
          int total;
          try (PreparedStatement statement =
                  connection.prepareStatement("SELECT COUNT(*) FROM players");
              ResultSet result = statement.executeQuery()) {
            total = result.next() ? result.getInt(1) : 0;
          }
          List<TopEntry> entries = new ArrayList<>();
          try (PreparedStatement statement =
              connection.prepareStatement(
                  "SELECT uuid, name, balance_cents FROM players "
                      + "ORDER BY balance_cents DESC, name ASC LIMIT ? OFFSET ?")) {
            statement.setInt(1, safeSize);
            statement.setInt(2, offset);
            try (ResultSet result = statement.executeQuery()) {
              while (result.next()) {
                entries.add(
                    new TopEntry(
                        UUID.fromString(result.getString("uuid")),
                        result.getString("name"),
                        result.getLong("balance_cents")));
              }
            }
          }
          return new TopPage(entries, safePage, EconomyMath.pageCount(total, safeSize));
        });
  }

  public void applyChange(LedgerService.Currency currency, LedgerService.Change change) {
    if (change == null) {
      return;
    }
    Optional<PlayerData> data = players.get(change.account());
    if (data.isEmpty()) {
      return;
    }
    if (currency == LedgerService.Currency.MONEY) {
      data.get().balanceCents(change.balanceAfter());
    } else {
      data.get().shards(change.balanceAfter());
    }
  }

  public void publishChange(
      LedgerService.Currency currency,
      LedgerService.Change change,
      String type,
      UUID actor,
      UUID target) {
    publishChange(currency, change, type, actor, target, true);
  }

  public void publishChange(
      LedgerService.Currency currency,
      LedgerService.Change change,
      String type,
      UUID actor,
      UUID target,
      boolean credit) {
    if (change == null) {
      return;
    }
    eventBus.publish(
        new EconomyTransactionEvent(
            UUID.randomUUID(),
            currency,
            type,
            actor,
            target,
            change.amount(),
            change.balanceAfter(),
            credit));
  }

  public EventBus eventBus() {
    return eventBus;
  }
}
