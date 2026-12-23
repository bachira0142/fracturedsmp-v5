package com.fracturedsmp.core.ui;

import com.fracturedsmp.economy.MoneyUtil;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.List;
import java.util.function.BiPredicate;
import java.util.function.IntToLongFunction;

public final class TradeQuantityMenu extends ReactiveMenu {
    public enum Mode { BUY, SELL }

    private final Mode mode;
    private final String itemName;
    private final Material displayMaterial;
    private final String currencySymbol;
    private final int maxQuantity;
    private final IntToLongFunction totalPriceCentsFn;
    private final BiPredicate<Player, Integer> executeTrade;
    private int quantity = 1;

    public TradeQuantityMenu(
            MenuManager manager, Mode mode, String itemName, Material displayMaterial,
            String currencySymbol, int maxQuantity, IntToLongFunction totalPriceCentsFn, BiPredicate<Player, Integer> executeTrade
    ) {
        super(manager, 3, GuiTheme.mm((mode == Mode.BUY ? GuiTheme.SUCCESS + "Buy: " : GuiTheme.GOLD + "Sell: ") + itemName));
        this.mode = mode;
        this.itemName = itemName;
        this.displayMaterial = displayMaterial;
        this.currencySymbol = currencySymbol;
        this.maxQuantity = Math.max(1, maxQuantity);
        this.totalPriceCentsFn = totalPriceCentsFn;
        this.executeTrade = executeTrade;
    }

    @Override
    public void render(Player viewer) {
        fillBorder(GuiTheme.borderDark());

        setDeltaButton(10, -64, Material.RED_STAINED_GLASS_PANE, viewer);
        setDeltaButton(11, -16, Material.RED_STAINED_GLASS_PANE, viewer);
        setDeltaButton(12, -1,  Material.ORANGE_STAINED_GLASS_PANE, viewer);

        long totalCents = totalPriceCentsFn.applyAsLong(quantity);
        String verb = (mode == Mode.BUY) ? "Confirm Purchase" : "Confirm Sale";

        ItemStack center = GuiTheme.button(
                displayMaterial,
                GuiTheme.PRIMARY + itemName + " <white>x" + quantity,
                true,
                List.of(
                        GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━",
                        GuiTheme.MUTED + "Quantity: <white>" + quantity + GuiTheme.DARK + " / " + maxQuantity,
                        GuiTheme.MUTED + "Total: " + GuiTheme.GOLD + MoneyUtil.format(currencySymbol, totalCents),
                        GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━",
                        GuiTheme.SUCCESS + "▸ Click to " + verb
                )
        );
        // Clamp visual stack count to material's real maxStackSize to prevent Paper 1.21.11 stack glitches!
        center.setAmount(Math.clamp(quantity, 1, Math.max(1, displayMaterial.getMaxStackSize())));

        setSlot(13, center, e -> {
            if (executeTrade.test(viewer, quantity)) {
                playPurchase(viewer);
                manager.back(viewer);
            } else {
                playError(viewer);
                refresh(viewer);
            }
        });

        setDeltaButton(14, +1,  Material.LIME_STAINED_GLASS_PANE, viewer);
        setDeltaButton(15, +16, Material.LIME_STAINED_GLASS_PANE, viewer);
        setDeltaButton(16, +64, Material.GREEN_STAINED_GLASS_PANE, viewer);

        setSlot(18, GuiTheme.backButton(true), e -> { playClick(viewer); manager.back(viewer); });

        setSlot(21, GuiTheme.button(Material.NAME_TAG, GuiTheme.GOLD + "Custom Quantity", false,
                GuiTheme.MUTED + "Type exact batch count in chat."), e -> {
            playClick(viewer);
            manager.preserveStackForInput(viewer, "Enter quantity (1 - " + maxQuantity + "):", input -> {
                try { quantity = Math.clamp(Integer.parseInt(input.trim()), 1, maxQuantity); }
                catch (NumberFormatException ex) { viewer.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Invalid number.")); }
                manager.reopenCurrent(viewer);
            });
        });

        setSlot(23, GuiTheme.button(Material.HOPPER, GuiTheme.ACCENT + (mode == Mode.BUY ? "Set Max Affordable" : "Sell All Available"), false,
                GuiTheme.MUTED + "Sets quantity to <white>" + maxQuantity + GuiTheme.MUTED + "."), e -> {
            quantity = maxQuantity; playClick(viewer); refresh(viewer);
        });
    }

    private void setDeltaButton(int slot, int delta, Material pane, Player viewer) {
        String sign = delta > 0 ? GuiTheme.SUCCESS + "+" + delta : GuiTheme.DANGER + delta;
        setSlot(slot, GuiTheme.button(pane, sign, false, GuiTheme.MUTED + "Adjust quantity by " + delta), e -> {
            quantity = Math.clamp(quantity + delta, 1, maxQuantity);
            playClick(viewer);
            refresh(viewer);
        });
    }
}
