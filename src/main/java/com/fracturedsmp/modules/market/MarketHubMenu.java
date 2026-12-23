package com.fracturedsmp.modules.market;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.core.ui.MenuManager;
import com.fracturedsmp.core.ui.PaginatedReactiveMenu;
import com.fracturedsmp.core.ui.SellBoxMenu;
import com.fracturedsmp.core.ui.TradeQuantityMenu;
import com.fracturedsmp.economy.DynamicMarketEngine;
import com.fracturedsmp.economy.EconomyService;
import com.fracturedsmp.economy.MoneyUtil;
import com.fracturedsmp.modules.mailbox.MailboxMenu;
import com.fracturedsmp.modules.mailbox.MailboxService;
import com.fracturedsmp.modules.settings.SettingsService;
import com.fracturedsmp.modules.unstable.UnstableModule;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

public final class MarketHubMenu extends PaginatedReactiveMenu<Object> {
    public enum Tab { SHOP, AUCTIONS, ORDERS }
    public enum AuctionCategory { ALL, ARMOR, WEAPONS, SPAWNERS, ARTIFACTS }
    public enum AuctionSort { LOWEST_PRICE, ENDING_SOON, NEWEST }

    private final ShopCatalog catalog;
    private final DynamicMarketEngine dynamicMarket;
    private final EconomyService economy;
    private final AuctionService auctions;
    private final OrdersService orders;
    private final MailboxService mailbox;
    private final UnstableModule unstable;

    private Tab activeTab;
    private String selectedCategoryId;
    private String searchFilter = "";
    private AuctionCategory auctionCategory = AuctionCategory.ALL;
    private AuctionSort auctionSort = AuctionSort.LOWEST_PRICE;

    public MarketHubMenu(
            MenuManager manager,
            ShopCatalog catalog,
            DynamicMarketEngine dynamicMarket,
            EconomyService economy,
            AuctionService auctions,
            OrdersService orders,
            MailboxService mailbox,
            UnstableModule unstable,
            Tab initialTab
    ) {
        super(manager, GuiTheme.mm(GuiTheme.PRIMARY + "<bold>FracturedSMP Market v5.0</bold>"));
        this.catalog = catalog;
        this.dynamicMarket = dynamicMarket;
        this.economy = economy;
        this.auctions = auctions;
        this.orders = orders;
        this.mailbox = mailbox;
        this.unstable = unstable;
        this.activeTab = initialTab;
        List<ShopCatalog.Category> cats = catalog.getCategories();
        this.selectedCategoryId = cats.isEmpty() ? null : cats.getFirst().id();
    }

    @Override
    public boolean isLiveTicking() {
        return true;
    }

    @Override
    public int refreshIntervalTicks() {
        return 40;
    }

    @Override
    protected List<Object> getEntries(Player viewer) {
        List<Object> list = new ArrayList<>();
        String q = searchFilter.toLowerCase(Locale.ROOT);
        switch (activeTab) {
            case SHOP -> {
                if (!q.isEmpty()) {
                    // Search across ALL categories when filter is active!
                    for (ShopCatalog.Category cat : catalog.getCategories()) {
                        for (ShopCatalog.ShopItem it : cat.items()) {
                            if (it.material().name().toLowerCase(Locale.ROOT).contains(q)
                                    || prettify(it.material().name()).toLowerCase(Locale.ROOT).contains(q)) {
                                list.add(it);
                            }
                        }
                    }
                } else if (selectedCategoryId != null) {
                    ShopCatalog.Category cat = catalog.getCategory(selectedCategoryId);
                    if (cat != null) list.addAll(cat.items());
                }
            }
            case AUCTIONS -> {
                List<AuctionService.Listing> filtered = new ArrayList<>();
                for (AuctionService.Listing l : auctions.getActiveListings()) {
                    if (!matchesAuctionCategory(l.item(), auctionCategory)) continue;
                    if (q.isEmpty() || l.item().getType().name().toLowerCase(Locale.ROOT).contains(q)
                            || l.sellerName().toLowerCase(Locale.ROOT).contains(q)) {
                        filtered.add(l);
                    }
                }
                switch (auctionSort) {
                    case LOWEST_PRICE -> filtered.sort(Comparator.comparingLong(AuctionService.Listing::buyoutCents));
                    case ENDING_SOON -> filtered.sort(Comparator.comparingLong(AuctionService.Listing::expiresAt));
                    case NEWEST -> filtered.sort(Comparator.comparingLong(AuctionService.Listing::id).reversed());
                }
                list.addAll(filtered);
            }
            case ORDERS -> {
                for (OrdersService.BuyOrder o : orders.getActiveOrders()) {
                    if (q.isEmpty() || o.material().name().toLowerCase(Locale.ROOT).contains(q)
                            || o.buyerName().toLowerCase(Locale.ROOT).contains(q)) {
                        list.add(o);
                    }
                }
            }
        }
        return list;
    }

    @Override
    protected ItemStack renderEntry(Player viewer, Object raw) {
        String sym = economy.symbol();
        if (raw instanceof ShopCatalog.ShopItem item) {
            long buy = dynamicMarket.adjustedBuyPrice(item.key(), item.baseBuyCents());
            double worldMult = unstable.getWorldEconomyMultiplier(viewer.getWorld().getName());
            long sell = Math.round(dynamicMarket.adjustedSellPrice(item.key(), item.baseSellCents()) * worldMult);
            String trend = dynamicMarket.trendTag(item.key());
            boolean volatileDeal = dynamicMarket.isVolatileDeal(item.key());
            ItemStack icon = GuiTheme.button(
                    item.material(),
                    (volatileDeal ? GuiTheme.GOLD + "★ " : "<white>") + prettify(item.material().name()) + " " + GuiTheme.MUTED + "x" + item.amount(),
                    volatileDeal,
                    GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━",
                    GuiTheme.MUTED + "Trend: " + trend,
                    GuiTheme.MUTED + "Buy (" + item.amount() + "x): " + GuiTheme.SUCCESS + MoneyUtil.format(sym, buy),
                    GuiTheme.MUTED + "Sell (" + item.amount() + "x): " + GuiTheme.GOLD + MoneyUtil.format(sym, sell),
                    GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━",
                    GuiTheme.ACCENT + "▸ Left-Click to Buy",
                    GuiTheme.GOLD + "▸ Right-Click to Sell"
            );
            icon.setAmount(Math.clamp(item.amount(), 1, Math.max(1, item.material().getMaxStackSize())));
            return icon;
        }
        if (raw instanceof AuctionService.Listing l) {
            ItemStack icon = l.item().clone();
            long secsLeft = Math.max(0L, (l.expiresAt() - System.currentTimeMillis()) / 1000L);
            boolean isOwn = l.sellerUuid().equals(viewer.getUniqueId());
            boolean biddable = l.currentBidCents() > 0;
            icon.editMeta(meta -> {
                List<Component> lore = meta.hasLore() && meta.lore() != null ? new ArrayList<>(meta.lore()) : new ArrayList<>();
                lore.add(GuiTheme.mm(GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━"));
                lore.add(GuiTheme.mm(GuiTheme.MUTED + "Seller: <white>" + l.sellerName()));
                lore.add(GuiTheme.mm(GuiTheme.MUTED + "Buy-Now: " + GuiTheme.GOLD + MoneyUtil.format(sym, l.buyoutCents())));
                if (biddable) {
                    lore.add(GuiTheme.mm(GuiTheme.MUTED + "Current Bid: " + GuiTheme.ACCENT + MoneyUtil.format(sym, l.currentBidCents())
                            + (l.highestBidderName() != null ? GuiTheme.MUTED + " (" + l.highestBidderName() + ")" : "")));
                }
                lore.add(GuiTheme.mm(GuiTheme.MUTED + "Time Left: <white>" + formatDuration(secsLeft)));
                if (isOwn) {
                    lore.add(GuiTheme.mm(GuiTheme.DANGER + "▸ Click to cancel & reclaim"));
                } else {
                    lore.add(GuiTheme.mm(GuiTheme.SUCCESS + "▸ Left-Click: Instant Buy-Now"));
                    if (biddable) lore.add(GuiTheme.mm(GuiTheme.ACCENT + "▸ Right-Click: Place Custom Bid"));
                }
                meta.lore(lore);
            });
            return icon;
        }
        if (raw instanceof OrdersService.BuyOrder o) {
            boolean isOwn = o.buyerUuid().equals(viewer.getUniqueId());
            long total = (long) o.remaining() * o.unitPriceCents();
            return GuiTheme.button(
                    o.material(),
                    GuiTheme.ACCENT + "Buying: <white>" + prettify(o.material().name()),
                    false,
                    GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━",
                    GuiTheme.MUTED + "Buyer: <white>" + o.buyerName(),
                    GuiTheme.MUTED + "Remaining: <white>" + o.remaining() + "x",
                    GuiTheme.MUTED + "Paying: " + GuiTheme.GOLD + MoneyUtil.format(sym, o.unitPriceCents()) + GuiTheme.MUTED + " each",
                    GuiTheme.MUTED + "Escrow Pool: " + GuiTheme.SUCCESS + MoneyUtil.format(sym, total),
                    GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━",
                    isOwn ? GuiTheme.DANGER + "▸ Click to cancel & refund escrow" : GuiTheme.SUCCESS + "▸ Click to fill from inventory"
            );
        }
        return GuiTheme.borderDark();
    }

    @Override
    protected void onEntryClick(Player viewer, Object raw, InventoryClickEvent event) {
        if (raw instanceof ShopCatalog.ShopItem item) {
            playClick(viewer);
            if (event.isRightClick()) {
                int ownedBatches = countPlainMaterial(viewer, item.material()) / item.amount();
                if (ownedBatches <= 0) {
                    playError(viewer);
                    viewer.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "You need at least " + item.amount() + "x plain " + prettify(item.material().name()) + " to sell."));
                    return;
                }
                manager.push(viewer, new TradeQuantityMenu(
                        manager,
                        TradeQuantityMenu.Mode.SELL,
                        prettify(item.material().name()) + " (" + item.amount() + "x)",
                        item.material(),
                        economy.symbol(),
                        ownedBatches,
                        qty -> Math.round(dynamicMarket.adjustedSellPrice(item.key(), item.baseSellCents()) * qty * unstable.getWorldEconomyMultiplier(viewer.getWorld().getName())),
                        (p, qty) -> {
                            int totalItems = qty * item.amount();
                            if (countPlainMaterial(p, item.material()) < totalItems) return false;
                            double wm = unstable.getWorldEconomyMultiplier(p.getWorld().getName());
                            long payout = Math.round(dynamicMarket.adjustedSellPrice(item.key(), item.baseSellCents()) * qty * wm);
                            if (!dynamicMarket.consumeDailySellCap(p, payout)) {
                                p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Daily shop sell cap reached! Remaining: <white>" + MoneyUtil.format(economy.symbol(), dynamicMarket.getRemainingDailySellCap(p))));
                                return false;
                            }
                            removePlainMaterial(p, item.material(), totalItems);
                            economy.deposit(p.getUniqueId(), payout, "shop:sell:" + item.key());
                            dynamicMarket.recordSell(item.key(), qty);
                            p.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "Sold " + totalItems + "x " + prettify(item.material().name()) + " for " + GuiTheme.GOLD + MoneyUtil.format(economy.symbol(), payout)));
                            return true;
                        }
                ));
            } else {
                long unitBatch = dynamicMarket.adjustedBuyPrice(item.key(), item.baseBuyCents());
                int maxAfford = unitBatch <= 0 ? 32 : (int) Math.min(32L, economy.getBalance(viewer.getUniqueId()) / unitBatch);
                if (maxAfford <= 0) {
                    playError(viewer);
                    viewer.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Insufficient balance for this item."));
                    return;
                }
                manager.push(viewer, new TradeQuantityMenu(
                        manager,
                        TradeQuantityMenu.Mode.BUY,
                        prettify(item.material().name()) + " (" + item.amount() + "x)",
                        item.material(),
                        economy.symbol(),
                        maxAfford,
                        qty -> dynamicMarket.adjustedBuyPrice(item.key(), item.baseBuyCents()) * qty,
                        (p, qty) -> {
                            long cost = dynamicMarket.adjustedBuyPrice(item.key(), item.baseBuyCents()) * qty;
                            if (!economy.withdraw(p.getUniqueId(), cost, "shop:buy:" + item.key())) {
                                p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Insufficient funds!"));
                                return false;
                            }
                            int totalItems = qty * item.amount();
                            int maxStack = Math.max(1, item.material().getMaxStackSize());
                            while (totalItems > 0) {
                                int batch = Math.min(totalItems, maxStack);
                                mailbox.deliverOrMail(p, new ItemStack(item.material(), batch), "Shop Purchase");
                                totalItems -= batch;
                            }
                            dynamicMarket.recordBuy(item.key(), qty);
                            p.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "Purchased " + (qty * item.amount()) + "x " + prettify(item.material().name()) + " for " + GuiTheme.GOLD + MoneyUtil.format(economy.symbol(), cost)));
                            return true;
                        }
                ));
            }
            return;
        }
        if (raw instanceof AuctionService.Listing l) {
            if (event.isRightClick() && l.currentBidCents() > 0 && !l.sellerUuid().equals(viewer.getUniqueId())) {
                playClick(viewer);
                manager.preserveStackForInput(viewer, "Enter bid amount for Auction #" + l.id() + " (Current: " + MoneyUtil.format(economy.symbol(), l.currentBidCents()) + "):", txt -> {
                    long bid = MoneyUtil.parseCents(txt);
                    String err = auctions.placeBid(viewer, l.id(), bid);
                    if (err == null) {
                        viewer.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "Placed bid of " + GuiTheme.GOLD + MoneyUtil.format(economy.symbol(), bid) + GuiTheme.SUCCESS + " on Auction #" + l.id() + "!"));
                    } else {
                        viewer.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
                    }
                    manager.reopenCurrent(viewer);
                });
                return;
            }
            String err = auctions.buyoutListing(viewer, l.id());
            if ("CANCELLED".equals(err)) {
                playClick(viewer);
                viewer.sendMessage(GuiTheme.mm(GuiTheme.GOLD + "Cancelled listing #" + l.id() + " and returned item."));
            } else if (err == null) {
                playSuccess(viewer);
                viewer.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "Purchased auction #" + l.id() + " for " + GuiTheme.GOLD + MoneyUtil.format(economy.symbol(), l.buyoutCents())));
            } else {
                playError(viewer);
                viewer.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
            }
            refresh(viewer);
            return;
        }
        if (raw instanceof OrdersService.BuyOrder o) {
            String res = orders.fillOrCancel(viewer, o.id());
            if ("CANCELLED".equals(res)) {
                playClick(viewer);
                viewer.sendMessage(GuiTheme.mm(GuiTheme.GOLD + "Cancelled order #" + o.id() + " and refunded escrow."));
            } else if (res.startsWith("FILLED:")) {
                String[] parts = res.split(":");
                playSuccess(viewer);
                viewer.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "Filled " + parts[1] + "x for " + GuiTheme.GOLD + MoneyUtil.format(economy.symbol(), Long.parseLong(parts[2]))));
            } else {
                playError(viewer);
                viewer.sendMessage(GuiTheme.mm(GuiTheme.DANGER + res));
            }
            refresh(viewer);
        }
    }

    @Override
    protected void renderChrome(Player viewer, int currentPage, int totalPages) {
        setSlot(1, GuiTheme.button(Material.EMERALD, GuiTheme.SUCCESS + "<bold>Dynamic Shop</bold>", activeTab == Tab.SHOP,
                GuiTheme.MUTED + "Supply & demand + Volatile Deals."), e -> {
            activeTab = Tab.SHOP; page = 0; playClick(viewer); refresh(viewer);
        });
        setSlot(2, GuiTheme.button(Material.GOLD_INGOT, GuiTheme.GOLD + "<bold>Auction House</bold>", activeTab == Tab.AUCTIONS,
                GuiTheme.MUTED + "/ah sell <buyNow> [startBid]"), e -> {
            activeTab = Tab.AUCTIONS; page = 0; playClick(viewer); refresh(viewer);
        });
        setSlot(3, GuiTheme.button(Material.WRITABLE_BOOK, GuiTheme.ACCENT + "<bold>Buy Orders</bold>", activeTab == Tab.ORDERS,
                GuiTheme.MUTED + "/orders create <item> <amt> <price>"), e -> {
            activeTab = Tab.ORDERS; page = 0; playClick(viewer); refresh(viewer);
        });

        if (activeTab == Tab.SHOP) {
            List<ShopCatalog.Category> cats = catalog.getCategories();
            for (int i = 0; i < Math.min(4, cats.size()); i++) {
                ShopCatalog.Category cat = cats.get(i);
                boolean active = cat.id().equals(selectedCategoryId) && searchFilter.isEmpty();
                setSlot(5 + i, GuiTheme.button(cat.icon(), cat.display(), active,
                        active ? GuiTheme.SUCCESS + "● Selected Category" : GuiTheme.MUTED + "Click to view category."), e -> {
                    selectedCategoryId = cat.id(); searchFilter = ""; page = 0; playClick(viewer); refresh(viewer);
                });
            }
        } else if (activeTab == Tab.AUCTIONS) {
            // Smart /ah Category Tabs (Armor, Weapons, Spawners, Artifacts; click active to reset to ALL)
            setSlot(5, GuiTheme.button(Material.DIAMOND_CHESTPLATE, GuiTheme.ACCENT + "Armor", auctionCategory == AuctionCategory.ARMOR,
                    GuiTheme.MUTED + "Filter helmets, chestplates, leggings, boots & elytras."), e -> {
                auctionCategory = (auctionCategory == AuctionCategory.ARMOR) ? AuctionCategory.ALL : AuctionCategory.ARMOR;
                page = 0; playClick(viewer); refresh(viewer);
            });
            setSlot(6, GuiTheme.button(Material.NETHERITE_SWORD, GuiTheme.DANGER + "Weapons & Tools", auctionCategory == AuctionCategory.WEAPONS,
                    GuiTheme.MUTED + "Filter swords, axes, bows, maces & tridents."), e -> {
                auctionCategory = (auctionCategory == AuctionCategory.WEAPONS) ? AuctionCategory.ALL : AuctionCategory.WEAPONS;
                page = 0; playClick(viewer); refresh(viewer);
            });
            setSlot(7, GuiTheme.button(Material.SPAWNER, GuiTheme.GOLD + "Spawners", auctionCategory == AuctionCategory.SPAWNERS,
                    GuiTheme.MUTED + "Filter stackable raidable mob spawners."), e -> {
                auctionCategory = (auctionCategory == AuctionCategory.SPAWNERS) ? AuctionCategory.ALL : AuctionCategory.SPAWNERS;
                page = 0; playClick(viewer); refresh(viewer);
            });
            setSlot(8, GuiTheme.button(Material.MACE, GuiTheme.UNSTABLE + "Artifacts & Relics", auctionCategory == AuctionCategory.ARTIFACTS,
                    GuiTheme.MUTED + "Filter 1-of-1 Artifacts, Totems & Contraband."), e -> {
                auctionCategory = (auctionCategory == AuctionCategory.ARTIFACTS) ? AuctionCategory.ALL : AuctionCategory.ARTIFACTS;
                page = 0; playClick(viewer); refresh(viewer);
            });
            // Sort Toggle Button (slot 48)
            String sortName = switch (auctionSort) {
                case LOWEST_PRICE -> "Lowest Price";
                case ENDING_SOON -> "Ending Soon";
                case NEWEST -> "Newest First";
            };
            setSlot(48, GuiTheme.button(Material.HOPPER, GuiTheme.GOLD + "<bold>Sort: " + sortName + "</bold>", true,
                    GuiTheme.MUTED + "Category: <white>" + auctionCategory.name(),
                    GuiTheme.ACCENT + "▸ Click to cycle sort order"), e -> {
                AuctionSort[] vals = AuctionSort.values();
                auctionSort = vals[(auctionSort.ordinal() + 1) % vals.length];
                page = 0; playClick(viewer); refresh(viewer);
            });
        } else if (activeTab == Tab.ORDERS) {
            // 1-Click Anvil Buy Order Creator (no long /orders create command needed!)
            setSlot(7, GuiTheme.button(Material.ANVIL, GuiTheme.SUCCESS + "<bold>+ Create Buy Order</bold>", true,
                    GuiTheme.MUTED + "Hold any item in your hand and click to set",
                    GuiTheme.MUTED + "Quantity & Unit Price via Anvil Input GUI!"), e -> {
                ItemStack hand = viewer.getInventory().getItemInMainHand();
                if (hand.getType().isAir() || !hand.getType().isItem()) {
                    playError(viewer);
                    viewer.sendActionBar(GuiTheme.mm(GuiTheme.DANGER + "Hold the item you want to buy in your main hand!"));
                    return;
                }
                Material targetMat = hand.getType();
                playClick(viewer);
                manager.preserveStackForInput(viewer, "Order Quantity (1-2304)", txtQty -> {
                    int qty;
                    try { qty = Integer.parseInt(txtQty.trim()); } catch (NumberFormatException ex) { qty = -1; }
                    if (qty <= 0 || qty > 2304) {
                        viewer.sendActionBar(GuiTheme.mm(GuiTheme.DANGER + "Invalid quantity (1-2304)."));
                        manager.reopenCurrent(viewer);
                        return;
                    }
                    int finalQty = qty;
                    manager.preserveStackForInput(viewer, "Unit Price (e.g. 500)", txtPrice -> {
                        long unitCents = MoneyUtil.parseCents(txtPrice.trim());
                        String err = orders.createOrder(viewer, targetMat, finalQty, unitCents);
                        if (err == null) {
                            playPurchase(viewer);
                            viewer.sendActionBar(GuiTheme.mm(GuiTheme.SUCCESS + "✔ Created Buy Order for " + finalQty + "x " + prettify(targetMat.name()) + "!"));
                        } else {
                            playError(viewer);
                            viewer.sendActionBar(GuiTheme.mm(GuiTheme.DANGER + err));
                        }
                        manager.reopenCurrent(viewer);
                    });
                });
            });
        }

        // Search Button (46)
        setSlot(46, GuiTheme.button(Material.SPYGLASS, GuiTheme.ACCENT + "Search Filter", !searchFilter.isEmpty(),
                searchFilter.isEmpty() ? GuiTheme.MUTED + "Click to search across ALL categories." : GuiTheme.GOLD + "Active: <white>" + searchFilter,
                GuiTheme.MUTED + "Right-click to clear filter."), e -> {
            playClick(viewer);
            if (e.isRightClick()) {
                searchFilter = "";
                page = 0;
                refresh(viewer);
            } else {
                manager.preserveStackForInput(viewer, "Enter item search keyword:", txt -> {
                    searchFilter = txt.trim();
                    page = 0;
                    manager.reopenCurrent(viewer);
                });
            }
        });

        // Switch to Native Dialog UI (47)
        setSlot(47, GuiTheme.button(Material.AMETHYST_SHARD, GuiTheme.PRIMARY + "<bold>★ Switch to Dialog UI</bold>", true,
                GuiTheme.MUTED + "Open the modern 1.21.11 Native Dialog Market!"), e -> {
            Plugin p = Bukkit.getPluginManager().getPlugin("FracturedSMP");
            if (p instanceof FracturedSMPPlugin fs) {
                fs.getSettings().setUiMode(viewer.getUniqueId(), SettingsService.UiMode.DIALOG);
                Bukkit.getScheduler().runTask(fs, () -> {
                    viewer.closeInventory();
                    fs.getDialogMenus().openMarketHome(viewer);
                });
            }
        });

        // Balance Display (49)
        long bal = economy.getBalance(viewer.getUniqueId());
        setSlot(49, GuiTheme.button(Material.SUNFLOWER, GuiTheme.GOLD + "Your Balance", false,
                "<white>" + MoneyUtil.format(economy.symbol(), bal),
                GuiTheme.MUTED + "Page " + currentPage + " / " + totalPages));

        // SellBox Shortcut (52)
        setSlot(52, GuiTheme.button(Material.HOPPER, GuiTheme.GOLD + "Open Sell Box", false,
                GuiTheme.MUTED + "Drag & drop bulk items for instant payout."), e -> {
            playClick(viewer);
            manager.push(viewer, new SellBoxMenu(manager, catalog, dynamicMarket, economy, mailbox, unstable));
        });

        // Mailbox Shortcut (53)
        int unread = mailbox.count(viewer.getUniqueId());
        setSlot(53, GuiTheme.button(Material.CHEST_MINECART, GuiTheme.ACCENT + "Expired & Mailbox (" + unread + ")", unread > 0,
                GuiTheme.MUTED + "Recover expired auctions, won items & filled orders."), e -> {
            playClick(viewer);
            manager.push(viewer, new MailboxMenu(manager, mailbox));
        });
    }


    private static boolean matchesAuctionCategory(ItemStack item, AuctionCategory cat) {
        if (cat == AuctionCategory.ALL || item == null) return true;
        String name = item.getType().name();
        return switch (cat) {
            case ALL -> true;
            case ARMOR -> name.endsWith("_HELMET") || name.endsWith("_CHESTPLATE") || name.endsWith("_LEGGINGS")
                    || name.endsWith("_BOOTS") || item.getType() == Material.ELYTRA || item.getType() == Material.SHIELD;
            case WEAPONS -> name.endsWith("_SWORD") || name.endsWith("_AXE") || name.endsWith("_PICKAXE")
                    || item.getType() == Material.BOW || item.getType() == Material.CROSSBOW
                    || item.getType() == Material.TRIDENT || item.getType() == Material.MACE;
            case SPAWNERS -> item.getType() == Material.SPAWNER;
            case ARTIFACTS -> (item.hasItemMeta() && item.getItemMeta().hasCustomModelData())
                    || item.getType() == Material.TOTEM_OF_UNDYING || item.getType() == Material.BEACON
                    || item.getType() == Material.DRAGON_EGG || item.getType() == Material.RECOVERY_COMPASS;
        };
    }

    private static String formatDuration(long secs) {
        if (secs >= 3600) return (secs / 3600) + "h " + ((secs % 3600) / 60) + "m";
        if (secs >= 60) return (secs / 60) + "m " + (secs % 60) + "s";
        return secs + "s";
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
