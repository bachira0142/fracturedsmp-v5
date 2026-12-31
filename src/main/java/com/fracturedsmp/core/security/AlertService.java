package com.fracturedsmp.core.security;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.permission.PermissionNodes;
import com.fracturedsmp.core.permission.PermissionRegistry;
import com.fracturedsmp.util.Text;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/** Sends security and staff notifications to online staff and the console. */
public final class AlertService {
  private final FracturedSMPPlugin plugin;
  private final PermissionRegistry permissions;

  public AlertService(FracturedSMPPlugin plugin, PermissionRegistry permissions) {
    this.plugin = plugin;
    this.permissions = permissions;
  }

  public void alert(String key, Object... placeholders) {
    Component message = plugin.messages().get(key, placeholders);
    Component full = plugin.messages().prefix().append(Component.space()).append(message);
    Bukkit.getConsoleSender().sendMessage(full);
    for (Player player : Bukkit.getOnlinePlayers()) {
      if (permissions.has(player, PermissionNodes.STAFF_ALERT)) {
        player.sendMessage(full);
        plugin
            .feedback()
            .sound(player, com.fracturedsmp.core.config.SoundProfile.Event.NOTIFICATION);
      }
    }
    if (plugin.config().debug()) {
      plugin.getLogger().info("[alert] " + Text.plain(full));
    }
  }
}
