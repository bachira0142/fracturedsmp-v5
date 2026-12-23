package com.fracturedsmp.core.ui;

import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;

import java.util.List;

public abstract class PaginatedReactiveMenu<T> extends ReactiveMenu {
    private static final int[] CONTENT_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40, 41, 42, 43
    };

    protected int page = 0;

    protected PaginatedReactiveMenu(MenuManager manager, Component title) {
        super(manager, 6, title);
    }

    protected abstract List<T> getEntries(Player viewer);
    protected abstract ItemStack renderEntry(Player viewer, T entry);
    protected abstract void onEntryClick(Player viewer, T entry, InventoryClickEvent event);
    protected void renderChrome(Player viewer, int currentPage, int totalPages) {}

    @Override
    public final void render(Player viewer) {
        fillBorder(GuiTheme.borderDark());

        List<T> entries = getEntries(viewer);
        int perPage = CONTENT_SLOTS.length;
        int totalPages = Math.max(1, (int) Math.ceil((double) entries.size() / perPage));
        page = Math.clamp(page, 0, totalPages - 1);

        int start = page * perPage;
        for (int i = 0; i < perPage; i++) {
            int slot = CONTENT_SLOTS[i];
            int idx = start + i;
            if (idx < entries.size()) {
                T entry = entries.get(idx);
                setSlot(slot, renderEntry(viewer, entry), e -> onEntryClick(viewer, entry, e));
            } else {
                clearSlot(slot);
            }
        }

        setSlot(45, GuiTheme.backButton(manager.hasPrevious(viewer)), e -> {
            playClick(viewer);
            manager.back(viewer);
        });

        boolean hasPrev = page > 0;
        setSlot(48, GuiTheme.pageButton("◂ Prev (" + (page + 1) + "/" + totalPages + ")", hasPrev), e -> {
            if (hasPrev) { page--; playPage(viewer); refresh(viewer); }
            else playError(viewer);
        });

        boolean hasNext = page < totalPages - 1;
        setSlot(50, GuiTheme.pageButton("Next (" + (page + 1) + "/" + totalPages + ") ▸", hasNext), e -> {
            if (hasNext) { page++; playPage(viewer); refresh(viewer); }
            else playError(viewer);
        });

        renderChrome(viewer, page + 1, totalPages);
    }
}
