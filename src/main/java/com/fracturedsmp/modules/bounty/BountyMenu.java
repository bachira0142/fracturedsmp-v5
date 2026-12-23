package com.fracturedsmp.modules.bounty;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.core.ui.MenuManager;
import com.fracturedsmp.core.ui.PaginatedReactiveMenu;
import com.fracturedsmp.economy.EconomyService;
import com.fracturedsmp.economy.MoneyUtil;
import com.fracturedsmp.modules.factions.WarEventService;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.plugin.Plugin;

import java.util.List;

public final class BountyMenu extends PaginatedReactiveMenu<BountyService.BountyEntry> {
    private final BountyService bounties;
    private final EconomyService economy;

    public BountyMenu(MenuManager manager, BountyService bounties, EconomyService economy) {
        super(manager, GuiTheme.mm(GuiTheme.UNSTABLE + "<bold>Bounties & Event Tracker</bold>"));
        this.bounties = bounties;
        this.economy = economy;
    }

    @Override
    public boolean isLiveTicking() { return true; }

    @Override
    public int refreshIntervalTicks() { return 40; }

    @Override
    protected List<BountyService.BountyEntry> getEntries(Player viewer) {
        return bounties.getActiveBounties();
    }

    @Override
    protected ItemStack renderEntry(Player viewer, BountyService.BountyEntry entry) {
        Player online = Bukkit.getPlayer(entry.targetUuid());
        int streak = bounties.getKillStreak(entry.targetUuid());
        String dim = bounties.getLastKnownDimension(entry.targetUuid());

        ItemStack head = GuiTheme.button(
                Material.PLAYER_HEAD,
                GuiTheme.DANGER + "<bold>" + entry.targetName() + "</bold>",
                online != null,
                GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━",
                GuiTheme.MUTED + "Reward: " + GuiTheme.GOLD + MoneyUtil.format(economy.symbol(), entry.amountCents()),
                GuiTheme.MUTED + "Kill Streak: " + GuiTheme.DANGER + streak + "x",
                GuiTheme.MUTED + "Last Dimension: " + GuiTheme.ACCENT + dim,
                GuiTheme.MUTED + "Status: " + (online != null ? GuiTheme.SUCCESS + "● ONLINE" : GuiTheme.DARK + "○ OFFLINE"),
                GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━",
                GuiTheme.ACCENT + "Eliminate them to claim the reward!"
        );
        if (online != null) {
            try { head.editMeta(SkullMeta.class, sm -> sm.setPlayerProfile(online.getPlayerProfile())); } catch (Exception ignored) {}
        }
        return head;
    }

    @Override
    protected void onEntryClick(Player viewer, BountyService.BountyEntry entry, InventoryClickEvent event) {
        playClick(viewer);
        viewer.sendMessage(GuiTheme.mm(GuiTheme.GOLD + "Tip: Stack more cash on this bounty with <white>/bounty set " + entry.targetName() + " <amount>"));
    }

    @Override
    protected void renderChrome(Player viewer, int currentPage, int totalPages) {
        setSlot(3, GuiTheme.button(Material.NETHERITE_SWORD, GuiTheme.GOLD + "<bold>Place New Bounty</bold>", false,
                GuiTheme.MUTED + "Usage: <white>/bounty set <player> <amount>"));

        Plugin raw = Bukkit.getPluginManager().getPlugin("FracturedSMP");
        if (raw instanceof FracturedSMPPlugin fs) {
            String fev = fs.getFractureEvents().getStatusLine();
            WarEventService.ActiveWar war = fs.getWarEvents().getActiveWar();
            String warLine = war == null ? GuiTheme.DARK + "None" : GuiTheme.DANGER + war.title + " (" + war.attackerScore + "-" + war.defenderScore + ")";
            setSlot(5, GuiTheme.button(Material.BEACON, GuiTheme.UNSTABLE + "<bold>⚡ Live Event Tracker</bold>", true,
                    GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━",
                    GuiTheme.MUTED + "Fracture Event: <white>" + fev,
                    GuiTheme.MUTED + "Dimension War: " + warLine,
                    GuiTheme.MUTED + "End Opening: <white>" + fs.getEndDimension().formattedCountdown(),
                    GuiTheme.MUTED + "Community Goal: " + GuiTheme.SUCCESS + fs.getMilestones().getPercent() + "%",
                    GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━"));
        }
    }
}
