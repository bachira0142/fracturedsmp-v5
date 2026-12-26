package com.fracturedsmp.modules.teams;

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

/** Live /clanwars GUI ported from FracturedSMP v3 — shows active Clan Wars & pending challenges! */
public final class ClanWarsMenu extends PaginatedReactiveMenu<ClanWarService.WarEntry> {
    private final ClanWarService clanWars;
    private final TeamService clans;
    private final EconomyService economy;

    public ClanWarsMenu(MenuManager manager, ClanWarService clanWars, TeamService clans, EconomyService economy) {
        super(manager, GuiTheme.mm(GuiTheme.DANGER + "<bold>⚔ Active Team Wars (/teamwars)</bold>"));
        this.clanWars = clanWars;
        this.clans = clans;
        this.economy = economy;
    }

    @Override
    public boolean isLiveTicking() { return true; }

    @Override
    public int refreshIntervalTicks() { return 20; }

    @Override
    protected List<ClanWarService.WarEntry> getEntries(Player viewer) {
        return clanWars.getWarEntries();
    }

    @Override
    protected ItemStack renderEntry(Player viewer, ClanWarService.WarEntry e) {
        long remSec = Math.max(0L, (e.endsAt() - System.currentTimeMillis()) / 1000L);
        String timeStr = String.format("%02d:%02d", remSec / 60, remSec % 60);
        String sym = economy.symbol();

        if (e.pending()) {
            String myClan = clans.getPlayerTeam(viewer.getUniqueId());
            boolean isDefender = myClan != null && myClan.equalsIgnoreCase(e.defenderClan());
            return GuiTheme.button(
                    Material.WRITABLE_BOOK,
                    GuiTheme.GOLD + "<bold>⏳ Pending: </bold><white>" + e.attackerClan() + " vs " + e.defenderClan(),
                    isDefender,
                    GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━",
                    GuiTheme.MUTED + "Wager Each: " + (e.wagerCents() > 0 ? GuiTheme.GOLD + MoneyUtil.format(sym, e.wagerCents()) : GuiTheme.SUCCESS + "Honor War ($0)"),
                    GuiTheme.MUTED + "Expires In: <white>" + timeStr,
                    GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━",
                    isDefender ? GuiTheme.SUCCESS + "▸ Left-Click: Accept War | Right-Click: Decline"
                            : GuiTheme.MUTED + "Waiting for " + e.defenderClan() + "'s leader to respond."
            );
        }

        return GuiTheme.button(
                Material.NETHERITE_SWORD,
                GuiTheme.DANGER + "<bold>⚔ LIVE: </bold><white>" + e.attackerClan() + " vs " + e.defenderClan(),
                true,
                GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━",
                GuiTheme.MUTED + "Score: " + GuiTheme.GOLD + e.attackerClan() + " " + e.attackerKills()
                        + GuiTheme.DARK + " - " + GuiTheme.GOLD + e.defenderKills() + " " + e.defenderClan(),
                GuiTheme.MUTED + "Pot: " + (e.wagerCents() > 0 ? GuiTheme.SUCCESS + MoneyUtil.format(sym, e.wagerCents()) : GuiTheme.ACCENT + "+250 Clan XP"),
                GuiTheme.MUTED + "Time Left: <white>" + timeStr,
                GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━"
        );
    }

    @Override
    protected void onEntryClick(Player viewer, ClanWarService.WarEntry entry, InventoryClickEvent event) {
        if (!entry.pending()) {
            playClick(viewer);
            return;
        }
        String myClan = clans.getPlayerTeam(viewer.getUniqueId());
        if (myClan == null || !myClan.equalsIgnoreCase(entry.defenderClan())) {
            playError(viewer);
            return;
        }
        String err = event.isRightClick() ? clanWars.declineWar(viewer) : clanWars.acceptWar(viewer);
        if (err != null) {
            playError(viewer);
            viewer.sendActionBar(GuiTheme.mm(GuiTheme.DANGER + err));
        } else {
            playSuccess(viewer);
        }
        refresh(viewer);
    }

    @Override
    protected void renderChrome(Player viewer, int currentPage, int totalPages) {
        setSlot(4, GuiTheme.button(Material.DIAMOND_SWORD, GuiTheme.DANGER + "<bold>+ Declare Clan War</bold>", false,
                GuiTheme.MUTED + "Challenge a rival clan to a timed PvP war!",
                GuiTheme.GOLD + "Usage: <white>/team war declare <clan> [mins] [wager]"), e -> {
            playClick(viewer);
            manager.preserveStackForInput(viewer, "Rival Clan Name to Declare War On", rival -> {
                String err = clanWars.declareWar(viewer, rival.trim(), 15, 0L);
                if (err != null) viewer.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
                manager.reopenCurrent(viewer);
            });
        });
    }
}
