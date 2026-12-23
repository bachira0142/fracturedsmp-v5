package com.fracturedsmp.modules.staff;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.perf.PerformanceGuardrail;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.core.ui.MenuManager;
import com.fracturedsmp.core.ui.ReactiveMenu;
import net.kyori.adventure.bossbar.BossBar;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.entity.Player;

public final class StaffMenu extends ReactiveMenu {
    private final FracturedSMPPlugin plugin;
    private final PerformanceGuardrail guardrail;

    public StaffMenu(MenuManager manager, FracturedSMPPlugin plugin, PerformanceGuardrail guardrail) {
        super(manager, 4, GuiTheme.mm(GuiTheme.DANGER + "<bold>Staff Control Panel</bold>"));
        this.plugin = plugin;
        this.guardrail = guardrail;
    }

    @Override
    public boolean isLiveTicking() { return true; }

    @Override
    public int refreshIntervalTicks() { return 20; }

    @Override
    public void render(Player viewer) {
        fillBorder(GuiTheme.borderDark());
        fillAnimatedCornerAccents();

        double tps = guardrail.getTps();
        double mspt = guardrail.getMspt();
        String stateColor = switch (guardrail.getState()) {
            case NORMAL -> GuiTheme.SUCCESS;
            case ELEVATED -> GuiTheme.GOLD;
            case CRITICAL -> GuiTheme.DANGER;
        };

        setSlot(10, GuiTheme.button(Material.CLOCK, GuiTheme.ACCENT + "<bold>Server Diagnostics</bold>", true,
                GuiTheme.MUTED + "TPS: " + stateColor + String.format("%.2f", tps),
                GuiTheme.MUTED + "MSPT: " + stateColor + String.format("%.2fms", mspt),
                GuiTheme.MUTED + "RAM: <white>" + guardrail.usedMemoryMb() + "MB / " + guardrail.maxMemoryMb() + "MB",
                GuiTheme.GOLD + "▸ Click for full Server Status GUI"), e -> {
            if (!viewer.hasPermission("fractured.staff.status")) { playError(viewer); return; }
            playClick(viewer);
            manager.push(viewer, new ServerStatusMenu(manager, plugin, guardrail));
        });

        boolean vanished = plugin.getVanishService().isVanished(viewer.getUniqueId());
        setSlot(12, GuiTheme.button(vanished ? Material.ENDER_EYE : Material.ENDER_PEARL, GuiTheme.GOLD + "<bold>Vanish Mode</bold>", vanished,
                GuiTheme.MUTED + "Status: " + (vanished ? GuiTheme.SUCCESS + "● ENABLED" : GuiTheme.DARK + "○ DISABLED"),
                GuiTheme.MUTED + "Hides from players, mobs & pickups.",
                GuiTheme.ACCENT + "▸ Click to toggle vanish"), e -> {
            if (!viewer.hasPermission("fractured.staff.vanish")) { playError(viewer); return; }
            boolean now = plugin.getVanishService().toggle(viewer);
            playClick(viewer);
            plugin.getAudit().log(viewer.getName(), "VANISH", "Toggled vanish: " + now);
            viewer.sendMessage(GuiTheme.mm(GuiTheme.GOLD + "Vanish is now " + (now ? GuiTheme.SUCCESS + "ON" : GuiTheme.DANGER + "OFF")));
            refresh(viewer);
        });

        setSlot(13, GuiTheme.button(Material.PLAYER_HEAD, GuiTheme.DANGER + "<bold>Player Moderation Panel</bold>", true,
                GuiTheme.MUTED + "Clickable Player-Head Dashboard:",
                GuiTheme.ACCENT + "• InvSee & EnderChest View",
                GuiTheme.ACCENT + "• 1-Click Freeze, Teleport & Quick-Punish"), e -> {
            if (!viewer.hasPermission("fractured.staff.freeze")) { playError(viewer); return; }
            playClick(viewer);
            manager.push(viewer, new StaffPlayerDashboardMenu(manager, plugin));
        });

        setSlot(14, GuiTheme.button(Material.GRASS_BLOCK, GuiTheme.SUCCESS + "<bold>Cycle Gamemode</bold>", false,
                GuiTheme.MUTED + "Current: <white>" + viewer.getGameMode().name(),
                GuiTheme.ACCENT + "▸ Click to cycle"), e -> {
            if (!viewer.hasPermission("fractured.staff.gamemode")) { playError(viewer); return; }
            GameMode next = switch (viewer.getGameMode()) {
                case SURVIVAL -> GameMode.CREATIVE;
                case CREATIVE -> GameMode.SPECTATOR;
                default -> GameMode.SURVIVAL;
            };
            viewer.setGameMode(next);
            playClick(viewer);
            refresh(viewer);
        });

        boolean maint = plugin.isMaintenanceMode();
        setSlot(16, GuiTheme.button(maint ? Material.REDSTONE_BLOCK : Material.EMERALD_BLOCK, GuiTheme.DANGER + "<bold>Maintenance Mode</bold>", maint,
                GuiTheme.MUTED + "Status: " + (maint ? GuiTheme.DANGER + "ACTIVE (Staff Only)" : GuiTheme.SUCCESS + "OPEN"),
                GuiTheme.ACCENT + "▸ Click to toggle"), e -> {
            if (!viewer.hasPermission("fractured.staff.maintenance")) { playError(viewer); return; }
            boolean now = plugin.toggleMaintenance();
            playClick(viewer);
            plugin.getAudit().log(viewer.getName(), "MAINTENANCE", "Toggled maintenance: " + now);
            Bukkit.broadcast(GuiTheme.mm(GuiTheme.PRIMARY + "[FracturedSMP] " + GuiTheme.MUTED + "Maintenance mode is now " + (now ? GuiTheme.DANGER + "ON" : GuiTheme.SUCCESS + "OFF")));
            refresh(viewer);
        });

        setSlot(20, GuiTheme.button(Material.BELL, GuiTheme.GOLD + "<bold>BossBar Broadcast</bold>", false,
                GuiTheme.MUTED + "Send a chat + 12s animated BossBar alert."), e -> {
            if (!viewer.hasPermission("fractured.staff.broadcast")) { playError(viewer); return; }
            playClick(viewer);
            manager.preserveStackForInput(viewer, "Enter broadcast message:", msg -> {
                Bukkit.broadcast(GuiTheme.mm(GuiTheme.PRIMARY + "<bold>Broadcast</bold> <#475569>» <white>" + msg));
                plugin.getAnnouncer().broadcastTimed(GuiTheme.PRIMARY + "<bold>FRACTURED SMP: </bold><white>" + msg, BossBar.Color.PURPLE, 12);
                plugin.getAudit().log(viewer.getName(), "BROADCAST", msg);
                manager.reopenCurrent(viewer);
            });
        });

        setSlot(22, GuiTheme.button(Material.AMETHYST_SHARD, GuiTheme.PRIMARY + "<bold>★ Switch to Dialog Panel</bold>", true,
                GuiTheme.MUTED + "Open the native 1.21.11 Staff Dialog UI."), e -> {
            Bukkit.getScheduler().runTask(plugin, () -> {
                viewer.closeInventory();
                plugin.getDialogMenus().openStaffPanel(viewer);
            });
        });

        setSlot(21, GuiTheme.button(Material.CHEST, GuiTheme.ACCENT + "<bold>Run Async Snapshot Backup</bold>", false,
                GuiTheme.MUTED + "Saves DB + YAMLs to plugins/FracturedSMP/backups/"), e -> {
            playClick(viewer);
            plugin.getBackups().runSnapshotAsync(res -> viewer.sendMessage(GuiTheme.mm(res)));
        });

        setSlot(23, GuiTheme.button(Material.TNT, GuiTheme.DANGER + "<bold>Safe 60s Restart</bold>", plugin.getRestarts().isRestarting(),
                GuiTheme.MUTED + "BossBar countdown + 30s combat-safe shield.",
                GuiTheme.GOLD + "Right-click to cancel active restart."), e -> {
            if (e.isRightClick()) {
                plugin.getRestarts().cancelRestart(true);
            } else {
                plugin.getRestarts().scheduleRestart(60, "Staff Triggered Safe Reboot");
            }
            playClick(viewer);
            refresh(viewer);
        });

        setSlot(24, GuiTheme.button(Material.COMPARATOR, GuiTheme.SUCCESS + "<bold>Hot Reload All Configs</bold>", false,
                GuiTheme.MUTED + "Reloads config, shop, roles, kits, sounds & unstable."), e -> {
            plugin.reloadAllConfigs();
            playSuccess(viewer);
            plugin.getAudit().log(viewer.getName(), "RELOAD", "Reloaded all v5.0 configs");
            viewer.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "Reloaded all FracturedSMP v5.0 configs!"));
            refresh(viewer);
        });

        setSlot(27, GuiTheme.backButton(manager.hasPrevious(viewer)), e -> {
            playClick(viewer);
            manager.back(viewer);
        });
    }
}
