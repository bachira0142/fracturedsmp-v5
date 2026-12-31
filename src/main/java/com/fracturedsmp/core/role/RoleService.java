package com.fracturedsmp.core.role;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.permission.PermissionRegistry;
import com.fracturedsmp.core.player.PlayerDirectory;
import com.fracturedsmp.storage.StorageProvider;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/**
 * Role resolver with three roles (leader, admin, member). roles.yml player lists are the source of
 * truth: they are synced to the database on startup, reload and when a player joins.
 */
public final class RoleService {
  public record RoleAssignment(String playerName, UUID playerId, Role role) {}

  public record RoleChangeResult(boolean changed, Set<Role> roles) {}

  private final FracturedSMPPlugin plugin;
  private final StorageProvider storage;
  private final RoleConfig config;
  private final PlayerDirectory directory;
  private final Map<UUID, Set<Role>> cache = new ConcurrentHashMap<>();
  private final Set<UUID> loaded = ConcurrentHashMap.newKeySet();
  private PermissionRegistry permissions;

  public RoleService(
      FracturedSMPPlugin plugin,
      StorageProvider storage,
      RoleConfig config,
      PlayerDirectory directory) {
    this.plugin = plugin;
    this.storage = storage;
    this.config = config;
    this.directory = directory;
  }

  public void setPermissionRegistry(PermissionRegistry permissions) {
    this.permissions = permissions;
  }

  public RoleConfig config() {
    return config;
  }

  public boolean isLoaded(UUID uuid) {
    return loaded.contains(uuid);
  }

  /** Effective roles. Every player is at least a member. */
  public Set<Role> roles(UUID uuid) {
    Set<Role> roles = cache.get(uuid);
    if (roles == null || roles.isEmpty()) {
      return Set.of(Role.MEMBER);
    }
    return Set.copyOf(roles);
  }

  public Role primaryRole(UUID uuid) {
    return Role.highest(roles(uuid));
  }

  public boolean hasRole(UUID uuid, Role role) {
    return roles(uuid).contains(role);
  }

  public boolean isLeader(UUID uuid) {
    return hasRole(uuid, Role.LEADER);
  }

  public boolean isCoOwner(UUID uuid) {
    return hasRole(uuid, Role.CO_OWNER);
  }

  /** Loads the role for a joining player. roles.yml wins over the stored row; UUID wins first. */
  public CompletableFuture<Set<Role>> load(UUID uuid, String name) {
    Optional<Role> configured = config.configuredRoleFor(uuid, name);
    return storage
        .query(connection -> readRoles(connection, uuid))
        .thenCompose(
            stored -> {
              Role current = Role.highest(stored);
              if (configured.isPresent() && configured.get() != current) {
                return replaceRole(uuid, configured.get())
                    .thenApply(ignored -> Set.of(configured.get()));
              }
              return CompletableFuture.completedFuture(Set.of(current));
            })
        .thenApply(
            roles -> {
              cache.put(uuid, roles);
              loaded.add(uuid);
              return roles;
            });
  }

  public void unload(UUID uuid) {
    cache.remove(uuid);
    loaded.remove(uuid);
  }

  public CompletableFuture<RoleChangeResult> addRole(UUID target, Role role, UUID actor) {
    return storage
        .transaction(
            connection -> {
              Set<Role> previous = readRoles(connection, target);
              Role current = Role.highest(previous);
              if (previous.size() == 1 && current == role) {
                return new RoleChangeResult(false, Set.of(role));
              }
              replaceRole(connection, target, role, actor);
              return new RoleChangeResult(true, Set.of(role));
            })
        .thenApply(
            result -> {
              cache.put(target, result.roles());
              loaded.add(target);
              afterChange(target);
              return result;
            });
  }

  public CompletableFuture<RoleChangeResult> removeRole(UUID target, Role role, UUID actor) {
    return storage
        .transaction(
            connection -> {
              Set<Role> previous = readRoles(connection, target);
              if (!previous.contains(role)) {
                return new RoleChangeResult(false, Set.of(Role.highest(previous)));
              }
              try (PreparedStatement statement =
                  connection.prepareStatement(
                      "DELETE FROM player_roles WHERE uuid = ? AND role = ?")) {
                statement.setString(1, target.toString());
                statement.setString(2, role.id());
                statement.executeUpdate();
              }
              Set<Role> remaining = readRoles(connection, target);
              if (remaining.isEmpty()) {
                replaceRole(connection, target, Role.MEMBER, actor);
                return new RoleChangeResult(true, Set.of(Role.MEMBER));
              }
              return new RoleChangeResult(true, Set.of(Role.highest(remaining)));
            })
        .thenApply(
            result -> {
              cache.put(target, result.roles());
              loaded.add(target);
              if (result.changed()) {
                afterChange(target);
              }
              return result;
            });
  }

  private void afterChange(UUID target) {
    plugin
        .scheduler()
        .sync(
            () -> {
              Player player = Bukkit.getPlayer(target);
              if (player != null && permissions != null) {
                permissions.refresh(player);
              }
              plugin.refreshNametags();
            });
  }

  private CompletableFuture<Void> replaceRole(UUID target, Role role) {
    return storage
        .transaction(
            connection -> {
              replaceRole(connection, target, role, null);
              return null;
            })
        .thenApply(ignored -> null);
  }

  private void replaceRole(Connection connection, UUID target, Role role, UUID actor)
      throws SQLException {
    try (PreparedStatement delete =
        connection.prepareStatement("DELETE FROM player_roles WHERE uuid = ?")) {
      delete.setString(1, target.toString());
      delete.executeUpdate();
    }
    try (PreparedStatement insert =
        connection.prepareStatement(
            "INSERT INTO player_roles (uuid, role, granted_by, granted_at) VALUES (?, ?, ?, ?)")) {
      insert.setString(1, target.toString());
      insert.setString(2, role.id());
      insert.setString(3, actor == null ? null : actor.toString());
      insert.setLong(4, System.currentTimeMillis());
      insert.executeUpdate();
    }
  }

  private Set<Role> readRoles(Connection connection, UUID uuid) throws SQLException {
    Set<Role> roles = EnumSet.noneOf(Role.class);
    try (PreparedStatement statement =
        connection.prepareStatement("SELECT role FROM player_roles WHERE uuid = ?")) {
      statement.setString(1, uuid.toString());
      try (ResultSet result = statement.executeQuery()) {
        while (result.next()) {
          Role.fromId(result.getString("role")).ifPresent(roles::add);
        }
      }
    }
    return roles;
  }

  /**
   * Synchronises roles.yml player lists to the database. Called on startup, /corereload and after
   * /role changes. Names that are not in the player database yet are logged and applied on join.
   * Database work and directory lookups run off the main thread.
   */
  public CompletableFuture<Void> syncFromConfig() {
    Map<String, Role> configured = config.configuredAssignments();
    Map<UUID, Role> configuredUuids = config.configuredUuidAssignments();
    List<CompletableFuture<Map.Entry<UUID, Role>>> lookups = new ArrayList<>();
    for (Map.Entry<UUID, Role> entry : configuredUuids.entrySet()) {
      lookups.add(CompletableFuture.completedFuture(Map.entry(entry.getKey(), entry.getValue())));
    }
    for (Map.Entry<String, Role> entry : configured.entrySet()) {
      String name = entry.getKey();
      Role role = entry.getValue();
      Optional<Player> online =
          Optional.ofNullable(Bukkit.getPlayerExact(name))
              .filter(player -> player.getName().equals(name));
      if (online.isPresent()) {
        lookups.add(CompletableFuture.completedFuture(Map.entry(online.get().getUniqueId(), role)));
        continue;
      }
      lookups.add(
          directory
              .findByExactName(name)
              .handle((result, error) -> error == null ? result : Optional.<UUID>empty())
              .thenApply(
                  result -> {
                    if (result.isEmpty()) {
                      plugin
                          .getLogger()
                          .warning(
                              "roles.yml lists '"
                                  + name
                                  + "' under "
                                  + role.id()
                                  + " but the player is not known yet; the role applies when they"
                                  + " join");
                      return null;
                    }
                    return Map.entry(result.get(), role);
                  }));
    }
    return CompletableFuture.allOf(lookups.toArray(new CompletableFuture[0]))
        .thenCompose(
            ignored -> {
              Map<UUID, Role> desired = new LinkedHashMap<>();
              // UUID entries first so a UUID entry wins over a name entry for the same account.
              for (Map.Entry<UUID, Role> entry : configuredUuids.entrySet()) {
                desired.put(entry.getKey(), entry.getValue());
              }
              for (CompletableFuture<Map.Entry<UUID, Role>> lookup : lookups) {
                Map.Entry<UUID, Role> entry = lookup.join();
                if (entry == null) {
                  continue;
                }
                desired.merge(
                    entry.getKey(),
                    entry.getValue(),
                    (left, right) ->
                        config.priority(left) >= config.priority(right) ? left : right);
              }
              return storage
                  .transaction(
                      connection -> {
                        try (PreparedStatement delete =
                            connection.prepareStatement("DELETE FROM player_roles")) {
                          delete.executeUpdate();
                        }
                        try (PreparedStatement insert =
                            connection.prepareStatement(
                                "INSERT INTO player_roles (uuid, role, granted_by, granted_at) "
                                    + "VALUES (?, ?, ?, ?)")) {
                          for (Map.Entry<UUID, Role> entry : desired.entrySet()) {
                            insert.setString(1, entry.getKey().toString());
                            insert.setString(2, entry.getValue().id());
                            insert.setString(3, null);
                            insert.setLong(4, System.currentTimeMillis());
                            insert.addBatch();
                          }
                          insert.executeBatch();
                        }
                        return null;
                      })
                  .thenRun(
                      () -> {
                        for (UUID uuid : new ArrayList<>(cache.keySet())) {
                          Role role = desired.get(uuid);
                          cache.put(uuid, Set.of(role == null ? Role.MEMBER : role));
                        }
                        for (Map.Entry<UUID, Role> entry : desired.entrySet()) {
                          cache.put(entry.getKey(), Set.of(entry.getValue()));
                          loaded.add(entry.getKey());
                        }
                        plugin
                            .scheduler()
                            .sync(
                                () -> {
                                  if (permissions != null) {
                                    permissions.refreshAll();
                                  }
                                  plugin.refreshNametags();
                                });
                      });
            })
        .exceptionally(
            error -> {
              plugin.getLogger().severe("Could not sync roles.yml: " + error.getMessage());
              return null;
            });
  }

  public CompletableFuture<List<RoleAssignment>> listAssignments() {
    return storage.query(
        connection -> {
          try (PreparedStatement statement =
                  connection.prepareStatement(
                      "SELECT p.uuid, p.name, pr.role FROM player_roles pr "
                          + "LEFT JOIN players p ON p.uuid = pr.uuid ORDER BY p.name, pr.role");
              ResultSet result = statement.executeQuery()) {
            List<RoleAssignment> assignments = new ArrayList<>();
            while (result.next()) {
              String uuid = result.getString("uuid");
              String name = result.getString("name");
              Role.fromId(result.getString("role"))
                  .ifPresent(
                      role ->
                          assignments.add(
                              new RoleAssignment(
                                  name == null ? "unknown" : name, UUID.fromString(uuid), role)));
            }
            return assignments;
          }
        });
  }

  public CompletableFuture<Set<Role>> loadAssignments(UUID uuid) {
    return storage.query(connection -> readRoles(connection, uuid));
  }

  public Set<String> permissionsFor(UUID uuid) {
    return PermissionResolver.union(roles(uuid), config.definitions());
  }

  public String displayRoles(UUID uuid) {
    Role role = primaryRole(uuid);
    return config.display(role);
  }

  public int onlineStaffCount() {
    int count = 0;
    for (Player player : Bukkit.getOnlinePlayers()) {
      if (roles(player.getUniqueId()).stream().anyMatch(Role::isStaff)) {
        count++;
      }
    }
    return count;
  }

  public Optional<Player> onlinePlayerByName(String name) {
    for (Player player : Bukkit.getOnlinePlayers()) {
      if (player.getName().equalsIgnoreCase(name)) {
        return Optional.of(player);
      }
    }
    return Optional.empty();
  }

  public CompletableFuture<Optional<UUID>> resolveTarget(String name) {
    Optional<Player> online = onlinePlayerByName(name);
    if (online.isPresent()) {
      return CompletableFuture.completedFuture(Optional.of(online.get().getUniqueId()));
    }
    return directory.findByName(name);
  }

  public List<UUID> cachedPlayers() {
    return List.copyOf(cache.keySet());
  }

  public void clearCache() {
    cache.clear();
    loaded.clear();
  }
}
