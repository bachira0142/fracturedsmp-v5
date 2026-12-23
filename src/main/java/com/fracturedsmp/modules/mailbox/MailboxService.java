package com.fracturedsmp.modules.mailbox;

import com.fracturedsmp.storage.DatabaseManager;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class MailboxService {
    public record MailItem(long id, ItemStack item, String reason, long createdAt) {}

    private final Plugin plugin;
    private final DatabaseManager db;

    public MailboxService(Plugin plugin, DatabaseManager db) {
        this.plugin = plugin;
        this.db = db;
    }

    public static String serialize(ItemStack item) {
        return Base64.getEncoder().encodeToString(item.serializeAsBytes());
    }

    public static ItemStack deserialize(String b64) {
        return ItemStack.deserializeBytes(Base64.getDecoder().decode(b64));
    }

    public void deliverOrMail(Player player, ItemStack item, String reason) {
        Map<Integer, ItemStack> overflow = player.getInventory().addItem(item.clone());
        for (ItemStack rem : overflow.values()) {
            store(player.getUniqueId(), rem, reason);
        }
    }

    public void store(UUID owner, ItemStack item, String reason) {
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("INSERT INTO mailbox (owner_uuid, item_b64, reason, created_at) VALUES (?, ?, ?, ?)")) {
            ps.setString(1, owner.toString());
            ps.setString(2, serialize(item));
            ps.setString(3, reason);
            ps.setLong(4, System.currentTimeMillis());
            ps.executeUpdate();
        } catch (SQLException e) {
            plugin.getLogger().warning("Mailbox store failed: " + e.getMessage());
        }
    }

    public List<MailItem> getItems(UUID owner) {
        List<MailItem> list = new ArrayList<>();
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("SELECT id, item_b64, reason, created_at FROM mailbox WHERE owner_uuid = ? ORDER BY created_at DESC")) {
            ps.setString(1, owner.toString());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(new MailItem(rs.getLong(1), deserialize(rs.getString(2)), rs.getString(3), rs.getLong(4)));
                }
            }
        } catch (SQLException e) {
            plugin.getLogger().warning("Mailbox fetch failed: " + e.getMessage());
        }
        return list;
    }

    public int count(UUID owner) {
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("SELECT COUNT(*) FROM mailbox WHERE owner_uuid = ?")) {
            ps.setString(1, owner.toString());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return rs.getInt(1);
            }
        } catch (SQLException ignored) {}
        return 0;
    }

    public boolean claim(Player player, long mailId) {
        if (player.getInventory().firstEmpty() == -1) return false;
        try (Connection c = db.getConnection()) {
            ItemStack item = null;
            try (PreparedStatement sel = c.prepareStatement("SELECT item_b64 FROM mailbox WHERE id = ? AND owner_uuid = ?")) {
                sel.setLong(1, mailId);
                sel.setString(2, player.getUniqueId().toString());
                try (ResultSet rs = sel.executeQuery()) {
                    if (rs.next()) item = deserialize(rs.getString(1));
                }
            }
            if (item == null) return false;
            try (PreparedStatement del = c.prepareStatement("DELETE FROM mailbox WHERE id = ? AND owner_uuid = ?")) {
                del.setLong(1, mailId);
                del.setString(2, player.getUniqueId().toString());
                if (del.executeUpdate() > 0) {
                    player.getInventory().addItem(item);
                    return true;
                }
            }
        } catch (SQLException e) {
            plugin.getLogger().warning("Mailbox claim failed: " + e.getMessage());
        }
        return false;
    }
}
