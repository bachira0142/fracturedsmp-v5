package com.fracturedsmp.core.ui;

import com.fracturedsmp.core.config.SoundProfile;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;

public abstract class ReactiveMenu implements InventoryHolder {
    protected final MenuManager manager;
    protected final int rows;
    private final Inventory inventory;
    private final ItemStack[] lastRendered;
    private final ItemStack[] pendingItems;
    private final boolean[] pendingWritten;
    private final Map<Integer, Consumer<InventoryClickEvent>> clickHandlers = new HashMap<>();
    private final Map<Integer, Consumer<InventoryClickEvent>> pendingHandlers = new HashMap<>();
    protected int animFrame = 0;

    protected ReactiveMenu(MenuManager manager, int rows, Component title) {
        this.manager = manager;
        this.rows = Math.clamp(rows, 1, 6);
        int size = this.rows * 9;
        this.inventory = Bukkit.createInventory(this, size, title);
        this.lastRendered = new ItemStack[size];
        this.pendingItems = new ItemStack[size];
        this.pendingWritten = new boolean[size];
    }

    public abstract void render(Player viewer);

    public boolean isLiveTicking() {
        return false;
    }

    public int refreshIntervalTicks() {
        return 20;
    }

    public boolean allowPlayerSlotInteraction(InventoryClickEvent event) {
        return false;
    }

    public void onClose(Player viewer) {}

    protected final void setSlot(int slot, ItemStack item, Consumer<InventoryClickEvent> handler) {
        if (slot < 0 || slot >= inventory.getSize()) return;
        pendingItems[slot] = item;
        pendingWritten[slot] = true;
        if (handler != null) pendingHandlers.put(slot, handler);
        else pendingHandlers.remove(slot);
    }

    protected final void setSlot(int slot, ItemStack item) {
        setSlot(slot, item, null);
    }

    protected final void clearSlot(int slot) {
        setSlot(slot, null, null);
    }

    protected final void fillBorder(ItemStack pane) {
        int size = inventory.getSize();
        for (int i = 0; i < size; i++) {
            int row = i / 9;
            int col = i % 9;
            if (row == 0 || row == rows - 1 || col == 0 || col == 8) {
                setSlot(i, pane);
            }
        }
    }

    protected final void fillAnimatedCornerAccents() {
        boolean pulse = (animFrame % 2 == 0) && manager.allowAnimations();
        ItemStack accent = GuiTheme.borderAccent(pulse);
        setSlot(0, accent);
        setSlot(8, accent);
        setSlot((rows - 1) * 9, accent);
        setSlot(rows * 9 - 1, accent);
    }

    protected final void playClick(Player player) { manager.sounds().play(player, SoundProfile.Cue.CLICK); }
    protected final void playPage(Player player) { manager.sounds().play(player, SoundProfile.Cue.PAGE); }
    protected final void playSuccess(Player player) { manager.sounds().play(player, SoundProfile.Cue.SUCCESS); }
    protected final void playPurchase(Player player) { manager.sounds().play(player, SoundProfile.Cue.PURCHASE); }
    protected final void playError(Player player) { manager.sounds().play(player, SoundProfile.Cue.ERROR); }

    public final void renderBuffered(Player viewer) {
        int size = inventory.getSize();
        for (int i = 0; i < size; i++) {
            pendingItems[i] = null;
            pendingWritten[i] = false;
        }
        pendingHandlers.clear();
        render(viewer);

        // Flush ONCE so border fills NEVER flash over real buttons!
        clickHandlers.clear();
        clickHandlers.putAll(pendingHandlers);
        for (int i = 0; i < size; i++) {
            if (!pendingWritten[i]) continue;
            ItemStack next = pendingItems[i];
            if (!Objects.equals(lastRendered[i], next)) {
                inventory.setItem(i, next);
                lastRendered[i] = (next == null) ? null : next.clone();
            }
        }
    }

    public final void refresh(Player viewer) {
        animFrame++;
        renderBuffered(viewer);
    }

    public final void handleClick(InventoryClickEvent event) {
        int rawSlot = event.getRawSlot();
        if (rawSlot < 0 || rawSlot >= inventory.getSize()) return;
        Consumer<InventoryClickEvent> handler = clickHandlers.get(rawSlot);
        if (handler != null) {
            try {
                handler.accept(event);
            } catch (Exception ex) {
                if (event.getWhoClicked() instanceof Player p) {
                    p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Menu action error: " + ex.getMessage()));
                    playError(p);
                }
            }
        }
    }

    @Override
    public final Inventory getInventory() {
        return inventory;
    }
}
