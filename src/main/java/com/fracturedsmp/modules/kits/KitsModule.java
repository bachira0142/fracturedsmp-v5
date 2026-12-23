package com.fracturedsmp.modules.kits;

import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.economy.EconomyService;
import com.fracturedsmp.economy.MoneyUtil;
import com.fracturedsmp.modules.mailbox.MailboxService;
import com.fracturedsmp.storage.DatabaseManager;
import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class KitsModule {
    public record KitDef(String id, String display, Material icon, long cooldownSec, long costCents, boolean oneTime, List<ItemStack> items) {}

    private final Plugin plugin;
    private final DatabaseManager db;
    private final EconomyService economy;
    private final MailboxService mailbox;
    private final Map<String, KitDef> kits = new LinkedHashMap<>();

    public KitsModule(Plugin plugin, DatabaseManager db, EconomyService economy, MailboxService mailbox) {
        this.plugin = plugin;
        this.db = db;
        this.economy = economy;
        this.mailbox = mailbox;
    }

    public void reload() {
        kits.clear();
        File f = new File(plugin.getDataFolder(), "kits.yml");
        if (!f.exists()) plugin.saveResource("kits.yml", false);
        YamlConfiguration yml = YamlConfiguration.loadConfiguration(f);
        ConfigurationSection root = yml.getConfigurationSection("kits");
        if (root == null) return;

        var enchRegistry = RegistryAccess.registryAccess().getRegistry(RegistryKey.ENCHANTMENT);

        for (String id : root.getKeys(false)) {
            ConfigurationSection s = root.getConfigurationSection(id);
            if (s == null) continue;
            Material icon = Material.matchMaterial(s.getString("icon", "CHEST"));
            if (icon == null) icon = Material.CHEST;
            long cd = s.getLong("cooldown-seconds", 3600);
            long cost = Math.max(0L, MoneyUtil.parseCents(s.getString("cost", "0")));
            boolean oneTime = s.getBoolean("one-time", false);

            List<ItemStack> items = new ArrayList<>();
            for (Map<?, ?> map : s.getMapList("items")) {
                String matName = String.valueOf(map.get("material"));
                Material m = Material.matchMaterial(matName);
                if (m == null) continue;
                int amt = map.containsKey("amount") ? ((Number) map.get("amount")).intValue() : 1;
                ItemStack stack = new ItemStack(m, amt);
                if (map.containsKey("name")) {
                    String customName = String.valueOf(map.get("name"));
                    stack.editMeta(meta -> meta.displayName(GuiTheme.mm(customName)));
                }
                if (map.get("enchantments") instanceof Map<?, ?> enchMap) {
                    for (Map.Entry<?, ?> e : enchMap.entrySet()) {
                        Enchantment ench = enchRegistry.get(NamespacedKey.minecraft(String.valueOf(e.getKey()).toLowerCase()));
                        if (ench != null && e.getValue() instanceof Number lvl) {
                            stack.addUnsafeEnchantment(ench, lvl.intValue());
                        }
                    }
                }
                items.add(stack);
            }
            kits.put(id, new KitDef(id, s.getString("display", id), icon, cd, cost, oneTime, items));
        }
    }

    public List<KitDef> getKits() {
        return new ArrayList<>(kits.values());
    }

    public long remainingCooldownSec(UUID uuid, KitDef kit) {
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("SELECT last_claimed FROM kit_claims WHERE uuid = ? AND kit_id = ?")) {
            ps.setString(1, uuid.toString());
            ps.setString(2, kit.id());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    if (kit.oneTime()) return Long.MAX_VALUE;
                    long elapsed = (System.currentTimeMillis() - rs.getLong(1)) / 1000L;
                    return Math.max(0L, kit.cooldownSec() - elapsed);
                }
            }
        } catch (SQLException ignored) {}
        return 0L;
    }

    public String claim(Player player, KitDef kit) {
        long rem = remainingCooldownSec(player.getUniqueId(), kit);
        if (rem == Long.MAX_VALUE) return "You already claimed this one-time kit.";
        if (rem > 0) return "Kit on cooldown (" + (rem / 60) + "m " + (rem % 60) + "s left).";
        if (kit.costCents() > 0 && !economy.withdraw(player.getUniqueId(), kit.costCents(), "kit:" + kit.id())) {
            return "Insufficient funds (Need " + MoneyUtil.format(economy.symbol(), kit.costCents()) + ").";
        }
        String sql = db.isMysql()
                ? "INSERT INTO kit_claims (uuid, kit_id, last_claimed) VALUES (?, ?, ?) ON DUPLICATE KEY UPDATE last_claimed = VALUES(last_claimed)"
                : "INSERT INTO kit_claims (uuid, kit_id, last_claimed) VALUES (?, ?, ?) ON CONFLICT(uuid, kit_id) DO UPDATE SET last_claimed = excluded.last_claimed";
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, player.getUniqueId().toString());
            ps.setString(2, kit.id());
            ps.setLong(3, System.currentTimeMillis());
            ps.executeUpdate();
        } catch (SQLException e) {
            return "Database error: " + e.getMessage();
        }
        for (ItemStack item : kit.items()) {
            mailbox.deliverOrMail(player, item, "Kit: " + kit.id());
        }
        return null;
    }
}
