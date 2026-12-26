package com.fracturedsmp.core.integrations;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.economy.MoneyUtil;
import com.fracturedsmp.modules.factions.FactionService;
import com.fracturedsmp.modules.factions.WarEventService;
import com.fracturedsmp.modules.roles.RoleService;
import com.fracturedsmp.modules.teams.TeamService;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

import java.util.Locale;
import java.util.UUID;

public final class FracturedPlaceholderExpansion extends PlaceholderExpansion {
    private final FracturedSMPPlugin plugin;

    public FracturedPlaceholderExpansion(FracturedSMPPlugin plugin) {
        this.plugin = plugin;
    }

    public static FracturedPlaceholderExpansion registerIfPresent(FracturedSMPPlugin plugin) {
        if (!plugin.getConfig().getBoolean("optionalPlugins.placeholderAPI", true)) return null;
        if (!Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")) return null;
        try {
            FracturedPlaceholderExpansion exp = new FracturedPlaceholderExpansion(plugin);
            exp.register();
            plugin.getLogger().info("Registered PlaceholderAPI expansion %fractured_*% (46 live placeholders)!");
            return exp;
        } catch (Throwable t) {
            plugin.getLogger().warning("PlaceholderAPI registration skipped: " + t.getMessage());
            return null;
        }
    }

    @Override public String getIdentifier() { return "fractured"; }
    @Override public String getAuthor() { return "Balaganeshan, FracturedSMP"; }
    @Override public String getVersion() { return "6.2.0"; }
    @Override public boolean persist() { return true; }

    @Override
    public String onRequest(OfflinePlayer offline, String params) {
        if (params == null) return "";
        String key = params.toLowerCase(Locale.ROOT);

        // Global server placeholders (work even if offline == null)
        switch (key) {
            case "tps" -> { return String.format(Locale.US, "%.2f", plugin.getGuardrail().getTps()); }
            case "mspt" -> { return String.format(Locale.US, "%.2f", plugin.getGuardrail().getMspt()); }
            case "war_active" -> { return plugin.getWarEvents().getActiveWar() != null ? "true" : "false"; }
            case "war_title" -> {
                WarEventService.ActiveWar w = plugin.getWarEvents().getActiveWar();
                return w != null ? w.title : "None";
            }
            case "war_score" -> {
                WarEventService.ActiveWar w = plugin.getWarEvents().getActiveWar();
                return w != null ? ("ATK " + w.attackerScore + " - " + w.defenderScore + " DEF") : "0 - 0";
            }
            case "donation_raised" -> { return String.format(Locale.US, "%.2f", plugin.getDonations().getRaised()); }
            case "donation_target" -> { return String.format(Locale.US, "%.2f", plugin.getDonations().getTarget()); }
            case "donation_percent" -> { return String.valueOf(plugin.getDonations().getPercent()); }
            case "hooks_count" -> { return String.valueOf(plugin.getOptionalBridge().countHooked()); }
            case "cache_hitrate" -> { return String.format(Locale.US, "%.1f%%", plugin.getCache().hitRatePercent()); }
            case "fracture_event" -> { return plugin.getFractureEvents().getStatusLine(); }
            case "end_countdown" -> { return plugin.getEndDimension().formattedCountdown(); }
            case "border_size" -> { return String.valueOf((int) plugin.getWorldBorder().getCurrentSize()); }
            case "milestone_percent" -> { return plugin.getMilestones().getPercent() + "%"; }
            case "voteparty" -> { return plugin.getVoteParty().getCurrentVotes() + "/" + plugin.getVoteParty().getVotesRequired(); }
            case "event_timer" -> {
                long s = plugin.getFractureEvents().getRemainingSeconds();
                return s > 0 ? String.format("%02d:%02d", s / 60, s % 60) : "None";
            }
            case "mspt_state" -> { return plugin.getGuardrail().getState().name(); }
            case "orders_count" -> { return String.valueOf(plugin.getOrders().countActiveOrders()); }
            case "bm_timer" -> { return plugin.getUnstable().formattedRestockCountdown(); }
            case "bm_provider" -> { return plugin.getUnstable().customItemProviderLabel(); }
            case "eco_boost" -> { return plugin.getDynamicMarket().getActiveBoostSummary(); }
            case "hoverboard_backend" -> { return plugin.getHolograms().backendLabel(); }
            default -> {}
        }

        if (offline == null) return "";
        UUID id = offline.getUniqueId();
        Player online = offline.getPlayer();
        String sym = plugin.getEconomy().symbol();

        return switch (key) {
            case "balance" -> MoneyUtil.format(sym, plugin.getEconomy().getBalance(id));
            case "balance_compact" -> MoneyUtil.formatCompact(sym, plugin.getEconomy().getBalance(id));
            case "balance_raw" -> String.format(Locale.US, "%.2f", plugin.getEconomy().getBalance(id) / 100.0);
            case "role" -> plugin.getRoles().getRoleId(id);
            case "role_prefix" -> {
                RoleService.RoleDef def = plugin.getRoles().getRoleDef(plugin.getRoles().getRoleId(id));
                yield def != null ? def.display() : "Member";
            }
            case "tag" -> plugin.getCosmetics().getFormattedActiveTag(id).replaceAll("<[^>]+>", "");
            case "chatcolor" -> plugin.getCosmetics().get(id).chatColorId();
            case "team" -> {
                String t = plugin.getTeams().getPlayerTeam(id);
                yield t != null ? t : "None";
            }
            case "team_tag" -> {
                String tag = plugin.getTeams().getFormattedClanTag(id);
                yield tag != null ? "[" + tag + "]" : "";
            }
            case "team_color_tag" -> plugin.getTeams().getColoredClanBadge(id).trim();
            case "team_level" -> {
                String t = plugin.getTeams().getPlayerTeam(id);
                TeamService.TeamInfo info = t != null ? plugin.getTeams().getTeam(t) : null;
                yield info != null ? String.valueOf(info.level()) : "0";
            }
            case "team_xp" -> {
                String t = plugin.getTeams().getPlayerTeam(id);
                TeamService.TeamInfo info = t != null ? plugin.getTeams().getTeam(t) : null;
                yield info != null ? String.valueOf(info.xp()) : "0";
            }
            case "team_role" -> {
                String t = plugin.getTeams().getPlayerTeam(id);
                TeamService.TeamInfo info = t != null ? plugin.getTeams().getTeam(t) : null;
                yield info != null ? info.roleOf(id) : "None";
            }
            case "team_war" -> {
                String t = plugin.getTeams().getPlayerTeam(id);
                var cw = plugin.getClanWars().findActiveWarForClan(t);
                yield cw != null ? (cw.attackerClan + " " + cw.attackerKills + "-" + cw.defenderKills + " " + cw.defenderClan) : "None";
            }
            case "team_bank" -> {
                String t = plugin.getTeams().getPlayerTeam(id);
                TeamService.TeamInfo info = t != null ? plugin.getTeams().getTeam(t) : null;
                yield info != null ? MoneyUtil.formatCompact(sym, info.bankCents()) : "$0.00";
            }
            case "clan", "faction", "army" -> {
                FactionService.FactionDef f = plugin.getFactions().getPlayerFaction(id);
                yield f != null ? f.display() : "Unaligned";
            }
            case "clan_tag" -> {
                FactionService.FactionDef f = plugin.getFactions().getPlayerFaction(id);
                yield f != null ? "[" + f.emoji() + " " + f.display() + "]" : "";
            }
            case "clan_role" -> {
                FactionService.FactionDef f = plugin.getFactions().getPlayerFaction(id);
                yield f != null ? f.discordRoleName() : "None";
            }
            case "clan_dimension", "faction_dimension", "army_dimension" -> {
                FactionService.FactionDef f = plugin.getFactions().getPlayerFaction(id);
                yield f != null ? f.dimensionName() : "None";
            }
            case "faction_wins" -> {
                FactionService.FactionDef f = plugin.getFactions().getPlayerFaction(id);
                yield f != null ? String.valueOf(plugin.getFactions().getStats(f.id()).warWins()) : "0";
            }
            case "faction_kills" -> {
                FactionService.FactionDef f = plugin.getFactions().getPlayerFaction(id);
                yield f != null ? String.valueOf(plugin.getFactions().getStats(f.id()).warKills()) : "0";
            }
            case "zone" -> online != null ? plugin.getZones().getZoneTypeAt(online.getLocation()).name() : "OFFLINE";
            case "combat" -> plugin.getCombatTag().isInCombat(id) ? "true" : "false";
            case "combat_seconds" -> String.valueOf(plugin.getCombatTag().remainingSeconds(id));
            case "online_visible" -> String.valueOf(plugin.getVanishService().countVisibleOnline(online));
            case "vanished" -> plugin.getVanishService().isVanished(id) ? "true" : "false";
            case "grace" -> plugin.getGrace().isProtected(id) ? plugin.getGrace().formattedRemaining(id) : "None";
            case "killstreak" -> String.valueOf(plugin.getBounties().getKillStreak(id));
            case "bounty" -> MoneyUtil.formatCompact(sym, plugin.getBounties().getBountyAmount(id));
            case "bounty_raw" -> String.format(Locale.US, "%.2f", plugin.getBounties().getBountyAmount(id) / 100.0);
            case "trade_partner" -> plugin.getTrades().getPartnerName(id);
            case "shards" -> String.valueOf(plugin.getShards().getShards(id));
            case "area" -> online != null ? plugin.getAreasModule().getAreaLabel(online.getLocation()) : "OFFLINE";
            case "authenticated" -> online != null && plugin.getAuthModule().isAuthenticated(online) ? "true" : "false";
            case "votes" -> String.valueOf(plugin.getVoteParty().getPlayerVotes(id));
            case "vote_streak" -> String.valueOf(plugin.getVoteParty().getPlayerStreak(id));
            case "crates_opened" -> String.valueOf(plugin.getCrates().getOpenedCount(id));
            default -> null;
        };
    }
}
