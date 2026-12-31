package com.fracturedsmp.modules.menu;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.ui.GuiLayout;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.core.ui.Menu;
import com.fracturedsmp.modules.auction.AuctionBrowseMenu;
import com.fracturedsmp.modules.auction.AuctionHouseModule;
import com.fracturedsmp.modules.clans.ClanMenu;
import com.fracturedsmp.modules.clans.ClanModule;
import com.fracturedsmp.modules.homes.HomesMenu;
import com.fracturedsmp.modules.homes.HomesModule;
import com.fracturedsmp.modules.kits.KitsMenu;
import com.fracturedsmp.modules.kits.KitsModule;
import com.fracturedsmp.modules.sell.SellMenu;
import com.fracturedsmp.modules.sell.SellModule;
import com.fracturedsmp.modules.settings.SettingsMenu;
import com.fracturedsmp.modules.warps.WarpsMenu;
import com.fracturedsmp.modules.warps.WarpsModule;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;

/** /menu hub: every player menu in one place. */
public final class MenuHubMenu extends Menu {
  private record Entry(String id, Material material, int fallbackSlot, Consumer<Player> action) {}

  private final GuiLayout layout;
  private final Map<Integer, Consumer<Player>> buttons = new LinkedHashMap<>();

  public MenuHubMenu(FracturedSMPPlugin plugin) {
    super(
        plugin,
        new GuiLayout(plugin, "menu").title(plugin.messages().get("hub.title")),
        new GuiLayout(plugin, "menu").size(36));
    this.layout = new GuiLayout(plugin, "menu");
    useLayout(layout);
    GuiTheme.frame(this);
    GuiTheme.fillBackground(this);
    GuiTheme.simpleNavigation(this, plugin);
    register("shop", Material.GOLD_INGOT, 11, player -> new ShopMenu(plugin).open(player));
    register(
        "sell",
        Material.CHEST,
        12,
        player ->
            sellModule(plugin).ifPresent(module -> new SellMenu(plugin, module).open(player)));
    register(
        "auction",
        Material.DIAMOND,
        13,
        player ->
            plugin
                .moduleManager()
                .module("auctionhouse")
                .filter(AuctionHouseModule.class::isInstance)
                .map(AuctionHouseModule.class::cast)
                .ifPresent(
                    module -> new AuctionBrowseMenu(plugin, module.service(), null).open(player)));
    register(
        "homes",
        Material.RED_BED,
        14,
        player ->
            plugin
                .moduleManager()
                .module("homes")
                .filter(HomesModule.class::isInstance)
                .map(HomesModule.class::cast)
                .ifPresent(module -> new HomesMenu(plugin, module.service(), module).open(player)));
    register(
        "warps",
        Material.ENDER_PEARL,
        15,
        player ->
            plugin
                .moduleManager()
                .module("warps")
                .filter(WarpsModule.class::isInstance)
                .map(WarpsModule.class::cast)
                .ifPresent(module -> new WarpsMenu(plugin, module).open(player)));
    register(
        "kits",
        Material.IRON_CHESTPLATE,
        20,
        player ->
            plugin
                .moduleManager()
                .module("kits")
                .filter(KitsModule.class::isInstance)
                .map(KitsModule.class::cast)
                .ifPresent(module -> new KitsMenu(plugin, module.service()).open(player)));
    register(
        "clans",
        Material.NETHER_STAR,
        21,
        player ->
            plugin
                .moduleManager()
                .module("clans")
                .filter(ClanModule.class::isInstance)
                .map(ClanModule.class::cast)
                .ifPresent(module -> new ClanMenu(plugin, module).open(player)));
    register("settings", Material.COMPARATOR, 22, player -> new SettingsMenu(plugin).open(player));
  }

  private void register(String id, Material material, int fallbackSlot, Consumer<Player> action) {
    if (!layout.isButtonEnabled(id)) {
      return;
    }
    int slot = layout.slot(id, fallbackSlot);
    buttons.put(slot, action);
    set(
        slot,
        layout.button(
            id,
            material,
            plugin.messages().get("hub." + id + ".name"),
            plugin.messages().getList("hub." + id + ".lore")));
  }

  static java.util.Optional<SellModule> sellModule(FracturedSMPPlugin plugin) {
    return plugin
        .moduleManager()
        .module("sell")
        .filter(SellModule.class::isInstance)
        .map(SellModule.class::cast);
  }

  @Override
  public void handleClick(Player player, int slot, ClickType clickType, InventoryClickEvent event) {
    if (slot == GuiTheme.backSlot(this) || slot == GuiTheme.closeSlot(this)) {
      player.closeInventory();
      return;
    }
    Consumer<Player> action = buttons.get(slot);
    if (action == null) {
      return;
    }
    player.closeInventory();
    plugin.scheduler().sync(() -> action.accept(player));
  }

  @Override
  public void onClose(Player player) {}
}
