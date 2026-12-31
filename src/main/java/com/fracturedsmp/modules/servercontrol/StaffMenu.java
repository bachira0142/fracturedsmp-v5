package com.fracturedsmp.modules.servercontrol;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.permission.PermissionNodes;
import com.fracturedsmp.core.ui.GuiItems;
import com.fracturedsmp.core.ui.GuiLayout;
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
 * Real-time staff control panel. Auto-refreshes TPS/MSPT, player count and toggle states while the
 * menu is open, so staff always see live server metrics.
 */
public final class StaffMenu extends Menu {
  private final ServerControlModule module;
  private final GuiLayout layout;
  private final int vanishSlot;
  private final int freezeSlot;
  private final int gamemodeSlot;
  private final int broadcastSlot;
  private final int lagreportSlot;
  private final int maintenanceSlot;
  private BukkitTask refreshTask;

  public StaffMenu(FracturedSMPPlugin plugin, ServerControlModule module) {
    super(
        plugin,
        new GuiLayout(plugin, "staff").title(plugin.messages().raw("gui.staff.title")),
        new GuiLayout(plugin, "staff").size(36));
    this.module = module;
    this.layout = new GuiLayout(plugin, "staff");
    useLayout(layout);
    this.vanishSlot = layout.slot("vanish", 19);
    this.freezeSlot = layout.slot("freeze", 20);
    this.gamemodeSlot = layout.slot("gamemode", 21);
    this.broadcastSlot = layout.slot("broadcast", 22);
    this.lagreportSlot = layout.slot("lagreport", 23);
    this.maintenanceSlot = layout.slot("maintenance", 24);
    GuiTheme.frame(this);
    GuiTheme.fillBackground(this);
    GuiTheme.simpleNavigation(this, plugin);
    render(plugin, module);
    startRefresh(plugin);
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
                0L,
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
        layout.slot("tps", 10),
        GuiItems.item(
            plugin,
            Material.CLOCK,
            "gui.staff.tps",
            "tps",
            String.format(Locale.ROOT, "%.2f", Math.min(20.0, tps.length > 0 ? tps[0] : 20.0))));
    set(
        layout.slot("mspt", 11),
        GuiItems.item(
            plugin,
            Material.BARRIER,
            "gui.staff.mspt",
            "mspt",
            String.format(Locale.ROOT, "%.2f", averageTickTime)));
    set(
        layout.slot("players", 12),
        GuiItems.item(
            plugin,
            Material.PLAYER_HEAD,
            "gui.staff.players",
            "online",
            Integer.toString(Bukkit.getOnlinePlayers().size()),
            "max",
            Integer.toString(Bukkit.getMaxPlayers())));
    boolean vanished =
        plugin.playerService().get(viewer.getUniqueId()).map(data -> data.vanished()).orElse(false);
    if (plugin.permissions().has(viewer, PermissionNodes.STAFF_VANISH)
        && layout.isButtonEnabled("vanish")) {
      set(
          vanishSlot,
          layout.button(
              "vanish",
              vanished ? Material.ENDER_EYE : Material.ENDER_PEARL,
              plugin.messages().get("gui.staff.vanish.name"),
              plugin
                  .messages()
                  .getList(
                      "gui.staff.vanish.lore",
                      "state",
                      plugin
                          .messages()
                          .get(vanished ? "settings.toggle-on" : "settings.toggle-off")),
              "state",
              plugin.messages().get(vanished ? "settings.toggle-on" : "settings.toggle-off")));
    }
    if (plugin.permissions().has(viewer, PermissionNodes.STAFF_FREEZE)
        && layout.isButtonEnabled("freeze")) {
      set(
          freezeSlot,
          layout.button(
              "freeze",
              Material.PACKED_ICE,
              plugin.messages().get("gui.staff.freeze.name"),
              plugin.messages().getList("gui.staff.freeze.lore")));
    }
    if (plugin.permissions().has(viewer, PermissionNodes.STAFF_GAMEMODE)
        && layout.isButtonEnabled("gamemode")) {
      set(
          gamemodeSlot,
          layout.button(
              "gamemode",
              Material.GRASS_BLOCK,
              plugin.messages().get("gui.staff.gamemode.name"),
              plugin
                  .messages()
                  .getList(
                      "gui.staff.gamemode.lore",
                      "mode",
                      viewer.getGameMode().name().toLowerCase(Locale.ROOT)),
              "mode",
              viewer.getGameMode().name().toLowerCase(Locale.ROOT)));
    }
    if (plugin.permissions().has(viewer, PermissionNodes.STAFF_BROADCAST)
        && layout.isButtonEnabled("broadcast")) {
      set(
          broadcastSlot,
          layout.button(
              "broadcast",
              Material.BELL,
              plugin.messages().get("gui.staff.broadcast.name"),
              plugin.messages().getList("gui.staff.broadcast.lore")));
    }
    if (plugin.permissions().has(viewer, PermissionNodes.STAFF_LAGREPORT)
        && layout.isButtonEnabled("lagreport")) {
      set(
          lagreportSlot,
          layout.button(
              "lagreport",
              Material.BOOK,
              plugin.messages().get("gui.staff.lagreport.name"),
              plugin.messages().getList("gui.staff.lagreport.lore")));
    }
    if (plugin.permissions().has(viewer, PermissionNodes.STAFF_MAINTENANCE)
        && layout.isButtonEnabled("maintenance")) {
      set(
          maintenanceSlot,
          layout.button(
              "maintenance",
              module.maintenanceEnabled() ? Material.REDSTONE_TORCH : Material.TORCH,
              plugin.messages().get("gui.staff.maintenance.name"),
              plugin
                  .messages()
                  .getList(
                      "gui.staff.maintenance.lore",
                      "state",
                      plugin
                          .messages()
                          .get(
                              module.maintenanceEnabled()
                                  ? "settings.toggle-on"
                                  : "settings.toggle-off")),
              "state",
              plugin
                  .messages()
                  .get(
                      module.maintenanceEnabled() ? "settings.toggle-on" : "settings.toggle-off")));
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
    if (slot == vanishSlot && layout.isButtonEnabled("vanish")) {
      if (plugin.permissions().has(player, PermissionNodes.STAFF_VANISH)) {
        plugin.vanish().toggle(player, player);
      }
    } else if (slot == freezeSlot && layout.isButtonEnabled("freeze")) {
      if (plugin.permissions().has(player, PermissionNodes.STAFF_FREEZE)) {
        new FreezeMenu(plugin, module).open(player);
      }
    } else if (slot == gamemodeSlot && layout.isButtonEnabled("gamemode")) {
      if (plugin.permissions().has(player, PermissionNodes.STAFF_GAMEMODE)) {
        player.setGameMode(next(player.getGameMode()));
        plugin
            .messages()
            .send(
                player,
                "staff.gamemode-self",
                "mode",
                player.getGameMode().name().toLowerCase(Locale.ROOT));
      }
    } else if (slot == broadcastSlot && layout.isButtonEnabled("broadcast")) {
      if (plugin.permissions().has(player, PermissionNodes.STAFF_BROADCAST)) {
        player.closeInventory();
        plugin.messages().send(player, "gui.staff.broadcast-hint");
      }
    } else if (slot == lagreportSlot && layout.isButtonEnabled("lagreport")) {
      if (plugin.permissions().has(player, PermissionNodes.STAFF_LAGREPORT)) {
        player.closeInventory();
        player.performCommand("lagreport");
      }
    } else if (slot == maintenanceSlot && layout.isButtonEnabled("maintenance")) {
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
