package com.fracturedsmp.core.permission;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.hook.LuckPermsHook;
import com.fracturedsmp.core.role.PermissionResolver;
import com.fracturedsmp.core.role.Role;
import com.fracturedsmp.core.role.RoleConfig;
import com.fracturedsmp.core.role.RoleService;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.permissions.PermissionAttachment;

/**
 * The only permission gate for module commands. A player's access is the union of assigned role
 * permissions, public player permissions, and (when installed) LuckPerms permissions.
 */
public final class PermissionRegistry {
  private final FracturedSMPPlugin plugin;
  private final RoleService roles;
  private final RoleConfig roleConfig;
  private final LuckPermsHook luckPerms;
  private final Map<UUID, PermissionAttachment> attachments = new HashMap<>();

  public PermissionRegistry(
      FracturedSMPPlugin plugin,
      RoleService roles,
      RoleConfig roleConfig,
      LuckPermsHook luckPerms) {
    this.plugin = plugin;
    this.roles = roles;
    this.roleConfig = roleConfig;
    this.luckPerms = luckPerms;
  }

  public boolean has(CommandSender sender, String node) {
    if (!(sender instanceof Player player)) {
      return true;
    }
    return has(player, node);
  }

  public boolean has(Player player, String node) {
    if (player == null || node == null) {
      return false;
    }
    UUID uuid = player.getUniqueId();
    if (player.isOp() || roles.isLeader(uuid)) {
      return true;
    }
    if (PermissionNodes.PUBLIC.contains(node)) {
      return true;
    }
    if (PermissionResolver.matches(roles.permissionsFor(uuid), node)) {
      return true;
    }
    if (player.hasPermission(node)) {
      return true;
    }
    return luckPerms.isPresent() && luckPerms.hasPermission(uuid, node);
  }

  public boolean isStaff(Player player) {
    return player != null && has(player, PermissionNodes.STAFF);
  }

  public boolean isLeader(Player player) {
    return player != null && roles.isLeader(player.getUniqueId());
  }

  /** Applies Bukkit permission attachments so command visibility and tab completion match roles. */
  public void refresh(Player player) {
    UUID uuid = player.getUniqueId();
    PermissionAttachment previous = attachments.remove(uuid);
    if (previous != null) {
      try {
        player.removeAttachment(previous);
      } catch (IllegalArgumentException e) {
        plugin
            .getLogger()
            .fine(
                "Failed to remove previous permission attachment (player reconnected?): "
                    + e.getMessage());
      }
    }
    PermissionAttachment attachment = player.addAttachment(plugin);
    Set<String> granted = new HashSet<>(PermissionNodes.PUBLIC);
    if (roles.isLeader(uuid) || player.isOp()) {
      granted.addAll(PermissionNodes.ALL);
      granted.addAll(roleConfig.allGrantedPermissions());
    }
    granted.addAll(roles.permissionsFor(uuid));
    for (String permission : expandWildcards(granted)) {
      if (permission == null || permission.isBlank()) {
        continue;
      }
      attachment.setPermission(permission, true);
    }
    attachments.put(uuid, attachment);
    player.recalculatePermissions();
  }

  private Set<String> expandWildcards(Set<String> granted) {
    Set<String> result = new HashSet<>();
    Set<String> available = new HashSet<>(PermissionNodes.ALL);
    available.addAll(roleConfig.allGrantedPermissions());
    for (String permission : granted) {
      if (permission == null) {
        continue;
      }
      if (permission.equals("*")) {
        result.addAll(available);
        continue;
      }
      result.add(permission);
      if (permission.endsWith("*")) {
        String prefix = permission.substring(0, permission.length() - 1);
        for (String candidate : available) {
          if (candidate.startsWith(prefix)) {
            result.add(candidate);
          }
        }
      }
    }
    return result;
  }

  public void clear(Player player) {
    PermissionAttachment attachment = attachments.remove(player.getUniqueId());
    if (attachment != null) {
      try {
        player.removeAttachment(attachment);
      } catch (IllegalArgumentException e) {
        plugin
            .getLogger()
            .fine(
                "Failed to remove permission attachment (player disconnected?): " + e.getMessage());
      }
    }
  }

  public void refreshAll() {
    for (Player player : Bukkit.getOnlinePlayers()) {
      refresh(player);
    }
  }

  public Set<String> publicPermissions() {
    return PermissionNodes.PUBLIC;
  }

  public RoleService roles() {
    return roles;
  }

  public boolean isLeaderRole(UUID uuid) {
    return roles.hasRole(uuid, Role.LEADER);
  }
}
