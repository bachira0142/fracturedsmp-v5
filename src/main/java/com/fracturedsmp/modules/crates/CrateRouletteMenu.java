package com.fracturedsmp.modules.crates;

import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.core.ui.MenuManager;
import com.fracturedsmp.core.ui.ReactiveMenu;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.List;

/**
 * CS:GO-style Animated Roulette Unboxing Menu (27 slots).
 * Smoothly decelerates onto the pre-rolled winner in center slot 13.
 * Safely delivers the reward even if closed early so a key is NEVER lost!
 */
public final class CrateRouletteMenu extends ReactiveMenu {
    private static final int TOTAL_STEPS = 22;
    private static final int TAPE_SIZE = TOTAL_STEPS + 10;
    private static final int WINNER_INDEX = TOTAL_STEPS + 4; // Lands squarely in slot 13 (offset + 4)

    private final Plugin plugin;
    private final CratesService crates;
    private final CratesService.CrateDef crate;
    private final CratesService.CrateReward winner;
    private final List<CratesService.CrateReward> tape = new ArrayList<>(TAPE_SIZE);

    private int step = 0;
    private boolean delivered = false;
    private boolean started = false;
    private BukkitTask animTask;

    public CrateRouletteMenu(
            MenuManager manager, Plugin plugin, CratesService crates,
            CratesService.CrateDef crate, CratesService.CrateReward winner
    ) {
        super(manager, 3, GuiTheme.mm(crate.display() + " <#fbbf24>✦ Spinning..."));
        this.plugin = plugin;
        this.crates = crates;
        this.crate = crate;
        this.winner = winner;
        for (int i = 0; i < TAPE_SIZE; i++) {
            tape.add(i == WINNER_INDEX ? winner : crates.rollReward(crate));
        }
    }

    @Override
    public void render(Player viewer) {
        ItemStack dark = GuiTheme.borderDark();
        for (int i = 0; i < 9; i++) setSlot(i, dark);
        for (int i = 18; i < 27; i++) setSlot(i, dark);

        // Golden pointer markers pointing at center slot 13
        ItemStack pointer = GuiTheme.button(Material.HOPPER, GuiTheme.GOLD + "<bold>▼ WINNING SLOT ▼</bold>", true);
        ItemStack pointerUp = GuiTheme.button(Material.GOLD_INGOT, GuiTheme.GOLD + "<bold>▲ WINNING SLOT ▲</bold>", true);
        setSlot(4, pointer);
        setSlot(22, pointerUp);

        // Render 9-slot horizontal tape across middle row (slots 9..17)
        for (int col = 0; col < 9; col++) {
            int idx = Math.min(tape.size() - 1, step + col);
            CratesService.CrateReward r = tape.get(idx);
            boolean center = (col == 4);
            ItemStack icon = GuiTheme.button(
                    r.icon(),
                    r.display(),
                    center || r.rarity() == CratesService.Rarity.MYTHIC,
                    r.rarity().colorTag + r.rarity().label
            );
            setSlot(9 + col, icon);
        }

        if (!started) {
            started = true;
            scheduleNextStep(viewer, 2L);
        }
    }

    private void scheduleNextStep(Player viewer, long delayTicks) {
        animTask = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (delivered || !viewer.isOnline()) return;
            step++;
            if (step >= TOTAL_STEPS) {
                step = TOTAL_STEPS;
                refresh(viewer);
                deliverOnce(viewer);
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    if (viewer.isOnline() && viewer.getOpenInventory().getTopInventory().getHolder() == this) {
                        viewer.closeInventory();
                    }
                }, 32L);
                return;
            }
            refresh(viewer);
            float pitch = 0.85f + ((float) step / TOTAL_STEPS) * 0.85f;
            viewer.playSound(viewer.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 0.7f, pitch);
            long nextDelay = step < 12 ? 2L : (step < 17 ? 4L : (step < 20 ? 6L : 9L));
            scheduleNextStep(viewer, nextDelay);
        }, delayTicks);
    }

    private void deliverOnce(Player viewer) {
        if (delivered) return;
        delivered = true;
        if (animTask != null) { animTask.cancel(); animTask = null; }
        crates.deliverReward(viewer, crate, winner);
    }

    @Override
    public void onClose(Player viewer) {
        deliverOnce(viewer);
    }
}
