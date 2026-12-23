package com.fracturedsmp.core.ui;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.config.SoundProfile;
import com.fracturedsmp.economy.DynamicMarketEngine;
import com.fracturedsmp.economy.EconomyService;
import com.fracturedsmp.economy.MoneyUtil;
import com.fracturedsmp.modules.bounty.BountyMenu;
import com.fracturedsmp.modules.cosmetics.CosmeticsMenu;
import com.fracturedsmp.modules.cosmetics.CosmeticsService;
import com.fracturedsmp.modules.donations.DonationGoalService;
import com.fracturedsmp.modules.factions.FactionService;
import com.fracturedsmp.modules.factions.WarEventService;
import com.fracturedsmp.modules.spawners.SpawnerService;
import com.fracturedsmp.modules.kits.KitsMenu;
import com.fracturedsmp.modules.mailbox.MailboxMenu;
import com.fracturedsmp.modules.market.MarketHubMenu;
import com.fracturedsmp.modules.market.ShopCatalog;
import com.fracturedsmp.modules.settings.SettingsMenu;
import com.fracturedsmp.modules.settings.SettingsService;
import com.fracturedsmp.modules.staff.StaffMenu;
import com.fracturedsmp.modules.teams.TeamMenu;
import com.fracturedsmp.modules.teleport.HomesMenu;
import com.fracturedsmp.modules.teleport.WarpsMenu;
import com.fracturedsmp.modules.unstable.BlackMarketMenu;
import com.fracturedsmp.modules.unstable.UnstableModule;
import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.input.DialogInput;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.event.ClickCallback;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BiConsumer;

public final class DialogMenuService {
    private static final ClickCallback.Options SINGLE_USE = ClickCallback.Options.builder()
            .uses(1)
            .lifetime(Duration.ofMinutes(5))
            .build();

    private final FracturedSMPPlugin plugin;

    public DialogMenuService(FracturedSMPPlugin plugin) {
        this.plugin = plugin;
    }

    private DialogAction onClick(BiConsumer<Player, io.papermc.paper.dialog.DialogResponseView> handler) {
        return DialogAction.customClick((response, audience) -> {
            if (!(audience instanceof Player p) || !p.isOnline()) return;
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (p.isOnline()) handler.accept(p, response);
            });
        }, SINGLE_USE);
    }

    // -------------------------------------------------------------------------
    // 1. MASTER HUB DIALOG (/hub)
    // -------------------------------------------------------------------------
    public void openHub(Player player) {
        plugin.getSounds().play(player, SoundProfile.Cue.OPEN);
        EconomyService eco = plugin.getEconomy();
        String bal = MoneyUtil.format(eco.symbol(), eco.getBalance(player.getUniqueId()));
        String team = plugin.getTeams().getPlayerTeam(player.getUniqueId());
        int mail = plugin.getMailbox().count(player.getUniqueId());

        List<ActionButton> buttons = new ArrayList<>();
        buttons.add(ActionButton.builder(GuiTheme.mm(GuiTheme.SUCCESS + "★ Server Market"))
                .tooltip(GuiTheme.mm(GuiTheme.MUTED + "Browse categories, search products, or bulk sell."))
                .width(150)
                .action(onClick((p, r) -> openMarketHome(p)))
                .build());
        buttons.add(ActionButton.builder(GuiTheme.mm(GuiTheme.GOLD + "⚡ Sell All Items"))
                .tooltip(GuiTheme.mm(GuiTheme.MUTED + "Open the 45-slot Drag & Drop Sell Box."))
                .width(150)
                .action(onClick((p, r) -> plugin.getMenuManager().openRoot(p, new SellBoxMenu(
                        plugin.getMenuManager(), plugin.getShopCatalog(), plugin.getDynamicMarket(),
                        plugin.getEconomy(), plugin.getMailbox(), plugin.getUnstable()))))
                .build());
        buttons.add(ActionButton.builder(GuiTheme.mm(GuiTheme.UNSTABLE + "☠ Black Market"))
                .tooltip(GuiTheme.mm(GuiTheme.MUTED + "Orbital Strikes, Pearl Cannons, Soul Links & Contraband."))
                .width(150)
                .action(onClick((p, r) -> openBlackMarket(p)))
                .build());
        buttons.add(ActionButton.builder(GuiTheme.mm(GuiTheme.DANGER + "⚔ PvP Bounties"))
                .tooltip(GuiTheme.mm(GuiTheme.MUTED + "Hunt wanted players for cash rewards."))
                .width(150)
                .action(onClick((p, r) -> plugin.getMenuManager().openRoot(p, new BountyMenu(plugin.getMenuManager(), plugin.getBounties(), eco))))
                .build());
        buttons.add(ActionButton.builder(GuiTheme.mm(GuiTheme.UNSTABLE + "<bold>⚔ Dimension Armies</bold>"))
                .tooltip(GuiTheme.mm(GuiTheme.MUTED + "Join Vsaders (Overworld), Executors (End), or Arcs (Nether)!"))
                .width(150)
                .action(onClick((p, r) -> openFactionsDialog(p)))
                .build());
        buttons.add(ActionButton.builder(GuiTheme.mm(GuiTheme.GOLD + "❤ Support / Upgrade Goal"))
                .tooltip(GuiTheme.mm(GuiTheme.MUTED + "Help expand server RAM & player slots for huge wars!"))
                .width(150)
                .action(onClick((p, r) -> openDonateDialog(p)))
                .build());
        buttons.add(ActionButton.builder(GuiTheme.mm(GuiTheme.ACCENT + "⚑ Teams & Bank"))
                .tooltip(GuiTheme.mm(GuiTheme.MUTED + "Shared team bank, upgrades, homes & stasis."))
                .width(150)
                .action(onClick((p, r) -> plugin.getMenuManager().openRoot(p, new TeamMenu(plugin.getMenuManager(), plugin.getTeams(), eco, plugin.getUnstable(), plugin.getTeleports()))))
                .build());
        buttons.add(ActionButton.builder(GuiTheme.mm(GuiTheme.SUCCESS + "⌂ Homes & Warps"))
                .tooltip(GuiTheme.mm(GuiTheme.MUTED + "Manage your personal homes."))
                .width(150)
                .action(onClick((p, r) -> plugin.getMenuManager().openRoot(p, new HomesMenu(plugin.getMenuManager(), plugin.getHomeWarps(), plugin.getTeleports(), plugin.getRoles().getHomeLimit(p.getUniqueId())))))
                .build());
        buttons.add(ActionButton.builder(GuiTheme.mm(GuiTheme.SUCCESS + "🎁 Daily Reward"))
                .tooltip(GuiTheme.mm(GuiTheme.MUTED + "Claim your 7-day escalating cash & item streak (/daily)!"))
                .width(150)
                .action(onClick((p, r) -> {
                    String err = plugin.getDailyRewards().claimDaily(p);
                    if (err != null) {
                        plugin.getSounds().play(p, SoundProfile.Cue.ERROR);
                        p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
                    } else {
                        plugin.getSounds().play(p, SoundProfile.Cue.PURCHASE);
                    }
                }))
                .build());
        buttons.add(ActionButton.builder(GuiTheme.mm(GuiTheme.GOLD + "✦ Kits"))
                .tooltip(GuiTheme.mm(GuiTheme.MUTED + "Claim Starter, Toolsmith, PvP & Raider kits."))
                .width(150)
                .action(onClick((p, r) -> plugin.getMenuManager().openRoot(p, new KitsMenu(plugin.getMenuManager(), plugin.getKits(), eco))))
                .build());
        buttons.add(ActionButton.builder(GuiTheme.mm(GuiTheme.ACCENT + "✉ Mailbox (" + mail + ")"))
                .tooltip(GuiTheme.mm(GuiTheme.MUTED + "Collect auction wins, orders & deliveries."))
                .width(150)
                .action(onClick((p, r) -> plugin.getMenuManager().openRoot(p, new MailboxMenu(plugin.getMenuManager(), plugin.getMailbox()))))
                .build());
        buttons.add(ActionButton.builder(GuiTheme.mm(GuiTheme.PRIMARY + "🏷 Special & Custom Tags"))
                .tooltip(GuiTheme.mm(GuiTheme.MUTED + "Unlock special tags or create your own custom tag!"))
                .width(150)
                .action(onClick((p, r) -> openTagsDialog(p)))
                .build());
        buttons.add(ActionButton.builder(GuiTheme.mm(GuiTheme.ACCENT + "✦ QoL Enchants"))
                .tooltip(GuiTheme.mm(GuiTheme.MUTED + "Apply Auto-Smelt, Telepathy, Timber, Replanter, XP Boost & Magnet!"))
                .width(150)
                .action(onClick((p, r) -> p.performCommand("enchants")))
                .build());
        buttons.add(ActionButton.builder(GuiTheme.mm(GuiTheme.PRIMARY + "🧭 Player Warps"))
                .tooltip(GuiTheme.mm(GuiTheme.MUTED + "Browse or create public Player Warps (/pwarp)!"))
                .width(150)
                .action(onClick((p, r) -> p.performCommand("pwarp")))
                .build());
        buttons.add(ActionButton.builder(GuiTheme.mm(GuiTheme.GOLD + "⚙ Spawner Shop"))
                .tooltip(GuiTheme.mm(GuiTheme.MUTED + "Buy stackable, Silk-Touch raidable mob spawners (/spawner)!"))
                .width(150)
                .action(onClick((p, r) -> openSpawnerShopDialog(p)))
                .build());
        buttons.add(ActionButton.builder(GuiTheme.mm(GuiTheme.UNSTABLE + "⚡ Kill Effects (Non-P2W)"))
                .tooltip(GuiTheme.mm(GuiTheme.MUTED + "Customize your Lightning/Firework Kill Effects & Kill Messages!"))
                .width(150)
                .action(onClick((p, r) -> openKillCosmeticsDialog(p)))
                .build());
        buttons.add(ActionButton.builder(GuiTheme.mm(GuiTheme.ACCENT + "🎨 Chat Colors"))
                .tooltip(GuiTheme.mm(GuiTheme.MUTED + "Choose solid hex or gradient chat colors!"))
                .width(150)
                .action(onClick((p, r) -> openChatColorsDialog(p)))
                .build());
        buttons.add(ActionButton.builder(GuiTheme.mm(GuiTheme.SUCCESS + "🧭 Wilderness RTP"))
                .tooltip(GuiTheme.mm(GuiTheme.MUTED + "Teleport safely into unclaimed wilderness."))
                .width(150)
                .action(onClick((p, r) -> plugin.getSpawn().randomTeleport(p)))
                .build());
        buttons.add(ActionButton.builder(GuiTheme.mm(GuiTheme.GOLD + "🏛 Custom Spawn"))
                .tooltip(GuiTheme.mm(GuiTheme.MUTED + "Warp back to the SafeZone spawn."))
                .width(150)
                .action(onClick((p, r) -> plugin.getSpawn().teleportToSpawn(p)))
                .build());
        buttons.add(ActionButton.builder(GuiTheme.mm(GuiTheme.GOLD + "⚙ Settings"))
                .tooltip(GuiTheme.mm(GuiTheme.MUTED + "Toggle Dialog/Inventory UI, Scoreboard, Sounds, PMs & TPA."))
                .width(150)
                .action(onClick((p, r) -> plugin.getMenuManager().openRoot(p, new SettingsMenu(plugin.getMenuManager(), plugin.getSettings()))))
                .build());
        buttons.add(ActionButton.builder(GuiTheme.mm(GuiTheme.MUTED + "▤ Switch to Chest UI"))
                .tooltip(GuiTheme.mm(GuiTheme.MUTED + "Open the classic Inventory GUI Hub instead."))
                .width(150)
                .action(onClick((p, r) -> {
                    plugin.getSettings().setUiMode(p.getUniqueId(), SettingsService.UiMode.INVENTORY);
                    plugin.getMenuManager().openRoot(p, new ServerHubMenu(plugin.getMenuManager(), plugin));
                }))
                .build());

        if (player.hasPermission("fractured.staff.menu")) {
            buttons.add(ActionButton.builder(GuiTheme.mm(GuiTheme.DANGER + "<bold>🛡 Staff Control Panel</bold>"))
                    .tooltip(GuiTheme.mm(GuiTheme.MUTED + "Live Diagnostics, Vanish, Freeze, Broadcast & Maintenance."))
                    .width(150)
                    .action(onClick((p, r) -> openStaffPanel(p)))
                    .build());
        }

        Dialog dialog = Dialog.create(b -> b.empty()
                .base(DialogBase.builder(GuiTheme.mm(GuiTheme.PRIMARY + "<bold>FracturedSMP Hub</bold>"))
                        .canCloseWithEscape(true)
                        .afterAction(DialogBase.DialogAfterAction.CLOSE)
                        .body(List.of(
                                DialogBody.plainMessage(GuiTheme.mm(
                                        GuiTheme.MUTED + "Balance: " + GuiTheme.GOLD + bal
                                        + GuiTheme.DARK + "  |  "
                                        + GuiTheme.MUTED + "Team: " + (team == null ? GuiTheme.DARK + "None" : GuiTheme.ACCENT + "[" + team + "]")
                                ))
                        ))
                        .build())
                .type(DialogType.multiAction(buttons)
                        .columns(2)
                        .exitAction(ActionButton.builder(GuiTheme.mm(GuiTheme.DANGER + "✕ Close")).width(150).build())
                        .build()));

        player.showDialog(dialog);
    }

    // -------------------------------------------------------------------------
    // 2. SERVER MARKET DIALOG (/market, /shop) — Matching the Screenshot!
    // -------------------------------------------------------------------------
    public void openMarketHome(Player player) {
        plugin.getSounds().play(player, SoundProfile.Cue.OPEN);
        EconomyService eco = plugin.getEconomy();
        String bal = MoneyUtil.format(eco.symbol(), eco.getBalance(player.getUniqueId()));
        double worldMult = plugin.getUnstable().getWorldEconomyMultiplier(player.getWorld().getName());

        List<ActionButton> buttons = new ArrayList<>();

        // Top row: Product Search + Sell All
        buttons.add(ActionButton.builder(GuiTheme.mm(GuiTheme.ACCENT + "🔍 Product Search"))
                .tooltip(GuiTheme.mm(GuiTheme.MUTED + "Search every shop category by item name."))
                .width(150)
                .action(onClick((p, r) -> openMarketSearch(p)))
                .build());
        buttons.add(ActionButton.builder(GuiTheme.mm(GuiTheme.GOLD + "💰 Sell All Inventory"))
                .tooltip(GuiTheme.mm(GuiTheme.MUTED + "Instantly sell all plain shop items in your inventory\n"
                        + GuiTheme.MUTED + "World Bonus: " + (worldMult > 1.0 ? GuiTheme.GOLD + String.format("%.2fx", worldMult) : "<white>1.00x")))
                .width(150)
                .action(onClick((p, r) -> {
                    sellAllInventory(p);
                    openMarketHome(p);
                }))
                .build());

        // Dynamic Shop Categories
        for (ShopCatalog.Category cat : plugin.getShopCatalog().getCategories()) {
            buttons.add(ActionButton.builder(GuiTheme.mm(cat.display()))
                    .tooltip(GuiTheme.mm(GuiTheme.MUTED + "Browse " + cat.items().size() + " dynamic-priced items in this category."))
                    .width(150)
                    .action(onClick((p, r) -> openCategoryItems(p, cat.id())))
                    .build());
        }

        // Economy Hubs: Auction House, Buy Orders, Drag-and-Drop SellBox, Black Market
        buttons.add(ActionButton.builder(GuiTheme.mm(GuiTheme.GOLD + "⚖ Auction House"))
                .tooltip(GuiTheme.mm(GuiTheme.MUTED + "Browse player auctions (Buy-Now & Live Bidding)."))
                .width(150)
                .action(onClick((p, r) -> plugin.getMenuManager().openRoot(p, new MarketHubMenu(
                        plugin.getMenuManager(), plugin.getShopCatalog(), plugin.getDynamicMarket(), eco,
                        plugin.getAuctions(), plugin.getOrders(), plugin.getMailbox(), plugin.getUnstable(), MarketHubMenu.Tab.AUCTIONS))))
                .build());
        buttons.add(ActionButton.builder(GuiTheme.mm(GuiTheme.ACCENT + "📜 Buy Orders"))
                .tooltip(GuiTheme.mm(GuiTheme.MUTED + "Fill escrow-backed player buy orders."))
                .width(150)
                .action(onClick((p, r) -> plugin.getMenuManager().openRoot(p, new MarketHubMenu(
                        plugin.getMenuManager(), plugin.getShopCatalog(), plugin.getDynamicMarket(), eco,
                        plugin.getAuctions(), plugin.getOrders(), plugin.getMailbox(), plugin.getUnstable(), MarketHubMenu.Tab.ORDERS))))
                .build());
        buttons.add(ActionButton.builder(GuiTheme.mm(GuiTheme.GOLD + "📦 Drag & Drop Sell Box"))
                .tooltip(GuiTheme.mm(GuiTheme.MUTED + "Choose exact items to sell in a 45-slot chest."))
                .width(150)
                .action(onClick((p, r) -> plugin.getMenuManager().openRoot(p, new SellBoxMenu(
                        plugin.getMenuManager(), plugin.getShopCatalog(), plugin.getDynamicMarket(),
                        eco, plugin.getMailbox(), plugin.getUnstable()))))
                .build());
        buttons.add(ActionButton.builder(GuiTheme.mm(GuiTheme.UNSTABLE + "☠ Unstable Black Market"))
                .tooltip(GuiTheme.mm(GuiTheme.MUTED + "High-tier contraband & raid weapons."))
                .width(150)
                .action(onClick((p, r) -> openBlackMarket(p)))
                .build());

        // Switch to classic Inventory UI
        buttons.add(ActionButton.builder(GuiTheme.mm(GuiTheme.MUTED + "▤ Inventory UI Mode"))
                .tooltip(GuiTheme.mm(GuiTheme.MUTED + "Switch your default shop experience to Chest Inventory UI."))
                .width(150)
                .action(onClick((p, r) -> {
                    plugin.getSettings().setUiMode(p.getUniqueId(), SettingsService.UiMode.INVENTORY);
                    plugin.getMenuManager().openRoot(p, new MarketHubMenu(
                            plugin.getMenuManager(), plugin.getShopCatalog(), plugin.getDynamicMarket(), eco,
                            plugin.getAuctions(), plugin.getOrders(), plugin.getMailbox(), plugin.getUnstable(), MarketHubMenu.Tab.SHOP));
                }))
                .build());

        Dialog dialog = Dialog.create(b -> b.empty()
                .base(DialogBase.builder(GuiTheme.mm(GuiTheme.PRIMARY + "<bold>Server Market</bold>"))
                        .canCloseWithEscape(true)
                        .afterAction(DialogBase.DialogAfterAction.CLOSE)
                        .body(List.of(
                                DialogBody.plainMessage(GuiTheme.mm(
                                        GuiTheme.MUTED + "Browse categories, search products, or sell instantly.\n"
                                        + GuiTheme.MUTED + "Balance: " + GuiTheme.GOLD + bal
                                ))
                        ))
                        .build())
                .type(DialogType.multiAction(buttons)
                        .columns(2)
                        .exitAction(ActionButton.builder(GuiTheme.mm(GuiTheme.DANGER + "✕ Close")).width(150).build())
                        .build()));

        player.showDialog(dialog);
    }

    public void openMarketSearch(Player player) {
        ActionButton searchBtn = ActionButton.builder(GuiTheme.mm(GuiTheme.SUCCESS + "🔍 Search Now"))
                .width(150)
                .action(onClick((p, resp) -> {
                    String q = resp.getText("query");
                    openSearchResults(p, q == null ? "" : q.trim());
                }))
                .build();
        ActionButton backBtn = ActionButton.builder(GuiTheme.mm(GuiTheme.GOLD + "◂ Back to Market"))
                .width(150)
                .action(onClick((p, r) -> openMarketHome(p)))
                .build();

        Dialog dialog = Dialog.create(b -> b.empty()
                .base(DialogBase.builder(GuiTheme.mm(GuiTheme.ACCENT + "<bold>Product Search</bold>"))
                        .canCloseWithEscape(true)
                        .afterAction(DialogBase.DialogAfterAction.CLOSE)
                        .body(List.of(DialogBody.plainMessage(GuiTheme.mm(GuiTheme.MUTED + "Enter an item name (e.g. obsidian, diamond, totem, beef):"))))
                        .inputs(List.of(
                                DialogInput.text("query", GuiTheme.mm(GuiTheme.ACCENT + "Search Term"))
                                        .width(240)
                                        .initial("")
                                        .maxLength(40)
                                        .build()
                        ))
                        .build())
                .type(DialogType.confirmation(searchBtn, backBtn)));

        player.showDialog(dialog);
    }

    public void openSearchResults(Player player, String query) {
        String q = query.toLowerCase(Locale.ROOT);
        List<ShopCatalog.ShopItem> matches = new ArrayList<>();
        for (ShopCatalog.Category cat : plugin.getShopCatalog().getCategories()) {
            for (ShopCatalog.ShopItem it : cat.items()) {
                if (q.isEmpty() || it.material().name().toLowerCase(Locale.ROOT).contains(q)
                        || prettify(it.material().name()).toLowerCase(Locale.ROOT).contains(q)) {
                    matches.add(it);
                }
            }
        }
        openItemListDialog(player, GuiTheme.ACCENT + "<bold>Search: </bold><white>" + (query.isEmpty() ? "All" : query), matches, null);
    }

    public void openCategoryItems(Player player, String categoryId) {
        ShopCatalog.Category cat = plugin.getShopCatalog().getCategory(categoryId);
        if (cat == null) {
            openMarketHome(player);
            return;
        }
        openItemListDialog(player, cat.display(), cat.items(), categoryId);
    }

    private void openItemListDialog(Player player, String titleMm, List<ShopCatalog.ShopItem> items, String backCategoryId) {
        DynamicMarketEngine dyn = plugin.getDynamicMarket();
        EconomyService eco = plugin.getEconomy();
        String sym = eco.symbol();

        List<ActionButton> buttons = new ArrayList<>();
        for (ShopCatalog.ShopItem item : items) {
            long buy = dyn.adjustedBuyPrice(item.key(), item.baseBuyCents());
            long sell = dyn.adjustedSellPrice(item.key(), item.baseSellCents());
            boolean vol = dyn.isVolatileDeal(item.key());
            String label = (vol ? GuiTheme.GOLD + "★ " : "<white>") + prettify(item.material().name())
                    + " " + GuiTheme.MUTED + "x" + item.amount();
            String tip = GuiTheme.MUTED + "Trend: " + dyn.trendTag(item.key()) + "\n"
                    + GuiTheme.MUTED + "Buy: " + GuiTheme.SUCCESS + MoneyUtil.format(sym, buy) + "\n"
                    + GuiTheme.MUTED + "Sell: " + GuiTheme.GOLD + MoneyUtil.format(sym, sell) + "\n"
                    + GuiTheme.ACCENT + "Click to open Buy / Sell slider";
            buttons.add(ActionButton.builder(GuiTheme.mm(label))
                    .tooltip(GuiTheme.mm(tip))
                    .width(155)
                    .action(onClick((p, r) -> openItemTradeDialog(p, item, backCategoryId)))
                    .build());
        }

        if (buttons.isEmpty()) {
            buttons.add(ActionButton.builder(GuiTheme.mm(GuiTheme.DANGER + "No matching items found"))
                    .width(200)
                    .action(onClick((p, r) -> openMarketSearch(p)))
                    .build());
        }

        Dialog dialog = Dialog.create(b -> b.empty()
                .base(DialogBase.builder(GuiTheme.mm(titleMm))
                        .canCloseWithEscape(true)
                        .afterAction(DialogBase.DialogAfterAction.CLOSE)
                        .body(List.of(DialogBody.plainMessage(GuiTheme.mm(
                                GuiTheme.MUTED + "Balance: " + GuiTheme.GOLD + MoneyUtil.format(sym, eco.getBalance(player.getUniqueId()))
                                + GuiTheme.DARK + "  |  " + GuiTheme.MUTED + "Hover any item to inspect prices."
                        ))))
                        .build())
                .type(DialogType.multiAction(buttons)
                        .columns(2)
                        .exitAction(ActionButton.builder(GuiTheme.mm(GuiTheme.GOLD + "◂ Back to Market"))
                                .width(160)
                                .action(onClick((p, r) -> openMarketHome(p)))
                                .build())
                        .build()));

        player.showDialog(dialog);
    }

    public void openItemTradeDialog(Player player, ShopCatalog.ShopItem item, String backCategoryId) {
        DynamicMarketEngine dyn = plugin.getDynamicMarket();
        EconomyService eco = plugin.getEconomy();
        String sym = eco.symbol();
        double worldMult = plugin.getUnstable().getWorldEconomyMultiplier(player.getWorld().getName());

        long buyBatch = dyn.adjustedBuyPrice(item.key(), item.baseBuyCents());
        long sellBatch = Math.round(dyn.adjustedSellPrice(item.key(), item.baseSellCents()) * worldMult);
        int ownedPlain = countPlainMaterial(player, item.material());
        int ownedBatches = ownedPlain / item.amount();
        long balance = eco.getBalance(player.getUniqueId());
        int maxAfford = buyBatch <= 0 ? 16 : (int) Math.min(32L, balance / buyBatch);
        int sliderMax = Math.max(2, Math.min(32, Math.max(maxAfford, Math.max(ownedBatches, 16))));

        ItemStack preview = new ItemStack(item.material(), Math.min(item.amount(), item.material().getMaxStackSize()));
        String desc = "<white><bold>" + prettify(item.material().name()) + "</bold> " + GuiTheme.MUTED + "(Batch of " + item.amount() + ")\n"
                + GuiTheme.MUTED + "Trend: " + dyn.trendTag(item.key()) + "\n"
                + GuiTheme.MUTED + "Buy 1 Batch: " + GuiTheme.SUCCESS + MoneyUtil.format(sym, buyBatch) + "\n"
                + GuiTheme.MUTED + "Sell 1 Batch: " + GuiTheme.GOLD + MoneyUtil.format(sym, sellBatch) + "\n"
                + GuiTheme.MUTED + "You Own: <white>" + ownedPlain + "x " + GuiTheme.DARK + "(" + ownedBatches + " batches)\n"
                + GuiTheme.MUTED + "Your Balance: " + GuiTheme.GOLD + MoneyUtil.format(sym, balance);

        List<ActionButton> actions = new ArrayList<>();
        actions.add(ActionButton.builder(GuiTheme.mm(GuiTheme.SUCCESS + "<bold>✔ Buy Batches</bold>"))
                .tooltip(GuiTheme.mm(GuiTheme.MUTED + "Purchases the number of batches selected on the slider."))
                .width(150)
                .action(onClick((p, resp) -> {
                    Float f = resp.getFloat("batches");
                    int qty = Math.clamp(f == null ? 1 : Math.round(f), 1, 64);
                    long cost = dyn.adjustedBuyPrice(item.key(), item.baseBuyCents()) * qty;
                    if (!eco.withdraw(p.getUniqueId(), cost, "shop:buy:" + item.key())) {
                        plugin.getSounds().play(p, SoundProfile.Cue.ERROR);
                        p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Insufficient funds! Need " + MoneyUtil.format(sym, cost)));
                    } else {
                        int totalItems = qty * item.amount();
                        int maxStack = item.material().getMaxStackSize();
                        while (totalItems > 0) {
                            int stackAmt = Math.min(totalItems, maxStack);
                            plugin.getMailbox().deliverOrMail(p, new ItemStack(item.material(), stackAmt), "Shop Purchase");
                            totalItems -= stackAmt;
                        }
                        dyn.recordBuy(item.key(), qty);
                        plugin.getSounds().play(p, SoundProfile.Cue.PURCHASE);
                        p.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "Bought <white>" + (qty * item.amount()) + "x " + prettify(item.material().name())
                                + GuiTheme.SUCCESS + " for " + GuiTheme.GOLD + MoneyUtil.format(sym, cost)));
                    }
                    openItemTradeDialog(p, item, backCategoryId);
                }))
                .build());

        actions.add(ActionButton.builder(GuiTheme.mm(GuiTheme.GOLD + "<bold>💰 Sell Batches</bold>"))
                .tooltip(GuiTheme.mm(GuiTheme.MUTED + "Sells the number of batches selected on the slider."))
                .width(150)
                .action(onClick((p, resp) -> {
                    Float f = resp.getFloat("batches");
                    int qty = Math.clamp(f == null ? 1 : Math.round(f), 1, 64);
                    int totalItems = qty * item.amount();
                    if (countPlainMaterial(p, item.material()) < totalItems) {
                        plugin.getSounds().play(p, SoundProfile.Cue.ERROR);
                        p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "You need at least " + totalItems + "x plain " + prettify(item.material().name()) + "."));
                    } else {
                        double wm = plugin.getUnstable().getWorldEconomyMultiplier(p.getWorld().getName());
                        long payout = Math.round(dyn.adjustedSellPrice(item.key(), item.baseSellCents()) * qty * wm);
                        removePlainMaterial(p, item.material(), totalItems);
                        eco.deposit(p.getUniqueId(), payout, "shop:sell:" + item.key());
                        dyn.recordSell(item.key(), qty);
                        plugin.getSounds().play(p, SoundProfile.Cue.PURCHASE);
                        p.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "Sold <white>" + totalItems + "x " + prettify(item.material().name())
                                + GuiTheme.SUCCESS + " for " + GuiTheme.GOLD + MoneyUtil.format(sym, payout)));
                    }
                    openItemTradeDialog(p, item, backCategoryId);
                }))
                .build());

        if (ownedPlain > 0 && item.baseSellCents() > 0) {
            double perItem = (double) sellBatch / item.amount();
            long allPayout = Math.max(1L, Math.round(perItem * ownedPlain));
            actions.add(ActionButton.builder(GuiTheme.mm(GuiTheme.ACCENT + "⚡ Sell All (" + ownedPlain + "x)"))
                    .tooltip(GuiTheme.mm(GuiTheme.MUTED + "Instant payout: " + GuiTheme.GOLD + MoneyUtil.format(sym, allPayout)))
                    .width(150)
                    .action(onClick((p, r) -> {
                        int nowOwned = countPlainMaterial(p, item.material());
                        if (nowOwned <= 0) {
                            plugin.getSounds().play(p, SoundProfile.Cue.ERROR);
                        } else {
                            double wm = plugin.getUnstable().getWorldEconomyMultiplier(p.getWorld().getName());
                            long bSell = dyn.adjustedSellPrice(item.key(), item.baseSellCents());
                            long pay = Math.max(1L, Math.round(((double) bSell / item.amount()) * nowOwned * wm));
                            removePlainMaterial(p, item.material(), nowOwned);
                            eco.deposit(p.getUniqueId(), pay, "shop:sellall:" + item.key());
                            dyn.recordSell(item.key(), Math.max(1, nowOwned / item.amount()));
                            plugin.getSounds().play(p, SoundProfile.Cue.PURCHASE);
                            p.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "Sold all <white>" + nowOwned + "x " + prettify(item.material().name())
                                    + GuiTheme.SUCCESS + " for " + GuiTheme.GOLD + MoneyUtil.format(sym, pay)));
                        }
                        openItemTradeDialog(p, item, backCategoryId);
                    }))
                    .build());
        }

        Dialog dialog = Dialog.create(b -> b.empty()
                .base(DialogBase.builder(GuiTheme.mm(GuiTheme.PRIMARY + "<bold>" + prettify(item.material().name()) + "</bold>"))
                        .canCloseWithEscape(true)
                        .afterAction(DialogBase.DialogAfterAction.CLOSE)
                        .body(List.of(
                                DialogBody.item(preview, DialogBody.plainMessage(GuiTheme.mm(desc), 280), true, true, 16, 16)
                        ))
                        .inputs(List.of(
                                DialogInput.numberRange("batches", GuiTheme.mm(GuiTheme.ACCENT + "Batch Count (x" + item.amount() + " each)"), 1.0f, (float) sliderMax)
                                        .initial(1.0f)
                                        .step(1.0f)
                                        .width(240)
                                        .build()
                        ))
                        .build())
                .type(DialogType.multiAction(actions)
                        .columns(2)
                        .exitAction(ActionButton.builder(GuiTheme.mm(GuiTheme.GOLD + "◂ Back"))
                                .width(150)
                                .action(onClick((p, r) -> {
                                    if (backCategoryId != null) openCategoryItems(p, backCategoryId);
                                    else openMarketHome(p);
                                }))
                                .build())
                        .build()));

        player.showDialog(dialog);
    }

    // -------------------------------------------------------------------------
    // 3. UNSTABLE BLACK MARKET DIALOG (/blackmarket)
    // -------------------------------------------------------------------------
    public void openBlackMarket(Player player) {
        plugin.getSounds().play(player, SoundProfile.Cue.OPEN);
        UnstableModule unstable = plugin.getUnstable();
        EconomyService eco = plugin.getEconomy();
        String sym = eco.symbol();

        List<ActionButton> buttons = new ArrayList<>();
        for (UnstableModule.BlackMarketOffer offer : unstable.getOffers()) {
            long cdRem = unstable.getCooldownRemainingSeconds(player.getUniqueId(), offer.id());
            StringBuilder tip = new StringBuilder();
            for (String line : offer.lore()) tip.append(line).append("\n");
            tip.append(GuiTheme.MUTED).append("Price: ").append(GuiTheme.GOLD).append(MoneyUtil.format(sym, offer.priceCents())).append("\n");
            tip.append(GuiTheme.MUTED).append("Status: ").append(cdRem > 0 ? GuiTheme.DANGER + "Cooldown " + cdRem + "s" : GuiTheme.SUCCESS + "Ready to purchase");

            buttons.add(ActionButton.builder(GuiTheme.mm(offer.name() + " " + GuiTheme.GOLD + "(" + MoneyUtil.formatCompact(sym, offer.priceCents()) + ")"))
                    .tooltip(GuiTheme.mm(tip.toString()))
                    .width(160)
                    .action(onClick((p, r) -> {
                        String err = unstable.purchaseOffer(p, offer);
                        if (err == null) {
                            plugin.getSounds().play(p, SoundProfile.Cue.PURCHASE);
                            p.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "Black Market purchase completed!"));
                        } else {
                            plugin.getSounds().play(p, SoundProfile.Cue.ERROR);
                            p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
                        }
                        openBlackMarket(p);
                    }))
                    .build());
        }

        buttons.add(ActionButton.builder(GuiTheme.mm(GuiTheme.MUTED + "▤ Open Chest UI"))
                .width(160)
                .action(onClick((p, r) -> plugin.getMenuManager().openRoot(p, new BlackMarketMenu(plugin.getMenuManager(), unstable, eco))))
                .build());

        boolean hooked = unstable.isUnstableCoreDetected();
        Dialog dialog = Dialog.create(b -> b.empty()
                .base(DialogBase.builder(GuiTheme.mm(GuiTheme.UNSTABLE + "<bold>Unstable Black Market</bold>"))
                        .canCloseWithEscape(true)
                        .afterAction(DialogBase.DialogAfterAction.CLOSE)
                        .body(List.of(DialogBody.plainMessage(GuiTheme.mm(
                                GuiTheme.MUTED + "Bridge: " + (hooked ? GuiTheme.SUCCESS + "UnstableCore Hooked" : GuiTheme.GOLD + "Native Playable Mode")
                                + GuiTheme.DARK + "  |  " + GuiTheme.MUTED + "Balance: " + GuiTheme.GOLD + MoneyUtil.format(sym, eco.getBalance(player.getUniqueId()))
                                + "\n" + GuiTheme.MUTED + "MSPT Guardrail: <white>" + String.format("%.1fms", plugin.getGuardrail().getMspt()) + " (" + plugin.getGuardrail().getState() + ")"
                        ))))
                        .build())
                .type(DialogType.multiAction(buttons)
                        .columns(2)
                        .exitAction(ActionButton.builder(GuiTheme.mm(GuiTheme.DANGER + "✕ Close")).width(150).build())
                        .build()));

        player.showDialog(dialog);
    }

    // -------------------------------------------------------------------------
    // 4. STAFF CONTROL PANEL DIALOG (/staffmenu) + FREEZE + BROADCAST DIALOGS
    // -------------------------------------------------------------------------
    public void openStaffPanel(Player staff) {
        plugin.getSounds().play(staff, SoundProfile.Cue.OPEN);
        boolean vanished = plugin.getVanishService().isVanished(staff.getUniqueId());
        boolean maint = plugin.isMaintenanceMode();
        double tps = plugin.getGuardrail().getTps();
        double mspt = plugin.getGuardrail().getMspt();

        List<ActionButton> buttons = new ArrayList<>();

        buttons.add(ActionButton.builder(GuiTheme.mm((vanished ? GuiTheme.SUCCESS : GuiTheme.GOLD) + "👻 Vanish: " + (vanished ? "ON" : "OFF")))
                .tooltip(GuiTheme.mm(GuiTheme.MUTED + "Hides you from players, mobs, item pickups & player counts."))
                .width(150)
                .action(onClick((p, r) -> {
                    if (!p.hasPermission("fractured.staff.vanish")) { plugin.getSounds().play(p, SoundProfile.Cue.ERROR); return; }
                    boolean now = plugin.getVanishService().toggle(p);
                    plugin.getAudit().log(p.getName(), "VANISH", "Vanish -> " + now);
                    p.sendMessage(GuiTheme.mm(GuiTheme.GOLD + "Vanish is now " + (now ? GuiTheme.SUCCESS + "ENABLED" : GuiTheme.DANGER + "DISABLED")));
                    openStaffPanel(p);
                }))
                .build());

        buttons.add(ActionButton.builder(GuiTheme.mm(GuiTheme.ACCENT + "❄ Freeze a Player"))
                .tooltip(GuiTheme.mm(GuiTheme.MUTED + "Pick any online player to freeze or unfreeze."))
                .width(150)
                .action(onClick((p, r) -> {
                    if (!p.hasPermission("fractured.staff.freeze")) { plugin.getSounds().play(p, SoundProfile.Cue.ERROR); return; }
                    openFreezeDialog(p);
                }))
                .build());

        buttons.add(ActionButton.builder(GuiTheme.mm(GuiTheme.SUCCESS + "⛏ Gamemode: " + staff.getGameMode().name()))
                .tooltip(GuiTheme.mm(GuiTheme.MUTED + "Cycle Survival -> Creative -> Spectator."))
                .width(150)
                .action(onClick((p, r) -> {
                    if (!p.hasPermission("fractured.staff.gamemode")) { plugin.getSounds().play(p, SoundProfile.Cue.ERROR); return; }
                    GameMode next = switch (p.getGameMode()) {
                        case SURVIVAL -> GameMode.CREATIVE;
                        case CREATIVE -> GameMode.SPECTATOR;
                        default -> GameMode.SURVIVAL;
                    };
                    p.setGameMode(next);
                    plugin.getSounds().play(p, SoundProfile.Cue.CLICK);
                    openStaffPanel(p);
                }))
                .build());

        buttons.add(ActionButton.builder(GuiTheme.mm((maint ? GuiTheme.DANGER : GuiTheme.SUCCESS) + "🚧 Maintenance: " + (maint ? "ON" : "OFF")))
                .tooltip(GuiTheme.mm(GuiTheme.MUTED + "Restrict server logins to staff only."))
                .width(150)
                .action(onClick((p, r) -> {
                    if (!p.hasPermission("fractured.staff.maintenance")) { plugin.getSounds().play(p, SoundProfile.Cue.ERROR); return; }
                    boolean now = plugin.toggleMaintenance();
                    plugin.getAudit().log(p.getName(), "MAINTENANCE", "Maintenance -> " + now);
                    Bukkit.broadcast(GuiTheme.mm(GuiTheme.PRIMARY + "[FracturedSMP] " + GuiTheme.MUTED + "Maintenance mode is now " + (now ? GuiTheme.DANGER + "ON" : GuiTheme.SUCCESS + "OFF")));
                    openStaffPanel(p);
                }))
                .build());

        buttons.add(ActionButton.builder(GuiTheme.mm(GuiTheme.GOLD + "📢 BossBar Broadcast"))
                .tooltip(GuiTheme.mm(GuiTheme.MUTED + "Type a server-wide chat + animated BossBar alert."))
                .width(150)
                .action(onClick((p, r) -> {
                    if (!p.hasPermission("fractured.staff.broadcast")) { plugin.getSounds().play(p, SoundProfile.Cue.ERROR); return; }
                    openBroadcastDialog(p);
                }))
                .build());

        buttons.add(ActionButton.builder(GuiTheme.mm(GuiTheme.DANGER + "📄 Export Lag Report"))
                .tooltip(GuiTheme.mm(GuiTheme.MUTED + "Writes full TPS/MSPT/Chunk/Entity snapshot to disk."))
                .width(150)
                .action(onClick((p, r) -> {
                    if (!p.hasPermission("fractured.staff.lagreport")) { plugin.getSounds().play(p, SoundProfile.Cue.ERROR); return; }
                    String path = plugin.getGuardrail().writeLagReportToDisk(plugin.getDatabase(), plugin.getModules().countEnabled(), plugin.getModules().getAll().size());
                    plugin.getSounds().play(p, SoundProfile.Cue.SUCCESS);
                    p.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "Saved lag report to <white>" + path));
                    openStaffPanel(p);
                }))
                .build());

        buttons.add(ActionButton.builder(GuiTheme.mm(GuiTheme.SUCCESS + "⟳ Reload All Configs"))
                .tooltip(GuiTheme.mm(GuiTheme.MUTED + "Reloads config, shop, roles, kits, sounds & unstable."))
                .width(150)
                .action(onClick((p, r) -> {
                    plugin.reloadAllConfigs();
                    plugin.getAudit().log(p.getName(), "RELOAD", "Reloaded all v5.0 configs");
                    plugin.getSounds().play(p, SoundProfile.Cue.SUCCESS);
                    p.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "Reloaded all FracturedSMP v5.0 configs!"));
                    openStaffPanel(p);
                }))
                .build());

        buttons.add(ActionButton.builder(GuiTheme.mm(GuiTheme.MUTED + "▤ Open Chest Staff GUI"))
                .tooltip(GuiTheme.mm(GuiTheme.MUTED + "Open the live-ticking Inventory Staff Control Panel."))
                .width(150)
                .action(onClick((p, r) -> plugin.getMenuManager().openRoot(p, new StaffMenu(plugin.getMenuManager(), plugin, plugin.getGuardrail()))))
                .build());

        Dialog dialog = Dialog.create(b -> b.empty()
                .base(DialogBase.builder(GuiTheme.mm(GuiTheme.DANGER + "<bold>Staff Control Panel</bold>"))
                        .canCloseWithEscape(true)
                        .afterAction(DialogBase.DialogAfterAction.CLOSE)
                        .body(List.of(DialogBody.plainMessage(GuiTheme.mm(
                                GuiTheme.MUTED + "TPS: " + GuiTheme.SUCCESS + String.format("%.2f", tps)
                                + GuiTheme.DARK + " | " + GuiTheme.MUTED + "MSPT: " + GuiTheme.GOLD + String.format("%.2fms", mspt)
                                + GuiTheme.DARK + " | " + GuiTheme.MUTED + "RAM: <white>" + plugin.getGuardrail().usedMemoryMb() + "/" + plugin.getGuardrail().maxMemoryMb() + "MB\n"
                                + GuiTheme.MUTED + "Online: <white>" + Bukkit.getOnlinePlayers().size()
                                + GuiTheme.DARK + " | " + GuiTheme.MUTED + "Chunks: <white>" + plugin.getGuardrail().totalLoadedChunks()
                                + GuiTheme.DARK + " | " + GuiTheme.MUTED + "Entities: <white>" + plugin.getGuardrail().totalEntities()
                        ))))
                        .build())
                .type(DialogType.multiAction(buttons)
                        .columns(2)
                        .exitAction(ActionButton.builder(GuiTheme.mm(GuiTheme.DANGER + "✕ Close")).width(150).build())
                        .build()));

        staff.showDialog(dialog);
    }

    public void openFreezeDialog(Player staff) {
        List<ActionButton> buttons = new ArrayList<>();
        for (Player target : Bukkit.getOnlinePlayers()) {
            boolean frozen = plugin.getFreezeService().isFrozen(target.getUniqueId());
            buttons.add(ActionButton.builder(GuiTheme.mm((frozen ? GuiTheme.DANGER + "❄ [FROZEN] " : "<white>") + target.getName()))
                    .tooltip(GuiTheme.mm(GuiTheme.MUTED + "Ping: <white>" + target.getPing() + "ms\n" + GuiTheme.GOLD + "Click to toggle freeze"))
                    .width(150)
                    .action(onClick((p, r) -> {
                        if (target.equals(p)) {
                            plugin.getSounds().play(p, SoundProfile.Cue.ERROR);
                            p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "You cannot freeze yourself."));
                        } else if (target.isOnline()) {
                            boolean now = plugin.getFreezeService().toggle(target);
                            plugin.getAudit().log(p.getName(), "FREEZE", (now ? "Froze " : "Unfroze ") + target.getName());
                            p.sendMessage(GuiTheme.mm(GuiTheme.GOLD + target.getName() + " is now " + (now ? GuiTheme.DANGER + "FROZEN" : GuiTheme.SUCCESS + "UNFROZEN")));
                        }
                        openFreezeDialog(p);
                    }))
                    .build());
        }

        Dialog dialog = Dialog.create(b -> b.empty()
                .base(DialogBase.builder(GuiTheme.mm(GuiTheme.ACCENT + "<bold>Freeze Online Players</bold>"))
                        .canCloseWithEscape(true)
                        .afterAction(DialogBase.DialogAfterAction.CLOSE)
                        .build())
                .type(DialogType.multiAction(buttons)
                        .columns(2)
                        .exitAction(ActionButton.builder(GuiTheme.mm(GuiTheme.GOLD + "◂ Back to Staff Panel"))
                                .width(160)
                                .action(onClick((p, r) -> openStaffPanel(p)))
                                .build())
                        .build()));

        staff.showDialog(dialog);
    }

    public void openBroadcastDialog(Player staff) {
        ActionButton send = ActionButton.builder(GuiTheme.mm(GuiTheme.SUCCESS + "📢 Send Broadcast"))
                .width(150)
                .action(onClick((p, resp) -> {
                    String msg = resp.getText("msg");
                    if (msg != null && !msg.isBlank()) {
                        Bukkit.broadcast(GuiTheme.mm(GuiTheme.PRIMARY + "<bold>Broadcast</bold> <#475569>» <white>" + msg.trim()));
                        plugin.getAnnouncer().broadcastTimed(GuiTheme.PRIMARY + "<bold>FRACTURED SMP: </bold><white>" + msg.trim(), BossBar.Color.PURPLE, 12);
                        plugin.getAudit().log(p.getName(), "BROADCAST", msg.trim());
                    }
                    openStaffPanel(p);
                }))
                .build();
        ActionButton cancel = ActionButton.builder(GuiTheme.mm(GuiTheme.GOLD + "◂ Back"))
                .width(150)
                .action(onClick((p, r) -> openStaffPanel(p)))
                .build();

        Dialog dialog = Dialog.create(b -> b.empty()
                .base(DialogBase.builder(GuiTheme.mm(GuiTheme.GOLD + "<bold>Server Broadcast</bold>"))
                        .canCloseWithEscape(true)
                        .afterAction(DialogBase.DialogAfterAction.CLOSE)
                        .inputs(List.of(
                                DialogInput.text("msg", GuiTheme.mm(GuiTheme.ACCENT + "Announcement Message"))
                                        .width(260)
                                        .initial("")
                                        .maxLength(160)
                                        .build()
                        ))
                        .build())
                .type(DialogType.confirmation(send, cancel)));

        staff.showDialog(dialog);
    }


    // -------------------------------------------------------------------------
    // 5. SPECIAL TAGS, CUSTOM TAG INPUT & CHAT COLORS DIALOGS (/tag, /chatcolor)
    // -------------------------------------------------------------------------
    public void openTagsDialog(Player player) {
        plugin.getSounds().play(player, SoundProfile.Cue.OPEN);
        CosmeticsService cs = plugin.getCosmetics();
        CosmeticsService.PlayerCosmetics pc = cs.get(player.getUniqueId());
        String sym = plugin.getEconomy().symbol();

        List<ActionButton> buttons = new ArrayList<>();
        buttons.add(ActionButton.builder(GuiTheme.mm(GuiTheme.PRIMARY + "<bold>✏ Create Custom Tag</bold>"))
                .tooltip(GuiTheme.mm(GuiTheme.MUTED + "Free for Apex+ or " + GuiTheme.GOLD + MoneyUtil.format(sym, cs.getCustomTagCost())))
                .width(155)
                .action(onClick((p, r) -> openCustomTagInputDialog(p)))
                .build());
        buttons.add(ActionButton.builder(GuiTheme.mm(GuiTheme.ACCENT + "🎨 Switch to Chat Colors"))
                .tooltip(GuiTheme.mm(GuiTheme.MUTED + "Customize your chat color or gradient."))
                .width(155)
                .action(onClick((p, r) -> openChatColorsDialog(p)))
                .build());

        for (CosmeticsService.SpecialTag tag : cs.getSpecialTags()) {
            boolean unlocked = cs.hasUnlocked(player, tag);
            boolean active = tag.id().equalsIgnoreCase(pc.activeTagId());
            String status = active ? GuiTheme.SUCCESS + "● EQUIPPED"
                    : (unlocked ? GuiTheme.ACCENT + "✔ Unlocked (Click to equip)"
                    : (tag.priceCents() > 0 ? GuiTheme.GOLD + "Unlock: " + MoneyUtil.format(sym, tag.priceCents())
                    : GuiTheme.DANGER + "🔒 Special Permission"));
            buttons.add(ActionButton.builder(GuiTheme.mm(tag.display() + (active ? " <#4ade80>✔" : "")))
                    .tooltip(GuiTheme.mm(GuiTheme.MUTED + tag.description() + "\n" + status))
                    .width(155)
                    .action(onClick((p, r) -> {
                        String err = cs.equipOrBuySpecialTag(p, tag.id());
                        if (err == null) {
                            plugin.getRoles().applyPlayer(p);
                            plugin.getSounds().play(p, SoundProfile.Cue.PURCHASE);
                            p.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "Equipped tag " + tag.display() + GuiTheme.SUCCESS + "!"));
                        } else {
                            plugin.getSounds().play(p, SoundProfile.Cue.ERROR);
                            p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
                        }
                        openTagsDialog(p);
                    }))
                    .build());
        }

        buttons.add(ActionButton.builder(GuiTheme.mm(GuiTheme.DANGER + "✕ Clear Active Tag"))
                .width(155)
                .action(onClick((p, r) -> {
                    cs.clearActiveTag(p.getUniqueId());
                    plugin.getRoles().applyPlayer(p);
                    plugin.getSounds().play(p, SoundProfile.Cue.CLICK);
                    p.sendMessage(GuiTheme.mm(GuiTheme.GOLD + "Cleared your active tag."));
                    openTagsDialog(p);
                }))
                .build());
        buttons.add(ActionButton.builder(GuiTheme.mm(GuiTheme.MUTED + "▤ Open Chest UI"))
                .width(155)
                .action(onClick((p, r) -> plugin.getMenuManager().openRoot(p, new CosmeticsMenu(plugin.getMenuManager(), plugin, CosmeticsMenu.Mode.TAGS))))
                .build());

        String current = cs.getFormattedActiveTag(player.getUniqueId());
        Dialog dialog = Dialog.create(b -> b.empty()
                .base(DialogBase.builder(GuiTheme.mm(GuiTheme.PRIMARY + "<bold>Special & Custom Tags</bold>"))
                        .canCloseWithEscape(true)
                        .afterAction(DialogBase.DialogAfterAction.CLOSE)
                        .body(List.of(DialogBody.plainMessage(GuiTheme.mm(
                                GuiTheme.MUTED + "Active Tag: " + (current.isBlank() ? GuiTheme.DARK + "None" : current)
                                + GuiTheme.DARK + "  |  " + GuiTheme.MUTED + "Balance: " + GuiTheme.GOLD + MoneyUtil.format(sym, plugin.getEconomy().getBalance(player.getUniqueId()))
                        ))))
                        .build())
                .type(DialogType.multiAction(buttons)
                        .columns(2)
                        .exitAction(ActionButton.builder(GuiTheme.mm(GuiTheme.DANGER + "✕ Close")).width(150).build())
                        .build()));
        player.showDialog(dialog);
    }

    public void openCustomTagInputDialog(Player player) {
        CosmeticsService cs = plugin.getCosmetics();
        ActionButton apply = ActionButton.builder(GuiTheme.mm(GuiTheme.SUCCESS + "✔ Apply Custom Tag"))
                .width(150)
                .action(onClick((p, resp) -> {
                    String raw = resp.getText("custom_tag");
                    String err = cs.setCustomTag(p, raw, false);
                    if (err == null) {
                        plugin.getRoles().applyPlayer(p);
                        plugin.getSounds().play(p, SoundProfile.Cue.PURCHASE);
                        p.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "Custom tag equipped: " + cs.getFormattedActiveTag(p.getUniqueId())));
                    } else {
                        plugin.getSounds().play(p, SoundProfile.Cue.ERROR);
                        p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
                    }
                    openTagsDialog(p);
                }))
                .build();
        ActionButton back = ActionButton.builder(GuiTheme.mm(GuiTheme.GOLD + "◂ Back"))
                .width(150)
                .action(onClick((p, r) -> openTagsDialog(p)))
                .build();

        Dialog dialog = Dialog.create(b -> b.empty()
                .base(DialogBase.builder(GuiTheme.mm(GuiTheme.PRIMARY + "<bold>Create Custom Tag</bold>"))
                        .canCloseWithEscape(true)
                        .afterAction(DialogBase.DialogAfterAction.CLOSE)
                        .body(List.of(DialogBody.plainMessage(GuiTheme.mm(
                                GuiTheme.MUTED + "Supports MiniMessage hex & gradients!\n"
                                + GuiTheme.MUTED + "Example: <white><#fbbf24>Shadow</#fbbf24></white> or <white><gradient:#3fe0d0:#7c5cff>Apex</gradient></white>"
                        ))))
                        .inputs(List.of(
                                DialogInput.text("custom_tag", GuiTheme.mm(GuiTheme.ACCENT + "Your Custom Tag"))
                                        .width(260)
                                        .initial("")
                                        .maxLength(80)
                                        .build()
                        ))
                        .build())
                .type(DialogType.confirmation(apply, back)));
        player.showDialog(dialog);
    }

    public void openChatColorsDialog(Player player) {
        plugin.getSounds().play(player, SoundProfile.Cue.OPEN);
        CosmeticsService cs = plugin.getCosmetics();
        CosmeticsService.PlayerCosmetics pc = cs.get(player.getUniqueId());

        List<ActionButton> buttons = new ArrayList<>();
        for (CosmeticsService.ChatColorDef cc : cs.getChatColors()) {
            boolean allowed = cs.canUseChatColor(player, cc);
            boolean active = cc.id().equalsIgnoreCase(pc.chatColorId());
            String preview = (cc.miniMessageTag().isBlank() ? "<white>" : cc.miniMessageTag()) + "Hello FracturedSMP!";
            buttons.add(ActionButton.builder(GuiTheme.mm(cc.name() + (active ? " <#4ade80>✔" : (allowed ? "" : " <#f87171>🔒"))))
                    .tooltip(GuiTheme.mm(GuiTheme.MUTED + "Preview: " + preview + "\n"
                            + (allowed ? GuiTheme.SUCCESS + "Click to equip" : GuiTheme.DANGER + "Requires Apex+ rank")))
                    .width(155)
                    .action(onClick((p, r) -> {
                        String err = cs.setChatColor(p, cc.id());
                        if (err == null) {
                            plugin.getSounds().play(p, SoundProfile.Cue.SUCCESS);
                            p.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "Chat color set to " + cc.name() + GuiTheme.SUCCESS + "!"));
                        } else {
                            plugin.getSounds().play(p, SoundProfile.Cue.ERROR);
                            p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
                        }
                        openChatColorsDialog(p);
                    }))
                    .build());
        }

        buttons.add(ActionButton.builder(GuiTheme.mm(GuiTheme.PRIMARY + "🏷 Open Tags"))
                .width(155)
                .action(onClick((p, r) -> openTagsDialog(p)))
                .build());
        buttons.add(ActionButton.builder(GuiTheme.mm(GuiTheme.MUTED + "▤ Open Chest UI"))
                .width(155)
                .action(onClick((p, r) -> plugin.getMenuManager().openRoot(p, new CosmeticsMenu(plugin.getMenuManager(), plugin, CosmeticsMenu.Mode.CHAT_COLORS))))
                .build());

        Dialog dialog = Dialog.create(b -> b.empty()
                .base(DialogBase.builder(GuiTheme.mm(GuiTheme.ACCENT + "<bold>Chat Colors & Gradients</bold>"))
                        .canCloseWithEscape(true)
                        .afterAction(DialogBase.DialogAfterAction.CLOSE)
                        .body(List.of(DialogBody.plainMessage(GuiTheme.mm(GuiTheme.MUTED + "Pick how your messages appear in global chat. Hover to preview!"))))
                        .build())
                .type(DialogType.multiAction(buttons)
                        .columns(2)
                        .exitAction(ActionButton.builder(GuiTheme.mm(GuiTheme.DANGER + "✕ Close")).width(150).build())
                        .build()));
        player.showDialog(dialog);
    }


    // -------------------------------------------------------------------------
    // 6. DIMENSION ARMIES DIALOG (/faction) & DONATION GOAL DIALOG (/donate)
    // -------------------------------------------------------------------------
    public void openFactionsDialog(Player player) {
        plugin.getSounds().play(player, SoundProfile.Cue.OPEN);
        FactionService fs = plugin.getFactions();
        FactionService.FactionDef current = fs.getPlayerFaction(player.getUniqueId());
        WarEventService.ActiveWar war = plugin.getWarEvents().getActiveWar();

        List<ActionButton> buttons = new ArrayList<>();
        for (FactionService.FactionDef def : fs.getFactions()) {
            FactionService.FactionStats st = fs.getStats(def.id());
            boolean isMine = current != null && current.id().equals(def.id());
            int members = fs.countMembers(def.id());
            int online = fs.getOnlineMembers(def.id()).size();
            String tip = def.description() + "\n"
                    + GuiTheme.MUTED + "Leader: " + def.leaderTitle() + " (<white>" + def.leaderIgn() + GuiTheme.MUTED + ")\n"
                    + GuiTheme.MUTED + "Dimension: <white>" + def.dimensionName() + "\n"
                    + GuiTheme.MUTED + "Army Size: <white>" + members + " (" + online + " online)\n"
                    + GuiTheme.MUTED + "War Record: " + GuiTheme.GOLD + st.warWins() + " Wins" + GuiTheme.DARK + " | " + GuiTheme.DANGER + st.warKills() + " Kills\n"
                    + (isMine ? GuiTheme.SUCCESS + "● Your Current Army" : GuiTheme.ACCENT + "Click to pledge allegiance!");
            buttons.add(ActionButton.builder(GuiTheme.mm(def.tag() + " <white>(" + def.dimensionName() + ")" + (isMine ? " <#4ade80>✔" : "")))
                    .tooltip(GuiTheme.mm(tip))
                    .width(165)
                    .action(onClick((p, r) -> {
                        String err = fs.joinFaction(p, def.id());
                        if (err == null) {
                            plugin.getRoles().applyPlayer(p);
                            plugin.getSounds().play(p, SoundProfile.Cue.PURCHASE);
                        } else {
                            plugin.getSounds().play(p, SoundProfile.Cue.ERROR);
                            p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
                        }
                        openFactionsDialog(p);
                    }))
                    .build());
        }

        if (current != null) {
            buttons.add(ActionButton.builder(GuiTheme.mm(GuiTheme.ACCENT + "🚩 Teleport to Army Rally"))
                    .tooltip(GuiTheme.mm(GuiTheme.MUTED + "Deploy directly to your army's rally point."))
                    .width(165)
                    .action(onClick((p, r) -> {
                        org.bukkit.Location rally = fs.getRally(current.id());
                        if (rally == null) {
                            plugin.getSounds().play(p, SoundProfile.Cue.ERROR);
                            p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Your leader hasn't set an Army Rally Point yet (/faction setrally)."));
                        } else {
                            plugin.getTeleports().teleport(p, rally, current.display() + " Rally");
                        }
                    }))
                    .build());
            buttons.add(ActionButton.builder(GuiTheme.mm(GuiTheme.DANGER + "✕ Leave Army"))
                    .width(165)
                    .action(onClick((p, r) -> {
                        String err = fs.leaveFaction(p);
                        if (err == null) {
                            plugin.getRoles().applyPlayer(p);
                            p.sendMessage(GuiTheme.mm(GuiTheme.GOLD + "You left " + current.display() + "."));
                        }
                        openFactionsDialog(p);
                    }))
                    .build());
        }

        String warHeader = war == null
                ? GuiTheme.MUTED + "No active Dimension War right now. Recruit & prepare!"
                : GuiTheme.UNSTABLE + "<bold>⚔ LIVE WAR: " + war.title + "</bold> (ATK " + war.attackerScore + " vs DEF " + war.defenderScore + ")";

        Dialog dialog = Dialog.create(b -> b.empty()
                .base(DialogBase.builder(GuiTheme.mm(GuiTheme.UNSTABLE + "<bold>Dimension Armies</bold>"))
                        .canCloseWithEscape(true)
                        .afterAction(DialogBase.DialogAfterAction.CLOSE)
                        .body(List.of(DialogBody.plainMessage(GuiTheme.mm(
                                GuiTheme.MUTED + "Your Army: " + (current == null ? GuiTheme.DARK + "Unaligned" : current.tag() + " <white>(" + current.dimensionName() + ")")
                                + "\n" + warHeader
                        ))))
                        .build())
                .type(DialogType.multiAction(buttons)
                        .columns(2)
                        .exitAction(ActionButton.builder(GuiTheme.mm(GuiTheme.DANGER + "✕ Close")).width(150).build())
                        .build()));
        player.showDialog(dialog);
    }

    public void openDonateDialog(Player player) {
        plugin.getSounds().play(player, SoundProfile.Cue.OPEN);
        DonationGoalService d = plugin.getDonations();
        String cur = d.getCurrency();
        String progressLine = String.format(Locale.US, "%s%.2f / %s%.2f  %s", cur, d.getRaised(), cur, d.getTarget(), d.buildProgressBar());

        StringBuilder body = new StringBuilder();
        body.append(GuiTheme.GOLD).append("<bold>").append(d.getTitle()).append("</bold>\n");
        body.append(progressLine).append("\n\n");
        body.append(GuiTheme.MUTED).append(d.getMessage()).append("\n\n");
        body.append(GuiTheme.ACCENT).append("<bold>Fair & EULA-Safe Supporter Perks:</bold>\n");
        for (String perk : d.getPerks()) body.append(" ").append(perk).append("\n");

        List<DonationGoalService.SupporterEntry> top = d.getTopSupporters(5);
        if (!top.isEmpty()) {
            body.append("\n").append(GuiTheme.GOLD).append("<bold>Top Supporters:</bold>\n");
            for (DonationGoalService.SupporterEntry s : top) {
                body.append(GuiTheme.MUTED).append(" - <white>").append(s.name())
                    .append(GuiTheme.DARK).append(" · ").append(GuiTheme.SUCCESS)
                    .append(String.format(Locale.US, "%s%.2f", cur, s.totalAmount())).append("\n");
            }
        }

        ActionButton linkBtn = ActionButton.builder(GuiTheme.mm(GuiTheme.SUCCESS + "❤ Get Support Link in Chat"))
                .width(180)
                .action(onClick((p, r) -> {
                    p.sendMessage(GuiTheme.mm(
                            GuiTheme.GOLD + "<bold>❤ Support FracturedSMP:</bold> "
                            + "<#38bdf8><click:open_url:'" + d.getStoreUrl() + "'><underlined>" + d.getStoreUrl() + "</underlined></click></#38bdf8>"
                    ));
                }))
                .build();
        ActionButton closeBtn = ActionButton.builder(GuiTheme.mm(GuiTheme.DANGER + "✕ Close")).width(140).build();

        Dialog dialog = Dialog.create(b -> b.empty()
                .base(DialogBase.builder(GuiTheme.mm(GuiTheme.GOLD + "<bold>❤ Server Upgrade Goal</bold>"))
                        .canCloseWithEscape(true)
                        .afterAction(DialogBase.DialogAfterAction.CLOSE)
                        .body(List.of(DialogBody.plainMessage(GuiTheme.mm(body.toString().trim()), 310)))
                        .build())
                .type(DialogType.confirmation(linkBtn, closeBtn)));
        player.showDialog(dialog);
    }


    // -------------------------------------------------------------------------
    // 7. SPAWNER SHOP, KILL EFFECTS (NON-P2W) & FREE [MEDIA] RANK DIALOGS
    // -------------------------------------------------------------------------
    public void openSpawnerShopDialog(Player player) {
        plugin.getSounds().play(player, SoundProfile.Cue.OPEN);
        SpawnerService sp = plugin.getSpawners();
        String sym = plugin.getEconomy().symbol();
        List<ActionButton> buttons = new ArrayList<>();

        for (SpawnerService.SpawnerOffer offer : sp.getOffers()) {
            String pretty = SpawnerService.pretty(offer.type());
            buttons.add(ActionButton.builder(GuiTheme.mm(GuiTheme.GOLD + pretty + " Spawner " + GuiTheme.SUCCESS + "(" + MoneyUtil.formatCompact(sym, offer.priceCents()) + ")"))
                    .tooltip(GuiTheme.mm(GuiTheme.MUTED + "Stackable up to 64x · Mine with Silk Touch!\n"
                            + GuiTheme.ACCENT + "Price: " + MoneyUtil.format(sym, offer.priceCents()) + "\n"
                            + GuiTheme.SUCCESS + "Click to buy 1x " + pretty + " Spawner"))
                    .width(165)
                    .action(onClick((p, r) -> {
                        String err = sp.buySpawner(p, offer.type());
                        if (err != null) {
                            plugin.getSounds().play(p, SoundProfile.Cue.ERROR);
                            p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
                        } else {
                            plugin.getSounds().play(p, SoundProfile.Cue.PURCHASE);
                        }
                        openSpawnerShopDialog(p);
                    }))
                    .build());
        }

        Dialog dialog = Dialog.create(b -> b.empty()
                .base(DialogBase.builder(GuiTheme.mm(GuiTheme.GOLD + "<bold>⚙ Stackable Spawner Shop</bold>"))
                        .canCloseWithEscape(true)
                        .afterAction(DialogBase.DialogAfterAction.CLOSE)
                        .body(List.of(DialogBody.plainMessage(GuiTheme.mm(
                                GuiTheme.MUTED + "Balance: " + GuiTheme.GOLD + MoneyUtil.format(sym, plugin.getEconomy().getBalance(player.getUniqueId()))
                                + "\n" + GuiTheme.ACCENT + "Right-click placed spawners to stack · Silk Touch to raid/steal!"
                        ))))
                        .build())
                .type(DialogType.multiAction(buttons)
                        .columns(2)
                        .exitAction(ActionButton.builder(GuiTheme.mm(GuiTheme.DANGER + "✕ Close")).width(150).build())
                        .build()));
        player.showDialog(dialog);
    }

    public void openKillCosmeticsDialog(Player player) {
        plugin.getSounds().play(player, SoundProfile.Cue.OPEN);
        CosmeticsService cs = plugin.getCosmetics();
        CosmeticsService.PlayerCosmetics pc = cs.get(player.getUniqueId());
        List<ActionButton> buttons = new ArrayList<>();

        for (CosmeticsService.KillEffect ke : CosmeticsService.KillEffect.values()) {
            boolean active = pc.killEffect() == ke;
            buttons.add(ActionButton.builder(GuiTheme.mm(GuiTheme.GOLD + "⚡ Effect: " + ke.name().replace('_', ' ') + (active ? " <#4ade80>✔" : "")))
                    .tooltip(GuiTheme.mm(GuiTheme.MUTED + "100% Cosmetic Kill Effect — Zero Pay-to-Win!"))
                    .width(160)
                    .action(onClick((p, r) -> {
                        cs.setKillEffect(p.getUniqueId(), ke);
                        plugin.getSounds().play(p, SoundProfile.Cue.SUCCESS);
                        p.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "Kill Effect set to <white>" + ke.name() + GuiTheme.SUCCESS + "!"));
                        openKillCosmeticsDialog(p);
                    }))
                    .build());
        }

        for (CosmeticsService.KillMessageTheme km : CosmeticsService.KillMessageTheme.values()) {
            boolean active = pc.killMsg() == km;
            buttons.add(ActionButton.builder(GuiTheme.mm(GuiTheme.ACCENT + "💬 Msg: " + km.name() + (active ? " <#4ade80>✔" : "")))
                    .tooltip(GuiTheme.mm(GuiTheme.MUTED + "Custom PvP Kill Message style for clips & shorts!"))
                    .width(160)
                    .action(onClick((p, r) -> {
                        cs.setKillMessageTheme(p.getUniqueId(), km);
                        plugin.getSounds().play(p, SoundProfile.Cue.SUCCESS);
                        p.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "Kill Message theme set to <white>" + km.name() + GuiTheme.SUCCESS + "!"));
                        openKillCosmeticsDialog(p);
                    }))
                    .build());
        }

        Dialog dialog = Dialog.create(b -> b.empty()
                .base(DialogBase.builder(GuiTheme.mm(GuiTheme.UNSTABLE + "<bold>⚡ Kill Effects & Messages</bold>"))
                        .canCloseWithEscape(true)
                        .afterAction(DialogBase.DialogAfterAction.CLOSE)
                        .body(List.of(DialogBody.plainMessage(GuiTheme.mm(
                                GuiTheme.SUCCESS + "<bold>★ 100% NON-P2W COSMETIC PROGRESSION ★</bold>\n"
                                + GuiTheme.MUTED + "Active Effect: <white>" + pc.killEffect().name()
                                + GuiTheme.DARK + " | " + GuiTheme.MUTED + "Msg Theme: <white>" + pc.killMsg().name()
                        ))))
                        .build())
                .type(DialogType.multiAction(buttons)
                        .columns(2)
                        .exitAction(ActionButton.builder(GuiTheme.mm(GuiTheme.DANGER + "✕ Close")).width(150).build())
                        .build()));
        player.showDialog(dialog);
    }

    public void openMediaRankDialog(Player player) {
        plugin.getSounds().play(player, SoundProfile.Cue.OPEN);
        int minViews = plugin.getConfig().getInt("media-rank.min-views", 500);
        String platforms = plugin.getConfig().getString("media-rank.platforms", "YouTube Shorts, TikTok, or Instagram Reels");
        String url = plugin.getConfig().getString("media-rank.apply-url", "https://discord.gg/fracturedsmp");

        String body = GuiTheme.PRIMARY + "<bold>🎬 FREE [Media] CREATOR RANK</bold>\n\n"
                + GuiTheme.MUTED + "Small creators welcome! Unlock <gradient:#f43f5e:#ec4899><bold>[Media]</bold></gradient> for FREE:\n"
                + GuiTheme.SUCCESS + " ✔ Post 1 video on <white>" + platforms + "</white>\n"
                + GuiTheme.SUCCESS + " ✔ Reach <white>" + minViews + "+ views</white> with <white>fracturedsmp.mcsh.gg</white> in bio/title\n"
                + GuiTheme.SUCCESS + " ✔ Open a ticket in Discord to get instant rank!\n\n"
                + GuiTheme.GOLD + "<bold>Perks Included (100% Non-P2W):</bold>\n"
                + GuiTheme.MUTED + " • <gradient:#f43f5e:#ec4899>[Media]</gradient> chat prefix & gradient colors\n"
                + GuiTheme.MUTED + " • Free Custom Tags + 8 Personal Homes + /back";

        ActionButton apply = ActionButton.builder(GuiTheme.mm(GuiTheme.SUCCESS + "🎬 Get Discord Apply Link"))
                .width(180)
                .action(onClick((p, r) -> p.sendMessage(GuiTheme.mm(
                        GuiTheme.PRIMARY + "<bold>🎬 Apply for [Media]:</bold> "
                        + "<#38bdf8><click:open_url:'" + url + "'><underlined>" + url + "</underlined></click></#38bdf8>"
                ))))
                .build();
        ActionButton close = ActionButton.builder(GuiTheme.mm(GuiTheme.DANGER + "✕ Close")).width(140).build();

        Dialog dialog = Dialog.create(b -> b.empty()
                .base(DialogBase.builder(GuiTheme.mm("<gradient:#f43f5e:#ec4899><bold>🎬 Free [Media] Rank</bold></gradient>"))
                        .canCloseWithEscape(true)
                        .afterAction(DialogBase.DialogAfterAction.CLOSE)
                        .body(List.of(DialogBody.plainMessage(GuiTheme.mm(body), 320)))
                        .build())
                .type(DialogType.confirmation(apply, close)));
        player.showDialog(dialog);
    }

    // -------------------------------------------------------------------------
    // HELPERS
    // -------------------------------------------------------------------------
    public void sellAllInventory(Player player) {
        double worldMult = plugin.getUnstable().getWorldEconomyMultiplier(player.getWorld().getName());
        ItemStack[] contents = player.getInventory().getStorageContents();
        long payout = 0L;
        int itemsSold = 0;
        Map<String, Integer> batchSales = new HashMap<>();

        for (int i = 0; i < contents.length; i++) {
            ItemStack s = contents[i];
            if (s == null || s.getType().isAir() || s.hasItemMeta()) continue;
            ShopCatalog.ShopItem si = plugin.getShopCatalog().findByMaterial(s.getType());
            if (si == null || si.baseSellCents() <= 0) continue;

            long batchSell = plugin.getDynamicMarket().adjustedSellPrice(si.key(), si.baseSellCents());
            double perItem = (double) batchSell / si.amount();
            payout += Math.max(1L, Math.round(perItem * s.getAmount() * worldMult));
            itemsSold += s.getAmount();
            batchSales.merge(si.key(), Math.max(1, s.getAmount() / si.amount()), Integer::sum);
            contents[i] = null;
        }

        if (payout <= 0) {
            plugin.getSounds().play(player, SoundProfile.Cue.ERROR);
            player.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "No sellable plain shop items found in your inventory."));
            return;
        }

        if (!plugin.getDynamicMarket().consumeDailySellCap(player, payout)) {
            plugin.getSounds().play(player, SoundProfile.Cue.ERROR);
            player.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Daily shop sell cap reached! Remaining today: <white>" + MoneyUtil.format(plugin.getEconomy().symbol(), plugin.getDynamicMarket().getRemainingDailySellCap(player))));
            return;
        }
        player.getInventory().setStorageContents(contents);
        plugin.getEconomy().deposit(player.getUniqueId(), payout, "shop:sellall:" + itemsSold);
        batchSales.forEach(plugin.getDynamicMarket()::recordSell);
        plugin.getSounds().play(player, SoundProfile.Cue.PURCHASE);
        player.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "Sold <white>" + itemsSold + "x" + GuiTheme.SUCCESS + " items for "
                + GuiTheme.GOLD + MoneyUtil.format(plugin.getEconomy().symbol(), payout) + GuiTheme.SUCCESS + "!"));
    }

    private static int countPlainMaterial(Player p, Material mat) {
        int count = 0;
        for (ItemStack s : p.getInventory().getStorageContents()) {
            if (s != null && s.getType() == mat && !s.hasItemMeta()) count += s.getAmount();
        }
        return count;
    }

    private static void removePlainMaterial(Player p, Material mat, int amount) {
        int rem = amount;
        ItemStack[] contents = p.getInventory().getStorageContents();
        for (int i = 0; i < contents.length && rem > 0; i++) {
            ItemStack s = contents[i];
            if (s != null && s.getType() == mat && !s.hasItemMeta()) {
                int take = Math.min(rem, s.getAmount());
                s.setAmount(s.getAmount() - take);
                if (s.getAmount() <= 0) contents[i] = null;
                rem -= take;
            }
        }
        p.getInventory().setStorageContents(contents);
    }

    private static String prettify(String enumName) {
        String[] parts = enumName.toLowerCase(Locale.ROOT).split("_");
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (!sb.isEmpty()) sb.append(' ');
            sb.append(Character.toUpperCase(p.charAt(0))).append(p.substring(1));
        }
        return sb.toString();
    }
}
