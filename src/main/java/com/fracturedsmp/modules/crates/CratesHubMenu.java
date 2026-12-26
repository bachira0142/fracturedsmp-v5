package com.fracturedsmp.modules.crates;

import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.core.ui.MenuManager;
import com.fracturedsmp.core.ui.ReactiveMenu;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;

/** Unified Custom Crates Hub (/crate) — Preview drop % or Unbox keys directly! */
public final class CratesHubMenu extends ReactiveMenu {
    private final CratesService crates;

    public CratesHubMenu(MenuManager manager, CratesService crates) {
        super(manager, 4, GuiTheme.mm(GuiTheme.UNSTABLE + "<bold>🗝 Custom Crates & Orbital Drops</bold>"));
        this.crates = crates;
    }

    @Override
    public void render(Player viewer) {
        fillBorder(GuiTheme.borderDark());
        fillAnimatedCornerAccents();

        setSlot(4, GuiTheme.button(Material.TRIPWIRE_HOOK, GuiTheme.GOLD + "<bold>Your Crate Stats</bold>", true,
                GuiTheme.MUTED + "Crates Opened: <white>" + crates.getOpenedCount(viewer.getUniqueId()),
                GuiTheme.MUTED + "Engine: <white>" + crates.backendLabel(),
                GuiTheme.ACCENT + "Earn keys from /vote, Events, Shrines & /bm!"));

        List<CratesService.CrateDef> all = new ArrayList<>(crates.getCrates());
        int[] slots = {10, 12, 14, 16, 20, 22, 24};
        for (int i = 0; i < Math.min(slots.length, all.size()); i++) {
            CratesService.CrateDef c = all.get(i);
            int keys = crates.countKeysInInventory(viewer, c.id());
            setSlot(slots[i], GuiTheme.button(
                    c.icon(),
                    c.display(),
                    keys > 0,
                    GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━━━━",
                    GuiTheme.MUTED + c.description(),
                    GuiTheme.MUTED + "Rewards: <white>" + c.rewards().size() + " drops",
                    GuiTheme.MUTED + "Your Keys: " + (keys > 0 ? GuiTheme.SUCCESS + keys + "x ready!" : GuiTheme.DARK + "0"),
                    GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━━━━",
                    GuiTheme.ACCENT + "▸ Left-Click: Preview Exact Drop %",
                    keys > 0 ? GuiTheme.SUCCESS + "▸ Right-Click: Animated Roulette Unbox!"
                            : GuiTheme.MUTED + "▸ Shift+Right-Click with Key: Instant Open"
            ), e -> {
                playClick(viewer);
                if (e.isRightClick() && crates.countKeysInInventory(viewer, c.id()) > 0) {
                    crates.startUnbox(viewer, c, e.isShiftClick());
                } else {
                    manager.push(viewer, new CrateLootPreviewMenu(manager, crates, c));
                }
            });
        }

        setSlot(27, GuiTheme.backButton(manager.hasPrevious(viewer)), e -> {
            playClick(viewer);
            manager.back(viewer);
        });
    }
}
