package com.fracturedsmp.modules.unstable;

import com.fracturedsmp.FracturedSMPPlugin;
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
        super(manager, GuiTheme.mm(GuiTheme.UNSTABLE + "<bold>Unstable Black Market</bold>"));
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
        List<String> lore = new ArrayList<>();
        lore.add(GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━");
        lore.addAll(offer.lore());
        lore.add(GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━");
        lore.add(GuiTheme.MUTED + "Price: " + GuiTheme.GOLD + MoneyUtil.format(economy.symbol(), offer.priceCents()));
        lore.add(GuiTheme.MUTED + "Status: " + (cdRem > 0 ? GuiTheme.DANGER + "⏳ Cooldown " + cdRem + "s" : GuiTheme.SUCCESS + "✔ Ready"));
        lore.add(GuiTheme.ACCENT + "▸ Click to purchase contraband");
        return GuiTheme.button(offer.icon(), offer.name(), cdRem == 0, lore);
    }

    @Override
    protected void onEntryClick(Player viewer, UnstableModule.BlackMarketOffer offer, InventoryClickEvent event) {
        String err = unstable.purchaseOffer(viewer, offer);
        if (err == null) {
            playPurchase(viewer);
            viewer.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "Black Market purchase completed!"));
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
                hooked ? Material.NETHER_STAR : Material.ECHO_SHARD,
                GuiTheme.PRIMARY + "<bold>UnstableCore Bridge</bold>",
                hooked,
                GuiTheme.MUTED + "Mode: " + (hooked ? GuiTheme.SUCCESS + "HOOKED (UnstableCore)" : GuiTheme.GOLD + "NATIVE PLAYABLE MODE"),
                GuiTheme.MUTED + "UnderWorld Sell Bonus: <white>1.75x <gray>| FarLands: <white>2.00x"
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
