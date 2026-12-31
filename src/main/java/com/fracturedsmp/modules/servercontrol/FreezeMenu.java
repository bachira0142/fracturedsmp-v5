package com.fracturedsmp.modules.servercontrol;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.ui.GuiItems;
import com.fracturedsmp.core.ui.GuiLayout;
import com.fracturedsmp.core.ui.PaginatedMenu;
import com.fracturedsmp.util.ItemBuilder;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/** Online player list for quick freeze/unfreeze. */
public final class FreezeMenu extends PaginatedMenu<Player> {
  private final ServerControlModule module;

  public FreezeMenu(FracturedSMPPlugin plugin, ServerControlModule module) {
    super(plugin, new GuiLayout(plugin, "freeze"), plugin.messages().get("gui.freeze.title"));
    this.module = module;
  }

  @Override
  protected CompletableFuture<PageData<Player>> loadPage(Player player, int page) {
    List<Player> online = List.copyOf(Bukkit.getOnlinePlayers());
    int pageSize = CONTENT_SLOTS.length;
    int from = Math.min(online.size(), (page - 1) * pageSize);
    int to = Math.min(online.size(), from + pageSize);
    return CompletableFuture.completedFuture(
        new PageData<>(
            online.subList(from, to),
            com.fracturedsmp.economy.EconomyMath.pageCount(online.size(), pageSize)));
  }

  @Override
  protected ItemStack renderEntry(Player player) {
    boolean frozen =
        plugin.playerService().get(player.getUniqueId()).map(data -> data.frozen()).orElse(false);
    ItemStack base =
        new ItemBuilder(Material.PLAYER_HEAD)
            .name(plugin.messages().get("gui.freeze.entry-name", "player", player.getName()))
            .lore(
                plugin
                    .messages()
                    .getList(
                        "gui.freeze.entry-lore",
                        "state",
                        plugin
                            .messages()
                            .get(frozen ? "settings.toggle-on" : "settings.toggle-off")))
            .hideAll()
            .build();
    return GuiItems.playerHead(base, player);
  }

  @Override
  protected void onEntryClick(Player player, Player target) {
    module.toggleFreeze(player, target, "Frozen from the staff menu");
    plugin.scheduler().syncLater(() -> refresh(player), 10L);
  }
}
