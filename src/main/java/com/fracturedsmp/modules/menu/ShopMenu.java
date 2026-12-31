package com.fracturedsmp.modules.menu;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.mailbox.MailboxMenu;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.core.ui.Menu;
import com.fracturedsmp.modules.auction.AuctionBrowseMenu;
import com.fracturedsmp.modules.auction.AuctionHouseModule;
import com.fracturedsmp.modules.orders.OrdersMenu;
import com.fracturedsmp.modules.orders.OrdersModule;
import com.fracturedsmp.modules.sell.SellMenu;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;

/** Shop links: auction house, buy orders, sell items and mailbox. */
public final class ShopMenu extends Menu {
  private final Map<Integer, Consumer<Player>> buttons = new LinkedHashMap<>();

  public ShopMenu(FracturedSMPPlugin plugin) {
    super(
        plugin,
        new com.fracturedsmp.core.ui.GuiLayout(plugin, "shop")
            .title(plugin.messages().get("hub.shop.title")),
        new com.fracturedsmp.core.ui.GuiLayout(plugin, "shop").size(27));
    com.fracturedsmp.core.ui.GuiLayout layout =
        new com.fracturedsmp.core.ui.GuiLayout(plugin, "shop");
    useLayout(layout);
    GuiTheme.frame(this);
    GuiTheme.fillBackground(this);
    GuiTheme.simpleNavigation(this, plugin);
    register(
        layout,
        "auction",
        Material.DIAMOND,
        11,
        plugin.messages().get("hub.auction.name"),
        plugin.messages().getList("hub.auction.lore"),
        player ->
            plugin
                .moduleManager()
                .module("auctionhouse")
                .filter(AuctionHouseModule.class::isInstance)
                .map(AuctionHouseModule.class::cast)
                .ifPresent(
                    module -> new AuctionBrowseMenu(plugin, module.service(), null).open(player)));
    register(
        layout,
        "orders",
        Material.PAPER,
        12,
        plugin.messages().get("hub.orders.name"),
        plugin.messages().getList("hub.orders.lore"),
        player ->
            plugin
                .moduleManager()
                .module("orders")
                .filter(OrdersModule.class::isInstance)
                .map(OrdersModule.class::cast)
                .ifPresent(module -> new OrdersMenu(plugin, module.service()).open(player)));
    register(
        layout,
        "sell-items",
        Material.CHEST,
        14,
        plugin.messages().get("hub.sell.name"),
        plugin.messages().getList("hub.sell.lore"),
        player ->
            MenuHubMenu.sellModule(plugin)
                .ifPresent(module -> new SellMenu(plugin, module).open(player)));
    register(
        layout,
        "mailbox",
        Material.CHEST_MINECART,
        15,
        plugin.messages().get("hub.mailbox.name"),
        plugin.messages().getList("hub.mailbox.lore"),
        player -> new MailboxMenu(plugin).open(player));
  }

  private void register(
      com.fracturedsmp.core.ui.GuiLayout layout,
      String id,
      Material material,
      int fallbackSlot,
      Component fallbackName,
      java.util.List<Component> fallbackLore,
      Consumer<Player> action) {
    int slot = layout.slot(id, fallbackSlot);
    buttons.put(slot, action);
    set(slot, layout.button(id, material, fallbackName, fallbackLore));
  }

  @Override
  public void handleClick(Player player, int slot, ClickType clickType, InventoryClickEvent event) {
    if (slot == GuiTheme.backSlot(this)) {
      player.closeInventory();
      plugin.scheduler().sync(() -> new MenuHubMenu(plugin).open(player));
      return;
    }
    if (slot == GuiTheme.closeSlot(this)) {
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
}
