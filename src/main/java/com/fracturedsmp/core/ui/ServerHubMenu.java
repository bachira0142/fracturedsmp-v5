package com.fracturedsmp.core.ui;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.economy.MoneyUtil;
import com.fracturedsmp.modules.bounty.BountyMenu;
import com.fracturedsmp.modules.coinflip.CoinflipMenu;
import com.fracturedsmp.modules.cosmetics.CashCosmeticsMenu;
import com.fracturedsmp.modules.cosmetics.CosmeticsMenu;
import com.fracturedsmp.modules.enchants.EnchantsMenu;
import com.fracturedsmp.modules.crates.CratesHubMenu;
import com.fracturedsmp.modules.votes.VoteMenu;
import com.fracturedsmp.modules.world.WorldsMenu;
import com.fracturedsmp.modules.kits.KitsMenu;
import com.fracturedsmp.modules.mailbox.MailboxMenu;
import com.fracturedsmp.modules.market.MarketHubMenu;
import com.fracturedsmp.modules.settings.SettingsMenu;
import com.fracturedsmp.modules.settings.SettingsService;
import com.fracturedsmp.modules.staff.StaffMenu;
import com.fracturedsmp.modules.stats.StatsMenu;
import com.fracturedsmp.modules.teams.TeamMenu;
import com.fracturedsmp.modules.teleport.HomesMenu;
import com.fracturedsmp.modules.teleport.PlayerWarpsMenu;
import com.fracturedsmp.modules.teleport.WarpsMenu;
import com.fracturedsmp.modules.unstable.BlackMarketMenu;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/**
 * Symmetrical 54-slot Unified Server Hub (/hub, /menu) — 100% Player-Driven Economy
 * (Buy Orders, Auction House, Rotating Black Market, Safe Trade, Clans & Events).
 */
public final class ServerHubMenu extends ReactiveMenu {
    private final FracturedSMPPlugin plugin;

    public ServerHubMenu(MenuManager manager, FracturedSMPPlugin plugin) {
        super(manager, 6, GuiTheme.mm(GuiTheme.PRIMARY + "<bold>✦ FRACTURED SMP v6.2 ✦</bold>"));
        this.plugin = plugin;
    }

    @Override
    public boolean isLiveTicking() { return true; }

    @Override
    public int refreshIntervalTicks() { return 40; }

    @Override
    public void render(Player viewer) {
        fillBorder(GuiTheme.borderDark());
        fillAnimatedCornerAccents();

        long bal = plugin.getEconomy().getBalance(viewer.getUniqueId());
        long shardBal = plugin.getShards().getShards(viewer.getUniqueId());
        String sym = plugin.getEconomy().symbol();
        String teamTag = plugin.getTeams().getFormattedClanTag(viewer.getUniqueId());
        var myClan = plugin.getFactions().getPlayerFaction(viewer.getUniqueId());
        String role = plugin.getRoles().getRoleId(viewer.getUniqueId()).toUpperCase();
        String zone = plugin.getZones().getFormattedZoneLabel(viewer.getLocation());
        String liveEvent = plugin.getFractureEvents().getStatusLine();
        int unread = plugin.getMailbox().count(viewer.getUniqueId());

        // Top Center Profile Banner (Slot 4)
        setSlot(4, GuiTheme.button(
                Material.NETHER_STAR,
                GuiTheme.PRIMARY + "<bold>" + viewer.getName() + "</bold>",
                true,
                GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━━━━",
                GuiTheme.MUTED + "Cash: " + GuiTheme.GOLD + MoneyUtil.format(sym, bal) + GuiTheme.DARK + " | " + GuiTheme.MUTED + "Shards: " + GuiTheme.ACCENT + shardBal,
                GuiTheme.MUTED + "Clan: " + (myClan == null ? GuiTheme.DARK + "None (/clan)" : myClan.tag()) + GuiTheme.DARK + " | " + GuiTheme.MUTED + "Team: <white>" + (teamTag == null ? "Solo" : "[" + teamTag + "]"),
                GuiTheme.MUTED + "Zone: " + zone,
                GuiTheme.MUTED + "Active Event: " + GuiTheme.UNSTABLE + liveEvent,
                GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━━━━",
                GuiTheme.ACCENT + "▸ Click to inspect your full /stats"
        ), e -> {
            playClick(viewer);
            manager.push(viewer, new StatsMenu(manager, plugin, viewer.getUniqueId(), viewer.getName()));
        });

        // =====================================================================
        // ROW 1 (Slots 10..16): 100% PLAYER-DRIVEN ECONOMY (NO ADMIN SHOP!)
        // =====================================================================
        setSlot(10, GuiTheme.button(Material.WRITABLE_BOOK, GuiTheme.SUCCESS + "<bold>📜 Player Buy Orders</bold>", true,
                GuiTheme.MUTED + "Active Contracts: <white>" + plugin.getOrders().countActiveOrders(),
                GuiTheme.MUTED + "Fill orders for instant cash + 25 Clan XP!"), e -> {
            playClick(viewer);
            manager.push(viewer, new MarketHubMenu(manager, plugin.getDynamicMarket(),
                    plugin.getEconomy(), plugin.getAuctions(), plugin.getOrders(), plugin.getMailbox(), plugin.getUnstable(), MarketHubMenu.Tab.ORDERS));
        });

        setSlot(11, GuiTheme.button(Material.GOLD_INGOT, GuiTheme.GOLD + "<bold>⚖ Auction House</bold>", false,
                GuiTheme.MUTED + "Filtered player auctions, live bidding & recovery."), e -> {
            playClick(viewer);
            manager.push(viewer, new MarketHubMenu(manager, plugin.getDynamicMarket(),
                    plugin.getEconomy(), plugin.getAuctions(), plugin.getOrders(), plugin.getMailbox(), plugin.getUnstable(), MarketHubMenu.Tab.AUCTIONS));
        });

        setSlot(12, GuiTheme.button(Material.BEACON, GuiTheme.UNSTABLE + "<bold>☠ Rotating Black Market</bold>", true,
                GuiTheme.MUTED + "Limited-stock illegal gear (Cash & Shards)!",
                GuiTheme.MUTED + "Next Restock: " + GuiTheme.GOLD + plugin.getUnstable().formattedRestockCountdown()), e -> {
            playClick(viewer);
            manager.push(viewer, new BlackMarketMenu(manager, plugin.getUnstable(), plugin.getEconomy()));
        });

        setSlot(13, GuiTheme.button(Material.EMERALD_BLOCK, GuiTheme.SUCCESS + "<bold>🤝 Safe Player Trade</bold>", false,
                GuiTheme.MUTED + "Split-screen trade with 3s anti-scam lock."), e -> {
            playClick(viewer);
            manager.preserveStackForInput(viewer, "Trade With Player", targetName -> {
                Player t = Bukkit.getPlayerExact(targetName.trim());
                if (t == null) viewer.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Player not online."));
                else {
                    String err = plugin.getTrades().sendRequest(viewer, t);
                    if (err != null) viewer.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
                }
            });
        });

        setSlot(14, GuiTheme.button(Material.SPAWNER, GuiTheme.GOLD + "<bold>⚙ Stackable Spawners</bold>", false,
                GuiTheme.MUTED + "Buy MSPT-safe, Silk-Touch raidable spawners."), e -> {
            Bukkit.getScheduler().runTask(plugin, () -> {
                viewer.closeInventory();
                plugin.getDialogMenus().openSpawnerShopDialog(viewer);
            });
        });

        setSlot(15, GuiTheme.button(Material.SUNFLOWER, GuiTheme.GOLD + "<bold>🪙 Taxed Coinflip (/cf)</bold>", false,
                GuiTheme.MUTED + "50/50 cash wagers (2% economy sink)."), e -> {
            playClick(viewer);
            manager.push(viewer, new CoinflipMenu(manager, plugin.getCoinflip(), plugin.getEconomy()));
        });

        setSlot(16, GuiTheme.button(Material.CHEST_MINECART, GuiTheme.ACCENT + "<bold>✉ Mailbox (" + unread + ")</bold>", unread > 0,
                GuiTheme.MUTED + "Claim filled orders, won auctions & deliveries."), e -> {
            playClick(viewer);
            manager.push(viewer, new MailboxMenu(manager, plugin.getMailbox()));
        });

        // =====================================================================
        // ROW 2 (Slots 19..25): PVP, EVENTS & EXPLORATION
        // =====================================================================
        setSlot(19, GuiTheme.button(Material.COMPASS, GuiTheme.SUCCESS + "<bold>Wilderness RTP</bold>", true,
                GuiTheme.MUTED + "Safely teleport into the wild to build & raid!"), e -> {
            playClick(viewer);
            Bukkit.getScheduler().runTask(plugin, () -> {
                viewer.closeInventory();
                plugin.getSpawn().randomTeleport(viewer);
            });
        });

        setSlot(20, GuiTheme.button(Material.NETHER_STAR, GuiTheme.UNSTABLE + "<bold>🏮 Dimension Clans (/clan)</bold>", true,
                GuiTheme.MUTED + "VoidBorn (End) · Vsaders (Overworld) · Arcs (Nether)",
                GuiTheme.ACCENT + "Max: 1 Clan Role · Own Dimension Spawn!"), e -> {
            Bukkit.getScheduler().runTask(plugin, () -> {
                viewer.closeInventory();
                viewer.performCommand("clan");
            });
        });

        setSlot(21, GuiTheme.button(Material.NETHERITE_SWORD, GuiTheme.DANGER + "<bold>Bounties & Events</bold>", plugin.getFractureEvents().getActiveType() != null,
                GuiTheme.MUTED + "Hunt bounties & track live Fracture Events.",
                GuiTheme.MUTED + "End Opening: <white>" + plugin.getEndDimension().formattedCountdown()), e -> {
            playClick(viewer);
            manager.push(viewer, new BountyMenu(manager, plugin.getBounties(), plugin.getEconomy()));
        });

        setSlot(22, GuiTheme.button(Material.DIAMOND, GuiTheme.PRIMARY + "<bold>★ Quick-Post Buy Order</bold>", true,
                GuiTheme.MUTED + "Post a Buy Order for Diamonds, Totems, Obsidian,",
                GuiTheme.MUTED + "Crystals & more in 2 clicks!"), e -> {
            Bukkit.getScheduler().runTask(plugin, () -> {
                viewer.closeInventory();
                plugin.getDialogMenus().openQuickOrderPickerDialog(viewer);
            });
        });

        setSlot(23, GuiTheme.button(Material.ENCHANTED_BOOK, GuiTheme.ACCENT + "<bold>QoL Custom Enchants</bold>", true,
                GuiTheme.MUTED + "Auto-Smelt, Telepathy, Timber, Replanter & more!"), e -> {
            playClick(viewer);
            manager.push(viewer, new EnchantsMenu(manager, plugin.getQoLEnchants(), plugin.getEconomy()));
        });

        setSlot(24, GuiTheme.button(Material.LODESTONE, GuiTheme.PRIMARY + "<bold>Public Player Warps</bold>", false,
                GuiTheme.MUTED + "Browse player shops, grinders & arenas (/pwarp)."), e -> {
            playClick(viewer);
            manager.push(viewer, new PlayerWarpsMenu(manager, plugin.getPlayerWarps(), plugin.getTeleports()));
        });

        setSlot(25, GuiTheme.button(Material.GRASS_BLOCK, GuiTheme.ACCENT + "<bold>🌍 Worlds & Travel</bold>", true,
                GuiTheme.MUTED + "Travel to Spawn, Overworld, Nether, End & more!",
                GuiTheme.GOLD + "Left-Click: /worlds GUI | Right-Click: /warps"), e -> {
            playClick(viewer);
            if (e.isRightClick()) manager.push(viewer, new WarpsMenu(manager, plugin.getHomeWarps(), plugin.getTeleports(), plugin.getEconomy()));
            else manager.push(viewer, new WorldsMenu(manager, plugin));
        });

        // =====================================================================
        // ROW 3 (Slots 28..34): CLANS, PROGRESSION & COSMETICS
        // =====================================================================
        setSlot(28, GuiTheme.button(Material.CYAN_BANNER, GuiTheme.ACCENT + "<bold>⚑ Player Teams (/team)</bold>", teamTag != null,
                GuiTheme.MUTED + "Separate from Clans! Custom Squads, Vault, Bank & Wars!"), e -> {
            playClick(viewer);
            manager.push(viewer, new TeamMenu(manager, plugin.getTeams(), plugin.getEconomy(), plugin.getUnstable(), plugin.getTeleports()));
        });

        setSlot(29, GuiTheme.button(Material.RED_BED, GuiTheme.SUCCESS + "<bold>Personal Homes</bold>", false,
                GuiTheme.MUTED + "Manage & warp to your saved homes."), e -> {
            playClick(viewer);
            manager.push(viewer, new HomesMenu(manager, plugin.getHomeWarps(), plugin.getTeleports(), plugin.getRoles().getHomeLimit(viewer.getUniqueId())));
        });

        setSlot(30, GuiTheme.button(Material.CHEST, GuiTheme.GOLD + "<bold>Kits (R-Click Preview)</bold>", false,
                GuiTheme.MUTED + "Left-Click to claim · Right-Click to preview loot."), e -> {
            playClick(viewer);
            manager.push(viewer, new KitsMenu(manager, plugin.getKits(), plugin.getEconomy()));
        });

        setSlot(31, GuiTheme.button(Material.TRIPWIRE_HOOK, GuiTheme.UNSTABLE + "<bold>🗝 Custom Crates & Orbitals</bold>", true,
                GuiTheme.MUTED + "Vote, Relic, Unstable Orbital (Stab/Wither/Nuke)",
                GuiTheme.MUTED + "& Cosmetic Crates — Animated Roulette!"), e -> {
            playClick(viewer);
            manager.push(viewer, new CratesHubMenu(manager, plugin.getCrates()));
        });

        setSlot(32, GuiTheme.button(Material.NAME_TAG, GuiTheme.PRIMARY + "<bold>Tags & Chat Colors</bold>", false,
                GuiTheme.MUTED + "Equip unlocked milestone titles & gradients."), e -> {
            playClick(viewer);
            manager.push(viewer, new CosmeticsMenu(manager, plugin, CosmeticsMenu.Mode.TAGS));
        });

        setSlot(33, GuiTheme.button(Material.GLOW_INK_SAC, GuiTheme.GOLD + "<bold>Cash Cosmetics</bold>", false,
                GuiTheme.MUTED + "Hex Item Renames, Clan Banners & Glow Auras."), e -> {
            playClick(viewer);
            manager.push(viewer, new CashCosmeticsMenu(manager, plugin));
        });

        setSlot(34, GuiTheme.button(Material.SPYGLASS, GuiTheme.ACCENT + "<bold>Player Stats</bold>", false,
                GuiTheme.MUTED + "View your K/D, Playtime, Bounties & Perks."), e -> {
            playClick(viewer);
            manager.push(viewer, new StatsMenu(manager, plugin, viewer.getUniqueId(), viewer.getName()));
        });

        // =====================================================================
        // ROW 4 (Slots 38..42): QUICK ACTIONS
        // =====================================================================
        setSlot(38, GuiTheme.button(Material.EMERALD, GuiTheme.SUCCESS + "<bold>🗳 Vote & VoteParty</bold>", true,
                GuiTheme.MUTED + "VoteParty: <white>" + plugin.getVoteParty().getCurrentVotes() + "/" + plugin.getVoteParty().getVotesRequired(),
                GuiTheme.GOLD + "Click to open /vote links & earn Vote Keys!"), e -> {
            playClick(viewer);
            manager.push(viewer, new VoteMenu(manager, plugin.getVoteParty()));
        });

        setSlot(39, GuiTheme.button(Material.AMETHYST_CLUSTER, GuiTheme.ACCENT + "<bold>✦ Shards: " + shardBal + "</bold>", shardBal > 0,
                GuiTheme.MUTED + "Spend Shards in the Rotating Black Market (/bm)!",
                GuiTheme.ACCENT + "▸ Click to view /shards top"), e -> {
            playClick(viewer);
            Bukkit.getScheduler().runTask(plugin, () -> {
                viewer.closeInventory();
                viewer.performCommand("shards top");
            });
        });

        setSlot(40, GuiTheme.button(Material.AMETHYST_SHARD, GuiTheme.PRIMARY + "<bold>★ Native Dialog UI</bold>", true,
                GuiTheme.MUTED + "Switch to the sleek 1.21.11 Dialog interface."), e -> {
            plugin.getSettings().setUiMode(viewer.getUniqueId(), SettingsService.UiMode.DIALOG);
            Bukkit.getScheduler().runTask(plugin, () -> {
                viewer.closeInventory();
                plugin.getDialogMenus().openHub(viewer);
            });
        });

        setSlot(41, GuiTheme.button(Material.REDSTONE_TORCH, GuiTheme.GOLD + "<bold>Settings & FPS</bold>", false,
                GuiTheme.MUTED + "Toggle Scoreboard, BossBars, Particles & DMs."), e -> {
            playClick(viewer);
            manager.push(viewer, new SettingsMenu(manager, plugin.getSettings()));
        });

        if (viewer.hasPermission("fractured.staff.menu")) {
            setSlot(42, GuiTheme.button(Material.COMMAND_BLOCK, GuiTheme.DANGER + "<bold>Staff Control Panel</bold>", true,
                    GuiTheme.MUTED + "Moderation, TPS/MSPT, Freeze, Backups & Reload."), e -> {
                playClick(viewer);
                manager.push(viewer, new StaffMenu(manager, plugin, plugin.getGuardrail()));
            });
        } else {
            setSlot(42, GuiTheme.button(Material.BOOK, GuiTheme.SUCCESS + "<bold>Rules & Guides</bold>", false,
                    GuiTheme.MUTED + "View official FracturedSMP fair-play rules."), e -> {
                Bukkit.getScheduler().runTask(plugin, () -> {
                    viewer.closeInventory();
                    plugin.getRules().openRulesUi(viewer, false);
                });
            });
        }

        // =====================================================================
        // ROW 5 FOOTER BAR
        // =====================================================================
        setSlot(45, GuiTheme.button(Material.WRITTEN_BOOK, GuiTheme.PRIMARY + "<bold>Patch Notes (v6.2)</bold>", false,
                GuiTheme.MUTED + "Read what's new & claim your Launch Gift!"), e -> {
            Bukkit.getScheduler().runTask(plugin, () -> {
                viewer.closeInventory();
                plugin.getPatchNotes().openBook(viewer);
            });
        });

        setSlot(49, GuiTheme.backButton(false), e -> {
            playClick(viewer);
            Bukkit.getScheduler().runTask(plugin, () -> viewer.closeInventory());
        });

        setSlot(53, GuiTheme.button(Material.QUARTZ_PILLAR, GuiTheme.GOLD + "<bold>Teleport to Spawn</bold>", false,
                GuiTheme.MUTED + "Return safely to the Spawn SafeZone."), e -> {
            playClick(viewer);
            Bukkit.getScheduler().runTask(plugin, () -> {
                viewer.closeInventory();
                plugin.getSpawn().teleportToSpawn(viewer);
            });
        });
    }
}
