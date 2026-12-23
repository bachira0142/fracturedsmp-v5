package com.fracturedsmp.modules.kits;

import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.core.ui.MenuManager;
import com.fracturedsmp.core.ui.ReactiveMenu;
import com.fracturedsmp.economy.EconomyService;
import com.fracturedsmp.economy.MoneyUtil;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.List;

public final class KitPreviewMenu extends ReactiveMenu {
    private final KitsModule kits;
    private final EconomyService economy;
    private final KitsModule.KitDef kit;

    public KitPreviewMenu(MenuManager manager, KitsModule kits, EconomyService economy, KitsModule.KitDef kit) {
        super(manager, 4, GuiTheme.mm(GuiTheme.GOLD + "<bold>Kit Preview: </bold>" + kit.display()));
        this.kits = kits;
        this.economy = economy;
        this.kit = kit;
    }

    @Override
    public void render(Player viewer) {
        fillBorder(GuiTheme.borderDark());
        List<ItemStack> items = kit.items();
        int[] contentSlots = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25};
        for (int i = 0; i < Math.min(contentSlots.length, items.size()); i++) {
            setSlot(contentSlots[i], items.get(i).clone());
        }

        long rem = kits.remainingCooldownSec(viewer.getUniqueId(), kit);
        String cost = kit.costCents() == 0 ? GuiTheme.SUCCESS + "FREE" : GuiTheme.GOLD + MoneyUtil.format(economy.symbol(), kit.costCents());
        setSlot(31, GuiTheme.button(
                rem == 0L ? Material.LIME_WOOL : Material.GRAY_WOOL,
                rem == 0L ? GuiTheme.SUCCESS + "<bold>✔ Claim This Kit</bold>" : GuiTheme.MUTED + "On Cooldown / Claimed",
                rem == 0L,
                GuiTheme.MUTED + "Cost: " + cost,
                GuiTheme.MUTED + "Exact items & enchants shown above (read-only)."
        ), e -> {
            String err = kits.claim(viewer, kit);
            if (err == null) {
                playSuccess(viewer);
                viewer.sendActionBar(GuiTheme.mm(GuiTheme.SUCCESS + "✔ Claimed kit " + kit.display() + GuiTheme.SUCCESS + "!"));
                refresh(viewer);
            } else {
                playError(viewer);
                viewer.sendActionBar(GuiTheme.mm(GuiTheme.DANGER + err));
            }
        });

        setSlot(27, GuiTheme.backButton(true), e -> {
            playClick(viewer);
            manager.back(viewer);
        });
    }
}
