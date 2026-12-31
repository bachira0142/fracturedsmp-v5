package com.fracturedsmp.core.player;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.role.RoleService;
import com.fracturedsmp.storage.StorageProvider;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/** Player cache with async pre-login loading and batched preference flushing. */
public final class PlayerService implements PlayerDirectory {
  private record SettingsSnapshot(UUID uuid, PlayerSettings settings) {}

  private final FracturedSMPPlugin plugin;
  private final StorageProvider storage;
  private final Map<UUID, PlayerData> cache = new ConcurrentHashMap<>();
  private final Map<UUID, CompletableFuture<PlayerData>> loading = new ConcurrentHashMap<>();
  private final Set<UUID> dirtySettings = ConcurrentHashMap.newKeySet();
  private RoleService roleService;

  public PlayerService(FracturedSMPPlugin plugin, StorageProvider storage) {
    this.plugin = plugin;
    this.storage = storage;
  }

  public void setRoleService(RoleService roleService) {
    this.roleService = roleService;
  }

  public Optional<PlayerData> get(UUID uuid) {
    return Optional.ofNullable(cache.get(uuid));
  }

  public PlayerData require(UUID uuid) {
    PlayerData data = cache.get(uuid);
    if (data == null) {
      throw new IllegalStateException("Player data is not loaded for " + uuid);
    }
    return data;
  }

  public boolean isLoaded(UUID uuid) {
    return cache.containsKey(uuid);
  }

  public CompletableFuture<PlayerData> preload(UUID uuid, String name) {
    PlayerData existing = cache.get(uuid);
    if (existing != null) {
      existing.name(name);
      return CompletableFuture.completedFuture(existing);
    }
    return loading.computeIfAbsent(uuid, ignored -> loadInternal(uuid, name));
  }

  private CompletableFuture<PlayerData> loadInternal(UUID uuid, String name) {
    long now = System.currentTimeMillis();
    long startingBalance = plugin.config().startingBalanceCents();
    CompletableFuture<PlayerData> dataFuture =
        storage.transaction(
            connection -> {
              int updated;
              try (PreparedStatement statement =
                  connection.prepareStatement(
                      "UPDATE players SET name = ?, last_seen = ? WHERE uuid = ?")) {
                statement.setString(1, name);
                statement.setLong(2, now);
                statement.setString(3, uuid.toString());
                updated = statement.executeUpdate();
              }
              if (updated == 0) {
                try (PreparedStatement statement =
                    connection.prepareStatement(
                        "INSERT INTO players (uuid, name, balance_cents, shards, kills, deaths, "
                            + "frozen, vanished, playtime_seconds, first_seen, last_seen) "
                            + "VALUES (?, ?, ?, 0, 0, 0, 0, 0, 0, ?, ?)")) {
                  statement.setString(1, uuid.toString());
                  statement.setString(2, name);
                  statement.setLong(3, startingBalance);
                  statement.setLong(4, now);
                  statement.setLong(5, now);
                  statement.executeUpdate();
                }
              }
              boolean settingsExists;
              try (PreparedStatement statement =
                  connection.prepareStatement("SELECT 1 FROM player_settings WHERE uuid = ?")) {
                statement.setString(1, uuid.toString());
                try (ResultSet result = statement.executeQuery()) {
                  settingsExists = result.next();
                }
              }
              if (!settingsExists) {
                try (PreparedStatement statement =
                    connection.prepareStatement("INSERT INTO player_settings (uuid) VALUES (?)")) {
                  statement.setString(1, uuid.toString());
                  statement.executeUpdate();
                }
              }
              try (PreparedStatement statement =
                  connection.prepareStatement(
                      "SELECT p.name, p.balance_cents, p.shards, p.kills, p.deaths, p.frozen, "
                          + "p.vanished, p.playtime_seconds, "
                          + "s.scoreboard, s.sounds, s.private_messages, "
                          + "s.teleport_requests, s.auction_notifications, "
                          + "s.show_other_chat FROM players p LEFT JOIN player_settings s "
                          + "ON s.uuid = p.uuid WHERE p.uuid = ?")) {
                statement.setString(1, uuid.toString());
                try (ResultSet result = statement.executeQuery()) {
                  if (!result.next()) {
                    throw new IllegalStateException("Player row disappeared during preload");
                  }
                  PlayerSettings settings =
                      new PlayerSettings(
                          bool(result, "scoreboard", true),
                          bool(result, "sounds", true),
                          bool(result, "private_messages", true),
                          bool(result, "teleport_requests", true),
                          bool(result, "auction_notifications", true),
                          bool(result, "show_other_chat", true));
                  return new PlayerData(
                      uuid,
                      result.getString("name"),
                      result.getLong("balance_cents"),
                      result.getLong("shards"),
                      result.getInt("kills"),
                      result.getInt("deaths"),
                      result.getInt("frozen") == 1,
                      result.getInt("vanished") == 1,
                      settings,
                      result.getLong("playtime_seconds"));
                }
              }
            });
    CompletableFuture<Set<com.fracturedsmp.core.role.Role>> rolesFuture =
        roleService == null
            ? CompletableFuture.completedFuture(Set.of())
            : roleService.load(uuid, name);
    return dataFuture
        .thenCombine(
            rolesFuture,
            (data, roles) -> {
              cache.put(uuid, data);
              loading.remove(uuid);
              return data;
            })
        .exceptionallyCompose(
            error -> {
              loading.remove(uuid);
              return CompletableFuture.failedFuture(error);
            });
  }

  private static boolean bool(ResultSet result, String column, boolean fallback)
      throws java.sql.SQLException {
    boolean value = result.getBoolean(column);
    return result.wasNull() ? fallback : value;
  }

  public void updateBalance(UUID uuid, long balance) {
    PlayerData data = cache.get(uuid);
    if (data != null) {
      data.balanceCents(balance);
    }
  }

  public void updateShards(UUID uuid, long shards) {
    PlayerData data = cache.get(uuid);
    if (data != null) {
      data.shards(shards);
    }
  }

  public void incrementKills(UUID uuid) {
    PlayerData data = cache.get(uuid);
    if (data != null) {
      data.incrementKills();
    }
    storage.execute(
        connection -> {
          try (var statement =
              connection.prepareStatement("UPDATE players SET kills = kills + 1 WHERE uuid = ?")) {
            statement.setString(1, uuid.toString());
            statement.executeUpdate();
          }
        });
  }

  public void incrementDeaths(UUID uuid) {
    PlayerData data = cache.get(uuid);
    if (data != null) {
      data.incrementDeaths();
    }
    storage.execute(
        connection -> {
          try (var statement =
              connection.prepareStatement(
                  "UPDATE players SET deaths = deaths + 1 WHERE uuid = ?")) {
            statement.setString(1, uuid.toString());
            statement.executeUpdate();
          }
        });
  }

  public void updateSettings(UUID uuid, PlayerSettings settings) {
    PlayerData data = cache.get(uuid);
    if (data != null) {
      data.settings(settings);
      dirtySettings.add(uuid);
    }
  }

  public CompletableFuture<Boolean> setFrozen(UUID uuid, boolean frozen) {
    return storage
        .execute(
            connection -> {
              try (PreparedStatement statement =
                  connection.prepareStatement("UPDATE players SET frozen = ? WHERE uuid = ?")) {
                statement.setInt(1, frozen ? 1 : 0);
                statement.setString(2, uuid.toString());
                statement.executeUpdate();
              }
            })
        .thenApply(
            ignored -> {
              PlayerData data = cache.get(uuid);
              if (data != null) {
                data.frozen(frozen);
              }
              return frozen;
            });
  }

  public CompletableFuture<Boolean> setVanished(UUID uuid, boolean vanished) {
    return storage
        .execute(
            connection -> {
              try (PreparedStatement statement =
                  connection.prepareStatement("UPDATE players SET vanished = ? WHERE uuid = ?")) {
                statement.setInt(1, vanished ? 1 : 0);
                statement.setString(2, uuid.toString());
                statement.executeUpdate();
              }
            })
        .thenApply(
            ignored -> {
              PlayerData data = cache.get(uuid);
              if (data != null) {
                data.vanished(vanished);
              }
              return vanished;
            });
  }

  public CompletableFuture<Void> flushSettings(UUID uuid) {
    PlayerData data = cache.get(uuid);
    if (data == null) {
      return CompletableFuture.completedFuture(null);
    }
    PlayerSettings settings = data.settings();
    return writeSettings(List.of(new SettingsSnapshot(uuid, settings)))
        .thenRun(
            () -> {
              if (data.settings().equals(settings)) {
                dirtySettings.remove(uuid);
              }
            });
  }

  public CompletableFuture<Void> flushDirtySettings() {
    List<SettingsSnapshot> snapshots = new ArrayList<>();
    for (UUID uuid : dirtySettings) {
      PlayerData data = cache.get(uuid);
      if (data != null) {
        snapshots.add(new SettingsSnapshot(uuid, data.settings()));
      }
    }
    if (snapshots.isEmpty()) {
      return CompletableFuture.completedFuture(null);
    }
    return writeSettings(snapshots)
        .thenRun(
            () -> {
              for (SettingsSnapshot snapshot : snapshots) {
                PlayerData data = cache.get(snapshot.uuid());
                if (data != null && data.settings().equals(snapshot.settings())) {
                  dirtySettings.remove(snapshot.uuid());
                }
              }
            });
  }

  private CompletableFuture<Void> writeSettings(List<SettingsSnapshot> snapshots) {
    return storage.execute(
        connection -> {
          try (PreparedStatement statement =
              connection.prepareStatement(
                  "UPDATE player_settings SET scoreboard = ?, sounds = ?, private_messages = ?, "
                      + "teleport_requests = ?, auction_notifications = ?, show_other_chat = ? "
                      + "WHERE uuid = ?")) {
            for (SettingsSnapshot snapshot : snapshots) {
              PlayerSettings settings = snapshot.settings();
              statement.setInt(1, settings.scoreboard() ? 1 : 0);
              statement.setInt(2, settings.sounds() ? 1 : 0);
              statement.setInt(3, settings.privateMessages() ? 1 : 0);
              statement.setInt(4, settings.teleportRequests() ? 1 : 0);
              statement.setInt(5, settings.auctionNotifications() ? 1 : 0);
              statement.setInt(6, settings.showOtherChat() ? 1 : 0);
              statement.setString(7, snapshot.uuid().toString());
              statement.addBatch();
            }
            statement.executeBatch();
          }
        });
  }

  /** Persists whole seconds of online playtime for one player. */
  public CompletableFuture<Void> flushPlaytime(UUID uuid) {
    return flushPlaytime(cache.get(uuid));
  }

  private CompletableFuture<Void> flushPlaytime(PlayerData data) {
    if (data == null) {
      return CompletableFuture.completedFuture(null);
    }
    long delta = data.drainPendingPlaytime();
    if (delta <= 0L) {
      return CompletableFuture.completedFuture(null);
    }
    UUID uuid = data.uuid();
    return storage
        .execute(
            connection -> {
              try (PreparedStatement statement =
                  connection.prepareStatement(
                      "UPDATE players SET playtime_seconds = playtime_seconds + ? WHERE uuid ="
                          + " ?")) {
                statement.setLong(1, delta);
                statement.setString(2, uuid.toString());
                statement.executeUpdate();
              }
            })
        .whenComplete(
            (ignored, error) -> {
              if (error != null) {
                data.rollbackPlaytime(delta);
              }
            });
  }

  /** Periodic persistence for all cached players; called from the core flush timer. */
  public void flushPlaytimeAll() {
    for (PlayerData data : cache.values()) {
      flushPlaytime(data);
    }
  }

  public void handleQuit(UUID uuid) {
    flushSettings(uuid);
    dirtySettings.remove(uuid);
    PlayerData exiting = cache.remove(uuid);
    final long playtimeDelta = exiting == null ? 0L : exiting.drainPendingPlaytime();
    if (roleService != null) {
      roleService.unload(uuid);
    }
    storage
        .execute(
            connection -> {
              try (PreparedStatement statement =
                  connection.prepareStatement(
                      "UPDATE players SET last_seen = ?, "
                          + "playtime_seconds = playtime_seconds + ? WHERE uuid = ?")) {
                statement.setLong(1, System.currentTimeMillis());
                statement.setLong(2, playtimeDelta);
                statement.setString(3, uuid.toString());
                statement.executeUpdate();
              }
            })
        .exceptionally(
            error -> {
              plugin
                  .getLogger()
                  .warning("Could not persist playtime for " + uuid + ": " + error.getMessage());
              return null;
            });
  }

  public CompletableFuture<Void> flushAll() {
    List<CompletableFuture<Void>> futures = new ArrayList<>();
    futures.add(flushDirtySettings());
    for (PlayerData data : cache.values()) {
      futures.add(flushPlaytime(data));
    }
    return CompletableFuture.allOf(futures.toArray(CompletableFuture[]::new));
  }

  public void unloadImmediately(UUID uuid) {
    cache.remove(uuid);
    dirtySettings.remove(uuid);
    if (roleService != null) {
      roleService.unload(uuid);
    }
  }

  @Override
  public CompletableFuture<Optional<UUID>> findByName(String name) {
    return storage.query(
        connection -> {
          try (PreparedStatement statement =
              connection.prepareStatement(
                  "SELECT uuid FROM players WHERE LOWER(name) = LOWER(?) "
                      + "ORDER BY last_seen DESC LIMIT 1")) {
            statement.setString(1, name);
            try (ResultSet result = statement.executeQuery()) {
              if (!result.next()) {
                return Optional.<UUID>empty();
              }
              return Optional.of(UUID.fromString(result.getString("uuid")));
            }
          }
        });
  }

  /** Every stored account name equal to {@code name} ignoring case, newest first. */
  public CompletableFuture<java.util.List<String>> findNamesIgnoringCase(String name) {
    return storage.query(
        connection -> {
          java.util.List<String> names = new java.util.ArrayList<>();
          try (PreparedStatement statement =
              connection.prepareStatement(
                  "SELECT name FROM players WHERE LOWER(name) = LOWER(?) "
                      + "ORDER BY last_seen DESC")) {
            statement.setString(1, name);
            try (ResultSet result = statement.executeQuery()) {
              while (result.next()) {
                names.add(result.getString("name"));
              }
            }
          }
          return names;
        });
  }

  /** Distinct accounts that connected from this IP, excluding the given account. */
  public CompletableFuture<Integer> accountsOnIp(String ip, UUID exclude) {
    return storage.query(
        connection -> {
          try (PreparedStatement statement =
              connection.prepareStatement(
                  "SELECT COUNT(DISTINCT uuid) FROM player_ips WHERE ip = ? AND uuid <> ?")) {
            statement.setString(1, ip);
            statement.setString(2, exclude.toString());
            try (ResultSet result = statement.executeQuery()) {
              return result.next() ? result.getInt(1) : 0;
            }
          }
        });
  }

  /** Records that an account connected from an IP, for the anti-alt account limit. */
  public CompletableFuture<Void> recordIp(UUID uuid, String ip) {
    long now = System.currentTimeMillis();
    return storage.execute(
        connection -> {
          int updated;
          try (PreparedStatement statement =
              connection.prepareStatement(
                  "UPDATE player_ips SET last_seen = ? WHERE uuid = ? AND ip = ?")) {
            statement.setLong(1, now);
            statement.setString(2, uuid.toString());
            statement.setString(3, ip);
            updated = statement.executeUpdate();
          }
          if (updated > 0) {
            return;
          }
          try (PreparedStatement statement =
              connection.prepareStatement(
                  "INSERT INTO player_ips (uuid, ip, last_seen) VALUES (?, ?, ?)")) {
            statement.setString(1, uuid.toString());
            statement.setString(2, ip);
            statement.setLong(3, now);
            statement.executeUpdate();
          } catch (java.sql.SQLException exception) {
            String state = exception.getSQLState();
            if (state == null || !state.startsWith("23")) {
              throw exception;
            }
          }
        });
  }

  @Override
  public CompletableFuture<Optional<UUID>> findByExactName(String name) {
    return storage.query(
        connection -> {
          try (PreparedStatement statement =
              connection.prepareStatement(
                  "SELECT uuid, name FROM players WHERE LOWER(name) = LOWER(?) "
                      + "ORDER BY last_seen DESC")) {
            statement.setString(1, name);
            try (ResultSet result = statement.executeQuery()) {
              while (result.next()) {
                if (name.equals(result.getString("name"))) {
                  return Optional.of(UUID.fromString(result.getString("uuid")));
                }
              }
            }
          }
          return Optional.<UUID>empty();
        });
  }

  @Override
  public CompletableFuture<Optional<String>> findName(UUID uuid) {
    Optional<PlayerData> cached = get(uuid);
    if (cached.isPresent()) {
      return CompletableFuture.completedFuture(Optional.of(cached.get().name()));
    }
    return storage.query(
        connection -> {
          try (PreparedStatement statement =
              connection.prepareStatement("SELECT name FROM players WHERE uuid = ?")) {
            statement.setString(1, uuid.toString());
            try (ResultSet result = statement.executeQuery()) {
              if (!result.next()) {
                return Optional.<String>empty();
              }
              return Optional.ofNullable(result.getString("name"));
            }
          }
        });
  }

  public boolean isFrozen(UUID uuid) {
    PlayerData data = cache.get(uuid);
    return data != null && data.frozen();
  }

  public int loadedCount() {
    return cache.size();
  }
}
