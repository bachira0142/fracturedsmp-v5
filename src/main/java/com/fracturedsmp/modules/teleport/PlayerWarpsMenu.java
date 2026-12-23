package com.fracturedsmp.modules.teleport;

import com.fracturedsmp.core.teleport.TeleportService;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.core.ui.MenuManager;
import com.fracturedsmp.core.ui.PaginatedReactiveMenu;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class PlayerWarpsMenu extends PaginatedReactiveMenu<PlayerWarpService.PlayerWarp> {
    private final PlayerWarpService pwarps;
    private final TeleportService teleports;
    private String search = "";

    public PlayerWarpsMenu(MenuManager manager, PlayerWarpService pwarps, TeleportService teleports) {
        super(manager, GuiTheme.mm(GuiTheme.ACCENT + "<bold>🧭 Public Player Warps (/pwarp)</bold>"));
        this.pwarps = pwarps;
        this.teleports = teleports;
    }

    @Override
    protected List<PlayerWarpService.PlayerWarp> getEntries(Player viewer) {
        List<PlayerWarpService.PlayerWarp> all = pwarps.listSortedByVisits();
        if (search.isEmpty()) return all;
        String q = search.toLowerCase(Locale.ROOT);
        List<PlayerWarpService.PlayerWarp> filtered = new ArrayList<>();
        for (PlayerWarpService.PlayerWarp w : all) {
            if (w.name.contains(q) || w.ownerName.toLowerCase(Locale.ROOT).contains(q) || w.description.toLowerCase(Locale.ROOT).contains(q)) {
                filtered.add(w);
            }
        }
        return filtered;
    }

    @Override
    protected ItemStack renderEntry(Player viewer, PlayerWarpService.PlayerWarp w) {
        Player ownerOnline = Bukkit.getPlayer(w.ownerUuid);
        ItemStack head = GuiTheme.button(
                Material.PLAYER_HEAD,
                GuiTheme.PRIMARY + "<bold>/pwarp " + w.name + "</bold>",
                w.visits >= 10,
                GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━",
                GuiTheme.MUTED + "Owner: <white>" + w.ownerName,
                GuiTheme.MUTED + "Info: " + GuiTheme.ACCENT + w.description,
                GuiTheme.MUTED + "World: <white>" + w.world + GuiTheme.DARK + " | " + GuiTheme.MUTED + "Visits: " + GuiTheme.GOLD + w.visits,
                GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━",
                GuiTheme.SUCCESS + "▸ Click to teleport!"
        );
        if (ownerOnline != null) {
            try { head.editMeta(SkullMeta.class, sm -> sm.setPlayerProfile(ownerOnline.getPlayerProfile())); } catch (Exception ignored) {}
        }
        return head;
    }

    @Override
    protected void onEntryClick(Player viewer, PlayerWarpService.PlayerWarp w, InventoryClickEvent event) {
        Location dest = w.toLocation();
        if (dest == null) {
            playError(viewer);
            viewer.sendActionBar(GuiTheme.mm(GuiTheme.DANGER + "Target world is not loaded."));
            return;
        }
        playClick(viewer);
        pwarps.recordVisit(w);
        Bukkit.getScheduler().runTask(Bukkit.getPluginManager().getPlugin("FracturedSMP"), () -> {
            viewer.closeInventory();
            teleports.teleport(viewer, dest, "Player Warp: " + w.name);
        });
    }

    @Override
    protected void renderChrome(Player viewer, int currentPage, int totalPages) {
        setSlot(3, GuiTheme.button(Material.SPYGLASS, GuiTheme.ACCENT + "Search Player Warps", !search.isEmpty(),
                search.isEmpty() ? GuiTheme.MUTED + "Click to search warps via Anvil GUI." : GuiTheme.GOLD + "Filter: <white>" + search,
                GuiTheme.MUTED + "Right-click to clear filter."), e -> {
            playClick(viewer);
            if (e.isRightClick()) {
                search = ""; page = 0; refresh(viewer);
            } else {
                manager.preserveStackForInput(viewer, "Search Player Warp", txt -> {
                    search = txt.trim(); page = 0; manager.reopenCurrent(viewer);
                });
            }
        });

        setSlot(5, GuiTheme.button(Material.EMERALD, GuiTheme.SUCCESS + "<bold>+ Create Player Warp</bold>", true,
                GuiTheme.MUTED + "Create a public warp at your current spot!",
                GuiTheme.GOLD + "Tip: <white>/pwarp set <name> [description]"), e -> {
            playClick(viewer);
            manager.preserveStackForInput(viewer, "New Player Warp Name", name -> {
                String err = pwarps.createWarp(viewer, name.trim(), "Community Warp");
                if (err != null) viewer.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
                manager.reopenCurrent(viewer);
            });
        });
    }
}
