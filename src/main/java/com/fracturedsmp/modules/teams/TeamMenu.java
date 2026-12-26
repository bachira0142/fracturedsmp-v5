package com.fracturedsmp.modules.teams;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.teleport.TeleportService;
import com.fracturedsmp.core.ui.ConfirmMenu;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.core.ui.MenuManager;
import com.fracturedsmp.core.ui.ReactiveMenu;
import com.fracturedsmp.economy.EconomyService;
import com.fracturedsmp.economy.MoneyUtil;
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
        super(manager, 6, GuiTheme.mm(GuiTheme.ACCENT + "<bold>⚑ Player Team Dashboard (/team)</bold>"));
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
            setSlot(21, GuiTheme.button(
                    Material.CYAN_BANNER,
                    GuiTheme.GOLD + "<bold>+ Create Your Team</bold>",
                    true,
                    GuiTheme.MUTED + "Click to found a Clan with custom [TAG],",
                    GuiTheme.MUTED + "Level/XP progression, Shared Vault & Bank!",
                    GuiTheme.ACCENT + "Or run <white>/team accept</white> to join an invite."
            ), e -> {
                playClick(viewer);
                manager.preserveStackForInput(viewer, "Enter new Clan Name (3-16 chars):", name -> {
                    String err = teams.createTeam(viewer, name.trim());
                    viewer.sendMessage(GuiTheme.mm(err == null ? GuiTheme.SUCCESS + "✔ Founded clan [" + name.trim() + "]! Set your tag with /team tag <TAG>." : GuiTheme.DANGER + err));
                    manager.reopenCurrent(viewer);
                });
            });
            setSlot(23, GuiTheme.button(Material.NETHER_STAR, GuiTheme.PRIMARY + "<bold>🏆 Top Teams Leaderboard</bold>", false,
                    GuiTheme.MUTED + "View the highest-level & richest clans on the server."), e -> {
                playClick(viewer);
                Bukkit.getScheduler().runTask(Bukkit.getPluginManager().getPlugin("FracturedSMP"), () -> {
                    viewer.closeInventory();
                    viewer.performCommand("team top");
                });
            });
            setSlot(45, GuiTheme.backButton(manager.hasPrevious(viewer)), e -> { playClick(viewer); manager.back(viewer); });
            return;
        }

        TeamService.TeamInfo info = teams.getTeam(teamName);
        if (info == null) return;

        boolean isLeader = info.leaderUuid().equals(viewer.getUniqueId());
        boolean isOfficer = teams.isOfficerOrLeader(info, viewer.getUniqueId());
        String sym = economy.symbol();
        String leaderName = Bukkit.getOfflinePlayer(info.leaderUuid()).getName();

        // Top Center Banner: Clan Profile, Tag, Level & XP
        setSlot(4, GuiTheme.button(Material.CYAN_BANNER,
                GuiTheme.PRIMARY + "<bold>[" + info.displayTag() + "] " + info.name() + "</bold>", true,
                GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━",
                GuiTheme.MUTED + "Clan Level: " + GuiTheme.GOLD + "<bold>Lv." + info.level() + "</bold> "
                        + GuiTheme.DARK + "(" + info.xp() + "/" + info.xpNeededForNextLevel() + " XP)",
                GuiTheme.MUTED + "Leader: <white>" + (leaderName == null ? "Unknown" : leaderName),
                GuiTheme.MUTED + "Members: <white>" + info.members().size() + " / " + teams.maxMembersFor(info),
                GuiTheme.MUTED + "MOTD: <white>" + (info.description().isBlank() ? "None (/team desc)" : info.description()),
                GuiTheme.MUTED + "Soul Link: " + (unstable.hasSoulLinkArmed(viewer.getUniqueId()) ? GuiTheme.SUCCESS + "ARMED" : GuiTheme.DARK + "Unarmed"),
                GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━",
                GuiTheme.ACCENT + "Earn Clan XP from PvP kills (+50) & /orders (+25)!"));

        // Row 2: Bank, Homes, Upgrades, Vault, Diplomacy, Invite, Tag/MOTD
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

        setSlot(10, GuiTheme.button(Material.GOLD_BLOCK, GuiTheme.GOLD + "<bold>Shared Clan Bank</bold>", true, bankLore), e -> {
            playClick(viewer);
            if (e.isRightClick()) {
                String err = teams.depositBank(viewer, 1_000_000L);
                viewer.sendMessage(GuiTheme.mm(err == null ? GuiTheme.SUCCESS + "Deposited $10,000 into Clan Bank!" : GuiTheme.DANGER + err));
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
        setSlot(11, GuiTheme.button(Material.RED_BED, GuiTheme.SUCCESS + "<bold>Clan Homes (" + homes.size() + "/" + teams.maxHomesFor(info) + ")</bold>", !homes.isEmpty(),
                homes.isEmpty() ? GuiTheme.MUTED + "No homes set. Run /team home set main" : GuiTheme.ACCENT + "Primary: <white>" + homes.getFirst(),
                GuiTheme.GOLD + "▸ Click to teleport to primary clan home"), e -> {
            if (homes.isEmpty()) { playError(viewer); return; }
            Location dest = teams.getLocation(info.name(), "HOME", homes.getFirst());
            if (dest != null) {
                Bukkit.getScheduler().runTask(Bukkit.getPluginManager().getPlugin("FracturedSMP"), () -> {
                    viewer.closeInventory();
                    teleports.teleport(viewer, dest, "Clan Home");
                });
            }
        });

        setSlot(12, GuiTheme.button(Material.NETHERITE_PICKAXE, GuiTheme.ACCENT + "<bold>Clan Upgrades</bold>", false,
                GuiTheme.MUTED + "Slots Lv." + info.slotsLevel() + " | Homes Lv." + info.homesLevel() + " | Haste Lv." + info.hasteLevel(),
                GuiTheme.SUCCESS + "▸ Left-Click: Extra Slots (" + MoneyUtil.formatCompact(sym, teams.upgradeCost("slots", info.slotsLevel())) + ")",
                GuiTheme.GOLD + "▸ Right-Click: Haste Aura (" + MoneyUtil.formatCompact(sym, teams.upgradeCost("haste", info.hasteLevel())) + ")"), e -> {
            String type = e.isRightClick() ? "haste" : "slots";
            String err = teams.purchaseUpgrade(viewer, type);
            if (err == null) {
                playPurchase(viewer);
                viewer.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "Purchased Clan " + type.toUpperCase() + " Upgrade!"));
            } else {
                playError(viewer);
                viewer.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
            }
            refresh(viewer);
        });

        setSlot(13, GuiTheme.button(Material.ENDER_CHEST, GuiTheme.GOLD + "<bold>📦 Shared Clan Vault</bold>", true,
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

        List<String> rels = teams.listRelations(info.name());
        List<String> dipLore = new ArrayList<>();
        dipLore.add(GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━");
        if (rels.isEmpty()) dipLore.add(GuiTheme.MUTED + "No active clan alliances or rivalries.");
        else for (String r : rels) dipLore.add(GuiTheme.ACCENT + "• " + r);
        dipLore.add(GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━");
        dipLore.add(GuiTheme.SUCCESS + "▸ Left-Click: Mark Clan as ALLY");
        dipLore.add(GuiTheme.DANGER + "▸ Right-Click: Mark Clan as ENEMY");
        setSlot(14, GuiTheme.button(Material.SHIELD, GuiTheme.PRIMARY + "<bold>Clan Diplomacy</bold>", !rels.isEmpty(), dipLore), e -> {
            if (!isOfficer) { playError(viewer); viewer.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Only Leader/Officers can manage diplomacy.")); return; }
            TeamService.Relation rel = e.isRightClick() ? TeamService.Relation.ENEMY : TeamService.Relation.ALLY;
            playClick(viewer);
            manager.preserveStackForInput(viewer, "Enter Clan Name to mark as " + rel.name() + ":", targetTeam -> {
                String err = teams.setRelation(viewer, targetTeam.trim(), rel);
                if (err != null) viewer.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
                manager.reopenCurrent(viewer);
            });
        });

        setSlot(15, GuiTheme.button(Material.EMERALD, GuiTheme.SUCCESS + "<bold>Invite Player</bold>", false,
                GuiTheme.MUTED + "Invite an online player into [" + info.displayTag() + "]."), e -> {
            if (!isOfficer) { playError(viewer); return; }
            playClick(viewer);
            manager.preserveStackForInput(viewer, "Enter online player username to invite:", pName -> {
                Player t = Bukkit.getPlayerExact(pName.trim());
                if (t == null) viewer.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Player not online."));
                else {
                    String err = teams.invite(viewer, t, null);
                    if (err == null) {
                        viewer.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "Invited " + t.getName() + "!"));
                        t.sendMessage(GuiTheme.mm(GuiTheme.ACCENT + "⚑ <white>" + viewer.getName() + GuiTheme.MUTED + " invited you to clan <white>[" + info.displayTag() + "]</white>! "
                                + "<#4ade80><click:run_command:'/team accept'>[Accept]</click></#4ade80>"));
                    } else viewer.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
                }
                manager.reopenCurrent(viewer);
            });
        });

        setSlot(16, GuiTheme.button(Material.NAME_TAG, GuiTheme.PRIMARY + "<bold>Edit Tag & MOTD</bold>", false,
                GuiTheme.MUTED + "Current Tag: <white>[" + info.displayTag() + "]",
                GuiTheme.SUCCESS + "▸ Left-Click: Set Clan Tag (2-5 chars)",
                GuiTheme.ACCENT + "▸ Right-Click: Set Clan MOTD"), e -> {
            if (!isOfficer) { playError(viewer); return; }
            playClick(viewer);
            if (e.isRightClick()) {
                manager.preserveStackForInput(viewer, "Enter Clan MOTD (max 75 chars):", desc -> {
                    String err = teams.setClanDescription(viewer, desc);
                    viewer.sendMessage(GuiTheme.mm(err == null ? GuiTheme.SUCCESS + "Updated Clan MOTD!" : GuiTheme.DANGER + err));
                    manager.reopenCurrent(viewer);
                });
            } else {
                manager.preserveStackForInput(viewer, "Enter Clan Tag (2-5 letters/numbers):", tag -> {
                    String err = teams.setClanTag(viewer, tag);
                    viewer.sendMessage(GuiTheme.mm(err == null ? GuiTheme.SUCCESS + "Updated Clan Tag to [" + tag.trim().toUpperCase() + "]!" : GuiTheme.DANGER + err));
                    manager.reopenCurrent(viewer);
                });
            }
        });

        // Rows 3 & 4: Visual Roster with Leader/Officer/Member badges
        List<UUID> members = info.members();
        for (int i = 0; i < Math.min(7, members.size()); i++) {
            UUID mId = members.get(i);
            Player online = Bukkit.getPlayer(mId);
            OfflinePlayer off = Bukkit.getOfflinePlayer(mId);
            String mName = online != null ? online.getName() : (off.getName() != null ? off.getName() : mId.toString().substring(0, 8));
            String role = info.roleOf(mId);
            boolean mIsLeader = "LEADER".equals(role);
            boolean mIsOfficer = "OFFICER".equals(role);

            List<String> mLore = new ArrayList<>();
            mLore.add(GuiTheme.MUTED + "Rank: " + (mIsLeader ? GuiTheme.GOLD + "👑 LEADER" : (mIsOfficer ? GuiTheme.ACCENT + "★ OFFICER" : "<white>Member")));
            mLore.add(GuiTheme.MUTED + "Status: " + (online != null ? GuiTheme.SUCCESS + "● ONLINE (" + online.getPing() + "ms)" : GuiTheme.DARK + "○ OFFLINE"));
            if (isLeader && !mIsLeader) {
                mLore.add(GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━");
                mLore.add(GuiTheme.ACCENT + "▸ Left-Click: Toggle OFFICER Rank");
                mLore.add(GuiTheme.GOLD + "▸ Shift + Left-Click: Promote to LEADER");
                mLore.add(GuiTheme.DANGER + "▸ Shift + Right-Click: Kick Member");
            } else if (isOfficer && !mIsLeader && !mIsOfficer) {
                mLore.add(GuiTheme.DANGER + "▸ Shift + Right-Click: Kick Member");
            }

            String prefix = mIsLeader ? GuiTheme.GOLD + "👑 " : (mIsOfficer ? GuiTheme.ACCENT + "★ " : "<white>");
            ItemStack head = GuiTheme.button(Material.PLAYER_HEAD, prefix + mName, online != null, mLore);
            if (online != null) {
                try { head.editMeta(SkullMeta.class, sm -> sm.setPlayerProfile(online.getPlayerProfile())); } catch (Exception ignored) {}
            }

            setSlot(19 + i, head, e -> {
                if (mIsLeader) return;
                if (e.isShiftClick() && e.isRightClick() && isOfficer) {
                    String err = teams.kickMember(viewer, mId);
                    if (err == null) { playClick(viewer); viewer.sendMessage(GuiTheme.mm(GuiTheme.GOLD + "Kicked " + mName + " from the clan.")); }
                    else { playError(viewer); viewer.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err)); }
                    refresh(viewer);
                } else if (e.isShiftClick() && e.isLeftClick() && isLeader) {
                    String err = teams.promoteLeader(viewer, mId);
                    if (err == null) { playSuccess(viewer); viewer.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "Transferred clan leadership to " + mName + "!")); }
                    else { playError(viewer); viewer.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err)); }
                    refresh(viewer);
                } else if (e.isLeftClick() && isLeader) {
                    String res = teams.toggleOfficer(viewer, mId);
                    if (res.startsWith("ROLE:")) {
                        playSuccess(viewer);
                        viewer.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + mName + " is now <white>" + res.substring(5) + GuiTheme.SUCCESS + "!"));
                    } else {
                        playError(viewer);
                        viewer.sendMessage(GuiTheme.mm(GuiTheme.DANGER + res));
                    }
                    refresh(viewer);
                }
            });

            setSlot(28 + i, GuiTheme.button(
                    online != null ? Material.LIME_WOOL : Material.GRAY_WOOL,
                    online != null ? GuiTheme.SUCCESS + "● " + mName + " (Online)" : GuiTheme.MUTED + "○ " + mName + " (Offline)",
                    false,
                    online != null ? GuiTheme.MUTED + "World: <white>" + online.getWorld().getName() : GuiTheme.DARK + "Currently offline"
            ));
        }

        // Footer: Back, Top Clans, Leave Clan
        setSlot(45, GuiTheme.backButton(manager.hasPrevious(viewer)), e -> {
            playClick(viewer);
            manager.back(viewer);
        });
        setSlot(48, GuiTheme.button(Material.NETHERITE_SWORD, GuiTheme.DANGER + "<bold>⚔ Team Wars (/teamwars)</bold>", true,
                GuiTheme.MUTED + "View live Clan Wars, accept challenges,",
                GuiTheme.MUTED + "or declare a wagered Clan War!"), e -> {
            if (Bukkit.getPluginManager().getPlugin("FracturedSMP") instanceof FracturedSMPPlugin fs) {
                playClick(viewer);
                manager.push(viewer, new ClanWarsMenu(manager, fs.getClanWars(), teams, economy));
            }
        });
        setSlot(49, GuiTheme.button(Material.NETHER_STAR, GuiTheme.GOLD + "<bold>🏆 Top Teams</bold>", false,
                GuiTheme.MUTED + "View server-wide Clan Leaderboard (/team top)."), e -> {
            playClick(viewer);
            Bukkit.getScheduler().runTask(Bukkit.getPluginManager().getPlugin("FracturedSMP"), () -> {
                viewer.closeInventory();
                viewer.performCommand("team top");
            });
        });
        setSlot(50, GuiTheme.button(Material.CYAN_DYE, info.color().mmTag + "<bold>🎨 Clan Color: " + info.color().name() + "</bold>", false,
                GuiTheme.MUTED + "Preview: " + info.formattedColoredTag() + " <white>" + viewer.getName(),
                GuiTheme.ACCENT + "▸ Click to cycle Clan Tag Color!"), e -> {
            if (!isOfficer) { playError(viewer); return; }
            TeamService.ClanColor[] cols = TeamService.ClanColor.values();
            TeamService.ClanColor next = cols[(info.color().ordinal() + 1) % cols.length];
            teams.setClanColor(viewer, next.name());
            if (Bukkit.getPluginManager().getPlugin("FracturedSMP") instanceof FracturedSMPPlugin fs) fs.getRoles().applyPlayer(viewer);
            playClick(viewer);
            refresh(viewer);
        });
        setSlot(53, GuiTheme.button(Material.OAK_DOOR, GuiTheme.DANGER + "<bold>Leave Clan</bold>", false,
                GuiTheme.MUTED + "Leave [" + info.displayTag() + "] (disbands if Leader)."), e -> {
            String err = teams.leaveTeam(viewer);
            viewer.sendMessage(GuiTheme.mm("DISBANDED".equals(err) ? GuiTheme.GOLD + "Clan disbanded and bank refunded." : (err == null ? GuiTheme.GOLD + "You left the clan." : GuiTheme.DANGER + err)));
            playClick(viewer);
            refresh(viewer);
        });
    }
}
