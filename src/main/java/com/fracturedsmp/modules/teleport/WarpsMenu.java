package com.fracturedsmp.modules.teleport;

import com.fracturedsmp.core.teleport.TeleportService;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.core.ui.MenuManager;
import com.fracturedsmp.core.ui.PaginatedReactiveMenu;
import com.fracturedsmp.economy.EconomyService;
import com.fracturedsmp.economy.MoneyUtil;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;

import java.util.List;

public final class WarpsMenu extends PaginatedReactiveMenu<HomeWarpService.WarpEntry> {
    private final HomeWarpService service;
    private final TeleportService teleports;
    private final EconomyService economy;

    public WarpsMenu(MenuManager manager, HomeWarpService service, TeleportService teleports, EconomyService economy) {
        super(manager, GuiTheme.mm(GuiTheme.ACCENT + "<bold>Server Warps</bold>"));
        this.service = service;
        this.teleports = teleports;
        this.economy = economy;
    }

    @Override
    protected List<HomeWarpService.WarpEntry> getEntries(Player viewer) {
        return service.getWarps();
    }

    @Override
    protected ItemStack renderEntry(Player viewer, HomeWarpService.WarpEntry warp) {
        String cost = warp.costCents() <= 0 ? GuiTheme.SUCCESS + "FREE" : GuiTheme.GOLD + MoneyUtil.format(economy.symbol(), warp.costCents());
        return GuiTheme.button(
                Material.ENDER_PEARL,
                GuiTheme.ACCENT + "<bold>" + warp.name() + "</bold>",
                true,
                GuiTheme.MUTED + "World: <white>" + warp.location().getWorld().getName(),
                GuiTheme.MUTED + "Travel Fee: " + cost,
                GuiTheme.SUCCESS + "▸ Click to teleport"
        );
    }

    @Override
    protected void onEntryClick(Player viewer, HomeWarpService.WarpEntry warp, InventoryClickEvent event) {
        if (warp.costCents() > 0 && !economy.withdraw(viewer.getUniqueId(), warp.costCents(), "warp:" + warp.name())) {
            playError(viewer);
            viewer.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Insufficient funds for this warp."));
            return;
        }
        playSuccess(viewer);
        viewer.closeInventory();
        teleports.teleport(viewer, warp.location(), warp.name());
    }
}
