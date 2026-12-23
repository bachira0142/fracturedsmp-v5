package com.fracturedsmp.modules.staff;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.core.ui.MenuManager;
import com.fracturedsmp.core.ui.PaginatedReactiveMenu;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.ArrayList;
import java.util.List;

public final class FreezeMenu extends PaginatedReactiveMenu<Player> {
    private final FracturedSMPPlugin plugin;

    public FreezeMenu(MenuManager manager, FracturedSMPPlugin plugin) {
        super(manager, GuiTheme.mm(GuiTheme.ACCENT + "<bold>Freeze Players</bold>"));
        this.plugin = plugin;
    }

    @Override
    protected List<Player> getEntries(Player viewer) {
        return new ArrayList<>(Bukkit.getOnlinePlayers());
    }

    @Override
    protected ItemStack renderEntry(Player viewer, Player target) {
        boolean frozen = plugin.getFreezeService().isFrozen(target.getUniqueId());
        ItemStack head = GuiTheme.button(
                Material.PLAYER_HEAD,
                (frozen ? GuiTheme.DANGER + "[FROZEN] " : "<white>") + target.getName(),
                frozen,
                GuiTheme.MUTED + "State: " + (frozen ? GuiTheme.DANGER + "FROZEN" : GuiTheme.SUCCESS + "ACTIVE"),
                GuiTheme.MUTED + "Ping: <white>" + target.getPing() + "ms",
                GuiTheme.GOLD + "▸ Click to toggle freeze"
        );
        try {
            head.editMeta(SkullMeta.class, sm -> sm.setPlayerProfile(target.getPlayerProfile()));
        } catch (Exception ignored) {}
        return head;
    }

    @Override
    protected void onEntryClick(Player viewer, Player target, InventoryClickEvent event) {
        if (target.equals(viewer)) {
            playError(viewer);
            viewer.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "You cannot freeze yourself."));
            return;
        }
        if (!target.isOnline()) {
            playError(viewer);
            refresh(viewer);
            return;
        }
        boolean now = plugin.getFreezeService().toggle(target);
        plugin.getAudit().log(viewer.getName(), "FREEZE", (now ? "Froze " : "Unfroze ") + target.getName());
        playClick(viewer);
        viewer.sendMessage(GuiTheme.mm(GuiTheme.GOLD + target.getName() + " is now " + (now ? GuiTheme.DANGER + "FROZEN" : GuiTheme.SUCCESS + "UNFROZEN")));
        refresh(viewer);
    }
}
