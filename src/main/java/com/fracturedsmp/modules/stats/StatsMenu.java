package com.fracturedsmp.modules.stats;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.core.ui.MenuManager;
import com.fracturedsmp.core.ui.ReactiveMenu;
import com.fracturedsmp.economy.MoneyUtil;
import com.fracturedsmp.modules.factions.FactionService;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Locale;
import java.util.UUID;

public final class StatsMenu extends ReactiveMenu {
    private final FracturedSMPPlugin plugin;
    private final UUID targetUuid;
    private final String targetName;

    public StatsMenu(MenuManager manager, FracturedSMPPlugin plugin, UUID targetUuid, String targetName) {
        super(manager, 4, GuiTheme.mm(GuiTheme.PRIMARY + "<bold>Player Stats: </bold><white>" + targetName));
        this.plugin = plugin;
        this.targetUuid = targetUuid;
        this.targetName = targetName;
    }

    @Override
    public void render(Player viewer) {
        fillBorder(GuiTheme.borderDark());
        fillAnimatedCornerAccents();

        Player online = Bukkit.getPlayer(targetUuid);
        int kills = plugin.getScoreboard().getKills(targetUuid);
        int deaths = plugin.getScoreboard().getDeaths(targetUuid);
        long playSec = plugin.getScoreboard().getPlaytimeSeconds(targetUuid);
        int bountiesClaimed = 0;
        int fractureEvents = 0;

        // Load persisted stats if target is offline or for milestone counts
        try (Connection c = plugin.getDatabase().getConnection()) {
            if (online == null) {
                try (PreparedStatement ps = c.prepareStatement("SELECT kills, deaths, playtime_seconds FROM player_stats WHERE uuid = ?")) {
                    ps.setString(1, targetUuid.toString());
                    try (ResultSet rs = ps.executeQuery()) {
                        if (rs.next()) {
                            kills = rs.getInt(1);
                            deaths = rs.getInt(2);
                            playSec = rs.getLong(3);
                        }
                    }
                }
            }
            try (PreparedStatement ps = c.prepareStatement("SELECT bounties_claimed, fracture_events_survived FROM player_milestones WHERE uuid = ?")) {
                ps.setString(1, targetUuid.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        bountiesClaimed = rs.getInt(1);
                        fractureEvents = rs.getInt(2);
                    }
                }
            }
        } catch (SQLException ignored) {}

        double kd = deaths == 0 ? kills : ((double) kills / deaths);
        long bal = plugin.getEconomy().getBalance(targetUuid);
        long activeBounty = plugin.getBounties().getBountyAmount(targetUuid);
        int streak = plugin.getBounties().getKillStreak(targetUuid);
        String team = plugin.getTeams().getPlayerTeam(targetUuid);
        FactionService.FactionDef fac = plugin.getFactions().getPlayerFaction(targetUuid);
        String sym = plugin.getEconomy().symbol();
        String playStr = (playSec / 3600L) + "h " + ((playSec % 3600L) / 60L) + "m";

        ItemStack head = GuiTheme.button(
                Material.PLAYER_HEAD,
                GuiTheme.GOLD + "<bold>" + targetName + "</bold>",
                online != null,
                GuiTheme.MUTED + "Status: " + (online != null ? GuiTheme.SUCCESS + "● ONLINE" : GuiTheme.DARK + "○ OFFLINE"),
                GuiTheme.MUTED + "Role: <white>" + plugin.getRoles().getRoleId(targetUuid).toUpperCase(Locale.ROOT),
                GuiTheme.MUTED + "Balance: " + GuiTheme.GOLD + MoneyUtil.format(sym, bal)
        );
        if (online != null) {
            try { head.editMeta(SkullMeta.class, sm -> sm.setPlayerProfile(online.getPlayerProfile())); } catch (Exception ignored) {}
        }
        setSlot(4, head);

        setSlot(11, GuiTheme.button(Material.NETHERITE_SWORD, GuiTheme.DANGER + "<bold>Combat & K/D Ratio</bold>", kills > 0,
                GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━",
                GuiTheme.MUTED + "Kills: " + GuiTheme.SUCCESS + kills,
                GuiTheme.MUTED + "Deaths: " + GuiTheme.DANGER + deaths,
                GuiTheme.MUTED + "K/D Ratio: " + GuiTheme.GOLD + String.format(Locale.US, "%.2f", kd),
                GuiTheme.MUTED + "Current Streak: <white>" + streak + "x"));

        setSlot(12, GuiTheme.button(Material.CLOCK, GuiTheme.ACCENT + "<bold>Active Playtime & Perks</bold>", true,
                GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━",
                GuiTheme.MUTED + "Total Playtime: <white>" + playStr,
                GuiTheme.MUTED + "/trash (5h): " + (playSec >= 5 * 3600L ? GuiTheme.SUCCESS + "✔ Unlocked" : GuiTheme.DARK + "Locked"),
                GuiTheme.MUTED + "/craft (15h): " + (playSec >= 15 * 3600L ? GuiTheme.SUCCESS + "✔ Unlocked" : GuiTheme.DARK + "Locked"),
                GuiTheme.MUTED + "/anvil (30h): " + (playSec >= 30 * 3600L ? GuiTheme.SUCCESS + "✔ Unlocked" : GuiTheme.DARK + "Locked")));

        setSlot(13, GuiTheme.button(Material.CROSSBOW, GuiTheme.UNSTABLE + "<bold>Bounties & Hunter Stats</bold>", bountiesClaimed > 0,
                GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━",
                GuiTheme.MUTED + "Bounties Claimed: " + GuiTheme.GOLD + bountiesClaimed,
                GuiTheme.MUTED + "Active Head Bounty: " + (activeBounty > 0 ? GuiTheme.DANGER + MoneyUtil.format(sym, activeBounty) : GuiTheme.DARK + "None")));

        setSlot(14, GuiTheme.button(Material.BEACON, GuiTheme.GOLD + "<bold>Fracture Events</bold>", fractureEvents > 0,
                GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━",
                GuiTheme.MUTED + "Events Survived/Won: " + GuiTheme.SUCCESS + fractureEvents,
                GuiTheme.MUTED + "[⚡ Survivor] Title: " + (fractureEvents >= 5 ? GuiTheme.SUCCESS + "✔ Unlocked" : GuiTheme.MUTED + fractureEvents + "/5")));

        setSlot(15, GuiTheme.button(Material.CYAN_BANNER, GuiTheme.PRIMARY + "<bold>Team & Dimension Army</bold>", team != null,
                GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━",
                GuiTheme.MUTED + "Team: <white>" + (team == null ? "Solo" : "[" + team + "]"),
                GuiTheme.MUTED + "Dimension Army: " + (fac == null ? GuiTheme.DARK + "Unpledged" : fac.display())));

        setSlot(27, GuiTheme.backButton(manager.hasPrevious(viewer)), e -> {
            playClick(viewer);
            manager.back(viewer);
        });
    }
}
