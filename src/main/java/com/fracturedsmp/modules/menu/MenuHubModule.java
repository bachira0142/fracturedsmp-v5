package com.fracturedsmp.modules.menu;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.command.CommandSpec;
import com.fracturedsmp.core.module.AbstractModule;
import com.fracturedsmp.core.module.ModuleInfo;
import com.fracturedsmp.core.permission.PermissionNodes;
import com.fracturedsmp.core.ui.GuiItems;
import com.fracturedsmp.modules.lobby.LobbyModule;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

/** /menu hub command and the locked lobby hotbar item. */
public final class MenuHubModule extends AbstractModule implements Listener {
  private final NamespacedKey itemKey;

  public MenuHubModule(FracturedSMPPlugin plugin) {
    super(plugin, new ModuleInfo("menu", "Menu Hub", "/menu hub and lobby hotbar item", true));
    this.itemKey = new NamespacedKey(plugin, "hub_item");
  }

  @Override
  protected void onEnable() {
    listen(this);
    command(
        CommandSpec.builder("menu")
            .permission(PermissionNodes.MENU_USE)
            .usage("menu")
            .root(context -> new MenuHubMenu(plugin).open(context.playerOrFail()))
            .build());
  }

  private ItemStack hubItem() {
    ItemStack item = GuiItems.item(plugin, Material.COMPASS, "gui.menu.item");
    if (item.getItemMeta() != null) {
      ItemMeta meta = item.getItemMeta();
      meta.getPersistentDataContainer().set(itemKey, PersistentDataType.BYTE, (byte) 1);
      item.setItemMeta(meta);
    }
    return item;
  }

  private boolean isHubItem(ItemStack item) {
    if (item == null || item.getType().isAir() || !item.hasItemMeta()) {
      return false;
    }
    return item.getItemMeta().getPersistentDataContainer().has(itemKey, PersistentDataType.BYTE);
  }

  private boolean inLobby(Player player) {
    if (plugin.moduleManager() == null || !plugin.moduleManager().isEnabled("lobby")) {
      return false;
    }
    return plugin
        .moduleManager()
        .module("lobby")
        .filter(LobbyModule.class::isInstance)
        .map(LobbyModule.class::cast)
        .map(module -> module.isLobby(player.getLocation()))
        .orElse(false);
  }

  private void updateItem(Player player) {
    if (player == null || !player.isOnline()) {
      return;
    }
    boolean shouldHave = inLobby(player);
    boolean has = false;
    for (int slot = 0; slot < player.getInventory().getSize(); slot++) {
      ItemStack item = player.getInventory().getItem(slot);
      if (isHubItem(item)) {
        if (!shouldHave) {
          player.getInventory().setItem(slot, null);
        } else {
          has = true;
        }
      }
    }
    if (shouldHave && !has) {
      player.getInventory().setItem(4, hubItem());
    }
  }

  @EventHandler(priority = EventPriority.MONITOR)
  public void onJoin(PlayerJoinEvent event) {
    Player player = event.getPlayer();
    plugin.scheduler().syncLater(() -> updateItem(player), 5L);
  }

  @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void onTeleport(PlayerTeleportEvent event) {
    Player player = event.getPlayer();
    plugin.scheduler().syncLater(() -> updateItem(player), 1L);
  }

  @EventHandler(priority = EventPriority.MONITOR)
  public void onRespawn(PlayerRespawnEvent event) {
    Player player = event.getPlayer();
    plugin.scheduler().syncLater(() -> updateItem(player), 2L);
  }

  @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
  public void onInteract(PlayerInteractEvent event) {
    Player player = event.getPlayer();
    ItemStack item = event.getItem();
    if (item == null || item.getType().isAir()) {
      item = player.getInventory().getItemInMainHand();
    }
    if (!isHubItem(item)) {
      return;
    }
    Action action = event.getAction();
    if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) {
      return;
    }
    event.setCancelled(true);
    if (!plugin.isAuthenticated(player)) {
      plugin.messages().sendActionBar(player, "auth.login-prompt");
      return;
    }
    new MenuHubMenu(plugin).open(player);
  }

  @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
  public void onDrop(PlayerDropItemEvent event) {
    if (isHubItem(event.getItemDrop().getItemStack())) {
      event.setCancelled(true);
    }
  }

  @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
  public void onSwap(PlayerSwapHandItemsEvent event) {
    if (isHubItem(event.getMainHandItem()) || isHubItem(event.getOffHandItem())) {
      event.setCancelled(true);
    }
  }

  @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
  public void onClick(InventoryClickEvent event) {
    if (!(event.getWhoClicked() instanceof Player)) {
      return;
    }
    if (isHubItem(event.getCurrentItem()) || isHubItem(event.getCursor())) {
      event.setCancelled(true);
    }
  }

  @EventHandler
  public void onDeath(PlayerDeathEvent event) {
    event.getDrops().removeIf(this::isHubItem);
  }
}
