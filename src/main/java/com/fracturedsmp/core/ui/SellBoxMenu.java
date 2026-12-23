package com.fracturedsmp.core.ui;

import com.fracturedsmp.economy.DynamicMarketEngine;
import com.fracturedsmp.economy.EconomyService;
import com.fracturedsmp.economy.MoneyUtil;
import com.fracturedsmp.modules.mailbox.MailboxService;
import com.fracturedsmp.modules.market.ShopCatalog;
import com.fracturedsmp.modules.unstable.UnstableModule;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;

import java.util.HashMap;
import java.util.Map;

public final class SellBoxMenu extends ReactiveMenu {
    private final ShopCatalog catalog;
    private final DynamicMarketEngine dynamicMarket;
    private final EconomyService economy;
    private final MailboxService mailbox;
    private final UnstableModule unstable;

    public SellBoxMenu(
            MenuManager manager, ShopCatalog catalog, DynamicMarketEngine dynamicMarket,
            EconomyService economy, MailboxService mailbox, UnstableModule unstable
    ) {
        super(manager, 6, GuiTheme.mm(GuiTheme.GOLD + "<bold>Drag & Drop Sell Box</bold>"));
        this.catalog = catalog;
        this.dynamicMarket = dynamicMarket;
        this.economy = economy;
        this.mailbox = mailbox;
        this.unstable = unstable;
    }

    @Override
    public boolean allowPlayerSlotInteraction(InventoryClickEvent event) {
        int raw = event.getRawSlot();
        if (raw >= 45 && raw < 54) {
            event.setCancelled(true);
            handleClick(event);
            return false;
        }
        return true;
    }

    @Override
    public void render(Player viewer) {
        for (int i = 45; i < 54; i++) setSlot(i, GuiTheme.borderDark());

        long totalCents = calculateTotalValue(viewer);
        double worldMult = unstable.getWorldEconomyMultiplier(viewer.getWorld().getName());

        setSlot(45, GuiTheme.backButton(manager.hasPrevious(viewer)), e -> {
            playClick(viewer);
            manager.back(viewer);
        });

        setSlot(49, GuiTheme.button(
                totalCents > 0 ? Material.EMERALD_BLOCK : Material.COAL_BLOCK,
                totalCents > 0 ? GuiTheme.SUCCESS + "<bold>✔ SELL ALL FOR " + MoneyUtil.format(economy.symbol(), totalCents) + "</bold>"
                        : GuiTheme.MUTED + "Drop sellable items above",
                totalCents > 0,
                GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━",
                GuiTheme.MUTED + "Dynamic Market + Volatile Deals active.",
                GuiTheme.MUTED + "World Bonus: " + (worldMult > 1.0 ? GuiTheme.GOLD + String.format("%.2fx", worldMult) : "<white>1.00x"),
                GuiTheme.MUTED + "Unsellable items are safely returned."
        ), e -> executeSellAll(viewer));
    }

    private long calculateTotalValue(Player viewer) {
        long sum = 0L;
        double worldMult = unstable.getWorldEconomyMultiplier(viewer.getWorld().getName());
        for (int i = 0; i < 45; i++) {
            ItemStack s = getInventory().getItem(i);
            if (s == null || s.getType().isAir() || s.hasItemMeta()) continue;
            ShopCatalog.ShopItem si = catalog.findByMaterial(s.getType());
            if (si == null || si.baseSellCents() <= 0) continue;
            long batchSell = dynamicMarket.adjustedSellPrice(si.key(), si.baseSellCents());
            double perItem = (double) batchSell / si.amount();
            sum += Math.round(perItem * s.getAmount() * worldMult);
        }
        return sum;
    }

    private void executeSellAll(Player viewer) {
        long payout = 0L;
        int itemsSold = 0;
        double worldMult = unstable.getWorldEconomyMultiplier(viewer.getWorld().getName());
        Map<String, Integer> batchSales = new HashMap<>();

        for (int i = 0; i < 45; i++) {
            ItemStack s = getInventory().getItem(i);
            if (s == null || s.getType().isAir() || s.hasItemMeta()) continue;
            ShopCatalog.ShopItem si = catalog.findByMaterial(s.getType());
            if (si == null || si.baseSellCents() <= 0) continue;

            long batchSell = dynamicMarket.adjustedSellPrice(si.key(), si.baseSellCents());
            double perItem = (double) batchSell / si.amount();
            payout += Math.round(perItem * s.getAmount() * worldMult);
            itemsSold += s.getAmount();
            batchSales.merge(si.key(), Math.max(1, s.getAmount() / si.amount()), Integer::sum);
            getInventory().setItem(i, null);
        }

        if (payout <= 0) {
            playError(viewer);
            viewer.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "No sellable items found in the Sell Box."));
            return;
        }

        if (!dynamicMarket.consumeDailySellCap(viewer, payout)) {
            long rem = dynamicMarket.getRemainingDailySellCap(viewer);
            playError(viewer);
            viewer.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Daily shop sell cap reached! Remaining today: <white>" + MoneyUtil.format(economy.symbol(), rem) + GuiTheme.MUTED + " (Trade on /ah instead!)"));
            return;
        }
        economy.deposit(viewer.getUniqueId(), payout, "sellgui:" + itemsSold + "items");
        batchSales.forEach(dynamicMarket::recordSell);
        playPurchase(viewer);
        viewer.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "Sold <white>" + itemsSold + "x" + GuiTheme.SUCCESS + " items for " + GuiTheme.GOLD + MoneyUtil.format(economy.symbol(), payout) + GuiTheme.SUCCESS + "!"));
        returnRemainingItems(viewer);
        viewer.closeInventory();
    }

    @Override
    public void onClose(Player viewer) {
        returnRemainingItems(viewer);
    }

    private void returnRemainingItems(Player viewer) {
        for (int i = 0; i < 45; i++) {
            ItemStack s = getInventory().getItem(i);
            if (s != null && !s.getType().isAir()) {
                getInventory().setItem(i, null);
                mailbox.deliverOrMail(viewer, s, "SellBox Return");
            }
        }
    }
}
