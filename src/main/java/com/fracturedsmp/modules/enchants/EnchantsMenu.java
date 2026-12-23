package com.fracturedsmp.modules.enchants;

import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.core.ui.MenuManager;
import com.fracturedsmp.core.ui.ReactiveMenu;
import com.fracturedsmp.economy.EconomyService;
import com.fracturedsmp.economy.MoneyUtil;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

public final class EnchantsMenu extends ReactiveMenu {
    private final QoLEnchantService enchants;
    private final EconomyService economy;

    public EnchantsMenu(MenuManager manager, QoLEnchantService enchants, EconomyService economy) {
        super(manager, 4, GuiTheme.mm(GuiTheme.ACCENT + "<bold>✦ QoL Custom Enchants (Non-P2W)</bold>"));
        this.enchants = enchants;
        this.economy = economy;
    }

    @Override
    public void render(Player viewer) {
        fillBorder(GuiTheme.borderDark());
        fillAnimatedCornerAccents();

        ItemStack held = viewer.getInventory().getItemInMainHand();
        String sym = economy.symbol();

        setSlot(4, GuiTheme.button(
                held.getType().isAir() ? Material.BARRIER : held.getType(),
                GuiTheme.GOLD + "<bold>Held Item</bold>",
                !held.getType().isAir(),
                held.getType().isAir() ? GuiTheme.DANGER + "Hold a Pickaxe, Axe, Hoe, Sword, or Boots!"
                        : GuiTheme.SUCCESS + "Ready to enchant: <white>" + held.getType().name().replace('_', ' '),
                GuiTheme.MUTED + "Balance: " + GuiTheme.GOLD + MoneyUtil.format(sym, economy.getBalance(viewer.getUniqueId()))
        ));

        int[] slots = {10, 11, 12, 14, 15, 16};
        QoLEnchantService.QoLEnchant[] all = QoLEnchantService.QoLEnchant.values();
        for (int i = 0; i < Math.min(slots.length, all.length); i++) {
            QoLEnchantService.QoLEnchant e = all[i];
            boolean compatible = QoLEnchantService.isCompatible(held.getType(), e);
            boolean already = enchants.hasEnchant(held, e);
            long price = enchants.getPriceCents(e);

            setSlot(slots[i], GuiTheme.button(
                    e.icon,
                    GuiTheme.ACCENT + "<bold>✦ " + e.display + " I</bold>",
                    already || compatible,
                    GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━",
                    GuiTheme.MUTED + e.description,
                    GuiTheme.MUTED + "Applies To: <white>" + e.targetLabel,
                    GuiTheme.MUTED + "Cost: " + GuiTheme.GOLD + MoneyUtil.format(sym, price),
                    GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━",
                    already ? GuiTheme.SUCCESS + "✔ Already on held item"
                            : (compatible ? GuiTheme.SUCCESS + "▸ Click to enchant held item!" : GuiTheme.DANGER + "Hold a compatible item first")
            ), click -> {
                String err = enchants.applyToHeldItem(viewer, e);
                if (err != null) {
                    playError(viewer);
                    viewer.sendActionBar(GuiTheme.mm(GuiTheme.DANGER + err));
                }
                refresh(viewer);
            });
        }

        setSlot(27, GuiTheme.backButton(manager.hasPrevious(viewer)), e -> {
            playClick(viewer);
            manager.back(viewer);
        });
    }
}
