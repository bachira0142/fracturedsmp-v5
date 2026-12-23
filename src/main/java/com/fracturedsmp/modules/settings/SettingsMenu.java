package com.fracturedsmp.modules.settings;

import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.core.ui.MenuManager;
import com.fracturedsmp.core.ui.ReactiveMenu;
import org.bukkit.Material;
import org.bukkit.entity.Player;

public final class SettingsMenu extends ReactiveMenu {
    private final SettingsService settings;

    public SettingsMenu(MenuManager manager, SettingsService settings) {
        super(manager, 4, GuiTheme.mm(GuiTheme.ACCENT + "<bold>Personal Settings & FPS Toggles</bold>"));
        this.settings = settings;
    }

    @Override
    public void render(Player viewer) {
        fillBorder(GuiTheme.borderDark());

        // Row 2: Low-Spec FPS & HUD Toggles
        renderToggle(10, Material.PAINTING, "Sidebar Scoreboard", "Toggle the live right-side HUD", SettingsService.Toggle.SCOREBOARD, viewer);
        renderToggle(11, Material.DRAGON_HEAD, "Event Boss Bars", "Hide non-critical stacked BossBars", SettingsService.Toggle.BOSSBARS, viewer);
        renderToggle(12, Material.SKELETON_SKULL, "Death Messages", "Toggle global PvP death messages", SettingsService.Toggle.DEATH_MESSAGES, viewer);
        renderToggle(13, Material.EMERALD_BLOCK, "Trade Requests (/trade)", "Accept or block incoming trades", SettingsService.Toggle.TRADE_REQUESTS, viewer);
        renderToggle(14, Material.WRITABLE_BOOK, "Private Messages (/msg)", "Accept or block direct messages", SettingsService.Toggle.PMS, viewer);
        renderToggle(15, Material.FIREWORK_STAR, "Custom Particles (FPS!)", "Disable kill/trail particles for max FPS", SettingsService.Toggle.PARTICLES, viewer);
        renderToggle(16, Material.NOTE_BLOCK, "UI & Action Sounds", "Toggle click & reward sound effects", SettingsService.Toggle.SOUNDS, viewer);

        // Row 3: Extra Social + UI Mode Switch
        renderToggle(19, Material.ENDER_PEARL, "Teleport Requests (/tpa)", "Accept or block incoming /tpa", SettingsService.Toggle.TPA, viewer);
        renderToggle(20, Material.GOLD_INGOT, "Auction Outbid Alerts", "Toggle auction notifications", SettingsService.Toggle.AUCTION_ALERTS, viewer);

        SettingsService.UiMode mode = settings.getUiMode(viewer.getUniqueId());
        boolean isDialog = mode == SettingsService.UiMode.DIALOG;
        setSlot(25, GuiTheme.button(
                isDialog ? Material.AMETHYST_SHARD : Material.CHEST,
                GuiTheme.PRIMARY + "<bold>Menu UI Style</bold>",
                isDialog,
                GuiTheme.MUTED + "Current: " + (isDialog ? GuiTheme.SUCCESS + "★ Dialog UI (1.21.11 Native)" : GuiTheme.GOLD + "▤ Inventory Chest UI"),
                GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━",
                GuiTheme.ACCENT + "▸ Click to switch between Dialog & Chest UI"
        ), e -> {
            SettingsService.UiMode next = settings.toggleUiMode(viewer.getUniqueId());
            playClick(viewer);
            viewer.sendActionBar(GuiTheme.mm(GuiTheme.SUCCESS + "Menu UI switched to <white>" + next.name()));
            refresh(viewer);
        });

        setSlot(27, GuiTheme.backButton(manager.hasPrevious(viewer)), e -> {
            playClick(viewer);
            manager.back(viewer);
        });
    }

    private void renderToggle(int slot, Material icon, String label, String desc, SettingsService.Toggle toggle, Player viewer) {
        boolean on = settings.isEnabled(viewer.getUniqueId(), toggle);
        setSlot(slot, GuiTheme.button(
                icon,
                GuiTheme.ACCENT + "<bold>" + label + "</bold>",
                on,
                GuiTheme.MUTED + desc,
                GuiTheme.MUTED + "State: " + (on ? GuiTheme.SUCCESS + "● ENABLED" : GuiTheme.DANGER + "○ DISABLED"),
                GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━",
                GuiTheme.GOLD + "▸ Click to toggle"
        ), e -> {
            boolean now = settings.flip(viewer.getUniqueId(), toggle);
            playClick(viewer);
            viewer.sendActionBar(GuiTheme.mm(GuiTheme.ACCENT + label + ": " + (now ? GuiTheme.SUCCESS + "ON" : GuiTheme.DANGER + "OFF")));
            refresh(viewer);
        });
    }
}
