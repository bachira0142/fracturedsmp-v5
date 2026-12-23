package com.fracturedsmp.modules.staff;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.security.ModerationService;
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

public final class StaffPlayerDashboardMenu extends PaginatedReactiveMenu<Player> {
    private final FracturedSMPPlugin plugin;

    public StaffPlayerDashboardMenu(MenuManager manager, FracturedSMPPlugin plugin) {
        super(manager, GuiTheme.mm(GuiTheme.DANGER + "<bold>Staff Player Moderation</bold>"));
        this.plugin = plugin;
    }

    @Override
    public boolean isLiveTicking() { return true; }

    @Override
    public int refreshIntervalTicks() { return 20; }

    @Override
    protected List<Player> getEntries(Player viewer) {
        return new ArrayList<>(Bukkit.getOnlinePlayers());
    }

    @Override
    protected ItemStack renderEntry(Player viewer, Player target) {
        boolean frozen = plugin.getFreezeService().isFrozen(target.getUniqueId());
        boolean vanished = plugin.getVanishService().isVanished(target.getUniqueId());
        ModerationService.MuteEntry mute = plugin.getModeration().getActiveMute(target.getUniqueId());
        String team = plugin.getTeams().getPlayerTeam(target.getUniqueId());

        ItemStack head = GuiTheme.button(
                Material.PLAYER_HEAD,
                (frozen ? GuiTheme.DANGER + "❄ " : "<white>") + target.getName(),
                frozen || mute != null,
                GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━",
                GuiTheme.MUTED + "World: <white>" + target.getWorld().getName() + " " + GuiTheme.DARK + "| " + GuiTheme.MUTED + "Ping: <white>" + target.getPing() + "ms",
                GuiTheme.MUTED + "HP: " + GuiTheme.DANGER + String.format("%.1f", target.getHealth()) + " " + GuiTheme.DARK + "| " + GuiTheme.MUTED + "Team: <white>" + (team == null ? "None" : team),
                GuiTheme.MUTED + "Frozen: " + (frozen ? GuiTheme.DANGER + "YES" : GuiTheme.SUCCESS + "No") + " " + GuiTheme.DARK + "| " + GuiTheme.MUTED + "Vanish: " + (vanished ? GuiTheme.GOLD + "YES" : "No"),
                GuiTheme.MUTED + "Muted: " + (mute != null ? GuiTheme.GOLD + ModerationService.formatDuration(mute.remainingSeconds()) : GuiTheme.SUCCESS + "No"),
                GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━",
                GuiTheme.ACCENT + "▸ Click for InvSee, Freeze, TP & Quick-Punish"
        );
        try { head.editMeta(SkullMeta.class, sm -> sm.setPlayerProfile(target.getPlayerProfile())); } catch (Exception ignored) {}
        return head;
    }

    @Override
    protected void onEntryClick(Player viewer, Player target, InventoryClickEvent event) {
        playClick(viewer);
        if (!target.isOnline()) {
            viewer.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Player went offline."));
            refresh(viewer);
            return;
        }
        manager.push(viewer, new StaffPlayerActionMenu(manager, plugin, target.getUniqueId(), target.getName()));
    }
}
