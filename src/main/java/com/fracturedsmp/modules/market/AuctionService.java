package com.fracturedsmp.modules.market;

import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.economy.DynamicMarketEngine;
import com.fracturedsmp.economy.EconomyService;
import com.fracturedsmp.economy.MoneyUtil;
import com.fracturedsmp.modules.mailbox.MailboxService;
import com.fracturedsmp.modules.notifications.OfflineNotificationService;
import com.fracturedsmp.storage.DatabaseManager;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class AuctionService {
    public record Listing(
            long id,
            UUID sellerUuid,
            String sellerName,
            ItemStack item,
            long buyoutCents,
            long currentBidCents,
            UUID highestBidderUuid,
            String highestBidderName,
            long expiresAt
    ) {}

    private final Plugin plugin;
    private final DatabaseManager db;
    private final EconomyService economy;
    private final MailboxService mailbox;
    private OfflineNotificationService offlineNotify;
    private DynamicMarketEngine ecoBoosts;
    private final Object lock = new Object();

    public AuctionService(Plugin plugin, DatabaseManager db, EconomyService economy, MailboxService mailbox) {
        this.plugin = plugin;
        this.db = db;
        this.economy = economy;
        this.mailbox = mailbox;
    }

    public void setOfflineNotify(OfflineNotificationService offlineNotify) { this.offlineNotify = offlineNotify; }
    public void setEcoBoosts(DynamicMarketEngine ecoBoosts) { this.ecoBoosts = ecoBoosts; }

    public String createListing(Player seller, ItemStack item, long buyoutCents, long startBidCents) {
        if (item == null || item.getType().isAir()) return "Hold an item in your main hand to list it.";
        if (buyoutCents <= 0) return "Buy-Now price must be greater than zero.";
        long effectiveStartBid = (startBidCents > 0 && startBidCents < buyoutCents) ? startBidCents : 0L;

        int maxListings = plugin.getConfig().getInt("economy.max-auctions-per-player", 15);
        boolean zeroTax = ecoBoosts != null && ecoBoosts.isZeroTaxActive();
        double taxPct = zeroTax ? 0.0 : plugin.getConfig().getDouble("economy.auction-tax-percent", 3.0);
        long taxCents = Math.round(buyoutCents * (taxPct / 100.0));

        synchronized (lock) {
            if (countActiveBy(seller.getUniqueId()) >= maxListings) {
                return "You reached the maximum of " + maxListings + " active listings.";
            }
            if (taxCents > 0 && !economy.withdraw(seller.getUniqueId(), taxCents, "auction:listing-tax")) {
                return "You need " + MoneyUtil.format(economy.symbol(), taxCents) + " to cover the listing tax.";
            }
            long now = System.currentTimeMillis();
            long durationMs = plugin.getConfig().getLong("economy.auction-duration-hours", 48) * 3600_000L;

            try (Connection c = db.getConnection();
                 PreparedStatement ps = c.prepareStatement("INSERT INTO auctions (seller_uuid, seller_name, item_b64, buyout_cents, current_bid_cents, highest_bidder_uuid, highest_bidder_name, created_at, expires_at, active) VALUES (?, ?, ?, ?, ?, NULL, NULL, ?, ?, ?)")) {
                ps.setString(1, seller.getUniqueId().toString());
                ps.setString(2, seller.getName());
                ps.setString(3, MailboxService.serialize(item));
                ps.setLong(4, buyoutCents);
                ps.setLong(5, effectiveStartBid);
                ps.setLong(6, now);
                ps.setLong(7, now + durationMs);
                ps.setBoolean(8, true);
                ps.executeUpdate();
                seller.getInventory().setItemInMainHand(null);
                return null;
            } catch (SQLException e) {
                return "Database error creating listing: " + e.getMessage();
            }
        }
    }

    public List<Listing> getActiveListings() {
        expireOldListings();
        List<Listing> list = new ArrayList<>();
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("SELECT id, seller_uuid, seller_name, item_b64, buyout_cents, current_bid_cents, highest_bidder_uuid, highest_bidder_name, expires_at FROM auctions WHERE active = ? ORDER BY created_at DESC")) {
            ps.setBoolean(1, true);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String bidUuidStr = rs.getString(7);
                    list.add(new Listing(
                            rs.getLong(1),
                            UUID.fromString(rs.getString(2)),
                            rs.getString(3),
                            MailboxService.deserialize(rs.getString(4)),
                            rs.getLong(5),
                            rs.getLong(6),
                            bidUuidStr == null ? null : UUID.fromString(bidUuidStr),
                            rs.getString(8),
                            rs.getLong(9)
                    ));
                }
            }
        } catch (SQLException e) {
            plugin.getLogger().warning("getActiveListings failed: " + e.getMessage());
        }
        return list;
    }

    public String placeBid(Player bidder, long listingId, long bidCents) {
        synchronized (lock) {
            try (Connection c = db.getConnection()) {
                Listing l = fetchOne(c, listingId);
                if (l == null) return "Listing is no longer available.";
                if (l.sellerUuid().equals(bidder.getUniqueId())) return "You cannot bid on your own auction.";
                if (l.currentBidCents() <= 0) return "This auction is Buy-Now only.";
                if (bidCents >= l.buyoutCents()) {
                    return buyoutListing(bidder, listingId);
                }
                double minInc = plugin.getConfig().getDouble("economy.auction-min-bid-increment-percent", 5.0);
                long minRequired = l.highestBidderUuid() == null
                        ? l.currentBidCents()
                        : Math.round(l.currentBidCents() * (1.0 + minInc / 100.0));
                if (bidCents < minRequired) {
                    return "Minimum bid is " + MoneyUtil.format(economy.symbol(), minRequired) + ".";
                }
                if (!economy.withdraw(bidder.getUniqueId(), bidCents, "auction:bid:" + listingId)) {
                    return "Insufficient funds for bid.";
                }
                // Refund previous highest bidder immediately
                if (l.highestBidderUuid() != null) {
                    economy.deposit(l.highestBidderUuid(), l.currentBidCents(), "auction:outbid-refund:" + listingId);
                    Player prev = Bukkit.getPlayer(l.highestBidderUuid());
                    if (prev != null) {
                        prev.sendMessage(GuiTheme.mm(GuiTheme.GOLD + "You were outbid on Auction #" + listingId + "! Your bid of " + MoneyUtil.format(economy.symbol(), l.currentBidCents()) + " was refunded."));
                    }
                }
                // Anti-snipe protection: extend timer if bid arrives in final seconds
                long now = System.currentTimeMillis();
                long snipeWindowMs = plugin.getConfig().getLong("economy.auction-snipe-window-seconds", 15) * 1000L;
                long extendMs = plugin.getConfig().getLong("economy.auction-snipe-extend-seconds", 30) * 1000L;
                long newExpiry = (l.expiresAt() - now <= snipeWindowMs) ? now + extendMs : l.expiresAt();

                try (PreparedStatement upd = c.prepareStatement("UPDATE auctions SET current_bid_cents = ?, highest_bidder_uuid = ?, highest_bidder_name = ?, expires_at = ? WHERE id = ?")) {
                    upd.setLong(1, bidCents);
                    upd.setString(2, bidder.getUniqueId().toString());
                    upd.setString(3, bidder.getName());
                    upd.setLong(4, newExpiry);
                    upd.setLong(5, listingId);
                    upd.executeUpdate();
                }
                return null;
            } catch (SQLException e) {
                return "Database error: " + e.getMessage();
            }
        }
    }

    public String buyoutListing(Player buyer, long listingId) {
        synchronized (lock) {
            try (Connection c = db.getConnection()) {
                Listing listing = fetchOne(c, listingId);
                if (listing == null) return "Listing is no longer available.";

                if (listing.sellerUuid().equals(buyer.getUniqueId())) {
                    if (listing.highestBidderUuid() != null) {
                        return "Cannot cancel an auction that already has active bids.";
                    }
                    deactivate(c, listingId);
                    mailbox.deliverOrMail(buyer, listing.item(), "Cancelled Auction #" + listingId);
                    return "CANCELLED";
                }

                if (!economy.withdraw(buyer.getUniqueId(), listing.buyoutCents(), "auction:buyout:" + listingId)) {
                    return "Insufficient funds.";
                }
                deactivate(c, listingId);
                if (listing.highestBidderUuid() != null) {
                    economy.deposit(listing.highestBidderUuid(), listing.currentBidCents(), "auction:buyout-refund:" + listingId);
                }
                economy.deposit(listing.sellerUuid(), listing.buyoutCents(), "auction:sold:" + listingId);
                if (offlineNotify != null) {
                    offlineNotify.notifyIfOffline(listing.sellerUuid(), "Your /ah <white>" + listing.item().getType().name().replace('_', ' ') + GuiTheme.MUTED + " sold to <white>" + buyer.getName() + GuiTheme.MUTED + " for " + GuiTheme.GOLD + MoneyUtil.format(economy.symbol(), listing.buyoutCents()));
                }
                mailbox.deliverOrMail(buyer, listing.item(), "Won Auction #" + listingId);
                return null;
            } catch (SQLException e) {
                return "Database error: " + e.getMessage();
            }
        }
    }

    private Listing fetchOne(Connection c, long listingId) throws SQLException {
        try (PreparedStatement sel = c.prepareStatement("SELECT id, seller_uuid, seller_name, item_b64, buyout_cents, current_bid_cents, highest_bidder_uuid, highest_bidder_name, expires_at FROM auctions WHERE id = ? AND active = ?")) {
            sel.setLong(1, listingId);
            sel.setBoolean(2, true);
            try (ResultSet rs = sel.executeQuery()) {
                if (rs.next()) {
                    String bUuid = rs.getString(7);
                    return new Listing(
                            rs.getLong(1),
                            UUID.fromString(rs.getString(2)),
                            rs.getString(3),
                            MailboxService.deserialize(rs.getString(4)),
                            rs.getLong(5),
                            rs.getLong(6),
                            bUuid == null ? null : UUID.fromString(bUuid),
                            rs.getString(8),
                            rs.getLong(9)
                    );
                }
            }
        }
        return null;
    }

    private void deactivate(Connection c, long id) throws SQLException {
        try (PreparedStatement upd = c.prepareStatement("UPDATE auctions SET active = ? WHERE id = ?")) {
            upd.setBoolean(1, false);
            upd.setLong(2, id);
            upd.executeUpdate();
        }
    }

    private int countActiveBy(UUID seller) {
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("SELECT COUNT(*) FROM auctions WHERE seller_uuid = ? AND active = ?")) {
            ps.setString(1, seller.toString());
            ps.setBoolean(2, true);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return rs.getInt(1);
            }
        } catch (SQLException ignored) {}
        return 0;
    }

    public void expireOldListings() {
        long now = System.currentTimeMillis();
        synchronized (lock) {
            try (Connection c = db.getConnection();
                 PreparedStatement ps = c.prepareStatement("SELECT id, seller_uuid, item_b64, current_bid_cents, highest_bidder_uuid FROM auctions WHERE active = ? AND expires_at <= ?")) {
                ps.setBoolean(1, true);
                ps.setLong(2, now);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        long id = rs.getLong(1);
                        UUID seller = UUID.fromString(rs.getString(2));
                        ItemStack item = MailboxService.deserialize(rs.getString(3));
                        long winningBid = rs.getLong(4);
                        String winnerStr = rs.getString(5);
                        deactivate(c, id);

                        if (winnerStr != null && winningBid > 0) {
                            UUID winner = UUID.fromString(winnerStr);
                            economy.deposit(seller, winningBid, "auction:bid-won:" + id);
                            if (offlineNotify != null) {
                                offlineNotify.notifyIfOffline(seller, "Your /ah <white>" + item.getType().name().replace('_', ' ') + GuiTheme.MUTED + " sold on bid for " + GuiTheme.GOLD + MoneyUtil.format(economy.symbol(), winningBid));
                                offlineNotify.notifyIfOffline(winner, "You won /ah bid for <white>" + item.getType().name().replace('_', ' ') + GuiTheme.MUTED + " — claim in /mailbox!");
                            }
                            mailbox.store(winner, item, "Won Auction Bid #" + id);
                        } else {
                            mailbox.store(seller, item, "Expired Auction #" + id);
                        }
                    }
                }
            } catch (SQLException ignored) {}
        }
    }
}
