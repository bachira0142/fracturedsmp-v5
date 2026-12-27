package com.fracturedsmp.modules.servercontrol;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.permission.PermissionNodes;
import com.fracturedsmp.core.ui.GuiItems;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.core.ui.Menu;
import com.fracturedsmp.util.ItemBuilder;
import java.util.Locale;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.scheduler.BukkitTask;

/**
 * 36-slot real-time staff control panel. Auto-refreshes TPS/MSPT, player count and toggle states
 * while open, keeping every control cleanly inside the border frame.
 */
public final class StaffMenu extends Menu {
  private final ServerControlModule module;
  private BukkitTask refreshTask;

  public StaffMenu(FracturedSMPPlugin plugin, ServerControlModule module) {
    super(plugin, plugin.messages().get("gui.staff.title"), 36);
    this.module = module;
    GuiTheme.frame(this);
    GuiTheme.fillBackground(this);
    GuiTheme.simpleNavigation(this, plugin);
    startRefresh(plugin);
  }

  @Override
  public void open(Player player) {
    super.open(player);
    render(plugin, module);
  }

  private void startRefresh(FracturedSMPPlugin plugin) {
    refreshTask =
        plugin
            .scheduler()
            .timer(
                () -> {
                  if (getInventory().getViewers().isEmpty()) {
                    stopRefresh();
                    return;
                  }
                  render(plugin, module);
                },
                1L,
                20L);
  }

  private void render(FracturedSMPPlugin plugin, ServerControlModule module) {
    Player viewer = null;
    var viewers = getInventory().getViewers();
    if (!viewers.isEmpty() && viewers.getFirst() instanceof Player player) {
      viewer = player;
    }
    if (viewer == null) {
      return;
    }
    double[] tps = Bukkit.getTPS();
    double averageTickTime = Bukkit.getAverageTickTime();
    set(
        10,
        GuiItems.item(
            plugin,
            Material.CLOCK,
            "gui.staff.tps",
            "tps",
            String.format(Locale.ROOT, "%.2f", Math.min(20.0, tps.length > 0 ? tps[0] : 20.0))));
    set(
        11,
        GuiItems.item(
            plugin,
            Material.COMPARATOR,
            "gui.staff.mspt",
            "mspt",
            String.format(Locale.ROOT, "%.2f", averageTickTime)));
    set(
        12,
        GuiItems.item(
            plugin,
            Material.PLAYER_HEAD,
            "gui.staff.players",
            "online",
            Integer.toString(Bukkit.getOnlinePlayers().size()),
            "max",
            Integer.toString(Bukkit.getMaxPlayers())));
    boolean vanished = plugin.vanish().isVanished(viewer);
    if (plugin.permissions().has(viewer, PermissionNodes.STAFF_VANISH)) {
      set(
          13,
          GuiItems.item(
              plugin,
              vanished ? Material.ENDER_EYE : Material.ENDER_PEARL,
              "gui.staff.vanish",
              "state",
              plugin.messages().get(vanished ? "settings.toggle-on" : "settings.toggle-off")));
    }
    if (plugin.permissions().has(viewer, PermissionNodes.STAFF_FREEZE)) {
      set(14, GuiItems.item(plugin, Material.PACKED_ICE, "gui.staff.freeze"));
    }
    if (plugin.permissions().has(viewer, PermissionNodes.STAFF_GAMEMODE)) {
      set(
          15,
          GuiItems.item(
              plugin,
              Material.GRASS_BLOCK,
              "gui.staff.gamemode",
              "mode",
              viewer.getGameMode().name().toLowerCase(Locale.ROOT)));
    }
    if (plugin.permissions().has(viewer, PermissionNodes.STAFF_BROADCAST)) {
      set(16, GuiItems.item(plugin, Material.BELL, "gui.staff.broadcast"));
    }
    if (plugin.permissions().has(viewer, PermissionNodes.STAFF_LAGREPORT)) {
      set(21, GuiItems.item(plugin, Material.BOOK, "gui.staff.lagreport"));
    }
    if (plugin.permissions().has(viewer, PermissionNodes.STAFF_STATUS)) {
      set(22, GuiItems.item(plugin, Material.SPYGLASS, "gui.staff.status"));
    }
    if (plugin.permissions().has(viewer, PermissionNodes.STAFF_MAINTENANCE)) {
      set(
          23,
          GuiItems.item(
              plugin,
              module.maintenanceEnabled() ? Material.REDSTONE_TORCH : Material.TORCH,
              "gui.staff.maintenance",
              "state",
              module.maintenanceEnabled()
                  ? plugin.messages().get("settings.toggle-on")
                  : plugin.messages().get("settings.toggle-off")));
    }
  }

  public void stopRefresh() {
    if (refreshTask != null) {
      refreshTask.cancel();
      refreshTask = null;
    }
  }

  @Override
  public void onClose(Player player) {
    if (getInventory().getViewers().isEmpty()) {
      stopRefresh();
    }
  }

  @Override
  public void handleClick(Player player, int slot, ClickType clickType, InventoryClickEvent event) {
    if (slot == GuiTheme.backSlot(this) || slot == GuiTheme.closeSlot(this)) {
      player.closeInventory();
      return;
    }
    switch (slot) {
      case 13 -> {
        if (plugin.permissions().has(player, PermissionNodes.STAFF_VANISH)) {
          plugin.vanish().toggle(player, player);
          plugin.scheduler().syncLater(() -> render(plugin, module), 1L);
        }
      }
      case 14 -> {
        if (plugin.permissions().has(player, PermissionNodes.STAFF_FREEZE)) {
          new FreezeMenu(plugin, module).open(player);
        }
      }
      case 15 -> {
        if (plugin.permissions().has(player, PermissionNodes.STAFF_GAMEMODE)) {
          player.setGameMode(next(player.getGameMode()));
          plugin
              .messages()
              .send(
                  player,
                  "staff.gamemode-self",
                  "mode",
                  player.getGameMode().name().toLowerCase(Locale.ROOT));
          render(plugin, module);
        }
      }
      case 16 -> {
        if (plugin.permissions().has(player, PermissionNodes.STAFF_BROADCAST)) {
          player.closeInventory();
          plugin.messages().send(player, "gui.staff.broadcast-hint");
        }
      }
      case 21 -> {
        if (plugin.permissions().has(player, PermissionNodes.STAFF_LAGREPORT)) {
          player.closeInventory();
          player.performCommand("lagreport");
        }
      }
      case 22 -> {
        if (plugin.permissions().has(player, PermissionNodes.STAFF_STATUS)) {
          new ServerStatusMenu(plugin).open(player);
        }
      }
      case 23 -> {
        if (plugin.permissions().has(player, PermissionNodes.STAFF_MAINTENANCE)) {
          boolean next = !module.maintenanceEnabled();
          Component display =
              plugin
                  .messages()
                  .get("staff.maintenance-status", "state", next ? "enabled" : "disabled");
          plugin
              .confirmations()
              .confirm(
                  player,
                  new ItemBuilder(next ? Material.RED_CONCRETE : Material.LIME_CONCRETE)
                      .name(display)
                      .build(),
                  () -> module.setMaintenance(next, player));
        }
      }
      default -> {
        // Frame, background or empty slot.
      }
    }
  }

  private GameMode next(GameMode current) {
    return switch (current) {
      case SURVIVAL -> GameMode.CREATIVE;
      case CREATIVE -> GameMode.ADVENTURE;
      case ADVENTURE -> GameMode.SPECTATOR;
      case SPECTATOR -> GameMode.SURVIVAL;
      default -> GameMode.SURVIVAL;
    };
  }
}
