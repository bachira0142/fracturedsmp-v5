package com.fracturedsmp.modules.warps;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.ui.GuiLayout;
import com.fracturedsmp.core.ui.PaginatedMenu;
import com.fracturedsmp.economy.EconomyMath;
import com.fracturedsmp.util.ItemBuilder;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

public final class WarpsMenu extends PaginatedMenu<WarpService.Warp> {
  private final WarpsModule module;

  public WarpsMenu(FracturedSMPPlugin plugin, WarpsModule module) {
    super(plugin, new GuiLayout(plugin, "warps"), plugin.messages().get("warps.menu-title"));
    this.module = module;
  }

  @Override
  protected CompletableFuture<PageData<WarpService.Warp>> loadPage(Player player, int page) {
    int pageSize = CONTENT_SLOTS.length;
    return module
        .list()
        .thenApply(
            warps -> {
              int from = Math.min(warps.size(), (page - 1) * pageSize);
              int to = Math.min(warps.size(), from + pageSize);
              return new PageData<>(
                  List.copyOf(warps.subList(from, to)),
                  EconomyMath.pageCount(warps.size(), pageSize));
            });
  }

  @Override
  protected ItemStack renderEntry(WarpService.Warp warp) {
    String display = warp.displayName() == null ? warp.name() : warp.displayName();
    return new ItemBuilder(Material.COMPASS)
        .name(plugin.messages().get("warps.entry-name", "name", display))
        .lore(
            plugin
                .messages()
                .getList(
                    "warps.entry-lore",
                    "cost",
                    plugin.config().formatMoney(warp.costCents()),
                    "cooldown",
                    warp.cooldownSeconds(),
                    "creator",
                    warp.createdBy() == null ? "Server" : warp.createdBy()))
        .hideAll()
        .build();
  }

  @Override
  protected void onEntryClick(Player player, WarpService.Warp entry) {
    module.teleport(player, entry);
  }
}
