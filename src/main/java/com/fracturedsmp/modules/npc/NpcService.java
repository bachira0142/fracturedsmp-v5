package com.fracturedsmp.modules.npc;

import com.fracturedsmp.core.compat.OptionalPluginBridge;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.modules.hologram.HologramService;
import org.bukkit.Location;
import org.bukkit.entity.EntityType;
import org.bukkit.util.Vector;
import com.fracturedsmp.storage.DatabaseManager;
import org.bukkit.Bukkit;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Collections;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class NpcService implements Listener {
    private final Plugin plugin;
    private final DatabaseManager db;
    private final OptionalPluginBridge bridge;
    private final Map<Integer, String> bindings = new ConcurrentHashMap<>();

    public NpcService(Plugin plugin, DatabaseManager db, OptionalPluginBridge bridge) {
        this.plugin = plugin;
        this.db = db;
        this.bridge = bridge;
    }

    public void reload() {
        bindings.clear();
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("SELECT npc_id, command_str FROM npc_bindings");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                bindings.put(rs.getInt(1), rs.getString(2));
            }
        } catch (SQLException ignored) {}
    }

    public boolean bind(int npcId, String command) {
        String clean = command.startsWith("/") ? command.substring(1) : command;
        String sql = db.isMysql()
                ? "INSERT INTO npc_bindings (npc_id, command_str, run_as_console) VALUES (?, ?, 1) ON DUPLICATE KEY UPDATE command_str = VALUES(command_str)"
                : "INSERT INTO npc_bindings (npc_id, command_str, run_as_console) VALUES (?, ?, 1) ON CONFLICT(npc_id) DO UPDATE SET command_str = excluded.command_str";
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, npcId);
            ps.setString(2, clean);
            ps.executeUpdate();
            bindings.put(npcId, clean);
            return true;
        } catch (SQLException e) {
            return false;
        }
    }

    public boolean unbind(int npcId) {
        bindings.remove(npcId);
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("DELETE FROM npc_bindings WHERE npc_id = ?")) {
            ps.setInt(1, npcId);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            return false;
        }
    }

    public Map<Integer, String> getBindings() {
        return Collections.unmodifiableMap(bindings);
    }

    @EventHandler
    public void onInteractEntity(PlayerInteractEntityEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        if (!bridge.isHooked("Citizens") || bindings.isEmpty()) return;

        Integer npcId = resolveCitizensNpcId(event.getRightClicked());
        if (npcId == null) return;
        String cmd = bindings.get(npcId);
        if (cmd == null) return;

        event.setCancelled(true);
        Player p = event.getPlayer();
        String parsed = cmd.replace("{player}", p.getName());
        if (parsed.startsWith("player:")) {
            p.performCommand(parsed.substring("player:".length()).trim());
        } else {
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), parsed);
        }
    }


    /** Spawns a clean 4-NPC 30-second Spawn Tutorial lineup (RTP, Market, Armies, Daily Rewards) with holograms! */
    public int spawnTutorialLineup(Player admin, HologramService holograms) {
        String[][] specs = {
                {"Wilderness RTP", "player:rtp", "<#38bdf8><bold>🧭 WILDERNESS RTP</bold>\n<#94a3b8>Right-Click to explore safely!"},
                {"Server Market", "player:market", "<#fbbf24><bold>💰 MARKET & AUCTIONS</bold>\n<#94a3b8>Dynamic Shop & Drag-Drop SellBox"},
                {"Player Buy Orders", "player:orders", "<#4ade80><bold>📜 BUY ORDERS (FAST CASH!)</bold>\n<#94a3b8>Grind & sell items to rich players!"},
                {"Dimension Armies", "player:faction", "<gradient:#ef4444:#a855f7><bold>⚔ DIMENSION ARMIES</bold></gradient>\n<#94a3b8>Join Vsaders, Executors or Arcs"},
                {"Daily Rewards", "player:daily", "<#fbbf24><bold>🎁 DAILY REWARDS</bold>\n<#94a3b8>7-Day Cash & Crate Streaks"}
        };

        Location base = admin.getLocation().clone();
        Vector forward = base.getDirection().setY(0).normalize();
        Vector right = new Vector(-forward.getZ(), 0, forward.getX()).normalize();
        float faceYaw = (base.getYaw() + 180f) % 360f;
        int created = 0;

        for (int i = 0; i < specs.length; i++) {
            double offset = (i - 2.0) * 2.8;
            Location spot = base.clone().add(forward.clone().multiply(3.5)).add(right.clone().multiply(offset));
            spot.setYaw(faceYaw);
            spot.setPitch(0f);

            holograms.spawnText(spot.clone().add(0, 2.6, 0), specs[i][2]);
            if (bridge.isHooked("Citizens")) {
                Integer id = spawnCitizensNpc(specs[i][0], spot);
                if (id != null) {
                    bind(id, specs[i][1]);
                    created++;
                }
            }
        }
        admin.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "<bold>✔ SPAWN TUTORIAL READY!</bold> "
                + GuiTheme.MUTED + (created > 0
                ? "Created & bound <white>" + created + " Citizens NPCs</white> + 4 Holograms!"
                : "Spawned 4 tutorial holograms (install Citizens to auto-spawn clickable NPCs).")));
        return created;
    }

    private Integer spawnCitizensNpc(String name, Location loc) {
        try {
            Class<?> citizensApi = Class.forName("net.citizensnpcs.api.CitizensAPI");
            Object registry = citizensApi.getMethod("getNPCRegistry").invoke(null);
            Method create = registry.getClass().getMethod("createNPC", EntityType.class, String.class);
            Object npc = create.invoke(registry, EntityType.PLAYER, name);
            npc.getClass().getMethod("spawn", Location.class).invoke(npc, loc);
            return (Integer) npc.getClass().getMethod("getId").invoke(npc);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private Integer resolveCitizensNpcId(Entity entity) {
        try {
            Class<?> citizensApi = Class.forName("net.citizensnpcs.api.CitizensAPI");
            Method getReg = citizensApi.getMethod("getNPCRegistry");
            Object registry = getReg.invoke(null);
            Method getNpc = registry.getClass().getMethod("getNPC", Entity.class);
            Object npc = getNpc.invoke(registry, entity);
            if (npc == null) return null;
            Method getId = npc.getClass().getMethod("getId");
            return (Integer) getId.invoke(npc);
        } catch (Throwable ignored) {
            return null;
        }
    }
}
