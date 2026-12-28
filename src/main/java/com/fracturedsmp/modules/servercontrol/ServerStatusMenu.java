package com.fracturedsmp.modules.servercontrol;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.module.ModuleManager;
import com.fracturedsmp.core.ui.GuiItems;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.core.ui.Menu;
import java.util.Locale;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;

/** Read-only snapshot of the metrics staff need most often. */
public final class ServerStatusMenu extends Menu {
  public ServerStatusMenu(FracturedSMPPlugin plugin) {
    super(plugin, plugin.messages().get("gui.status.title"), 27);
    GuiTheme.frame(this);
    GuiTheme.fillBackground(this);
    GuiTheme.simpleNavigation(this, plugin);
    double[] tps = Bukkit.getTPS();
    double tpsNow = tps.length > 0 ? Math.min(20.0, tps[0]) : 20.0;
    Runtime runtime = Runtime.getRuntime();
    long used = (runtime.totalMemory() - runtime.freeMemory()) / (1024 * 1024);
    long max = runtime.maxMemory() / (1024 * 1024);
    int chunks =
        Bukkit.getWorlds().stream().mapToInt(world -> world.getLoadedChunks().length).sum();
    long enabledModules =
        plugin.moduleManager().statuses().stream()
            .filter(ModuleManager.ModuleStatus::enabled)
            .count();
    set(
        10,
        GuiItems.item(
            plugin,
            Material.CLOCK,
            "gui.status.tps",
            "tps",
            String.format(Locale.ROOT, "%.2f", tpsNow)));
    set(
        11,
        GuiItems.item(
            plugin,
            Material.COMPARATOR,
            "gui.status.mspt",
            "mspt",
            String.format(Locale.ROOT, "%.2f", Bukkit.getAverageTickTime())));
    set(
        12,
        GuiItems.item(plugin, Material.SLIME_BALL, "gui.status.memory", "used", used, "max", max));
    set(
        13,
        GuiItems.item(
            plugin,
            Material.PLAYER_HEAD,
            "gui.status.players",
            "online",
            Bukkit.getOnlinePlayers().size(),
            "max",
            Bukkit.getMaxPlayers()));
    set(14, GuiItems.item(plugin, Material.GRASS_BLOCK, "gui.status.chunks", "chunks", chunks));
    set(
        15,
        GuiItems.item(
            plugin,
            Material.CHEST,
            "gui.status.storage",
            "type",
            plugin.storage().type().id(),
            "healthy",
            plugin.storage().isHealthy()));
    set(
        16,
        GuiItems.item(
            plugin,
            Material.REDSTONE,
            "gui.status.modules",
            "enabled",
            enabledModules,
            "total",
            plugin.moduleManager().statuses().size()));
  }

  @Override
  public void handleClick(Player player, int slot, ClickType clickType, InventoryClickEvent event) {
    if (slot == GuiTheme.backSlot(this) || slot == GuiTheme.closeSlot(this)) {
      player.closeInventory();
    }
  }
}
