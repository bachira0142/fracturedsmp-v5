package com.fracturedsmp.modules.crates;

import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.core.ui.MenuManager;
import com.fracturedsmp.core.ui.PaginatedReactiveMenu;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;

import java.util.List;
import java.util.Locale;

public final class CrateLootPreviewMenu extends PaginatedReactiveMenu<CratesService.CrateReward> {
    private final CratesService crates;
    private final CratesService.CrateDef crate;

    public CrateLootPreviewMenu(MenuManager manager, CratesService crates, CratesService.CrateDef crate) {
        super(manager, GuiTheme.mm(crate.display() + " <#94a3b8>Loot Table"));
        this.crates = crates;
        this.crate = crate;
    }

    @Override
    protected List<CratesService.CrateReward> getEntries(Player viewer) {
        return crate.rewards();
    }

    @Override
    protected ItemStack renderEntry(Player viewer, CratesService.CrateReward r) {
        String pct = String.format(Locale.US, "%.1f%%", crate.chancePercent(r));
        boolean glow = r.rarity() == CratesService.Rarity.EPIC || r.rarity() == CratesService.Rarity.MYTHIC;
        ItemStack icon = GuiTheme.button(
                r.icon(),
                r.display(),
                glow,
                GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━",
                GuiTheme.MUTED + "Rarity: " + r.rarity().colorTag + r.rarity().label,
                GuiTheme.MUTED + "Drop Chance: " + GuiTheme.SUCCESS + "<bold>" + pct + "</bold>",
                GuiTheme.MUTED + "Type: <white>" + r.type().name(),
                GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━"
        );
        icon.setAmount(Math.clamp(r.amount(), 1, Math.max(1, r.icon().getMaxStackSize())));
        return icon;
    }

    @Override
    protected void onEntryClick(Player viewer, CratesService.CrateReward entry, InventoryClickEvent event) {
        playClick(viewer);
    }

    @Override
    protected void renderChrome(Player viewer, int currentPage, int totalPages) {
        int keys = crates.countKeysInInventory(viewer, crate.id());
        setSlot(4, GuiTheme.button(
                keys > 0 ? Material.LIME_WOOL : Material.TRIPWIRE_HOOK,
                keys > 0 ? GuiTheme.SUCCESS + "<bold>🗝 UNBOX NOW (" + keys + " Keys)</bold>" : GuiTheme.GOLD + "How to Get Keys",
                keys > 0,
                keys > 0 ? GuiTheme.ACCENT + "▸ Left-Click: Animated Roulette Spin!" : GuiTheme.MUTED + crate.description(),
                keys > 0 ? GuiTheme.GOLD + "▸ Shift-Click: Instant Unbox" : GuiTheme.MUTED + "Earn via /vote, Events, Shrines & /bm!"
        ), e -> {
            if (crates.countKeysInInventory(viewer, crate.id()) > 0) {
                playClick(viewer);
                crates.startUnbox(viewer, crate, e.isShiftClick());
            } else {
                playError(viewer);
            }
        });
    }
}
