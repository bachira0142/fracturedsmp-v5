package com.fracturedsmp.core.hook;

import java.util.UUID;
import net.luckperms.api.LuckPerms;
import net.luckperms.api.LuckPermsProvider;
import net.luckperms.api.model.user.User;
import org.bukkit.Bukkit;

/**
 * Optional LuckPerms bridge. FracturedSMP never requires LuckPerms: when it is present, direct
 * LuckPerms permissions are unioned with role permissions; when absent, the hook is inert.
 */
public final class LuckPermsHook {
  private final boolean present;
  private LuckPerms luckPerms;

  public LuckPermsHook() {
    boolean detected = Bukkit.getPluginManager().getPlugin("LuckPerms") != null;
    if (detected) {
      try {
        this.luckPerms = LuckPermsProvider.get();
      } catch (RuntimeException | LinkageError error) {
        detected = false;
        this.luckPerms = null;
      }
    }
    this.present = detected;
  }

  public boolean isPresent() {
    return present;
  }

  public boolean hasPermission(UUID uuid, String node) {
    if (!present || luckPerms == null) {
      return false;
    }
    try {
      User user = luckPerms.getUserManager().getUser(uuid);
      if (user == null) {
        return false;
      }
      return user.getCachedData().getPermissionData().checkPermission(node).asBoolean();
    } catch (RuntimeException exception) {
      return false;
    }
  }
}
