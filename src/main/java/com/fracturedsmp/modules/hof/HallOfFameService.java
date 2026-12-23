package com.fracturedsmp.modules.hof;

import com.fracturedsmp.core.compat.OptionalPluginBridge;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.economy.EconomyService;
import com.fracturedsmp.economy.MoneyUtil;
import com.fracturedsmp.modules.hologram.HologramService;
import com.fracturedsmp.storage.DatabaseManager;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.Vector;

import java.lang.reflect.Method;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;

public final class HallOfFameService {
    private final Plugin plugin;
    private final DatabaseManager db;
    private final EconomyService economy;
    private final HologramService holograms;
    private final OptionalPluginBridge bridge;

    public HallOfFameService(Plugin plugin, DatabaseManager db, EconomyService economy, HologramService holograms, OptionalPluginBridge bridge) {
        this.plugin = plugin;
        this.db = db;
        this.economy = economy;
        this.holograms = holograms;
        this.bridge = bridge;
    }

    public void buildHallOfFame(Player admin) {
        String topRichName = "No Winner Yet";
        String topRichStat = "$0";
        List<EconomyService.BaltopEntry> rich = economy.getTop(1, 0);
        if (!rich.isEmpty()) {
            topRichName = rich.getFirst().name();
            topRichStat = MoneyUtil.formatCompact(economy.symbol(), rich.getFirst().balanceCents());
        }

        String topKillerName = "No Winner Yet";
        int topKills = 0;
        String topTeamName = "No Team Yet";
        String topTeamBank = "$0";

        try (Connection c = db.getConnection()) {
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT b.name, s.kills FROM player_stats s LEFT JOIN balances b ON s.uuid = b.uuid ORDER BY s.kills DESC LIMIT 1");
                 ResultSet rs = ps.executeQuery()) {
                if (rs.next() && rs.getInt(2) > 0) {
                    topKillerName = rs.getString(1) != null ? rs.getString(1) : "Champion";
                    topKills = rs.getInt(2);
                }
            }
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT name, bank_cents FROM teams ORDER BY bank_cents DESC LIMIT 1");
                 ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    topTeamName = rs.getString(1);
                    topTeamBank = MoneyUtil.formatCompact(economy.symbol(), rs.getLong(2));
                }
            }
        } catch (SQLException ignored) {}

        String[][] pedestals = {
                {topRichName, "<#fbbf24><bold>👑 #1 RICHEST PLAYER</bold>\n<white>" + topRichName + "\n<#4ade80>" + topRichStat},
                {topKillerName, "<#ef4444><bold>⚔ #1 TOP KILLER</bold>\n<white>" + topKillerName + "\n<#fbbf24>" + topKills + " Kills"},
                {topTeamName, "<gradient:#3fe0d0:#7c5cff><bold>⚑ #1 TOP TEAM</bold></gradient>\n<white>[" + topTeamName + "]\n<#4ade80>Bank: " + topTeamBank}
        };

        Location base = admin.getLocation().clone();
        Vector forward = base.getDirection().setY(0).normalize();
        Vector right = new Vector(-forward.getZ(), 0, forward.getX()).normalize();
        float faceYaw = (base.getYaw() + 180f) % 360f;
        int npcs = 0;

        for (int i = 0; i < pedestals.length; i++) {
            double offset = (i - 1.0) * 3.5;
            Location spot = base.clone().add(forward.clone().multiply(4.0)).add(right.clone().multiply(offset));
            spot.setYaw(faceYaw);
            spot.setPitch(0f);

            holograms.spawnText(spot.clone().add(0, 2.75, 0), pedestals[i][1]);
            if (bridge.isHooked("Citizens") && spawnStatueNpc(pedestals[i][0], spot)) {
                npcs++;
            }
        }

        admin.sendMessage(GuiTheme.mm(GuiTheme.GOLD + "<bold>🏆 HALL OF FAME BUILT!</bold> "
                + GuiTheme.MUTED + "Spawned 3 Season Pedestal Holograms"
                + (npcs > 0 ? " + <white>" + npcs + " Citizens Skin Statues</white>!" : "!")));
    }

    private boolean spawnStatueNpc(String skinName, Location loc) {
        try {
            Class<?> citizensApi = Class.forName("net.citizensnpcs.api.CitizensAPI");
            Object registry = citizensApi.getMethod("getNPCRegistry").invoke(null);
            Method create = registry.getClass().getMethod("createNPC", EntityType.class, String.class);
            Object npc = create.invoke(registry, EntityType.PLAYER, skinName);
            npc.getClass().getMethod("spawn", Location.class).invoke(npc, loc);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }
}
