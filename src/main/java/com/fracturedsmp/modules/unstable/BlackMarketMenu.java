package com.fracturedsmp.modules.unstable;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.ui.ConfirmMenu;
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
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.List;

public final class BlackMarketMenu extends PaginatedReactiveMenu<UnstableModule.BlackMarketOffer> {
    private final UnstableModule unstable;
    private final EconomyService economy;

    public BlackMarketMenu(MenuManager manager, UnstableModule unstable, EconomyService economy) {
        super(manager, GuiTheme.mm(GuiTheme.UNSTABLE + "<bold>☠ Rotating Black Market (/bm)</bold>"));
        this.unstable = unstable;
        this.economy = economy;
    }

    @Override
    public boolean isLiveTicking() { return true; }

    @Override
    public int refreshIntervalTicks() { return 20; }

    @Override
    protected List<UnstableModule.BlackMarketOffer> getEntries(Player viewer) {
        return unstable.getOffers();
    }

    @Override
    protected ItemStack renderEntry(Player viewer, UnstableModule.BlackMarketOffer offer) {
        long cdRem = unstable.getCooldownRemainingSeconds(viewer.getUniqueId(), offer.id());
        int stock = unstable.getRemainingStock(offer);
        boolean soldOut = offer.maxStock() > 0 && stock <= 0;

        List<String> lore = new ArrayList<>();
        lore.add(GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━");
        lore.addAll(offer.lore());
        lore.add(GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━");
        if (offer.priceCents() > 0) {
            lore.add(GuiTheme.MUTED + "Cash Price: " + GuiTheme.GOLD + MoneyUtil.format(economy.symbol(), offer.priceCents()));
        }
        if (offer.shardsCost() > 0) {
            lore.add(GuiTheme.MUTED + "Shards Price: " + GuiTheme.ACCENT + offer.shardsCost() + " Shards");
        }
        if (offer.maxStock() > 0) {
            lore.add(GuiTheme.MUTED + "Global Stock: " + (soldOut ? GuiTheme.DANGER + "SOLD OUT" : GuiTheme.SUCCESS + stock + " / " + offer.maxStock() + " left"));
        }
        lore.add(GuiTheme.MUTED + "Status: " + (soldOut ? GuiTheme.DANGER + "Restocks in " + unstable.formattedRestockCountdown()
                : (cdRem > 0 ? GuiTheme.DANGER + "⏳ Cooldown " + cdRem + "s" : GuiTheme.SUCCESS + "✔ Ready")));
        lore.add(soldOut ? GuiTheme.MUTED + "Wait for next cycle!" : GuiTheme.ACCENT + "▸ Click to buy contraband");
        return GuiTheme.button(soldOut ? Material.BARRIER : offer.icon(), offer.name(), !soldOut && cdRem == 0, lore);
    }

    @Override
    protected void onEntryClick(Player viewer, UnstableModule.BlackMarketOffer offer, InventoryClickEvent event) {
        if (offer.priceCents() >= 250_000_00L) {
            playClick(viewer);
            ItemStack preview = GuiTheme.button(offer.icon(), offer.name(), true,
                    GuiTheme.MUTED + "Cash: " + GuiTheme.GOLD + MoneyUtil.format(economy.symbol(), offer.priceCents()),
                    offer.shardsCost() > 0 ? GuiTheme.MUTED + "Shards: " + GuiTheme.ACCENT + offer.shardsCost() + " Shards" : GuiTheme.MUTED + "High-Value Contraband");
            manager.push(viewer, new ConfirmMenu(manager, GuiTheme.UNSTABLE + "<bold>Confirm BM Purchase</bold>", preview,
                    "Buy Contraband", () -> {
                String err = unstable.purchaseOffer(viewer, offer);
                if (err == null) {
                    viewer.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "✔ Black Market purchase completed!"));
                } else {
                    playError(viewer);
                    viewer.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
                }
                manager.back(viewer);
            }, () -> manager.back(viewer)));
            return;
        }
        String err = unstable.purchaseOffer(viewer, offer);
        if (err == null) {
            playPurchase(viewer);
            viewer.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "✔ Black Market purchase completed!"));
        } else {
            playError(viewer);
            viewer.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
        }
        refresh(viewer);
    }

    @Override
    protected void renderChrome(Player viewer, int currentPage, int totalPages) {
        boolean hooked = unstable.isUnstableCoreDetected();
        setSlot(4, GuiTheme.button(
                Material.NETHER_STAR,
                GuiTheme.UNSTABLE + "<bold>☠ Black Market Cycle</bold>",
                true,
                GuiTheme.MUTED + "Next Restock: " + GuiTheme.GOLD + unstable.formattedRestockCountdown(),
                GuiTheme.MUTED + "Items Provider: <white>" + unstable.customItemProviderLabel(),
                GuiTheme.MUTED + "UnstableCore: " + (hooked ? GuiTheme.SUCCESS + "HOOKED" : GuiTheme.ACCENT + "Native Playable"),
                GuiTheme.MUTED + "Accepts Cash & /shards!"
        ));

        setSlot(49, GuiTheme.button(Material.AMETHYST_SHARD, GuiTheme.PRIMARY + "<bold>★ Switch to Dialog UI</bold>", true,
                GuiTheme.MUTED + "Open the native 1.21.11 Black Market Dialog."), e -> {
            Plugin p = Bukkit.getPluginManager().getPlugin("FracturedSMP");
            if (p instanceof FracturedSMPPlugin fs) {
                Bukkit.getScheduler().runTask(fs, () -> {
                    viewer.closeInventory();
                    fs.getDialogMenus().openBlackMarket(viewer);
                });
            }
        });
    }
}
