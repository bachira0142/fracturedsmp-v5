package com.fracturedsmp.modules.coinflip;

import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.core.ui.MenuManager;
import com.fracturedsmp.core.ui.PaginatedReactiveMenu;
import com.fracturedsmp.economy.EconomyService;
import com.fracturedsmp.economy.MoneyUtil;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.List;

public final class CoinflipMenu extends PaginatedReactiveMenu<CoinflipService.Wager> {
    private final CoinflipService coinflip;
    private final EconomyService economy;

    public CoinflipMenu(MenuManager manager, CoinflipService coinflip, EconomyService economy) {
        super(manager, GuiTheme.mm(GuiTheme.GOLD + "<bold>🪙 Taxed Coinflip Arena (2% Tax)</bold>"));
        this.coinflip = coinflip;
        this.economy = economy;
    }

    @Override
    public boolean isLiveTicking() { return true; }

    @Override
    public int refreshIntervalTicks() { return 20; }

    @Override
    protected List<CoinflipService.Wager> getEntries(Player viewer) {
        return coinflip.listWagers();
    }

    @Override
    protected ItemStack renderEntry(Player viewer, CoinflipService.Wager w) {
        Player online = Bukkit.getPlayer(w.creatorUuid());
        boolean isOwn = w.creatorUuid().equals(viewer.getUniqueId());
        String sym = economy.symbol();
        long pot = Math.round(w.amountCents() * 2L * 0.98);

        ItemStack head = GuiTheme.button(
                Material.PLAYER_HEAD,
                GuiTheme.GOLD + "<bold>" + w.creatorName() + "</bold>",
                true,
                GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━",
                GuiTheme.MUTED + "Wager: <white>" + MoneyUtil.format(sym, w.amountCents()),
                GuiTheme.MUTED + "Winner Payout (2% Tax): " + GuiTheme.SUCCESS + MoneyUtil.format(sym, pot),
                GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━",
                isOwn ? GuiTheme.DANGER + "▸ Click to cancel & refund" : GuiTheme.SUCCESS + "▸ Click to accept 50/50 flip!"
        );
        if (online != null) {
            try { head.editMeta(SkullMeta.class, sm -> sm.setPlayerProfile(online.getPlayerProfile())); } catch (Exception ignored) {}
        }
        return head;
    }

    @Override
    protected void onEntryClick(Player viewer, CoinflipService.Wager w, InventoryClickEvent event) {
        if (w.creatorUuid().equals(viewer.getUniqueId())) {
            String err = coinflip.cancelWager(viewer);
            if (err != null) playError(viewer); else playClick(viewer);
            refresh(viewer);
            return;
        }
        String err = coinflip.acceptWager(viewer, w.creatorUuid());
        if (err != null) {
            playError(viewer);
            viewer.sendActionBar(GuiTheme.mm(GuiTheme.DANGER + err));
            refresh(viewer);
        } else {
            playClick(viewer);
            Bukkit.getScheduler().runTask(Bukkit.getPluginManager().getPlugin("FracturedSMP"), () -> viewer.closeInventory());
        }
    }

    @Override
    protected void renderChrome(Player viewer, int currentPage, int totalPages) {
        setSlot(4, GuiTheme.button(Material.SUNFLOWER, GuiTheme.SUCCESS + "<bold>+ Create Coinflip Wager</bold>", true,
                GuiTheme.MUTED + "Click to enter a wager via Anvil GUI",
                GuiTheme.MUTED + "or run <white>/cf <amount>"), e -> {
            playClick(viewer);
            manager.preserveStackForInput(viewer, "Coinflip Wager (e.g. 25K)", txt -> {
                long cents = MoneyUtil.parseCents(txt.trim());
                String err = coinflip.createWager(viewer, cents);
                if (err != null) viewer.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
                manager.reopenCurrent(viewer);
            });
        });
    }
}
