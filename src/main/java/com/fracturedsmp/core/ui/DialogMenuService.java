package com.fracturedsmp.core.ui;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.config.SoundProfile;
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
import com.fracturedsmp.modules.market.OrdersService;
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
        String team = plugin.getTeams().getFormattedClanTag(player.getUniqueId());
        int mail = plugin.getMailbox().count(player.getUniqueId());

        List<ActionButton> buttons = new ArrayList<>();
        buttons.add(ActionButton.builder(GuiTheme.mm(GuiTheme.SUCCESS + "📜 Player Buy Orders"))
                .tooltip(GuiTheme.mm(GuiTheme.MUTED + "100% Player Economy! Fill or post Buy Orders for cash & Clan XP."))
                .width(150)
                .action(onClick((p, r) -> openMarketHome(p)))
                .build());
        buttons.add(ActionButton.builder(GuiTheme.mm(GuiTheme.GOLD + "⚖ Auction House"))
                .tooltip(GuiTheme.mm(GuiTheme.MUTED + "Browse player auctions (Buy-Now & Live Bidding)."))
                .width(150)
                .action(onClick((p, r) -> plugin.getMenuManager().openRoot(p, new MarketHubMenu(
                        plugin.getMenuManager(), plugin.getDynamicMarket(), plugin.getEconomy(),
                        plugin.getAuctions(), plugin.getOrders(), plugin.getMailbox(), plugin.getUnstable(), MarketHubMenu.Tab.AUCTIONS))))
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
        buttons.add(ActionButton.builder(GuiTheme.mm(GuiTheme.UNSTABLE + "<bold>🏮 Dimension Clans</bold>"))
                .tooltip(GuiTheme.mm(GuiTheme.MUTED + "VoidBorn (End), Vsaders (Overworld), Arcs (Nether) — Separate from /team!"))
                .width(150)
                .action(onClick((p, r) -> openFactionsDialog(p)))
                .build());
        buttons.add(ActionButton.builder(GuiTheme.mm(GuiTheme.GOLD + "❤ Support / Upgrade Goal"))
                .tooltip(GuiTheme.mm(GuiTheme.MUTED + "Help expand server RAM & player slots for huge wars!"))
                .width(150)
                .action(onClick((p, r) -> openDonateDialog(p)))
                .build());
        buttons.add(ActionButton.builder(GuiTheme.mm(GuiTheme.ACCENT + "⚑ Player Teams (/team)"))
                .tooltip(GuiTheme.mm(GuiTheme.MUTED + "Create a custom Team squad, Shared Vault, Bank & Team Wars!"))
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
        buttons.add(ActionButton.builder(GuiTheme.mm(GuiTheme.ACCENT + "🌍 Worlds & /mvtp"))
                .tooltip(GuiTheme.mm(GuiTheme.MUTED + "Teleport between Spawn, Overworld, Nether, End & custom worlds!"))
                .width(150)
                .action(onClick((p, r) -> plugin.getMenuManager().openRoot(p, new com.fracturedsmp.modules.world.WorldsMenu(plugin.getMenuManager(), plugin))))
                .build());
        buttons.add(ActionButton.builder(GuiTheme.mm(GuiTheme.GOLD + "🏛 Server Spawn"))
                .tooltip(GuiTheme.mm(GuiTheme.MUTED + "Warp back to the SafeZone spawn (/spawn)."))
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
    // 2. PLAYER EXCHANGE DIALOG (/market, /orders) — 100% Player Economy (No Admin Shop!)
    // -------------------------------------------------------------------------
    public void openMarketHome(Player player) {
        plugin.getSounds().play(player, SoundProfile.Cue.OPEN);
        EconomyService eco = plugin.getEconomy();
        String bal = MoneyUtil.format(eco.symbol(), eco.getBalance(player.getUniqueId()));
        int activeOrders = plugin.getOrders().countActiveOrders();

        List<ActionButton> buttons = new ArrayList<>();

        buttons.add(ActionButton.builder(GuiTheme.mm(GuiTheme.SUCCESS + "<bold>📜 Browse Buy Orders (" + activeOrders + ")</bold>"))
                .tooltip(GuiTheme.mm(GuiTheme.MUTED + "Fill other players' orders for instant cash + 25 Clan XP!"))
                .width(160)
                .action(onClick((p, r) -> plugin.getMenuManager().openRoot(p, new MarketHubMenu(
                        plugin.getMenuManager(), plugin.getDynamicMarket(), eco,
                        plugin.getAuctions(), plugin.getOrders(), plugin.getMailbox(), plugin.getUnstable(), MarketHubMenu.Tab.ORDERS))))
                .build());

        buttons.add(ActionButton.builder(GuiTheme.mm(GuiTheme.PRIMARY + "<bold>➕ Quick-Post Buy Order</bold>"))
                .tooltip(GuiTheme.mm(GuiTheme.MUTED + "Pick Diamonds, Totems, Obsidian, Crystals, Pearls & more!"))
                .width(160)
                .action(onClick((p, r) -> openQuickOrderPickerDialog(p)))
                .build());

        buttons.add(ActionButton.builder(GuiTheme.mm(GuiTheme.GOLD + "⚖ Auction House (/ah)"))
                .tooltip(GuiTheme.mm(GuiTheme.MUTED + "Browse filtered player auctions with Buy-Now & Bidding."))
                .width(160)
                .action(onClick((p, r) -> plugin.getMenuManager().openRoot(p, new MarketHubMenu(
                        plugin.getMenuManager(), plugin.getDynamicMarket(), eco,
                        plugin.getAuctions(), plugin.getOrders(), plugin.getMailbox(), plugin.getUnstable(), MarketHubMenu.Tab.AUCTIONS))))
                .build());

        buttons.add(ActionButton.builder(GuiTheme.mm(GuiTheme.UNSTABLE + "☠ Rotating Black Market"))
                .tooltip(GuiTheme.mm(GuiTheme.MUTED + "Limited-stock illegal gear (Cash & Shards). Restocks in " + plugin.getUnstable().formattedRestockCountdown()))
                .width(160)
                .action(onClick((p, r) -> openBlackMarket(p)))
                .build());

        buttons.add(ActionButton.builder(GuiTheme.mm(GuiTheme.ACCENT + "✉ Mailbox (" + plugin.getMailbox().count(player.getUniqueId()) + ")"))
                .tooltip(GuiTheme.mm(GuiTheme.MUTED + "Collect filled Buy Orders & won Auctions."))
                .width(160)
                .action(onClick((p, r) -> plugin.getMenuManager().openRoot(p, new MailboxMenu(plugin.getMenuManager(), plugin.getMailbox()))))
                .build());

        buttons.add(ActionButton.builder(GuiTheme.mm(GuiTheme.MUTED + "▤ Inventory UI Mode"))
                .tooltip(GuiTheme.mm(GuiTheme.MUTED + "Switch default exchange view to Chest Inventory UI."))
                .width(160)
                .action(onClick((p, r) -> {
                    plugin.getSettings().setUiMode(p.getUniqueId(), SettingsService.UiMode.INVENTORY);
                    plugin.getMenuManager().openRoot(p, new MarketHubMenu(
                            plugin.getMenuManager(), plugin.getDynamicMarket(), eco,
                            plugin.getAuctions(), plugin.getOrders(), plugin.getMailbox(), plugin.getUnstable(), MarketHubMenu.Tab.ORDERS));
                }))
                .build());

        Dialog dialog = Dialog.create(b -> b.empty()
                .base(DialogBase.builder(GuiTheme.mm(GuiTheme.PRIMARY + "<bold>Player Exchange · Orders & AH</bold>"))
                        .canCloseWithEscape(true)
                        .afterAction(DialogBase.DialogAfterAction.CLOSE)
                        .body(List.of(
                                DialogBody.plainMessage(GuiTheme.mm(
                                        GuiTheme.MUTED + "100% Player-Driven Economy — trade through Buy Orders, Auctions & Black Market!\n"
                                        + GuiTheme.MUTED + "Balance: " + GuiTheme.GOLD + bal
                                        + GuiTheme.DARK + "  |  " + GuiTheme.SUCCESS + plugin.getDynamicMarket().getActiveBoostSummary()
                                ))
                        ))
                        .build())
                .type(DialogType.multiAction(buttons)
                        .columns(2)
                        .exitAction(ActionButton.builder(GuiTheme.mm(GuiTheme.DANGER + "✕ Close")).width(150).build())
                        .build()));

        player.showDialog(dialog);
    }

    public void openQuickOrderPickerDialog(Player player) {
        plugin.getSounds().play(player, SoundProfile.Cue.OPEN);
        List<ActionButton> buttons = new ArrayList<>();
        for (Material mat : OrdersService.POPULAR_ORDER_MATERIALS) {
            buttons.add(ActionButton.builder(GuiTheme.mm("<white>" + prettify(mat.name())))
                    .tooltip(GuiTheme.mm(GuiTheme.ACCENT + "Click to post a Buy Order for " + prettify(mat.name())))
                    .width(145)
                    .action(onClick((p, r) -> openOrderCreateDialog(p, mat)))
                    .build());
        }

        Dialog dialog = Dialog.create(b -> b.empty()
                .base(DialogBase.builder(GuiTheme.mm(GuiTheme.PRIMARY + "<bold>Quick-Post Buy Order</bold>"))
                        .canCloseWithEscape(true)
                        .afterAction(DialogBase.DialogAfterAction.CLOSE)
                        .body(List.of(DialogBody.plainMessage(GuiTheme.mm(
                                GuiTheme.MUTED + "Pick a popular SMP resource below, or use <white>/orders create <item> <amount> <unitPrice></white> for any item!"
                        ))))
                        .build())
                .type(DialogType.multiAction(buttons)
                        .columns(2)
                        .exitAction(ActionButton.builder(GuiTheme.mm(GuiTheme.GOLD + "◂ Back"))
                                .width(150)
                                .action(onClick((p, r) -> openMarketHome(p)))
                                .build())
                        .build()));
        player.showDialog(dialog);
    }

    public void openOrderCreateDialog(Player player, Material mat) {
        String sym = plugin.getEconomy().symbol();
        String bal = MoneyUtil.format(sym, plugin.getEconomy().getBalance(player.getUniqueId()));
        ActionButton post = ActionButton.builder(GuiTheme.mm(GuiTheme.SUCCESS + "<bold>✔ Post Buy Order</bold>"))
                .width(155)
                .action(onClick((p, resp) -> {
                    String qtyStr = resp.getText("qty");
                    String priceStr = resp.getText("unit_price");
                    int qty;
                    try { qty = Integer.parseInt(qtyStr == null ? "" : qtyStr.trim()); } catch (NumberFormatException ex) { qty = -1; }
                    long unit = MoneyUtil.parseCents(priceStr == null ? "" : priceStr.trim());
                    String err = plugin.getOrders().createOrder(p, mat, qty, unit);
                    if (err == null) {
                        plugin.getSounds().play(p, SoundProfile.Cue.PURCHASE);
                        p.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "✔ Posted Buy Order for <white>" + qty + "x " + prettify(mat.name())
                                + GuiTheme.SUCCESS + " @ " + GuiTheme.GOLD + MoneyUtil.format(sym, unit) + GuiTheme.MUTED + " each!"));
                    } else {
                        plugin.getSounds().play(p, SoundProfile.Cue.ERROR);
                        p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
                    }
                    openMarketHome(p);
                }))
                .build();
        ActionButton back = ActionButton.builder(GuiTheme.mm(GuiTheme.GOLD + "◂ Back"))
                .width(150)
                .action(onClick((p, r) -> openQuickOrderPickerDialog(p)))
                .build();

        Dialog dialog = Dialog.create(b -> b.empty()
                .base(DialogBase.builder(GuiTheme.mm(GuiTheme.ACCENT + "<bold>Post Order: </bold><white>" + prettify(mat.name())))
                        .canCloseWithEscape(true)
                        .afterAction(DialogBase.DialogAfterAction.CLOSE)
                        .body(List.of(DialogBody.item(
                                new ItemStack(mat, 1),
                                DialogBody.plainMessage(GuiTheme.mm(GuiTheme.MUTED + "Escrow is locked safely until players fill your order.\nYour Balance: " + GuiTheme.GOLD + bal), 260),
                                true, true, 16, 16)))
                        .inputs(List.of(
                                DialogInput.text("qty", GuiTheme.mm(GuiTheme.ACCENT + "Quantity (1 - 2304)")).width(220).initial("64").maxLength(6).build(),
                                DialogInput.text("unit_price", GuiTheme.mm(GuiTheme.GOLD + "Unit Price Each (e.g. 500 or 2.5K)")).width(220).initial("500").maxLength(16).build()
                        ))
                        .build())
                .type(DialogType.confirmation(post, back)));
        player.showDialog(dialog);
    }

    // -------------------------------------------------------------------------
    // 3. ROTATING BLACK MARKET DIALOG (/bm, /blackmarket)
    // -------------------------------------------------------------------------
    public void openBlackMarket(Player player) {
        plugin.getSounds().play(player, SoundProfile.Cue.OPEN);
        UnstableModule unstable = plugin.getUnstable();
        EconomyService eco = plugin.getEconomy();
        String sym = eco.symbol();
        long shardBal = plugin.getShards().getShards(player.getUniqueId());

        List<ActionButton> buttons = new ArrayList<>();
        for (UnstableModule.BlackMarketOffer offer : unstable.getOffers()) {
            long cdRem = unstable.getCooldownRemainingSeconds(player.getUniqueId(), offer.id());
            int stock = unstable.getRemainingStock(offer);
            boolean soldOut = offer.maxStock() > 0 && stock <= 0;

            StringBuilder tip = new StringBuilder();
            for (String line : offer.lore()) tip.append(line).append("\n");
            if (offer.priceCents() > 0) tip.append(GuiTheme.MUTED).append("Cash: ").append(GuiTheme.GOLD).append(MoneyUtil.format(sym, offer.priceCents())).append("\n");
            if (offer.shardsCost() > 0) tip.append(GuiTheme.MUTED).append("Shards: ").append(GuiTheme.ACCENT).append(offer.shardsCost()).append(" Shards\n");
            if (offer.maxStock() > 0) tip.append(GuiTheme.MUTED).append("Stock: ").append(soldOut ? GuiTheme.DANGER + "SOLD OUT" : GuiTheme.SUCCESS + stock + "/" + offer.maxStock()).append("\n");
            tip.append(GuiTheme.MUTED).append("Status: ").append(soldOut ? GuiTheme.DANGER + "Restocks in " + unstable.formattedRestockCountdown()
                    : (cdRem > 0 ? GuiTheme.DANGER + "Cooldown " + cdRem + "s" : GuiTheme.SUCCESS + "Ready to buy"));

            String priceBadge = offer.priceCents() > 0
                    ? MoneyUtil.formatCompact(sym, offer.priceCents()) + (offer.shardsCost() > 0 ? " + " + offer.shardsCost() + "✦" : "")
                    : offer.shardsCost() + " Shards";
            String label = soldOut
                    ? GuiTheme.DARK + "[SOLD OUT] " + offer.name().replaceAll("<[^>]+>", "")
                    : offer.name() + " " + GuiTheme.GOLD + "(" + priceBadge + ")";

            buttons.add(ActionButton.builder(GuiTheme.mm(label))
                    .tooltip(GuiTheme.mm(tip.toString()))
                    .width(165)
                    .action(onClick((p, r) -> {
                        String err = unstable.purchaseOffer(p, offer);
                        if (err == null) {
                            plugin.getSounds().play(p, SoundProfile.Cue.PURCHASE);
                            p.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "✔ Black Market purchase completed!"));
                        } else {
                            plugin.getSounds().play(p, SoundProfile.Cue.ERROR);
                            p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
                        }
                        openBlackMarket(p);
                    }))
                    .build());
        }

        buttons.add(ActionButton.builder(GuiTheme.mm(GuiTheme.MUTED + "▤ Open Chest UI"))
                .width(165)
                .action(onClick((p, r) -> plugin.getMenuManager().openRoot(p, new BlackMarketMenu(plugin.getMenuManager(), unstable, eco))))
                .build());

        Dialog dialog = Dialog.create(b -> b.empty()
                .base(DialogBase.builder(GuiTheme.mm(GuiTheme.UNSTABLE + "<bold>☠ Rotating Black Market</bold>"))
                        .canCloseWithEscape(true)
                        .afterAction(DialogBase.DialogAfterAction.CLOSE)
                        .body(List.of(DialogBody.plainMessage(GuiTheme.mm(
                                GuiTheme.MUTED + "Next Restock: " + GuiTheme.GOLD + unstable.formattedRestockCountdown()
                                + GuiTheme.DARK + " | " + GuiTheme.MUTED + "Items: <white>" + unstable.customItemProviderLabel()
                                + "\n" + GuiTheme.MUTED + "Cash: " + GuiTheme.GOLD + MoneyUtil.format(sym, eco.getBalance(player.getUniqueId()))
                                + GuiTheme.DARK + " | " + GuiTheme.MUTED + "Shards: " + GuiTheme.ACCENT + shardBal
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
    /** Mandatory/interactive Newcomer Dimension Clan Selection Dialog (VoidBorn, Vsaders, Arcs — Max 1 role only). */
    public void openClanSelectionDialog(Player player, boolean mandatory) {
        plugin.getSounds().play(player, SoundProfile.Cue.OPEN);
        FactionService fs = plugin.getFactions();

        List<ActionButton> buttons = new ArrayList<>();
        for (FactionService.FactionDef def : fs.getFactions()) {
            String tip = def.description() + "\n"
                    + GuiTheme.MUTED + "Home Dimension: <white>" + def.dimensionName() + "\n"
                    + GuiTheme.MUTED + "Clan Leader: <white>" + def.leaderIgn() + "\n"
                    + GuiTheme.MUTED + "Discord Role: " + GuiTheme.ACCENT + def.discordRoleName() + "\n"
                    + GuiTheme.GOLD + "Max: 1 role only\n"
                    + GuiTheme.SUCCESS + "Click to join & spawn in " + def.dimensionName() + "!";

            buttons.add(ActionButton.builder(GuiTheme.mm(def.tag() + " <white>- " + def.dimensionName()))
                    .tooltip(GuiTheme.mm(tip))
                    .width(210)
                    .action(onClick((p, r) -> {
                        String err = fs.joinFaction(p, def.id());
                        if (err == null) {
                            plugin.getRoles().applyPlayer(p);
                            plugin.getSounds().play(p, SoundProfile.Cue.PURCHASE);
                        } else {
                            plugin.getSounds().play(p, SoundProfile.Cue.ERROR);
                            p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
                        }
                    }))
                    .build());
        }

        Dialog dialog = Dialog.create(b -> b.empty()
                .base(DialogBase.builder(GuiTheme.mm(GuiTheme.PRIMARY + "<bold>⚑ CHOOSE YOUR DIMENSION CLAN</bold>"))
                        .canCloseWithEscape(!mandatory)
                        .afterAction(DialogBase.DialogAfterAction.CLOSE)
                        .body(List.of(DialogBody.plainMessage(GuiTheme.mm(
                                GuiTheme.MUTED + "Welcome to <white>FracturedSMP</white>! Pick your permanent Dimension Clan (Max: 1 role only):\n\n"
                                + "<gradient:#e5deae:#b47edb><bold>🏮 VoidBorn - Clan</bold></gradient> <#94a3b8>· <white>The End</white> · Leader: <white>Voidwalkerz7</white>\n"
                                + "<gradient:#475569:#ffffff><bold>👻 Vsaders - Clan</bold></gradient> <#94a3b8>· <white>Overworld</white> · Leader: <white>vsad_</white>\n"
                                + "<gradient:#ef4444:#7f1d1d><bold>⚔️ Arcs - Clan</bold></gradient> <#94a3b8>· <white>The Nether</white> · Leader: <white>_Ryftt_</white>\n\n"
                                + GuiTheme.ACCENT + "Choosing a Clan spawns you in its Dimension! (Teams are separate via /team)"
                        ), 340)))
                        .build())
                .type(DialogType.multiAction(buttons)
                        .columns(1)
                        .exitAction(ActionButton.builder(GuiTheme.mm(mandatory ? GuiTheme.GOLD + "Decide in Chat (/clan choose)" : GuiTheme.DANGER + "✕ Close")).width(180).build())
                        .build()));
        player.showDialog(dialog);
    }

    public void openFactionsDialog(Player player) {
        plugin.getSounds().play(player, SoundProfile.Cue.OPEN);
        FactionService fs = plugin.getFactions();
        FactionService.FactionDef current = fs.getPlayerFaction(player.getUniqueId());
        if (current == null) {
            openClanSelectionDialog(player, false);
            return;
        }
        WarEventService.ActiveWar war = plugin.getWarEvents().getActiveWar();

        List<ActionButton> buttons = new ArrayList<>();
        for (FactionService.FactionDef def : fs.getFactions()) {
            FactionService.FactionStats st = fs.getStats(def.id());
            boolean isMine = current.id().equals(def.id());
            int members = fs.countMembers(def.id());
            int online = fs.getOnlineMembers(def.id()).size();
            String tip = def.description() + "\n"
                    + GuiTheme.MUTED + "Leader: " + def.leaderTitle() + " (<white>" + def.leaderIgn() + GuiTheme.MUTED + ")\n"
                    + GuiTheme.MUTED + "Dimension: <white>" + def.dimensionName() + "\n"
                    + GuiTheme.MUTED + "Discord Role: " + GuiTheme.ACCENT + def.discordRoleName() + "\n"
                    + GuiTheme.MUTED + "Clan Size: <white>" + members + " (" + online + " online)\n"
                    + GuiTheme.MUTED + "War Record: " + GuiTheme.GOLD + st.warWins() + " Wins" + GuiTheme.DARK + " | " + GuiTheme.DANGER + st.warKills() + " Kills\n"
                    + (isMine ? GuiTheme.SUCCESS + "● Your Dimension Clan (Max: 1 role only)" : GuiTheme.GOLD + "Max: 1 role only");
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

        buttons.add(ActionButton.builder(GuiTheme.mm(GuiTheme.SUCCESS + "🌌 Teleport to " + current.dimensionName() + " Spawn"))
                .tooltip(GuiTheme.mm(GuiTheme.MUTED + "Travel to your Clan's home dimension spawn!"))
                .width(165)
                .action(onClick((p, r) -> {
                    org.bukkit.Location dimSpawn = fs.resolveClanDimensionSpawn(current);
                    if (dimSpawn != null) plugin.getTeleports().teleport(p, dimSpawn, current.display() + " (" + current.dimensionName() + ")");
                }))
                .build());

        buttons.add(ActionButton.builder(GuiTheme.mm(GuiTheme.ACCENT + "🚩 Teleport to Clan Rally"))
                .tooltip(GuiTheme.mm(GuiTheme.MUTED + "Deploy directly to your Clan Leader's rally point."))
                .width(165)
                .action(onClick((p, r) -> {
                    org.bukkit.Location rally = fs.getRally(current.id());
                    if (rally == null) {
                        plugin.getSounds().play(p, SoundProfile.Cue.ERROR);
                        p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Your Clan Leader hasn't set a Rally Point yet (/clan setrally)."));
                    } else {
                        plugin.getTeleports().teleport(p, rally, current.display() + " Rally");
                    }
                }))
                .build());

        buttons.add(ActionButton.builder(GuiTheme.mm(GuiTheme.PRIMARY + "⚑ Open Player Teams (/team)"))
                .tooltip(GuiTheme.mm(GuiTheme.MUTED + "Teams are separate from Dimension Clans! Manage your Team squad, vault & bank."))
                .width(165)
                .action(onClick((p, r) -> plugin.getMenuManager().openRoot(p, new TeamMenu(
                        plugin.getMenuManager(), plugin.getTeams(), plugin.getEconomy(), plugin.getUnstable(), plugin.getTeleports()))))
                .build());

        String warHeader = war == null
                ? GuiTheme.MUTED + "No active Dimension War right now. Chat with your Clan using /cc <msg>!"
                : GuiTheme.UNSTABLE + "<bold>⚔ LIVE WAR: " + war.title + "</bold> (ATK " + war.attackerScore + " vs DEF " + war.defenderScore + ")";

        Dialog dialog = Dialog.create(b -> b.empty()
                .base(DialogBase.builder(GuiTheme.mm(GuiTheme.UNSTABLE + "<bold>Dimension Clans (/clan)</bold>"))
                        .canCloseWithEscape(true)
                        .afterAction(DialogBase.DialogAfterAction.CLOSE)
                        .body(List.of(DialogBody.plainMessage(GuiTheme.mm(
                                GuiTheme.MUTED + "Your Clan: " + current.tag() + " <white>(" + current.dimensionName() + " · " + current.discordRoleName() + ")"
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
