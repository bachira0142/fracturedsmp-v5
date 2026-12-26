package com.fracturedsmp.modules.factions;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.core.ui.MenuManager;
import com.fracturedsmp.core.ui.ReactiveMenu;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/**
 * Interactive 27-slot Dimension Clan Selection GUI (/clan choose) —
 * Displays VoidBorn (The End), Vsaders (Overworld), and Arcs (The Nether)
 * with exact colors, leaders, descriptions & "Max: 1 role only".
 */
public final class ClanSelectMenu extends ReactiveMenu {
    private final FactionService factions;

    public ClanSelectMenu(MenuManager manager, FactionService factions) {
        super(manager, 3, GuiTheme.mm(GuiTheme.PRIMARY + "<bold>⚑ Choose Your Dimension Clan</bold>"));
        this.factions = factions;
    }

    @Override
    public void render(Player viewer) {
        fillBorder(GuiTheme.borderDark());
        fillAnimatedCornerAccents();

        setSlot(4, GuiTheme.button(Material.NETHER_STAR, GuiTheme.GOLD + "<bold>Select Your Clan (Max: 1 Role)</bold>", true,
                GuiTheme.MUTED + "Each Clan spawns & rules its own Dimension!",
                GuiTheme.ACCENT + "Clans are separate from player Teams (/team)."));

        renderClanCard(11, factions.getFaction("voidborn"), viewer);
        renderClanCard(13, factions.getFaction("vsaders"), viewer);
        renderClanCard(15, factions.getFaction("arcs"), viewer);
    }

    private void renderClanCard(int slot, FactionService.FactionDef def, Player viewer) {
        if (def == null) return;
        boolean isMine = factions.isInClan(viewer.getUniqueId(), def.id());
        setSlot(slot, GuiTheme.button(
                def.icon(),
                def.tag() + " <white>- Clan",
                true,
                GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━━━━",
                GuiTheme.MUTED + def.description(),
                GuiTheme.MUTED + "Home Dimension: <white>" + def.dimensionName(),
                GuiTheme.MUTED + "Clan Leader: <white>" + def.leaderIgn(),
                GuiTheme.MUTED + "Discord Role: " + GuiTheme.ACCENT + def.discordRoleName(),
                GuiTheme.MUTED + "Members: <white>" + factions.countMembers(def.id()),
                GuiTheme.GOLD + "Max: 1 role only",
                GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━━━━",
                isMine ? GuiTheme.SUCCESS + "✔ Your Active Clan" : GuiTheme.SUCCESS + "▸ Click to join & spawn in " + def.dimensionName() + "!"
        ), e -> {
            String err = factions.joinFaction(viewer, def.id());
            if (err == null) {
                playPurchase(viewer);
                if (Bukkit.getPluginManager().getPlugin("FracturedSMP") instanceof FracturedSMPPlugin fs) {
                    fs.getRoles().applyPlayer(viewer);
                }
                Bukkit.getScheduler().runTask(Bukkit.getPluginManager().getPlugin("FracturedSMP"), () -> viewer.closeInventory());
            } else {
                playError(viewer);
                viewer.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
            }
        });
    }
}
