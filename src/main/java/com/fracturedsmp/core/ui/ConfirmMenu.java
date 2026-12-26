package com.fracturedsmp.core.ui;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/** Reusable 27-slot Yes/No Confirmation Popup ported from v3 onto ReactiveMenu. */
public final class ConfirmMenu extends ReactiveMenu {
    private final ItemStack previewItem;
    private final String confirmLabel;
    private final Runnable onConfirm;
    private final Runnable onCancel;
    private boolean handled = false;

    public ConfirmMenu(MenuManager manager, String titleMm, ItemStack previewItem, String confirmLabel, Runnable onConfirm, Runnable onCancel) {
        super(manager, 3, GuiTheme.mm(titleMm));
        this.previewItem = previewItem;
        this.confirmLabel = confirmLabel;
        this.onConfirm = onConfirm;
        this.onCancel = onCancel;
    }

    @Override
    public void render(Player viewer) {
        fillBorder(GuiTheme.borderDark());
        fillAnimatedCornerAccents();

        setSlot(11, GuiTheme.button(Material.LIME_CONCRETE, GuiTheme.SUCCESS + "<bold>✔ " + confirmLabel + "</bold>", true,
                GuiTheme.MUTED + "Click to confirm this action."), e -> {
            handled = true;
            playPurchase(viewer);
            if (onConfirm != null) onConfirm.run();
        });

        setSlot(13, previewItem);

        setSlot(15, GuiTheme.button(Material.RED_CONCRETE, GuiTheme.DANGER + "<bold>✕ Cancel</bold>", false,
                GuiTheme.MUTED + "Go back safely without making changes."), e -> {
            handled = true;
            playClick(viewer);
            if (onCancel != null) onCancel.run();
            else manager.back(viewer);
        });
    }

    @Override
    public void onClose(Player viewer) {
        if (!handled && onCancel != null) {
            handled = true;
        }
    }
}
