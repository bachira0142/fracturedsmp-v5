package com.fracturedsmp.modules.market;

import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.economy.DynamicMarketEngine;
import com.fracturedsmp.economy.EconomyService;
import com.fracturedsmp.modules.mailbox.MailboxService;
import com.fracturedsmp.modules.notifications.OfflineNotificationService;
import com.fracturedsmp.modules.teams.TeamService;
import com.fracturedsmp.storage.DatabaseManager;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

public final class OrdersService {
    public enum SortMode { HIGHEST_UNIT_PRICE, LARGEST_ESCROW, MOST_NEEDED }
    public record BuyOrder(long id, UUID buyerUuid, String buyerName, Material material, int remaining, long unitPriceCents) {
        public long totalEscrowCents() {
            return (long) remaining * unitPriceCents;
        }
    }

    /** Popular SMP materials for 2-click Quick-Post Buy Orders (replaces admin /shop). */
    public static final List<Material> POPULAR_ORDER_MATERIALS = List.of(
            Material.DIAMOND,
            Material.NETHERITE_SCRAP,
            Material.ANCIENT_DEBRIS,
            Material.OBSIDIAN,
            Material.END_CRYSTAL,
            Material.TOTEM_OF_UNDYING,
            Material.GOLDEN_APPLE,
            Material.ENDER_PEARL,
            Material.GUNPOWDER,
            Material.BLAZE_ROD,
            Material.WIND_CHARGE,
            Material.SHULKER_SHELL,
            Material.EXPERIENCE_BOTTLE,
            Material.GLOWSTONE
    );

    private final Plugin plugin;
    private final DatabaseManager db;
    private final EconomyService economy;
    private final MailboxService mailbox;
    private DynamicMarketEngine ecoBoosts;
    private TeamService clans;
    private OfflineNotificationService offlineNotify;
    private final Object lock = new Object();

    public OrdersService(Plugin plugin, DatabaseManager db, EconomyService economy, MailboxService mailbox) {
        this.plugin = plugin;
        this.db = db;
        this.economy = economy;
        this.mailbox = mailbox;
    }

    public void setOfflineNotify(OfflineNotificationService offlineNotify) { this.offlineNotify = offlineNotify; }
    public void setEcoBoosts(DynamicMarketEngine ecoBoosts) { this.ecoBoosts = ecoBoosts; }
    public void setClans(TeamService clans) { this.clans = clans; }

    public String createOrder(Player buyer, Material mat, int amount, long unitPriceCents) {
        if (mat == null || mat.isAir() || !mat.isItem()) return "Invalid item material.";
        if (amount <= 0 || amount > 2304) return "Amount must be between 1 and 2304.";
        if (unitPriceCents <= 0) return "Unit price must be greater than 0.";
        long escrow = Math.multiplyExact((long) amount, unitPriceCents);

        synchronized (lock) {
            if (!economy.withdraw(buyer.getUniqueId(), escrow, "orders:escrow")) {
                return "Insufficient funds to lock escrow.";
            }
            try (Connection c = db.getConnection();
                 PreparedStatement ps = c.prepareStatement(
                         "INSERT INTO orders (buyer_uuid, buyer_name, material, remaining, unit_price_cents, created_at, active) VALUES (?, ?, ?, ?, ?, ?, ?)")) {
                ps.setString(1, buyer.getUniqueId().toString());
                ps.setString(2, buyer.getName());
                ps.setString(3, mat.name());
                ps.setInt(4, amount);
                ps.setLong(5, unitPriceCents);
                ps.setLong(6, System.currentTimeMillis());
                ps.setBoolean(7, true);
                ps.executeUpdate();
                return null;
            } catch (SQLException e) {
                economy.deposit(buyer.getUniqueId(), escrow, "orders:refund-error");
                return "Database error: " + e.getMessage();
            }
        }
    }

    public List<BuyOrder> getActiveOrders() {
        return getActiveOrders(SortMode.HIGHEST_UNIT_PRICE);
    }

    public List<BuyOrder> getActiveOrders(SortMode sortMode) {
        List<BuyOrder> list = new ArrayList<>();
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement(
                     "SELECT id, buyer_uuid, buyer_name, material, remaining, unit_price_cents FROM orders WHERE active = ? AND remaining > 0 ORDER BY unit_price_cents DESC")) {
            ps.setBoolean(1, true);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Material mat = Material.matchMaterial(rs.getString(4));
                    if (mat == null) continue;
                    list.add(new BuyOrder(rs.getLong(1), UUID.fromString(rs.getString(2)), rs.getString(3), mat, rs.getInt(5), rs.getLong(6)));
                }
            }
        } catch (SQLException e) {
            plugin.getLogger().warning("getActiveOrders failed: " + e.getMessage());
        }
        if (sortMode == SortMode.LARGEST_ESCROW) {
            list.sort(Comparator.comparingLong(BuyOrder::totalEscrowCents).reversed());
        } else if (sortMode == SortMode.MOST_NEEDED) {
            list.sort(Comparator.comparingInt(BuyOrder::remaining).reversed());
        }
        return list;
    }

    public int countActiveOrders() {
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("SELECT COUNT(*) FROM orders WHERE active = ? AND remaining > 0")) {
            ps.setBoolean(1, true);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return rs.getInt(1);
            }
        } catch (SQLException ignored) {}
        return 0;
    }

    public String fillOrCancel(Player actor, long orderId) {
        synchronized (lock) {
            try (Connection c = db.getConnection()) {
                BuyOrder order = null;
                try (PreparedStatement sel = c.prepareStatement(
                        "SELECT id, buyer_uuid, buyer_name, material, remaining, unit_price_cents FROM orders WHERE id = ? AND active = ?")) {
                    sel.setLong(1, orderId);
                    sel.setBoolean(2, true);
                    try (ResultSet rs = sel.executeQuery()) {
                        if (rs.next()) {
                            Material mat = Material.matchMaterial(rs.getString(4));
                            if (mat != null) {
                                order = new BuyOrder(rs.getLong(1), UUID.fromString(rs.getString(2)), rs.getString(3), mat, rs.getInt(5), rs.getLong(6));
                            }
                        }
                    }
                }
                if (order == null || order.remaining() <= 0) return "Order is no longer active.";

                if (order.buyerUuid().equals(actor.getUniqueId())) {
                    try (PreparedStatement upd = c.prepareStatement("UPDATE orders SET active = ?, remaining = 0 WHERE id = ?")) {
                        upd.setBoolean(1, false);
                        upd.setLong(2, orderId);
                        upd.executeUpdate();
                    }
                    long refund = (long) order.remaining() * order.unitPriceCents();
                    economy.deposit(actor.getUniqueId(), refund, "orders:cancel-refund:" + orderId);
                    return "CANCELLED";
                }

                int available = 0;
                for (ItemStack stack : actor.getInventory().getStorageContents()) {
                    if (stack != null && stack.getType() == order.material() && !stack.hasItemMeta()) {
                        available += stack.getAmount();
                    }
                }
                if (available <= 0) return "You don't have any plain " + order.material().name() + " to fill this order.";

                int fillQty = Math.min(available, order.remaining());
                removePlainMaterial(actor, order.material(), fillQty);

                int left = order.remaining() - fillQty;
                try (PreparedStatement upd = c.prepareStatement("UPDATE orders SET remaining = ?, active = ? WHERE id = ?")) {
                    upd.setInt(1, left);
                    upd.setBoolean(2, left > 0);
                    upd.setLong(3, orderId);
                    upd.executeUpdate();
                }

                long grossPayout = (long) fillQty * order.unitPriceCents();
                boolean zeroTax = ecoBoosts != null && ecoBoosts.isZeroTaxActive();
                double taxPct = zeroTax ? 0.0 : Math.clamp(plugin.getConfig().getDouble("economy.orders-tax-percent", 4.0), 0.0, 25.0);
                long netPayout = Math.max(1L, grossPayout - Math.round(grossPayout * (taxPct / 100.0)));

                // Apply capped event/booster bonus when Economic Fracture or Economy Booster is live
                if (ecoBoosts != null && ecoBoosts.getOrderFillBonusMultiplier() > 1.0) {
                    long bonus = Math.min(5_000_000L, Math.round(netPayout * (ecoBoosts.getOrderFillBonusMultiplier() - 1.0)));
                    netPayout += Math.max(0L, bonus);
                }

                economy.deposit(actor.getUniqueId(), netPayout, "orders:fill:" + orderId);

                // Award +25 Clan XP for participating in the player-driven order economy!
                if (clans != null) {
                    String clanName = clans.getPlayerTeam(actor.getUniqueId());
                    if (clanName != null) {
                        clans.addClanXp(clanName, 25L, "Filled Order #" + orderId);
                    }
                }

                int toMail = fillQty;
                int maxStack = order.material().getMaxStackSize();
                while (toMail > 0) {
                    int batch = Math.min(toMail, maxStack);
                    mailbox.store(order.buyerUuid(), new ItemStack(order.material(), batch), "Filled Order #" + orderId + " by " + actor.getName());
                    toMail -= batch;
                }
                if (offlineNotify != null) {
                    offlineNotify.notifyIfOffline(order.buyerUuid(),
                            "Your /orders contract for <white>" + fillQty + "x " + order.material().name().replace('_', ' ')
                                    + GuiTheme.MUTED + " was filled by <white>" + actor.getName() + GuiTheme.MUTED + " — claim in /mailbox!");
                }
                return "FILLED:" + fillQty + ":" + netPayout;
            } catch (SQLException e) {
                return "Database error: " + e.getMessage();
            }
        }
    }

    private void removePlainMaterial(Player player, Material mat, int amount) {
        int remaining = amount;
        ItemStack[] contents = player.getInventory().getStorageContents();
        for (int i = 0; i < contents.length && remaining > 0; i++) {
            ItemStack s = contents[i];
            if (s != null && s.getType() == mat && !s.hasItemMeta()) {
                int take = Math.min(remaining, s.getAmount());
                s.setAmount(s.getAmount() - take);
                if (s.getAmount() <= 0) contents[i] = null;
                remaining -= take;
            }
        }
        player.getInventory().setStorageContents(contents);
    }
}
