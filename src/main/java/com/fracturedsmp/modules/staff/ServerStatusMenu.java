package com.fracturedsmp.modules.staff;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.perf.PerformanceGuardrail;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.core.ui.MenuManager;
import com.fracturedsmp.core.ui.ReactiveMenu;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;

public final class ServerStatusMenu extends ReactiveMenu {
    private final FracturedSMPPlugin plugin;
    private final PerformanceGuardrail guardrail;

    public ServerStatusMenu(MenuManager manager, FracturedSMPPlugin plugin, PerformanceGuardrail guardrail) {
        super(manager, 4, GuiTheme.mm(GuiTheme.ACCENT + "<bold>Live Server Diagnostics</bold>"));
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

        double[] tps = guardrail.getAllTps();
        setSlot(10, GuiTheme.button(Material.CLOCK, GuiTheme.SUCCESS + "<bold>TPS</bold>", true,
                GuiTheme.MUTED + String.format("1m: <white>%.2f", tps.length > 0 ? Math.min(20.0, tps[0]) : 20.0),
                GuiTheme.MUTED + String.format("5m: <white>%.2f", tps.length > 1 ? Math.min(20.0, tps[1]) : 20.0),
                GuiTheme.MUTED + String.format("15m: <white>%.2f", tps.length > 2 ? Math.min(20.0, tps[2]) : 20.0)));

        setSlot(11, GuiTheme.button(Material.REPEATER, GuiTheme.GOLD + "<bold>MSPT & Guardrail</bold>", false,
                GuiTheme.MUTED + String.format("Average: <white>%.2fms", guardrail.getMspt()),
                GuiTheme.MUTED + "State: <white>" + guardrail.getState(),
                GuiTheme.MUTED + "Auto-Mitigate: " + (guardrail.isMitigationActive() ? GuiTheme.DANGER + "ENGAGED" : GuiTheme.SUCCESS + "STANDBY"),
                GuiTheme.MUTED + "Packets: <white>" + plugin.getPacketVisuals().activeBackend(),
                GuiTheme.MUTED + "Security Flags: " + GuiTheme.DANGER + plugin.getSecurityMonitor().getFlaggedStacks() + " stacks / " + plugin.getSecurityMonitor().getFlaggedSpikes() + " spikes"));

        setSlot(12, GuiTheme.button(Material.IRON_BLOCK, GuiTheme.ACCENT + "<bold>Memory</bold>", false,
                GuiTheme.MUTED + "Used: <white>" + guardrail.usedMemoryMb() + " MB",
                GuiTheme.MUTED + "Max: <white>" + guardrail.maxMemoryMb() + " MB"));

        setSlot(14, GuiTheme.button(Material.PLAYER_HEAD, GuiTheme.SUCCESS + "<bold>Players</bold>", false,
                GuiTheme.MUTED + "Online: <white>" + Bukkit.getOnlinePlayers().size() + " / " + Bukkit.getMaxPlayers()));

        setSlot(15, GuiTheme.button(Material.GRASS_BLOCK, GuiTheme.GOLD + "<bold>World Load</bold>", false,
                GuiTheme.MUTED + "Chunks: <white>" + guardrail.totalLoadedChunks(),
                GuiTheme.MUTED + "Entities: <white>" + guardrail.totalEntities()));

        setSlot(16, GuiTheme.button(Material.ENDER_CHEST, GuiTheme.ACCENT + "<bold>Storage & Modules</bold>", false,
                GuiTheme.MUTED + "Backend: <white>" + plugin.getDatabase().storageLabel(),
                GuiTheme.MUTED + "Healthy: " + (plugin.getDatabase().isHealthy() ? GuiTheme.SUCCESS + "YES" : GuiTheme.DANGER + "NO"),
                GuiTheme.MUTED + "Modules: <white>" + plugin.getModules().countEnabled() + " / " + plugin.getModules().getAll().size(),
                GuiTheme.MUTED + "Hooks Active: " + GuiTheme.SUCCESS + plugin.getOptionalBridge().countHooked() + " / " + plugin.getOptionalBridge().getSnapshot().size(),
                GuiTheme.MUTED + plugin.getCache().summary()));

        setSlot(22, GuiTheme.button(Material.WRITABLE_BOOK, GuiTheme.DANGER + "<bold>Export Lag Report</bold>", true,
                GuiTheme.MUTED + "Writes a full diagnostic snapshot to disk."), e -> {
            String path = guardrail.writeLagReportToDisk(plugin.getDatabase(), plugin.getModules().countEnabled(), plugin.getModules().getAll().size());
            playSuccess(viewer);
            viewer.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "Saved lag report to <white>" + path));
        });

        setSlot(27, GuiTheme.backButton(manager.hasPrevious(viewer)), e -> {
            playClick(viewer);
            manager.back(viewer);
        });
    }
}
