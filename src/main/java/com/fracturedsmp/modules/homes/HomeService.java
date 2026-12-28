package com.fracturedsmp.modules.homes;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.storage.StorageProvider;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;

/**
 * Async home repository. Names are unique per player and limits are enforced inside the write txn.
 */
public final class HomeService {
  public record Home(
      String name, String world, double x, double y, double z, double yaw, double pitch) {}

  public enum SaveResult {
    CREATED,
    UPDATED,
    LIMIT_REACHED
  }

  private final FracturedSMPPlugin plugin;
  private final StorageProvider storage;

  public HomeService(FracturedSMPPlugin plugin, StorageProvider storage) {
    this.plugin = plugin;
    this.storage = storage;
  }

  public CompletableFuture<List<Home>> list(UUID owner) {
    return storage.query(
        connection -> {
          List<Home> homes = new ArrayList<>();
          try (PreparedStatement statement =
              connection.prepareStatement(
                  "SELECT name, world, x, y, z, yaw, pitch FROM homes "
                      + "WHERE player_uuid = ? ORDER BY created_at ASC")) {
            statement.setString(1, owner.toString());
            try (ResultSet result = statement.executeQuery()) {
              while (result.next()) {
                homes.add(read(result));
              }
            }
          }
          return homes;
        });
  }

  public CompletableFuture<Optional<Home>> find(UUID owner, String name) {
    return storage.query(
        connection -> {
          try (PreparedStatement statement =
              connection.prepareStatement(
                  "SELECT name, world, x, y, z, yaw, pitch FROM homes "
                      + "WHERE player_uuid = ? AND LOWER(name) = LOWER(?)")) {
            statement.setString(1, owner.toString());
            statement.setString(2, name);
            try (ResultSet result = statement.executeQuery()) {
              return result.next() ? Optional.of(read(result)) : Optional.<Home>empty();
            }
          }
        });
  }

  public CompletableFuture<Integer> count(UUID owner) {
    return storage.query(
        connection -> {
          try (PreparedStatement statement =
              connection.prepareStatement("SELECT COUNT(*) FROM homes WHERE player_uuid = ?")) {
            statement.setString(1, owner.toString());
            try (ResultSet result = statement.executeQuery()) {
              return result.next() ? result.getInt(1) : 0;
            }
          }
        });
  }

  public CompletableFuture<SaveResult> save(UUID owner, String name, Location location, int limit) {
    String world = location.getWorld() == null ? "world" : location.getWorld().getName();
    return storage.transaction(
        connection -> {
          boolean exists;
          try (PreparedStatement statement =
              connection.prepareStatement(
                  "SELECT 1 FROM homes WHERE player_uuid = ? AND LOWER(name) = LOWER(?)")) {
            statement.setString(1, owner.toString());
            statement.setString(2, name);
            try (ResultSet result = statement.executeQuery()) {
              exists = result.next();
            }
          }
          if (!exists) {
            int current;
            try (PreparedStatement statement =
                connection.prepareStatement("SELECT COUNT(*) FROM homes WHERE player_uuid = ?")) {
              statement.setString(1, owner.toString());
              try (ResultSet result = statement.executeQuery()) {
                current = result.next() ? result.getInt(1) : 0;
              }
            }
            if (current >= Math.max(1, limit)) {
              return SaveResult.LIMIT_REACHED;
            }
          }
          if (exists) {
            try (PreparedStatement statement =
                connection.prepareStatement(
                    "UPDATE homes SET name = ?, world = ?, x = ?, y = ?, z = ?, yaw = ?, "
                        + "pitch = ? WHERE player_uuid = ? AND LOWER(name) = LOWER(?)")) {
              statement.setString(1, name);
              statement.setString(2, world);
              statement.setDouble(3, location.getX());
              statement.setDouble(4, location.getY());
              statement.setDouble(5, location.getZ());
              statement.setFloat(6, location.getYaw());
              statement.setFloat(7, location.getPitch());
              statement.setString(8, owner.toString());
              statement.setString(9, name);
              statement.executeUpdate();
            }
          } else {
            try (PreparedStatement statement =
                connection.prepareStatement(
                    "INSERT INTO homes (player_uuid, name, world, x, y, z, yaw, pitch, "
                        + "created_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)")) {
              statement.setString(1, owner.toString());
              statement.setString(2, name);
              statement.setString(3, world);
              statement.setDouble(4, location.getX());
              statement.setDouble(5, location.getY());
              statement.setDouble(6, location.getZ());
              statement.setFloat(7, location.getYaw());
              statement.setFloat(8, location.getPitch());
              statement.setLong(9, System.currentTimeMillis());
              statement.executeUpdate();
            }
          }
          return exists ? SaveResult.UPDATED : SaveResult.CREATED;
        });
  }

  public CompletableFuture<Boolean> delete(UUID owner, String name) {
    return storage.transaction(
        connection -> {
          try (PreparedStatement statement =
              connection.prepareStatement(
                  "DELETE FROM homes WHERE player_uuid = ? AND LOWER(name) = LOWER(?)")) {
            statement.setString(1, owner.toString());
            statement.setString(2, name);
            return statement.executeUpdate() > 0;
          }
        });
  }

  public Location location(Home home) {
    World world = Bukkit.getWorld(home.world());
    if (world == null) {
      return null;
    }
    return new Location(
        world, home.x(), home.y(), home.z(), (float) home.yaw(), (float) home.pitch());
  }

  public int limitFor(org.bukkit.entity.Player player) {
    boolean three =
        plugin
            .permissions()
            .has(player, com.fracturedsmp.core.permission.PermissionNodes.HOMES_LIMIT_3);
    boolean five =
        plugin
            .permissions()
            .has(player, com.fracturedsmp.core.permission.PermissionNodes.HOMES_LIMIT_5);
    boolean ten =
        plugin
            .permissions()
            .has(player, com.fracturedsmp.core.permission.PermissionNodes.HOMES_LIMIT_10);
    return HomeLimits.resolve(three, five, ten, plugin.config().defaultHomeLimit());
  }

  private Home read(ResultSet result) throws SQLException {
    return new Home(
        result.getString("name"),
        result.getString("world"),
        result.getDouble("x"),
        result.getDouble("y"),
        result.getDouble("z"),
        result.getDouble("yaw"),
        result.getDouble("pitch"));
  }
}
