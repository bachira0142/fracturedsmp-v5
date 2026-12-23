package com.fracturedsmp.core.ui;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.economy.MoneyUtil;
import com.fracturedsmp.modules.bounty.BountyMenu;
import com.fracturedsmp.modules.coinflip.CoinflipMenu;
import com.fracturedsmp.modules.cosmetics.CashCosmeticsMenu;
import com.fracturedsmp.modules.cosmetics.CosmeticsMenu;
import com.fracturedsmp.modules.enchants.EnchantsMenu;
import com.fracturedsmp.modules.events.CratePreviewMenu;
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
 * Symmetrical 54-slot Unified Server Hub (/menu) — Zero overlapping slots,
 * clean 4-edge borders, grouped by Economy, PvP/Exploration, Social/Progression & Quick Actions.
 */
public final class ServerHubMenu extends ReactiveMenu {
    private final FracturedSMPPlugin plugin;

    public ServerHubMenu(MenuManager manager, FracturedSMPPlugin plugin) {
        super(manager, 6, GuiTheme.mm(GuiTheme.PRIMARY + "<bold>✦ FRACTURED SMP v5.0 ✦</bold>"));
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
        String sym = plugin.getEconomy().symbol();
        String team = plugin.getTeams().getPlayerTeam(viewer.getUniqueId());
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
                GuiTheme.MUTED + "Balance: " + GuiTheme.GOLD + MoneyUtil.format(sym, bal),
                GuiTheme.MUTED + "Role: <white>" + role + GuiTheme.DARK + " | " + GuiTheme.MUTED + "Team: <white>" + (team == null ? "Solo" : "[" + team + "]"),
                GuiTheme.MUTED + "Zone: " + zone,
                GuiTheme.MUTED + "Active Event: " + GuiTheme.UNSTABLE + liveEvent,
                GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━━━━",
                GuiTheme.ACCENT + "▸ Click to inspect your full /stats"
        ), e -> {
            playClick(viewer);
            manager.push(viewer, new StatsMenu(manager, plugin, viewer.getUniqueId(), viewer.getName()));
        });

        // =====================================================================
        // ROW 1 (Slots 10..16): ECONOMY & TRADING
        // =====================================================================
        setSlot(10, GuiTheme.button(Material.EMERALD, GuiTheme.SUCCESS + "<bold>Dynamic Shop</bold>", false,
                GuiTheme.MUTED + "Supply & demand pricing + Volatile Deals."), e -> {
            playClick(viewer);
            manager.push(viewer, new MarketHubMenu(manager, plugin.getShopCatalog(), plugin.getDynamicMarket(),
                    plugin.getEconomy(), plugin.getAuctions(), plugin.getOrders(), plugin.getMailbox(), plugin.getUnstable(), MarketHubMenu.Tab.SHOP));
        });

        setSlot(11, GuiTheme.button(Material.GOLD_INGOT, GuiTheme.GOLD + "<bold>Auction House</bold>", false,
                GuiTheme.MUTED + "Filtered player auctions, bidding & recovery."), e -> {
            playClick(viewer);
            manager.push(viewer, new MarketHubMenu(manager, plugin.getShopCatalog(), plugin.getDynamicMarket(),
                    plugin.getEconomy(), plugin.getAuctions(), plugin.getOrders(), plugin.getMailbox(), plugin.getUnstable(), MarketHubMenu.Tab.AUCTIONS));
        });

        setSlot(12, GuiTheme.button(Material.WRITABLE_BOOK, GuiTheme.ACCENT + "<bold>Player Buy Orders</bold>", false,
                GuiTheme.MUTED + "Grind & fulfill bulk contracts for fast cash!"), e -> {
            playClick(viewer);
            manager.push(viewer, new MarketHubMenu(manager, plugin.getShopCatalog(), plugin.getDynamicMarket(),
                    plugin.getEconomy(), plugin.getAuctions(), plugin.getOrders(), plugin.getMailbox(), plugin.getUnstable(), MarketHubMenu.Tab.ORDERS));
        });

        setSlot(13, GuiTheme.button(Material.HOPPER, GuiTheme.GOLD + "<bold>Drag & Drop Sell Box</bold>", false,
                GuiTheme.MUTED + "Drop bulk farm loot for instant payout."), e -> {
            playClick(viewer);
            manager.push(viewer, new SellBoxMenu(manager, plugin.getShopCatalog(), plugin.getDynamicMarket(),
                    plugin.getEconomy(), plugin.getMailbox(), plugin.getUnstable()));
        });

        setSlot(14, GuiTheme.button(Material.SPAWNER, GuiTheme.GOLD + "<bold>Stackable Spawners</bold>", false,
                GuiTheme.MUTED + "Buy MSPT-safe, Silk-Touch raidable spawners."), e -> {
            Bukkit.getScheduler().runTask(plugin, () -> {
                viewer.closeInventory();
                plugin.getDialogMenus().openSpawnerShopDialog(viewer);
            });
        });

        setSlot(15, GuiTheme.button(Material.EMERALD_BLOCK, GuiTheme.SUCCESS + "<bold>Safe Player Trade</bold>", false,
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

        setSlot(16, GuiTheme.button(Material.SUNFLOWER, GuiTheme.GOLD + "<bold>Taxed Coinflip (/cf)</bold>", false,
                GuiTheme.MUTED + "50/50 cash wagers (2% economy sink)."), e -> {
            playClick(viewer);
            manager.push(viewer, new CoinflipMenu(manager, plugin.getCoinflip(), plugin.getEconomy()));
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

        setSlot(20, GuiTheme.button(Material.NETHER_STAR, GuiTheme.UNSTABLE + "<bold>Dimension Armies</bold>", false,
                GuiTheme.MUTED + "Join Vsaders, Executors, or Arcs for Wars!"), e -> {
            Bukkit.getScheduler().runTask(plugin, () -> {
                viewer.closeInventory();
                viewer.performCommand("faction");
            });
        });

        setSlot(21, GuiTheme.button(Material.NETHERITE_SWORD, GuiTheme.DANGER + "<bold>Bounties & Events</bold>", plugin.getFractureEvents().getActiveType() != null,
                GuiTheme.MUTED + "Hunt bounties & track live Fracture Events.",
                GuiTheme.MUTED + "End Opening: <white>" + plugin.getEndDimension().formattedCountdown()), e -> {
            playClick(viewer);
            manager.push(viewer, new BountyMenu(manager, plugin.getBounties(), plugin.getEconomy()));
        });

        setSlot(22, GuiTheme.button(Material.BEACON, GuiTheme.UNSTABLE + "<bold>Unstable Black Market</bold>", true,
                GuiTheme.MUTED + "Tracker Compass, Orbital Strikes & Contraband."), e -> {
            playClick(viewer);
            manager.push(viewer, new BlackMarketMenu(manager, plugin.getUnstable(), plugin.getEconomy()));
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

        setSlot(25, GuiTheme.button(Material.ENDER_PEARL, GuiTheme.ACCENT + "<bold>Server Warps</bold>", false,
                GuiTheme.MUTED + "Official server fast-travel locations."), e -> {
            playClick(viewer);
            manager.push(viewer, new WarpsMenu(manager, plugin.getHomeWarps(), plugin.getTeleports(), plugin.getEconomy()));
        });

        // =====================================================================
        // ROW 3 (Slots 28..34): SOCIAL, PROGRESSION & COSMETICS
        // =====================================================================
        setSlot(28, GuiTheme.button(Material.CYAN_BANNER, GuiTheme.ACCENT + "<bold>Teams & Shared Vault</bold>", team != null,
                GuiTheme.MUTED + "Roster, Team Bank, Shared Vault & Allies."), e -> {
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

        setSlot(31, GuiTheme.button(Material.TRIPWIRE_HOOK, GuiTheme.UNSTABLE + "<bold>Crate Loot Preview</bold>", false,
                GuiTheme.MUTED + "Inspect Fracture Relic Crate drops & % chances."), e -> {
            playClick(viewer);
            manager.push(viewer, new CratePreviewMenu(manager));
        });

        setSlot(32, GuiTheme.button(Material.NAME_TAG, GuiTheme.PRIMARY + "<bold>Tags & Chat Colors</bold>", false,
                GuiTheme.MUTED + "Equip unlocked milestone titles & gradients."), e -> {
            playClick(viewer);
            manager.push(viewer, new CosmeticsMenu(manager, plugin, CosmeticsMenu.Mode.TAGS));
        });

        setSlot(33, GuiTheme.button(Material.GLOW_INK_SAC, GuiTheme.GOLD + "<bold>Cash Cosmetics</bold>", false,
                GuiTheme.MUTED + "Hex Item Renames, Team Banners & Glow Auras."), e -> {
            playClick(viewer);
            manager.push(viewer, new CashCosmeticsMenu(manager, plugin));
        });

        setSlot(34, GuiTheme.button(Material.SPYGLASS, GuiTheme.ACCENT + "<bold>Player Stats</bold>", false,
                GuiTheme.MUTED + "View your K/D, Playtime, Bounties & Perks."), e -> {
            playClick(viewer);
            manager.push(viewer, new StatsMenu(manager, plugin, viewer.getUniqueId(), viewer.getName()));
        });

        // =====================================================================
        // ROW 4 (Slots 38..42): QUICK ACTIONS (Centered cleanly with borders)
        // =====================================================================
        setSlot(38, GuiTheme.button(Material.CAKE, GuiTheme.SUCCESS + "<bold>Daily Reward</bold>", false,
                GuiTheme.MUTED + "Claim your 7-day escalating cash & item streak!"), e -> {
            String err = plugin.getDailyRewards().claimDaily(viewer);
            if (err != null) {
                playError(viewer);
                viewer.sendActionBar(GuiTheme.mm(GuiTheme.DANGER + err));
            } else {
                playPurchase(viewer);
            }
        });

        setSlot(39, GuiTheme.button(Material.CHEST_MINECART, GuiTheme.ACCENT + "<bold>Mailbox (" + unread + ")</bold>", unread > 0,
                GuiTheme.MUTED + "Claim won auctions, expired items & rewards."), e -> {
            playClick(viewer);
            manager.push(viewer, new MailboxMenu(manager, plugin.getMailbox()));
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
        // ROW 5 FOOTER BAR (Slots 45, 49, 53)
        // =====================================================================
        setSlot(45, GuiTheme.button(Material.WRITTEN_BOOK, GuiTheme.PRIMARY + "<bold>Patch Notes (v5.0)</bold>", false,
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
