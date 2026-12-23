package com.fracturedsmp.modules.teams;

import com.fracturedsmp.core.teleport.TeleportService;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.core.ui.MenuManager;
import com.fracturedsmp.core.ui.ReactiveMenu;
import com.fracturedsmp.economy.EconomyService;
import com.fracturedsmp.economy.MoneyUtil;
import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.modules.unstable.UnstableModule;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class TeamMenu extends ReactiveMenu {
    private final TeamService teams;
    private final EconomyService economy;
    private final UnstableModule unstable;
    private final TeleportService teleports;

    public TeamMenu(MenuManager manager, TeamService teams, EconomyService economy, UnstableModule unstable, TeleportService teleports) {
        super(manager, 6, GuiTheme.mm(GuiTheme.ACCENT + "<bold>Interactive Team Dashboard</bold>"));
        this.teams = teams;
        this.economy = economy;
        this.unstable = unstable;
        this.teleports = teleports;
    }

    @Override
    public boolean isLiveTicking() { return true; }

    @Override
    public int refreshIntervalTicks() { return 40; }

    @Override
    public void render(Player viewer) {
        fillBorder(GuiTheme.borderDark());
        fillAnimatedCornerAccents();

        String teamName = teams.getPlayerTeam(viewer.getUniqueId());
        if (teamName == null) {
            setSlot(22, GuiTheme.button(
                    Material.WHITE_BANNER,
                    GuiTheme.GOLD + "<bold>No Team Yet</bold>",
                    true,
                    GuiTheme.MUTED + "Click to create your own SMP team!",
                    GuiTheme.MUTED + "Or run <white>/team accept</white> to join an invite."
            ), e -> {
                playClick(viewer);
                manager.preserveStackForInput(viewer, "Enter new Team Name (3-16 chars):", name -> {
                    String err = teams.createTeam(viewer, name.trim());
                    viewer.sendMessage(GuiTheme.mm(err == null ? GuiTheme.SUCCESS + "Created team [" + name.trim() + "]!" : GuiTheme.DANGER + err));
                    manager.reopenCurrent(viewer);
                });
            });
            setSlot(45, GuiTheme.backButton(manager.hasPrevious(viewer)), e -> { playClick(viewer); manager.back(viewer); });
            return;
        }

        TeamService.TeamInfo info = teams.getTeam(teamName);
        if (info == null) return;

        boolean isLeader = info.leaderUuid().equals(viewer.getUniqueId());
        String sym = economy.symbol();
        String leaderName = Bukkit.getOfflinePlayer(info.leaderUuid()).getName();

        // Row 1 Top Bar: Team Overview + Diplomacy Toggle
        setSlot(4, GuiTheme.button(Material.CYAN_BANNER, GuiTheme.PRIMARY + "<bold>[" + info.name() + "]</bold>", true,
                GuiTheme.MUTED + "Leader: <white>" + (leaderName == null ? "Unknown" : leaderName),
                GuiTheme.MUTED + "Members: <white>" + info.members().size() + " / " + teams.maxMembersFor(info),
                GuiTheme.MUTED + "Soul Link: " + (unstable.hasSoulLinkArmed(viewer.getUniqueId()) ? GuiTheme.SUCCESS + "ARMED" : GuiTheme.DARK + "Unarmed")));

        // Row 2: Shared Team Bank, Upgrades, Homes, Diplomacy
        List<String> bankLore = new ArrayList<>();
        bankLore.add(GuiTheme.MUTED + "Balance: " + GuiTheme.GOLD + MoneyUtil.format(sym, info.bankCents()));
        bankLore.add(GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━");
        for (TeamService.BankLog log : teams.getBankLogs(info.name())) {
            String sign = log.deltaCents() >= 0 ? GuiTheme.SUCCESS + "+" : GuiTheme.DANGER;
            bankLore.add(GuiTheme.MUTED + log.actorName() + ": " + sign + MoneyUtil.format(sym, log.deltaCents()));
        }
        bankLore.add(GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━");
        bankLore.add(GuiTheme.SUCCESS + "▸ Left-Click: Deposit Custom Amount");
        bankLore.add(GuiTheme.GOLD + "▸ Right-Click: Quick Deposit $10,000");

        setSlot(10, GuiTheme.button(Material.GOLD_BLOCK, GuiTheme.GOLD + "<bold>Shared Team Bank</bold>", true, bankLore), e -> {
            playClick(viewer);
            if (e.isRightClick()) {
                String err = teams.depositBank(viewer, 1_000_000L);
                viewer.sendMessage(GuiTheme.mm(err == null ? GuiTheme.SUCCESS + "Deposited $10,000 into Team Bank!" : GuiTheme.DANGER + err));
                refresh(viewer);
            } else {
                manager.preserveStackForInput(viewer, "Enter deposit amount (e.g. 25K):", txt -> {
                    long cents = MoneyUtil.parseCents(txt);
                    String err = teams.depositBank(viewer, cents);
                    viewer.sendMessage(GuiTheme.mm(err == null ? GuiTheme.SUCCESS + "Deposited " + MoneyUtil.format(sym, cents) + "!" : GuiTheme.DANGER + err));
                    manager.reopenCurrent(viewer);
                });
            }
        });

        List<String> homes = teams.listLocations(info.name(), "HOME");
        setSlot(11, GuiTheme.button(Material.RED_BED, GuiTheme.SUCCESS + "<bold>Team Homes (" + homes.size() + "/" + teams.maxHomesFor(info) + ")</bold>", !homes.isEmpty(),
                homes.isEmpty() ? GuiTheme.MUTED + "No homes set. Run /team home set main" : GuiTheme.ACCENT + "Primary: <white>" + homes.getFirst(),
                GuiTheme.GOLD + "▸ Click to teleport to primary team home"), e -> {
            if (homes.isEmpty()) { playError(viewer); return; }
            Location dest = teams.getLocation(info.name(), "HOME", homes.getFirst());
            if (dest != null) {
                Bukkit.getScheduler().runTask(Bukkit.getPluginManager().getPlugin("FracturedSMP"), () -> {
                    viewer.closeInventory();
                    teleports.teleport(viewer, dest, "Team Home");
                });
            }
        });

        setSlot(12, GuiTheme.button(Material.NETHERITE_PICKAXE, GuiTheme.ACCENT + "<bold>Team Upgrades</bold>", false,
                GuiTheme.MUTED + "Slots Lv." + info.slotsLevel() + " | Homes Lv." + info.homesLevel() + " | Haste Lv." + info.hasteLevel(),
                GuiTheme.SUCCESS + "▸ Left-Click: Buy Extra Slots (" + MoneyUtil.formatCompact(sym, teams.upgradeCost("slots", info.slotsLevel())) + ")",
                GuiTheme.GOLD + "▸ Right-Click: Buy Haste Aura (" + MoneyUtil.formatCompact(sym, teams.upgradeCost("haste", info.hasteLevel())) + ")"), e -> {
            String type = e.isRightClick() ? "haste" : "slots";
            String err = teams.purchaseUpgrade(viewer, type);
            if (err == null) {
                playPurchase(viewer);
                viewer.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "Purchased Team " + type.toUpperCase() + " Upgrade!"));
            } else {
                playError(viewer);
                viewer.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
            }
            refresh(viewer);
        });

        // Shared Team Vault + Activity Log (slot 13)
        setSlot(13, GuiTheme.button(Material.ENDER_CHEST, GuiTheme.GOLD + "<bold>📦 Shared Team Vault</bold>", true,
                GuiTheme.MUTED + "54-slot shared storage with itemized logs!",
                GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━",
                GuiTheme.SUCCESS + "▸ Left-Click: Open /team vault",
                GuiTheme.ACCENT + "▸ Right-Click: View Activity Log"), e -> {
            if (Bukkit.getPluginManager().getPlugin("FracturedSMP") instanceof FracturedSMPPlugin fs) {
                playClick(viewer);
                Bukkit.getScheduler().runTask(fs, () -> {
                    viewer.closeInventory();
                    if (e.isRightClick()) fs.getTeamVault().sendVaultLogs(viewer);
                    else {
                        String err = fs.getTeamVault().openVault(viewer);
                        if (err != null) viewer.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
                    }
                });
            }
        });

        // Diplomacy (Allies / Enemies)
        List<String> rels = teams.listRelations(info.name());
        List<String> dipLore = new ArrayList<>();
        dipLore.add(GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━");
        if (rels.isEmpty()) dipLore.add(GuiTheme.MUTED + "No active team alliances or rivalries.");
        else for (String r : rels) dipLore.add(GuiTheme.ACCENT + "• " + r);
        dipLore.add(GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━");
        dipLore.add(GuiTheme.SUCCESS + "▸ Left-Click: Mark Team as ALLY");
        dipLore.add(GuiTheme.DANGER + "▸ Right-Click: Mark Team as ENEMY");
        setSlot(14, GuiTheme.button(Material.SHIELD, GuiTheme.PRIMARY + "<bold>Team Diplomacy</bold>", !rels.isEmpty(), dipLore), e -> {
            if (!isLeader) { playError(viewer); viewer.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Only the Team Leader can change diplomacy.")); return; }
            TeamService.Relation rel = e.isRightClick() ? TeamService.Relation.ENEMY : TeamService.Relation.ALLY;
            playClick(viewer);
            manager.preserveStackForInput(viewer, "Enter Team Name to mark as " + rel.name() + ":", targetTeam -> {
                String err = teams.setRelation(viewer, targetTeam.trim(), rel);
                if (err != null) viewer.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
                manager.reopenCurrent(viewer);
            });
        });

        setSlot(15, GuiTheme.button(Material.EMERALD, GuiTheme.SUCCESS + "<bold>Invite Player</bold>", false,
                GuiTheme.MUTED + "Invite an online player into [" + info.name() + "]."), e -> {
            if (!isLeader) { playError(viewer); return; }
            playClick(viewer);
            manager.preserveStackForInput(viewer, "Enter online player username to invite:", pName -> {
                Player t = Bukkit.getPlayerExact(pName.trim());
                if (t == null) viewer.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Player not online."));
                else {
                    String err = teams.invite(viewer, t, null);
                    if (err == null) {
                        viewer.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "Invited " + t.getName() + "!"));
                        t.sendMessage(GuiTheme.mm(GuiTheme.ACCENT + "⚑ <white>" + viewer.getName() + GuiTheme.MUTED + " invited you to team <white>[" + info.name() + "]</white>! " + "<#4ade80><click:run_command:'/team accept'>[Accept]</click></#4ade80>"));
                    } else viewer.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
                }
                manager.reopenCurrent(viewer);
            });
        });

        setSlot(16, GuiTheme.button(Material.OAK_DOOR, GuiTheme.DANGER + "<bold>Leave Team</bold>", false,
                GuiTheme.MUTED + "Leave [" + info.name() + "] (disbands if you're the last member)."), e -> {
            String err = teams.leaveTeam(viewer);
            viewer.sendMessage(GuiTheme.mm("DISBANDED".equals(err) ? GuiTheme.GOLD + "Team disbanded and bank refunded." : (err == null ? GuiTheme.GOLD + "You left the team." : GuiTheme.DANGER + err)));
            playClick(viewer);
            refresh(viewer);
        });

        // Rows 3 & 4: Visual Roster — Player Heads (slots 19..25) + Online/Offline Wool indicators underneath (slots 28..34)!
        List<UUID> members = info.members();
        for (int i = 0; i < Math.min(7, members.size()); i++) {
            UUID mId = members.get(i);
            Player online = Bukkit.getPlayer(mId);
            OfflinePlayer off = Bukkit.getOfflinePlayer(mId);
            String mName = online != null ? online.getName() : (off.getName() != null ? off.getName() : mId.toString().substring(0, 8));
            boolean mIsLeader = info.leaderUuid().equals(mId);

            List<String> mLore = new ArrayList<>();
            mLore.add(GuiTheme.MUTED + "Role: " + (mIsLeader ? GuiTheme.GOLD + "👑 LEADER" : "<white>Member"));
            mLore.add(GuiTheme.MUTED + "Status: " + (online != null ? GuiTheme.SUCCESS + "● ONLINE (" + online.getPing() + "ms)" : GuiTheme.DARK + "○ OFFLINE"));
            if (isLeader && !mIsLeader) {
                mLore.add(GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━");
                mLore.add(GuiTheme.GOLD + "▸ Left-Click: Promote to Leader");
                mLore.add(GuiTheme.DANGER + "▸ Shift + Right-Click: Kick Member");
            }

            ItemStack head = GuiTheme.button(Material.PLAYER_HEAD, (mIsLeader ? GuiTheme.GOLD + "👑 " : "<white>") + mName, online != null, mLore);
            if (online != null) {
                try { head.editMeta(SkullMeta.class, sm -> sm.setPlayerProfile(online.getPlayerProfile())); } catch (Exception ignored) {}
            }

            setSlot(19 + i, head, e -> {
                if (!isLeader || mIsLeader) return;
                if (e.isShiftClick() && e.isRightClick()) {
                    String err = teams.kickMember(viewer, mId);
                    if (err == null) { playClick(viewer); viewer.sendMessage(GuiTheme.mm(GuiTheme.GOLD + "Kicked " + mName + " from the team.")); }
                    else { playError(viewer); viewer.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err)); }
                    refresh(viewer);
                } else if (e.isLeftClick()) {
                    String err = teams.promoteLeader(viewer, mId);
                    if (err == null) { playSuccess(viewer); viewer.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "Transferred leadership to " + mName + "!")); }
                    else { playError(viewer); viewer.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err)); }
                    refresh(viewer);
                }
            });

            // Green Wool for Online, Gray Wool for Offline right below each member head!
            setSlot(28 + i, GuiTheme.button(
                    online != null ? Material.LIME_WOOL : Material.GRAY_WOOL,
                    online != null ? GuiTheme.SUCCESS + "● " + mName + " (Online)" : GuiTheme.MUTED + "○ " + mName + " (Offline)",
                    false,
                    online != null ? GuiTheme.MUTED + "World: <white>" + online.getWorld().getName() : GuiTheme.DARK + "Currently offline"
            ));
        }

        setSlot(45, GuiTheme.backButton(manager.hasPrevious(viewer)), e -> {
            playClick(viewer);
            manager.back(viewer);
        });
    }
}
