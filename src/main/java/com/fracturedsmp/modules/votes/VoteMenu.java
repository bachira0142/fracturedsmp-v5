package com.fracturedsmp.modules.votes;

import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.core.ui.MenuManager;
import com.fracturedsmp.core.ui.ReactiveMenu;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.List;

/** Clickable /vote GUI — displays all vote links, VoteParty bar & personal vote streak! */
public final class VoteMenu extends ReactiveMenu {
    private final VotePartyService votes;

    public VoteMenu(MenuManager manager, VotePartyService votes) {
        super(manager, 4, GuiTheme.mm(GuiTheme.PRIMARY + "<bold>🗳 Vote for FracturedSMP</bold>"));
        this.votes = votes;
    }

    @Override
    public void render(Player viewer) {
        fillBorder(GuiTheme.borderDark());
        fillAnimatedCornerAccents();

        int myVotes = votes.getPlayerVotes(viewer.getUniqueId());
        int myStreak = votes.getPlayerStreak(viewer.getUniqueId());
        setSlot(4, GuiTheme.button(Material.NETHER_STAR, GuiTheme.GOLD + "<bold>🎉 VoteParty Progress</bold>", true,
                GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━━━━",
                GuiTheme.MUTED + "Server Progress: " + GuiTheme.SUCCESS + votes.getCurrentVotes() + " / " + votes.getVotesRequired(),
                GuiTheme.MUTED + "Your Total Votes: <white>" + myVotes + GuiTheme.DARK + " | " + GuiTheme.MUTED + "Streak: " + GuiTheme.GOLD + myStreak + "x",
                GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━━━━",
                GuiTheme.ACCENT + "Every Vote: <white>$2,500 + 3 Shards + 1x Vote Key",
                GuiTheme.UNSTABLE + "VoteParty (50): <white>Orbital Key + Relic Key + $15k!"));

        List<VotePartyService.VoteSite> sites = votes.getSites();
        int[] slots = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25};
        if (sites.isEmpty()) {
            setSlot(13, GuiTheme.button(Material.PAPER, GuiTheme.GOLD + "Vote Links Coming Soon!", false,
                    GuiTheme.MUTED + "Admins can add links live with:",
                    "<white>/vote addlink site1 https://... SiteName"));
        } else {
            for (int i = 0; i < Math.min(slots.length, sites.size()); i++) {
                VotePartyService.VoteSite site = sites.get(i);
                setSlot(slots[i], GuiTheme.button(
                        Material.EMERALD,
                        GuiTheme.SUCCESS + "<bold>🗳 " + site.name() + "</bold>",
                        true,
                        GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━",
                        GuiTheme.MUTED + "Reward: " + GuiTheme.GOLD + "$2,500 + 3 Shards + Vote Key",
                        GuiTheme.ACCENT + "▸ Click to get clickable link in chat!"
                ), e -> {
                    playSuccess(viewer);
                    Bukkit.getScheduler().runTask(Bukkit.getPluginManager().getPlugin("FracturedSMP"), () -> {
                        viewer.closeInventory();
                        viewer.sendMessage(GuiTheme.mm(
                                GuiTheme.PRIMARY + "<bold>🗳 VOTE LINK (" + site.name() + "):</bold> "
                                + "<#38bdf8><click:open_url:'" + site.url() + "'><underlined>" + site.url() + "</underlined></click></#38bdf8>"
                        ));
                    });
                });
            }
        }

        setSlot(27, GuiTheme.backButton(manager.hasPrevious(viewer)), e -> {
            playClick(viewer);
            manager.back(viewer);
        });

        setSlot(31, GuiTheme.button(Material.WRITABLE_BOOK, GuiTheme.ACCENT + "<bold>Send All Links to Chat</bold>", false,
                GuiTheme.MUTED + "Prints every clickable vote URL in chat."), e -> {
            playClick(viewer);
            Bukkit.getScheduler().runTask(Bukkit.getPluginManager().getPlugin("FracturedSMP"), () -> {
                viewer.closeInventory();
                votes.sendVoteLinks(viewer);
            });
        });

        setSlot(35, GuiTheme.button(Material.GOLD_BLOCK, GuiTheme.GOLD + "<bold>🏆 Top Voters (/vote top)</bold>", false,
                GuiTheme.MUTED + "View the #1 voters on FracturedSMP!"), e -> {
            playClick(viewer);
            Bukkit.getScheduler().runTask(Bukkit.getPluginManager().getPlugin("FracturedSMP"), () -> {
                viewer.closeInventory();
                viewer.performCommand("vote top");
            });
        });
    }
}
