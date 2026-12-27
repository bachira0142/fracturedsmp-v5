package com.fracturedsmp.modules.warps;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.storage.StorageProvider;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;

/** Async warp repository with case-insensitive names. */
public final class WarpService {
  public record Warp(
      String name,
      String world,
      double x,
      double y,
      double z,
      double yaw,
      double pitch,
      long costCents,
      int cooldownSeconds,
      String displayName,
      String createdBy,
      long createdAt) {}

  private final StorageProvider storage;

  public WarpService(FracturedSMPPlugin plugin, StorageProvider storage) {
    this.storage = storage;
  }

  public CompletableFuture<List<Warp>> list() {
    return storage.query(
        connection -> {
          List<Warp> warps = new ArrayList<>();
          try (PreparedStatement statement =
                  connection.prepareStatement(
                      "SELECT name, world, x, y, z, yaw, pitch, cost_cents, "
                          + "cooldown_seconds, display_name, created_by, created_at "
                          + "FROM warps ORDER BY name ASC");
              ResultSet result = statement.executeQuery()) {
            while (result.next()) {
              warps.add(read(result));
            }
          }
          return warps;
        });
  }

  public CompletableFuture<Optional<Warp>> find(String name) {
    return storage.query(
        connection -> {
          try (PreparedStatement statement =
              connection.prepareStatement(
                  "SELECT name, world, x, y, z, yaw, pitch, cost_cents, "
                      + "cooldown_seconds, display_name, created_by, created_at "
                      + "FROM warps WHERE LOWER(name) = LOWER(?)")) {
            statement.setString(1, name);
            try (ResultSet result = statement.executeQuery()) {
              return result.next() ? Optional.of(read(result)) : Optional.<Warp>empty();
            }
          }
        });
  }

  public CompletableFuture<Boolean> create(
      String name,
      Location location,
      long costCents,
      int cooldownSeconds,
      String displayName,
      String creator) {
    String world = location.getWorld() == null ? "world" : location.getWorld().getName();
    return storage.transaction(
        connection -> {
          try (PreparedStatement check =
              connection.prepareStatement("SELECT 1 FROM warps WHERE LOWER(name) = LOWER(?)")) {
            check.setString(1, name);
            try (ResultSet result = check.executeQuery()) {
              if (result.next()) {
                return false;
              }
            }
          }
          try (PreparedStatement statement =
              connection.prepareStatement(
                  "INSERT INTO warps (name, world, x, y, z, yaw, pitch, cost_cents, "
                      + "cooldown_seconds, display_name, created_by, created_at) "
                      + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)")) {
            statement.setString(1, name);
            statement.setString(2, world);
            statement.setDouble(3, location.getX());
            statement.setDouble(4, location.getY());
            statement.setDouble(5, location.getZ());
            statement.setFloat(6, location.getYaw());
            statement.setFloat(7, location.getPitch());
            statement.setLong(8, costCents);
            statement.setInt(9, Math.max(0, cooldownSeconds));
            statement.setString(10, displayName);
            statement.setString(11, creator);
            statement.setLong(12, System.currentTimeMillis());
            return statement.executeUpdate() > 0;
          }
        });
  }

  public CompletableFuture<Boolean> delete(String name) {
    return storage.transaction(
        connection -> {
          try (PreparedStatement statement =
              connection.prepareStatement("DELETE FROM warps WHERE LOWER(name) = LOWER(?)")) {
            statement.setString(1, name);
            return statement.executeUpdate() > 0;
          }
        });
  }

  public Location location(Warp warp) {
    World world = Bukkit.getWorld(warp.world());
    if (world == null) {
      return null;
    }
    return new Location(
        world, warp.x(), warp.y(), warp.z(), (float) warp.yaw(), (float) warp.pitch());
  }

  private Warp read(ResultSet result) throws SQLException {
    return new Warp(
        result.getString("name"),
        result.getString("world"),
        result.getDouble("x"),
        result.getDouble("y"),
        result.getDouble("z"),
        result.getDouble("yaw"),
        result.getDouble("pitch"),
        result.getLong("cost_cents"),
        result.getInt("cooldown_seconds"),
        result.getString("display_name"),
        result.getString("created_by"),
        result.getLong("created_at"));
  }
}
