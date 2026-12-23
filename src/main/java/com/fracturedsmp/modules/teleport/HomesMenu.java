package com.fracturedsmp.modules.teleport;

import com.fracturedsmp.core.teleport.TeleportService;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.core.ui.MenuManager;
import com.fracturedsmp.core.ui.PaginatedReactiveMenu;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public final class HomesMenu extends PaginatedReactiveMenu<Map.Entry<String, Location>> {
    private final HomeWarpService service;
    private final TeleportService teleports;
    private final int maxHomes;

    public HomesMenu(MenuManager manager, HomeWarpService service, TeleportService teleports, int maxHomes) {
        super(manager, GuiTheme.mm(GuiTheme.SUCCESS + "<bold>Your Personal Homes</bold>"));
        this.service = service;
        this.teleports = teleports;
        this.maxHomes = maxHomes;
    }

    @Override
    protected List<Map.Entry<String, Location>> getEntries(Player viewer) {
        return new ArrayList<>(service.getHomes(viewer.getUniqueId()).entrySet());
    }

    @Override
    protected ItemStack renderEntry(Player viewer, Map.Entry<String, Location> entry) {
        Location l = entry.getValue();
        return GuiTheme.button(
                Material.RED_BED,
                GuiTheme.SUCCESS + "<bold>" + entry.getKey() + "</bold>",
                true,
                GuiTheme.MUTED + "World: <white>" + l.getWorld().getName(),
                GuiTheme.MUTED + String.format("Coords: <white>%.0f, %.0f, %.0f", l.getX(), l.getY(), l.getZ()),
                GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━",
                GuiTheme.ACCENT + "▸ Left-Click: Teleport",
                GuiTheme.DANGER + "▸ Right-Click: Delete Home"
        );
    }

    @Override
    protected void onEntryClick(Player viewer, Map.Entry<String, Location> entry, InventoryClickEvent event) {
        if (event.isRightClick()) {
            service.deleteHome(viewer.getUniqueId(), entry.getKey());
            playClick(viewer);
            viewer.sendMessage(GuiTheme.mm(GuiTheme.GOLD + "Deleted home '" + entry.getKey() + "'."));
            refresh(viewer);
        } else {
            playSuccess(viewer);
            viewer.closeInventory();
            teleports.teleport(viewer, entry.getValue(), entry.getKey());
        }
    }

    @Override
    protected void renderChrome(Player viewer, int currentPage, int totalPages) {
        int count = service.getHomes(viewer.getUniqueId()).size();
        setSlot(4, GuiTheme.button(Material.LIME_BED, GuiTheme.GOLD + "Set New Home (" + count + "/" + maxHomes + ")", count < maxHomes,
                GuiTheme.MUTED + "Click to save your current location."), e -> {
            playClick(viewer);
            manager.preserveStackForInput(viewer, "Enter name for new home:", name -> {
                String err = service.setHome(viewer.getUniqueId(), name.trim(), viewer.getLocation(), maxHomes);
                viewer.sendMessage(GuiTheme.mm(err == null ? GuiTheme.SUCCESS + "Saved home '" + name.trim() + "'!" : GuiTheme.DANGER + err));
                manager.reopenCurrent(viewer);
            });
        });
    }
}
