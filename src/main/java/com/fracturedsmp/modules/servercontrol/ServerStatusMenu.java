package com.fracturedsmp.modules.servercontrol;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.module.ModuleManager;
import com.fracturedsmp.core.ui.GuiLayout;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.core.ui.Menu;
import java.util.Locale;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;

/** Read-only snapshot of the metrics staff need most often. */
public final class ServerStatusMenu extends Menu {
  private final GuiLayout layout;

  public ServerStatusMenu(FracturedSMPPlugin plugin) {
    super(
        plugin,
        new GuiLayout(plugin, "serverstatus").title(plugin.messages().raw("gui.status.title")),
        new GuiLayout(plugin, "serverstatus").size(27));
    this.layout = new GuiLayout(plugin, "serverstatus");
    useLayout(layout);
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
    place(
        "tps", 10, metric(plugin, "tps", Material.CLOCK, "gui.status.tps", "tps", format(tpsNow)));
    place(
        "mspt",
        11,
        metric(
            plugin,
            "mspt",
            Material.COMPARATOR,
            "gui.status.mspt",
            "mspt",
            format(Bukkit.getAverageTickTime())));
    place(
        "memory",
        12,
        metric(
            plugin, "memory", Material.SLIME_BALL, "gui.status.memory", "used", used, "max", max));
    place(
        "players",
        13,
        metric(
            plugin,
            "players",
            Material.PLAYER_HEAD,
            "gui.status.players",
            "online",
            Bukkit.getOnlinePlayers().size(),
            "max",
            Bukkit.getMaxPlayers()));
    place(
        "chunks",
        14,
        metric(plugin, "chunks", Material.GRASS_BLOCK, "gui.status.chunks", "chunks", chunks));
    place(
        "storage",
        15,
        metric(
            plugin,
            "storage",
            Material.CHEST,
            "gui.status.storage",
            "type",
            plugin.storage().type().id(),
            "healthy",
            plugin.storage().isHealthy()));
    place(
        "modules",
        16,
        metric(
            plugin,
            "modules",
            Material.REDSTONE,
            "gui.status.modules",
            "enabled",
            enabledModules,
            "total",
            plugin.moduleManager().statuses().size()));
  }

  private void place(String id, int fallbackSlot, ItemStack item) {
    if (item != null) {
      set(layout.slot(id, fallbackSlot), item);
    }
  }

  private ItemStack metric(
      FracturedSMPPlugin plugin,
      String id,
      Material fallbackMaterial,
      String key,
      Object... placeholders) {
    if (!layout.isButtonEnabled(id)) {
      return null;
    }
    return layout.button(
        id,
        fallbackMaterial,
        plugin.messages().get(key + ".name", placeholders),
        plugin.messages().getList(key + ".lore", placeholders),
        placeholders);
  }

  private static String format(double value) {
    return String.format(Locale.ROOT, "%.2f", value);
  }

  @Override
  public void handleClick(Player player, int slot, ClickType clickType, InventoryClickEvent event) {
    if (slot == GuiTheme.backSlot(this) || slot == GuiTheme.closeSlot(this)) {
      player.closeInventory();
    }
  }
}
