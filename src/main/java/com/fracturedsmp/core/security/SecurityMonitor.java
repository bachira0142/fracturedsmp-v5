package com.fracturedsmp.core.security;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.event.EconomyTransactionEvent;
import com.fracturedsmp.core.event.EventBus;
import com.fracturedsmp.core.permission.PermissionRegistry;
import com.fracturedsmp.storage.LedgerService;
import com.fracturedsmp.util.InventoryUtil;
import com.fracturedsmp.util.Money;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;

/** High-value transaction monitoring and item-stack anomaly detection. */
public final class SecurityMonitor implements Listener {
  private record Gain(long at, long amount) {}

  private final FracturedSMPPlugin plugin;
  private final AuditService audit;
  private final AlertService alerts;
  private final Map<UUID, Deque<Gain>> recentGains = new ConcurrentHashMap<>();
  private final Map<UUID, Long> itemAlertCooldown = new ConcurrentHashMap<>();
  private final Map<UUID, Long> transactionAlertCooldown = new ConcurrentHashMap<>();
  private final Map<UUID, Long> spikeCooldown = new ConcurrentHashMap<>();
  private long flaggedStacks;

  public SecurityMonitor(
      FracturedSMPPlugin plugin,
      PermissionRegistry permissions,
      AuditService audit,
      EventBus eventBus) {
    this.plugin = plugin;
    this.audit = audit;
    this.alerts = new AlertService(plugin, permissions);
    eventBus.subscribe(EconomyTransactionEvent.class, this::onTransaction);
    plugin.getServer().getPluginManager().registerEvents(this, plugin);
  }

  private long highValueThreshold() {
    String raw =
        plugin.config().getString("security.dupe-detection.high-value-threshold", "100000");
    try {
      return Math.max(1, Money.parseCents(raw));
    } catch (RuntimeException exception) {
      return 10_000_000L;
    }
  }

  private void onTransaction(EconomyTransactionEvent event) {
    if (event.currency() != LedgerService.Currency.MONEY || event.amount() <= 0) {
      return;
    }
    if (!event.credit()) {
      return;
    }
    long threshold = highValueThreshold();
    long now = System.currentTimeMillis();
    if (event.amount() >= threshold) {
      reportHighValue(event, threshold);
    }
    UUID beneficiary = event.target() != null ? event.target() : event.actor();
    if (beneficiary == null || event.amount() < Math.max(1, threshold / 10)) {
      return;
    }
    Deque<Gain> gains = recentGains.computeIfAbsent(beneficiary, ignored -> new ArrayDeque<>());
    long windowMillis =
        Math.max(1, plugin.config().getLong("security.dupe-detection.spike-window-seconds", 60))
            * 1000L;
    int spikeCount = Math.max(2, plugin.config().getInt("security.dupe-detection.spike-count", 8));
    int suspicious = 0;
    synchronized (gains) {
      gains.addLast(new Gain(now, event.amount()));
      while (!gains.isEmpty() && gains.peekFirst().at() < now - windowMillis) {
        gains.pollFirst();
      }
      for (Gain gain : gains) {
        if (gain.amount() >= threshold / 10) {
          suspicious++;
        }
      }
    }
    Long lastAlert = spikeCooldown.get(beneficiary);
    if (suspicious >= spikeCount && (lastAlert == null || now - lastAlert > 120_000L)) {
      spikeCooldown.put(beneficiary, now);
      alerts.alert(
          "security.alert.spike",
          "player",
          resolveName(beneficiary),
          "count",
          suspicious,
          "window",
          windowMillis / 1000);
      audit.record(
          null,
          "security-monitor",
          "balance_spike",
          resolveName(beneficiary),
          suspicious + " large credits within " + (windowMillis / 1000) + "s");
    }
  }

  private void reportHighValue(EconomyTransactionEvent event, long threshold) {
    long now = System.currentTimeMillis();
    UUID beneficiary = event.target() != null ? event.target() : event.actor();
    Long lastAlert = beneficiary == null ? null : transactionAlertCooldown.get(beneficiary);
    String playerName = resolveName(beneficiary);
    String amount = plugin.config().formatMoney(event.amount());
    audit.record(
        event.actor(),
        resolveName(event.actor()),
        "high_value_transaction",
        playerName,
        event.type() + " of " + amount + " ($" + threshold / 100 + " threshold)");
    if (beneficiary == null) {
      return;
    }
    if (lastAlert == null || now - lastAlert > 60_000L) {
      transactionAlertCooldown.put(beneficiary, now);
      alerts.alert(
          "security.alert.high-value",
          "player",
          playerName,
          "amount",
          amount,
          "type",
          event.type());
    }
  }

  private String resolveName(UUID uuid) {
    if (uuid == null) {
      return "Server";
    }
    Player online = Bukkit.getPlayer(uuid);
    if (online != null) {
      return online.getName();
    }
    return plugin.playerService().get(uuid).map(data -> data.name()).orElse(uuid.toString());
  }

  @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void onInventoryClick(InventoryClickEvent event) {
    if (event.getWhoClicked() instanceof Player player) {
      inspect(player, event.getCurrentItem());
      inspect(player, event.getCursor());
    }
  }

  @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void onPickup(EntityPickupItemEvent event) {
    if (event.getEntity() instanceof Player player) {
      inspect(player, event.getItem().getItemStack());
    }
  }

  @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void onDrop(PlayerDropItemEvent event) {
    inspect(event.getPlayer(), event.getItemDrop().getItemStack());
  }

  @EventHandler
  public void onQuit(PlayerQuitEvent event) {
    UUID uuid = event.getPlayer().getUniqueId();
    itemAlertCooldown.remove(uuid);
    transactionAlertCooldown.remove(uuid);
    spikeCooldown.remove(uuid);
    Deque<Gain> gains = recentGains.get(uuid);
    if (gains == null) {
      return;
    }
    long windowMillis =
        Math.max(1, plugin.config().getLong("security.dupe-detection.spike-window-seconds", 60))
            * 1000L;
    long cutoff = System.currentTimeMillis() - windowMillis;
    boolean empty;
    synchronized (gains) {
      while (!gains.isEmpty() && gains.peekFirst().at() < cutoff) {
        gains.pollFirst();
      }
      empty = gains.isEmpty();
    }
    if (empty) {
      recentGains.remove(uuid, gains);
    }
  }

  @EventHandler
  public void onJoin(PlayerJoinEvent event) {
    Player player = event.getPlayer();
    plugin
        .scheduler()
        .syncLater(
            () -> {
              for (ItemStack item : player.getInventory().getContents()) {
                inspect(player, item);
              }
            },
            40L);
  }

  private void inspect(Player player, ItemStack item) {
    if (InventoryUtil.isAir(item)) {
      return;
    }
    boolean suspicious = false;
    String reason = null;
    if (item.getAmount() > Math.max(1, item.getMaxStackSize())) {
      suspicious = true;
      reason = "stack amount " + item.getAmount() + " exceeds max " + item.getMaxStackSize();
    } else if (item.getAmount() <= 0) {
      suspicious = true;
      reason = "non-positive stack amount";
    } else if (item.getType().isAir()) {
      suspicious = true;
      reason = "air item with amount " + item.getAmount();
    } else if (item.getAmount() > 64) {
      suspicious = true;
      reason = "stack amount above 64";
    }
    if (!suspicious) {
      return;
    }
    long now = System.currentTimeMillis();
    Long lastAlert = itemAlertCooldown.get(player.getUniqueId());
    if (lastAlert != null && now - lastAlert < 30_000L) {
      return;
    }
    itemAlertCooldown.put(player.getUniqueId(), now);
    flaggedStacks++;
    audit.record(
        player.getUniqueId(), player.getName(), "suspicious_item", item.getType().name(), reason);
    alerts.alert(
        "security.alert.item",
        "player",
        player.getName(),
        "item",
        item.getType().name(),
        "amount",
        item.getAmount(),
        "reason",
        reason == null ? "unknown" : reason);
  }

  public long flaggedStacks() {
    return flaggedStacks;
  }
}
