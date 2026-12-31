package com.fracturedsmp.modules.retention;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.command.CommandContext;
import com.fracturedsmp.core.command.CommandSpec;
import com.fracturedsmp.core.config.SoundProfile;
import com.fracturedsmp.core.event.QuestProgressEvent;
import com.fracturedsmp.core.module.AbstractModule;
import com.fracturedsmp.core.module.ModuleInfo;
import com.fracturedsmp.core.permission.PermissionNodes;
import com.fracturedsmp.core.player.PlayerData;
import com.fracturedsmp.modules.kits.Kit;
import com.fracturedsmp.modules.kits.KitCatalog;
import com.fracturedsmp.storage.LedgerService;
import com.fracturedsmp.util.Money;
import com.fracturedsmp.util.TimeUtil;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitTask;

/**
 * Keeps players coming back: daily login streak, first-day quests, playtime rewards, kill and
 * playtime leaderboards, first-join welcome and the auction sold summary on join.
 */
public final class RetentionModule extends AbstractModule implements Listener {
  private record RetRow(int streak, String lastLoginDay, long soldSeenAt) {
    static RetRow empty() {
      return new RetRow(0, "", 0L);
    }
  }

  private record SoldSummary(int count, long latestSoldAt) {}

  private Consumer<QuestProgressEvent> questListener;

  public RetentionModule(FracturedSMPPlugin plugin) {
    super(
        plugin,
        new ModuleInfo(
            "retention", "Retention", "Streaks, quests, playtime rewards and leaderboards", true));
  }

  @Override
  protected void onEnable() {
    listen(this);
    questListener = event -> completeQuest(event.player(), event.quest());
    plugin.eventBus().subscribe(QuestProgressEvent.class, questListener);
    command(
        CommandSpec.builder("top")
            .permission(PermissionNodes.TOP_USE)
            .usage("top <kills|playtime>")
            .root(this::top)
            .completer(
                (sender, args) -> args.size() == 1 ? List.of("kills", "playtime") : List.of())
            .build());
    schedule(
        () -> {
          for (Player player : Bukkit.getOnlinePlayers()) {
            checkPlaytimeRewards(player);
          }
        },
        1200L,
        1200L);
  }

  @Override
  protected void onDisable() {
    if (questListener != null) {
      plugin.eventBus().unsubscribe(QuestProgressEvent.class, questListener);
      questListener = null;
    }
  }

  // ---------------------------------------------------------------- join

  @EventHandler
  public void onJoin(PlayerJoinEvent event) {
    Player player = event.getPlayer();
    UUID uuid = player.getUniqueId();
    boolean firstJoin = !player.hasPlayedBefore();
    loadRetention(uuid)
        .whenComplete(
            (loaded, error) -> {
              if (error != null || loaded == null) {
                return;
              }
              plugin
                  .scheduler()
                  .sync(
                      () -> {
                        if (player.isOnline()) {
                          handleJoin(player, firstJoin, loaded);
                        }
                      });
            });
  }

  private CompletableFuture<Loaded> loadRetention(UUID uuid) {
    return plugin
        .storage()
        .query(
            connection -> {
              RetRow row = RetRow.empty();
              try (PreparedStatement statement =
                  connection.prepareStatement(
                      "SELECT streak, last_login_day, sold_seen_at FROM player_retention "
                          + "WHERE uuid = ?")) {
                statement.setString(1, uuid.toString());
                try (ResultSet result = statement.executeQuery()) {
                  if (result.next()) {
                    row =
                        new RetRow(
                            result.getInt("streak"),
                            result.getString("last_login_day"),
                            result.getLong("sold_seen_at"));
                  }
                }
              }
              SoldSummary sold = new SoldSummary(0, 0L);
              try (PreparedStatement statement =
                  connection.prepareStatement(
                      "SELECT COUNT(*), COALESCE(MAX(sold_at), 0) FROM auction_listings "
                          + "WHERE seller_uuid = ? AND status = 'SOLD' AND sold_at > ?")) {
                statement.setString(1, uuid.toString());
                statement.setLong(2, row.soldSeenAt());
                try (ResultSet result = statement.executeQuery()) {
                  if (result.next()) {
                    sold = new SoldSummary(result.getInt(1), result.getLong(2));
                  }
                }
              }
              return new Loaded(row, sold);
            });
  }

  private record Loaded(RetRow row, SoldSummary sold) {}

  private void handleJoin(Player player, boolean firstJoin, Loaded loaded) {
    UUID uuid = player.getUniqueId();
    RetRow row = loaded.row();
    String today = LocalDate.now(ZoneOffset.UTC).toString();
    int streak = row.streak();
    boolean rewardDay = !today.equals(row.lastLoginDay());
    if (rewardDay) {
      streak =
          today.equals(LocalDate.now(ZoneOffset.UTC).minusDays(1).toString())
              ? Math.max(1, streak + 1)
              : 1;
    }
    long soldSeenAt =
        loaded.sold().latestSoldAt() > 0L ? loaded.sold().latestSoldAt() : row.soldSeenAt();
    final int finalStreak = streak;
    final boolean reward = rewardDay;
    saveRetention(uuid, finalStreak, reward ? today : row.lastLoginDay(), soldSeenAt);
    if (reward) {
      int maxDays = Math.max(1, plugin.config().getInt("retention.streak.max-days", 7));
      long base = cents(plugin.config().getString("retention.streak.reward", "25"));
      long amount = base * Math.min(maxDays, finalStreak);
      if (amount > 0) {
        plugin.economy().give(LedgerService.Currency.MONEY, uuid, amount, uuid, "daily-streak");
      }
      plugin
          .messages()
          .send(
              player,
              "retention.streak",
              "days",
              String.valueOf(finalStreak),
              "reward",
              plugin.config().formatMoney(amount));
      plugin.feedback().sound(player, SoundProfile.Event.SUCCESS);
    }
    if (loaded.sold().count() > 0) {
      plugin
          .messages()
          .send(player, "retention.auction-sold", "count", String.valueOf(loaded.sold().count()));
    }
    if (firstJoin
        && plugin.config().getBoolean("animations.enabled", true)
        && plugin.config().getBoolean("animations.first-join", true)
        && plugin.config().getBoolean("retention.first-join.enabled", true)) {
      runWhenAuthenticated(player, () -> firstJoinSequence(player));
    }
  }

  private void saveRetention(UUID uuid, int streak, String day, long soldSeenAt) {
    plugin
        .storage()
        .query(
            connection -> {
              int updated;
              try (PreparedStatement statement =
                  connection.prepareStatement(
                      "UPDATE player_retention SET streak = ?, last_login_day = ?, "
                          + "sold_seen_at = ? WHERE uuid = ?")) {
                statement.setInt(1, streak);
                statement.setString(2, day);
                statement.setLong(3, soldSeenAt);
                statement.setString(4, uuid.toString());
                updated = statement.executeUpdate();
              }
              if (updated == 0) {
                try (PreparedStatement statement =
                    connection.prepareStatement(
                        "INSERT INTO player_retention (uuid, streak, last_login_day, sold_seen_at) "
                            + "VALUES (?, ?, ?, ?)")) {
                  statement.setString(1, uuid.toString());
                  statement.setInt(2, streak);
                  statement.setString(3, day);
                  statement.setLong(4, soldSeenAt);
                  statement.executeUpdate();
                }
              }
              return null;
            })
        .exceptionally(
            error -> {
              plugin.getLogger().warning("Could not save login streak: " + error.getMessage());
              return null;
            });
  }

  // ---------------------------------------------------------------- first join

  private void runWhenAuthenticated(Player player, Runnable action) {
    if (plugin.isAuthenticated(player)) {
      action.run();
      return;
    }
    BukkitTask[] holder = new BukkitTask[1];
    holder[0] =
        schedule(
            () -> {
              if (!player.isOnline()) {
                if (holder[0] != null) {
                  holder[0].cancel();
                }
                return;
              }
              if (plugin.isAuthenticated(player)) {
                if (holder[0] != null) {
                  holder[0].cancel();
                }
                action.run();
              }
            },
            10L,
            10L);
  }

  private void firstJoinSequence(Player player) {
    plugin.messages().sendTitle(player, "retention.welcome-title", "retention.welcome-subtitle");
    plugin.feedback().sound(player, SoundProfile.Event.SUCCESS);
    Location centre = player.getLocation().add(0.0D, 1.0D, 0.0D);
    for (Player nearby : centre.getWorld().getPlayers()) {
      if (nearby.getLocation().distanceSquared(centre) <= 256.0D) {
        nearby.spawnParticle(Particle.FIREWORK, centre, 50, 0.6D, 0.8D, 0.6D, 0.08D);
      }
    }
    giveStarterKit(player);
    plugin.messages().send(player, "retention.checklist-header");
    plugin.messages().sendRaw(player, "retention.checklist-sell");
    plugin.messages().sendRaw(player, "retention.checklist-home");
    plugin.messages().sendRaw(player, "retention.checklist-clan");
  }

  private void giveStarterKit(Player player) {
    Kit starter = new KitCatalog(plugin).find("starter");
    if (starter == null) {
      return;
    }
    for (ItemStack item : starter.clonedItems()) {
      Map<Integer, ItemStack> leftover = player.getInventory().addItem(item);
      for (ItemStack extra : leftover.values()) {
        plugin.mailbox().enqueue(player.getUniqueId(), extra, "kit", "Starter kit");
      }
    }
    UUID uuid = player.getUniqueId();
    plugin
        .storage()
        .query(
            connection -> {
              long now = System.currentTimeMillis();
              int updated;
              try (PreparedStatement statement =
                  connection.prepareStatement(
                      "UPDATE kit_usage SET last_used = ?, uses = uses + 1 "
                          + "WHERE player_uuid = ? AND kit = ?")) {
                statement.setLong(1, now);
                statement.setString(2, uuid.toString());
                statement.setString(3, starter.id());
                updated = statement.executeUpdate();
              }
              if (updated == 0) {
                try (PreparedStatement statement =
                    connection.prepareStatement(
                        "INSERT INTO kit_usage (player_uuid, kit, last_used, uses) "
                            + "VALUES (?, ?, ?, 1)")) {
                  statement.setString(1, uuid.toString());
                  statement.setString(2, starter.id());
                  statement.setLong(3, now);
                  statement.executeUpdate();
                }
              }
              return null;
            })
        .exceptionally(
            error -> {
              plugin.getLogger().warning("Could not mark starter kit: " + error.getMessage());
              return null;
            });
  }

  // ---------------------------------------------------------------- quests

  private void completeQuest(UUID uuid, String quest) {
    if (uuid == null || quest == null || quest.isBlank()) {
      return;
    }
    long reward = cents(plugin.config().getString("retention.quests.reward", "100"));
    String label = questLabel(quest);
    claimQuest(uuid, quest)
        .whenComplete(
            (newly, error) -> {
              if (error != null || !Boolean.TRUE.equals(newly)) {
                return;
              }
              Player player = Bukkit.getPlayer(uuid);
              if (player == null) {
                return;
              }
              plugin
                  .scheduler()
                  .sync(
                      () -> {
                        if (!player.isOnline()) {
                          return;
                        }
                        plugin
                            .messages()
                            .send(
                                player,
                                "retention.quest-complete",
                                "quest",
                                label,
                                "reward",
                                plugin.config().formatMoney(reward));
                        plugin.feedback().sound(player, SoundProfile.Event.SUCCESS);
                        if (reward > 0) {
                          plugin
                              .economy()
                              .give(
                                  LedgerService.Currency.MONEY,
                                  uuid,
                                  reward,
                                  uuid,
                                  "quest-" + quest);
                        }
                      });
            });
  }

  /** Returns true when this quest was not completed before and is now recorded. */
  private CompletableFuture<Boolean> claimQuest(UUID uuid, String quest) {
    return plugin
        .storage()
        .query(
            connection -> {
              try (PreparedStatement check =
                  connection.prepareStatement(
                      "SELECT 1 FROM player_quests WHERE uuid = ? AND quest = ?")) {
                check.setString(1, uuid.toString());
                check.setString(2, quest);
                try (ResultSet result = check.executeQuery()) {
                  if (result.next()) {
                    return false;
                  }
                }
              }
              try (PreparedStatement insert =
                  connection.prepareStatement(
                      "INSERT INTO player_quests (uuid, quest, completed_at) VALUES (?, ?, ?)")) {
                insert.setString(1, uuid.toString());
                insert.setString(2, quest);
                insert.setLong(3, System.currentTimeMillis());
                insert.executeUpdate();
              }
              return true;
            });
  }

  private String questLabel(String quest) {
    return switch (quest) {
      case "sell" -> "Sell items";
      case "home" -> "Set a home";
      case "clan" -> "Join a clan";
      default -> quest;
    };
  }

  // ---------------------------------------------------------------- playtime rewards

  private void checkPlaytimeRewards(Player player) {
    if (!plugin.isAuthenticated(player)) {
      return;
    }
    ConfigurationSection rewards = plugin.config().getSection("retention.playtime-rewards");
    if (rewards == null) {
      return;
    }
    long played = 0L;
    java.util.Optional<PlayerData> data = plugin.playerService().get(player.getUniqueId());
    if (data.isPresent()) {
      played = data.get().playtimeSeconds();
    }
    if (played < 60L) {
      return;
    }
    UUID uuid = player.getUniqueId();
    for (String key : rewards.getKeys(false)) {
      int minutes;
      try {
        minutes = Integer.parseInt(key.trim());
      } catch (NumberFormatException exception) {
        continue;
      }
      if (minutes <= 0 || played < minutes * 60L) {
        continue;
      }
      long reward = cents(rewards.getString(key, "0"));
      String quest = "playtime:" + minutes;
      final long finalReward = reward;
      claimQuest(uuid, quest)
          .whenComplete(
              (newly, error) -> {
                if (error != null || !Boolean.TRUE.equals(newly)) {
                  return;
                }
                plugin
                    .scheduler()
                    .sync(
                        () -> {
                          if (!player.isOnline()) {
                            return;
                          }
                          plugin
                              .messages()
                              .send(
                                  player,
                                  "retention.playtime-reward",
                                  "minutes",
                                  String.valueOf(minutes),
                                  "reward",
                                  plugin.config().formatMoney(finalReward));
                          plugin.feedback().sound(player, SoundProfile.Event.SUCCESS);
                          if (finalReward > 0) {
                            plugin
                                .economy()
                                .give(
                                    LedgerService.Currency.MONEY,
                                    uuid,
                                    finalReward,
                                    uuid,
                                    "playtime-reward");
                          }
                        });
              });
    }
  }

  // ---------------------------------------------------------------- leaderboards

  private void top(CommandContext context) {
    String mode = context.argCount() == 0 ? "" : context.arg(0).toLowerCase(java.util.Locale.ROOT);
    if (!mode.equals("kills") && !mode.equals("playtime")) {
      context.send("retention.top-usage");
      return;
    }
    String column = mode.equals("kills") ? "kills" : "playtime_seconds";
    plugin
        .storage()
        .query(
            connection -> {
              List<String[]> rows = new ArrayList<>();
              try (PreparedStatement statement =
                  connection.prepareStatement(
                      "SELECT name, "
                          + column
                          + " FROM players ORDER BY "
                          + column
                          + " DESC, name ASC LIMIT 10")) {
                try (ResultSet result = statement.executeQuery()) {
                  while (result.next()) {
                    rows.add(new String[] {result.getString(1), String.valueOf(result.getLong(2))});
                  }
                }
              }
              return rows;
            })
        .whenComplete(
            (rows, error) ->
                plugin
                    .scheduler()
                    .sync(
                        () -> {
                          if (error != null || rows == null) {
                            context.send("general.error");
                            return;
                          }
                          context.send("retention.top-header-" + mode);
                          if (rows.isEmpty()) {
                            context.send("retention.top-empty");
                            return;
                          }
                          int rank = 1;
                          for (String[] row : rows) {
                            String value =
                                mode.equals("kills")
                                    ? row[1]
                                    : TimeUtil.formatDuration(Long.parseLong(row[1]) * 1000L);
                            context.send(
                                "retention.top-entry",
                                "rank",
                                String.valueOf(rank++),
                                "player",
                                row[0],
                                "value",
                                value);
                          }
                        }));
  }

  private static long cents(String raw) {
    if (raw == null || raw.isBlank()) {
      return 0L;
    }
    try {
      return Math.max(0L, Money.parseCents(raw.trim()));
    } catch (RuntimeException exception) {
      return 0L;
    }
  }
}
