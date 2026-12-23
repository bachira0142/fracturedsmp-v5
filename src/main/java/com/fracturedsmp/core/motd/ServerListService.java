package com.fracturedsmp.core.motd;

import com.destroystokyo.paper.event.server.PaperServerListPingEvent;
import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.modules.events.FractureEventService;
import com.fracturedsmp.modules.factions.WarEventService;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;

public final class ServerListService implements Listener {
    private final FracturedSMPPlugin plugin;

    public ServerListService(FracturedSMPPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onServerListPing(PaperServerListPingEvent event) {
        if (!plugin.getConfig().getBoolean("motd.enabled", true)) return;

        String line1 = plugin.getConfig().getString("motd.line1",
                "<gradient:#3fe0d0:#7c5cff><bold>FracturedSMP</bold></gradient> <#94a3b8>[1.20 - 1.21] <#475569>• <#f87171><bold>Unstable Public SMP</bold>");
        String line2;

        if (plugin.isMaintenanceMode()) {
            line2 = "<#f87171><bold>🚧 MAINTENANCE MODE</bold> <#475569>• <#94a3b8>Back online soon — check Discord!";
        } else if (plugin.getWarEvents().getActiveWar() != null) {
            WarEventService.ActiveWar war = plugin.getWarEvents().getActiveWar();
            line2 = "<gradient:#ef4444:#fbbf24><bold>⚔ LIVE WAR:</bold></gradient> <white>" + war.title + " <#475569>(ATK " + war.attackerScore + " vs DEF " + war.defenderScore + ")";
        } else if (plugin.getFractureEvents().getActiveType() != null) {
            FractureEventService.EventType ev = plugin.getFractureEvents().getActiveType();
            line2 = "<gradient:#a855f7:#38bdf8><bold>⚡ LIVE EVENT:</bold></gradient> <white>" + ev.display + " <#475569>• <#4ade80>Join Now!";
        } else {
            line2 = plugin.getConfig().getString("motd.line2",
                    "<#fbbf24>Custom Events <#475569>• <#38bdf8>Bounties <#475569>• <#4ade80><bold>100% Non-P2W</bold>");
        }

        event.motd(GuiTheme.mm(line1 + "\n" + line2));
    }
}
