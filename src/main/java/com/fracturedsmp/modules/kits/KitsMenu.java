package com.fracturedsmp.modules.kits;

import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.core.ui.MenuManager;
import com.fracturedsmp.core.ui.PaginatedReactiveMenu;
import com.fracturedsmp.economy.EconomyService;
import com.fracturedsmp.economy.MoneyUtil;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;

import java.util.List;

public final class KitsMenu extends PaginatedReactiveMenu<KitsModule.KitDef> {
    private final KitsModule kits;
    private final EconomyService economy;

    public KitsMenu(MenuManager manager, KitsModule kits, EconomyService economy) {
        super(manager, GuiTheme.mm(GuiTheme.GOLD + "<bold>FracturedSMP Kits</bold>"));
        this.kits = kits;
        this.economy = economy;
    }

    @Override
    protected List<KitsModule.KitDef> getEntries(Player viewer) {
        return kits.getKits();
    }

    @Override
    protected ItemStack renderEntry(Player viewer, KitsModule.KitDef kit) {
        long rem = kits.remainingCooldownSec(viewer.getUniqueId(), kit);
        String status = rem == 0L ? GuiTheme.SUCCESS + "● Ready to Claim"
                : (rem == Long.MAX_VALUE ? GuiTheme.DANGER + "✕ Already Claimed" : GuiTheme.GOLD + "⏳ " + (rem / 60) + "m left");
        String cost = kit.costCents() == 0 ? GuiTheme.SUCCESS + "FREE" : GuiTheme.GOLD + MoneyUtil.format(economy.symbol(), kit.costCents());
        return GuiTheme.button(
                kit.icon(),
                kit.display(),
                rem == 0L,
                GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━",
                GuiTheme.MUTED + "Cost: " + cost,
                GuiTheme.MUTED + "Items: <white>" + kit.items().size(),
                GuiTheme.MUTED + "Status: " + status,
                GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━",
                GuiTheme.SUCCESS + "▸ Left-Click: Claim Kit",
                GuiTheme.ACCENT + "▸ Right-Click: Preview Exact Loot"
        );
    }

    @Override
    protected void onEntryClick(Player viewer, KitsModule.KitDef kit, InventoryClickEvent event) {
        if (event.isRightClick()) {
            playClick(viewer);
            manager.push(viewer, new KitPreviewMenu(manager, kits, economy, kit));
            return;
        }
        String err = kits.claim(viewer, kit);
        if (err == null) {
            playSuccess(viewer);
            viewer.sendActionBar(GuiTheme.mm(GuiTheme.SUCCESS + "✔ Claimed kit " + kit.display() + GuiTheme.SUCCESS + "!"));
            refresh(viewer);
        } else {
            playError(viewer);
            viewer.sendActionBar(GuiTheme.mm(GuiTheme.DANGER + err));
        }
    }
}
