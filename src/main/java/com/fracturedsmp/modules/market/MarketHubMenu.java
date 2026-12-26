package com.fracturedsmp.modules.market;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.core.ui.MenuManager;
import com.fracturedsmp.core.ui.PaginatedReactiveMenu;
import com.fracturedsmp.economy.DynamicMarketEngine;
import com.fracturedsmp.economy.EconomyService;
import com.fracturedsmp.economy.MoneyUtil;
import com.fracturedsmp.modules.mailbox.MailboxMenu;
import com.fracturedsmp.modules.mailbox.MailboxService;
import com.fracturedsmp.modules.settings.SettingsService;
import com.fracturedsmp.modules.unstable.BlackMarketMenu;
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

/**
 * 100% Player-Driven Market Hub (Admin Server Shop removed):
 *  - Tab 1 (Default): Escrow-Backed Player Buy Orders (/orders)
 *  - Tab 2: Player Auction House (/ah)
 *  - Direct shortcuts to Rotating Black Market (/bm) & Mailbox (/mailbox)
 */
public final class MarketHubMenu extends PaginatedReactiveMenu<Object> {
    public enum Tab { ORDERS, AUCTIONS }
    public enum AuctionCategory { ALL, ARMOR, WEAPONS, SPAWNERS, ARTIFACTS }
    public enum AuctionSort { LOWEST_PRICE, ENDING_SOON, NEWEST }

    private final DynamicMarketEngine ecoBoosts;
    private final EconomyService economy;
    private final AuctionService auctions;
    private final OrdersService orders;
    private final MailboxService mailbox;
    private final UnstableModule unstable;

    private Tab activeTab;
    private String searchFilter = "";
    private OrdersService.SortMode orderSort = OrdersService.SortMode.HIGHEST_UNIT_PRICE;
    private AuctionCategory auctionCategory = AuctionCategory.ALL;
    private AuctionSort auctionSort = AuctionSort.LOWEST_PRICE;

    public MarketHubMenu(
            MenuManager manager,
            DynamicMarketEngine ecoBoosts,
            EconomyService economy,
            AuctionService auctions,
            OrdersService orders,
            MailboxService mailbox,
            UnstableModule unstable,
            Tab initialTab
    ) {
        super(manager, GuiTheme.mm(GuiTheme.PRIMARY + "<bold>Player Exchange · Orders & AH</bold>"));
        this.ecoBoosts = ecoBoosts;
        this.economy = economy;
        this.auctions = auctions;
        this.orders = orders;
        this.mailbox = mailbox;
        this.unstable = unstable;
        this.activeTab = initialTab == null ? Tab.ORDERS : initialTab;
    }

    @Override
    public boolean isLiveTicking() { return true; }

    @Override
    public int refreshIntervalTicks() { return 40; }

    @Override
    protected List<Object> getEntries(Player viewer) {
        List<Object> list = new ArrayList<>();
        String q = searchFilter.toLowerCase(Locale.ROOT);
        if (activeTab == Tab.ORDERS) {
            for (OrdersService.BuyOrder o : orders.getActiveOrders(orderSort)) {
                if (q.isEmpty()
                        || o.material().name().toLowerCase(Locale.ROOT).contains(q)
                        || prettify(o.material().name()).toLowerCase(Locale.ROOT).contains(q)
                        || o.buyerName().toLowerCase(Locale.ROOT).contains(q)) {
                    list.add(o);
                }
            }
        } else {
            List<AuctionService.Listing> filtered = new ArrayList<>();
            for (AuctionService.Listing l : auctions.getActiveListings()) {
                if (!matchesAuctionCategory(l.item(), auctionCategory)) continue;
                if (q.isEmpty()
                        || l.item().getType().name().toLowerCase(Locale.ROOT).contains(q)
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
        return list;
    }

    @Override
    protected ItemStack renderEntry(Player viewer, Object raw) {
        String sym = economy.symbol();
        if (raw instanceof OrdersService.BuyOrder o) {
            boolean isOwn = o.buyerUuid().equals(viewer.getUniqueId());
            long total = o.totalEscrowCents();
            int playerHas = countPlainMaterial(viewer, o.material());
            boolean zeroTax = ecoBoosts != null && ecoBoosts.isZeroTaxActive();
            return GuiTheme.button(
                    o.material(),
                    GuiTheme.ACCENT + "<bold>Buying: </bold><white>" + prettify(o.material().name()),
                    playerHas > 0 && !isOwn,
                    GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━",
                    GuiTheme.MUTED + "Buyer: <white>" + o.buyerName(),
                    GuiTheme.MUTED + "Remaining: <white>" + o.remaining() + "x",
                    GuiTheme.MUTED + "Paying: " + GuiTheme.GOLD + MoneyUtil.format(sym, o.unitPriceCents()) + GuiTheme.MUTED + " each",
                    GuiTheme.MUTED + "Escrow Pool: " + GuiTheme.SUCCESS + MoneyUtil.format(sym, total),
                    GuiTheme.MUTED + "In Your Inventory: " + (playerHas > 0 ? GuiTheme.SUCCESS + playerHas + "x ready!" : GuiTheme.DARK + "0x"),
                    zeroTax ? GuiTheme.SUCCESS + "★ 0% Tax Boost Active!" : GuiTheme.MUTED + "Reward: +25 Clan XP on fill",
                    GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━",
                    isOwn ? GuiTheme.DANGER + "▸ Click to cancel & refund escrow" : GuiTheme.SUCCESS + "▸ Click to fill from inventory"
            );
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
        return GuiTheme.borderDark();
    }

    @Override
    protected void onEntryClick(Player viewer, Object raw, InventoryClickEvent event) {
        if (raw instanceof OrdersService.BuyOrder o) {
            String res = orders.fillOrCancel(viewer, o.id());
            if ("CANCELLED".equals(res)) {
                playClick(viewer);
                viewer.sendMessage(GuiTheme.mm(GuiTheme.GOLD + "Cancelled order #" + o.id() + " and refunded escrow."));
            } else if (res.startsWith("FILLED:")) {
                String[] parts = res.split(":");
                playPurchase(viewer);
                viewer.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "✔ Filled <white>" + parts[1] + "x</white> for "
                        + GuiTheme.GOLD + MoneyUtil.format(economy.symbol(), Long.parseLong(parts[2])) + GuiTheme.ACCENT + " (+25 Clan XP)!"));
            } else {
                playError(viewer);
                viewer.sendMessage(GuiTheme.mm(GuiTheme.DANGER + res));
            }
            refresh(viewer);
            return;
        }
        if (raw instanceof AuctionService.Listing l) {
            if (event.isRightClick() && l.currentBidCents() > 0 && !l.sellerUuid().equals(viewer.getUniqueId())) {
                playClick(viewer);
                manager.preserveStackForInput(viewer, "Bid for Auction #" + l.id() + ":", txt -> {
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
                playPurchase(viewer);
                viewer.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "Purchased auction #" + l.id() + " for " + GuiTheme.GOLD + MoneyUtil.format(economy.symbol(), l.buyoutCents())));
            } else {
                playError(viewer);
                viewer.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
            }
            refresh(viewer);
        }
    }

    @Override
    protected void renderChrome(Player viewer, int currentPage, int totalPages) {
        setSlot(1, GuiTheme.button(Material.WRITABLE_BOOK, GuiTheme.ACCENT + "<bold>📜 Player Buy Orders</bold>", activeTab == Tab.ORDERS,
                GuiTheme.MUTED + "100% Player-Driven Economy!",
                GuiTheme.MUTED + "Active Contracts: <white>" + orders.countActiveOrders()), e -> {
            activeTab = Tab.ORDERS; page = 0; playClick(viewer); refresh(viewer);
        });
        setSlot(2, GuiTheme.button(Material.GOLD_INGOT, GuiTheme.GOLD + "<bold>⚖ Auction House</bold>", activeTab == Tab.AUCTIONS,
                GuiTheme.MUTED + "List gear with /ah sell <buyNow> [startBid]"), e -> {
            activeTab = Tab.AUCTIONS; page = 0; playClick(viewer); refresh(viewer);
        });
        setSlot(3, GuiTheme.button(Material.BEACON, GuiTheme.UNSTABLE + "<bold>☠ Rotating Black Market</bold>", false,
                GuiTheme.MUTED + "Limited-stock illegal items & shards gear.",
                GuiTheme.MUTED + "Next Restock: <white>" + unstable.formattedRestockCountdown()), e -> {
            playClick(viewer);
            manager.push(viewer, new BlackMarketMenu(manager, unstable, economy));
        });

        if (activeTab == Tab.ORDERS) {
            // 1-Click Create Buy Order from Held Item (slot 6)
            setSlot(6, GuiTheme.button(Material.ANVIL, GuiTheme.SUCCESS + "<bold>+ Post Order (Held Item)</bold>", true,
                    GuiTheme.MUTED + "Hold any item and click to post a Buy Order",
                    GuiTheme.MUTED + "with custom Quantity & Unit Price!"), e -> {
                ItemStack hand = viewer.getInventory().getItemInMainHand();
                if (hand.getType().isAir() || !hand.getType().isItem()) {
                    playError(viewer);
                    viewer.sendActionBar(GuiTheme.mm(GuiTheme.DANGER + "Hold the item you want to buy, or click Quick-Post Popular Order!"));
                    return;
                }
                promptOrderForMaterial(viewer, hand.getType());
            });

            // Quick-Post Popular Order Preset Dialog (slot 7)
            setSlot(7, GuiTheme.button(Material.DIAMOND, GuiTheme.PRIMARY + "<bold>★ Quick-Post Popular Order</bold>", true,
                    GuiTheme.MUTED + "No item in hand needed! Pick Diamonds, Totems,",
                    GuiTheme.MUTED + "Obsidian, Crystals, Pearls & more!"), e -> {
                Plugin p = Bukkit.getPluginManager().getPlugin("FracturedSMP");
                if (p instanceof FracturedSMPPlugin fs) {
                    playClick(viewer);
                    Bukkit.getScheduler().runTask(fs, () -> {
                        viewer.closeInventory();
                        fs.getDialogMenus().openQuickOrderPickerDialog(viewer);
                    });
                }
            });

            // Sort Toggle for Orders (slot 8)
            String sortLabel = switch (orderSort) {
                case HIGHEST_UNIT_PRICE -> "Highest Unit Price";
                case LARGEST_ESCROW -> "Largest Escrow Pool";
                case MOST_NEEDED -> "Most Quantity Needed";
            };
            setSlot(8, GuiTheme.button(Material.HOPPER, GuiTheme.GOLD + "<bold>Sort: " + sortLabel + "</bold>", false,
                    GuiTheme.ACCENT + "▸ Click to cycle order sort"), e -> {
                OrdersService.SortMode[] vals = OrdersService.SortMode.values();
                orderSort = vals[(orderSort.ordinal() + 1) % vals.length];
                page = 0; playClick(viewer); refresh(viewer);
            });
        } else {
            // Smart /ah Category Filters (slots 5..8)
            setSlot(5, GuiTheme.button(Material.DIAMOND_CHESTPLATE, GuiTheme.ACCENT + "Armor", auctionCategory == AuctionCategory.ARMOR,
                    GuiTheme.MUTED + "Filter armor, shields & elytras."), e -> {
                auctionCategory = (auctionCategory == AuctionCategory.ARMOR) ? AuctionCategory.ALL : AuctionCategory.ARMOR;
                page = 0; playClick(viewer); refresh(viewer);
            });
            setSlot(6, GuiTheme.button(Material.NETHERITE_SWORD, GuiTheme.DANGER + "Weapons & Tools", auctionCategory == AuctionCategory.WEAPONS,
                    GuiTheme.MUTED + "Filter swords, axes, bows, maces & tools."), e -> {
                auctionCategory = (auctionCategory == AuctionCategory.WEAPONS) ? AuctionCategory.ALL : AuctionCategory.WEAPONS;
                page = 0; playClick(viewer); refresh(viewer);
            });
            setSlot(7, GuiTheme.button(Material.SPAWNER, GuiTheme.GOLD + "Spawners", auctionCategory == AuctionCategory.SPAWNERS,
                    GuiTheme.MUTED + "Filter stackable raidable mob spawners."), e -> {
                auctionCategory = (auctionCategory == AuctionCategory.SPAWNERS) ? AuctionCategory.ALL : AuctionCategory.SPAWNERS;
                page = 0; playClick(viewer); refresh(viewer);
            });
            setSlot(8, GuiTheme.button(Material.MACE, GuiTheme.UNSTABLE + "Artifacts & BM", auctionCategory == AuctionCategory.ARTIFACTS,
                    GuiTheme.MUTED + "Filter 1-of-1 Artifacts, Totems & Contraband."), e -> {
                auctionCategory = (auctionCategory == AuctionCategory.ARTIFACTS) ? AuctionCategory.ALL : AuctionCategory.ARTIFACTS;
                page = 0; playClick(viewer); refresh(viewer);
            });

            String sortName = switch (auctionSort) {
                case LOWEST_PRICE -> "Lowest Price";
                case ENDING_SOON -> "Ending Soon";
                case NEWEST -> "Newest First";
            };
            setSlot(51, GuiTheme.button(Material.HOPPER, GuiTheme.GOLD + "<bold>Sort: " + sortName + "</bold>", true,
                    GuiTheme.MUTED + "Category: <white>" + auctionCategory.name(),
                    GuiTheme.ACCENT + "▸ Click to cycle sort order"), e -> {
                AuctionSort[] vals = AuctionSort.values();
                auctionSort = vals[(auctionSort.ordinal() + 1) % vals.length];
                page = 0; playClick(viewer); refresh(viewer);
            });
        }

        // Search Button (46)
        setSlot(46, GuiTheme.button(Material.SPYGLASS, GuiTheme.ACCENT + "Search Filter", !searchFilter.isEmpty(),
                searchFilter.isEmpty() ? GuiTheme.MUTED + "Click to search orders/auctions." : GuiTheme.GOLD + "Active: <white>" + searchFilter,
                GuiTheme.MUTED + "Right-click to clear filter."), e -> {
            playClick(viewer);
            if (e.isRightClick()) {
                searchFilter = ""; page = 0; refresh(viewer);
            } else {
                manager.preserveStackForInput(viewer, "Enter item or player search:", txt -> {
                    searchFilter = txt.trim();
                    page = 0;
                    manager.reopenCurrent(viewer);
                });
            }
        });

        // Switch to Native Dialog UI (47)
        setSlot(47, GuiTheme.button(Material.AMETHYST_SHARD, GuiTheme.PRIMARY + "<bold>★ Switch to Dialog UI</bold>", true,
                GuiTheme.MUTED + "Open the modern 1.21.11 Native Dialog Exchange!"), e -> {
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
                GuiTheme.MUTED + "Economy: " + GuiTheme.SUCCESS + ecoBoosts.getActiveBoostSummary(),
                GuiTheme.MUTED + "Page " + currentPage + " / " + totalPages));

        // Mailbox Shortcut (53)
        int unread = mailbox.count(viewer.getUniqueId());
        setSlot(53, GuiTheme.button(Material.CHEST_MINECART, GuiTheme.ACCENT + "Expired & Mailbox (" + unread + ")", unread > 0,
                GuiTheme.MUTED + "Claim won auctions, filled orders & deliveries."), e -> {
            playClick(viewer);
            manager.push(viewer, new MailboxMenu(manager, mailbox));
        });
    }

    private void promptOrderForMaterial(Player viewer, Material targetMat) {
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
    }

    private static int countPlainMaterial(Player p, Material mat) {
        int count = 0;
        for (ItemStack s : p.getInventory().getStorageContents()) {
            if (s != null && s.getType() == mat && !s.hasItemMeta()) count += s.getAmount();
        }
        return count;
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
