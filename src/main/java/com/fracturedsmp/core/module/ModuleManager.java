package com.fracturedsmp.core.module;

import org.bukkit.plugin.Plugin;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

public final class ModuleManager {
    private final Plugin plugin;
    private final Map<String, Boolean> states = new LinkedHashMap<>();

    public ModuleManager(Plugin plugin) {
        this.plugin = plugin;
    }

    public void reloadFromConfig() {
        states.clear();
        String[] defaults = {
                "economy", "market", "auctionhouse", "orders", "bounties",
                "teams", "homes", "warps", "tpa", "settings",
                "roles", "cosmetics", "zones", "spawn", "airdrops", "factions", "wars", "donations", "fracture_events", "artifacts", "grace", "daily", "spawners", "dealer", "referrals", "duels", "hall_of_fame", "end_dimension", "world_border", "milestones", "voteparty", "motd", "trade", "packet_visuals", "chunk_limits", "backups", "restarts", "exploit_guard", "alt_protection", "rules", "patch_notes", "reports", "boosters", "world_boss", "coinflip", "polls", "retention", "combat_meta", "fracture_pit", "shrines", "team_vault", "combat_watch", "qol_enchants", "player_warps", "launch",
                "kits", "mailbox", "scoreboard", "unstable",
                "holograms", "npcs", "staff", "auth", "areas", "shards"
        };
        for (String id : defaults) {
            states.put(id, plugin.getConfig().getBoolean("modules." + id, true));
        }
    }

    public boolean isEnabled(String moduleId) {
        return states.getOrDefault(moduleId.toLowerCase(), false);
    }

    public boolean setEnabled(String moduleId, boolean enabled) {
        String key = moduleId.toLowerCase();
        if (!states.containsKey(key)) return false;
        states.put(key, enabled);
        plugin.getConfig().set("modules." + key, enabled);
        plugin.saveConfig();
        return true;
    }

    public int countEnabled() {
        int c = 0;
        for (boolean b : states.values()) if (b) c++;
        return c;
    }

    public Map<String, Boolean> getAll() {
        return Collections.unmodifiableMap(states);
    }
}
