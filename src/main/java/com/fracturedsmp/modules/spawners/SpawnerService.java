package com.fracturedsmp.modules.spawners;

import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.economy.EconomyService;
import com.fracturedsmp.economy.MoneyUtil;
import com.fracturedsmp.modules.mailbox.MailboxService;
import com.fracturedsmp.storage.DatabaseManager;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.CreatureSpawner;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.SpawnerSpawnEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class SpawnerService implements Listener {
    public record SpawnerOffer(EntityType type, long priceCents) {}
    public record StackedSpawner(String locKey, String world, int x, int y, int z, EntityType type, int count) {}

    private final Plugin plugin;
    private final DatabaseManager db;
    private final EconomyService economy;
    private final MailboxService mailbox;

    private final NamespacedKey itemTypeKey;
    private final NamespacedKey itemCountKey;
    private final NamespacedKey mobMultKey;
    private final NamespacedKey holoLocKey;

    private final Map<EntityType, Long> prices = new LinkedHashMap<>();
    private final Map<String, StackedSpawner> placed = new ConcurrentHashMap<>();

    public SpawnerService(Plugin plugin, DatabaseManager db, EconomyService economy, MailboxService mailbox) {
        this.plugin = plugin;
        this.db = db;
        this.economy = economy;
        this.mailbox = mailbox;
        this.itemTypeKey = new NamespacedKey(plugin, "spawner_entity_type");
        this.itemCountKey = new NamespacedKey(plugin, "spawner_stack_count");
        this.mobMultKey = new NamespacedKey(plugin, "spawner_mob_mult");
        this.holoLocKey = new NamespacedKey(plugin, "spawner_holo_loc");
    }

    public void reload() {
        prices.clear();
        ConfigurationSection sec = plugin.getConfig().getConfigurationSection("spawners.prices");
        if (sec != null) {
            for (String k : sec.getKeys(false)) {
                try {
                    EntityType t = EntityType.valueOf(k.toUpperCase(Locale.ROOT));
                    long p = Math.max(100L, MoneyUtil.parseCents(sec.getString(k, "50000.00")));
                    prices.put(t, p);
                } catch (IllegalArgumentException ignored) {}
            }
        }
        placed.clear();
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("SELECT loc_key, world, x, y, z, entity_type, stack_count FROM stacked_spawners");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                try {
                    StackedSpawner s = new StackedSpawner(
                            rs.getString(1), rs.getString(2), rs.getInt(3), rs.getInt(4), rs.getInt(5),
                            EntityType.valueOf(rs.getString(6)), Math.max(1, rs.getInt(7))
                    );
                    placed.put(s.locKey(), s);
                } catch (IllegalArgumentException ignored) {}
            }
        } catch (SQLException ignored) {}
    }

    public List<SpawnerOffer> getOffers() {
        List<SpawnerOffer> out = new ArrayList<>();
        prices.forEach((t, p) -> out.add(new SpawnerOffer(t, p)));
        return out;
    }

    public String buySpawner(Player buyer, EntityType type) {
        Long price = prices.get(type);
        if (price == null) return "That spawner is not sold in the Spawner Shop.";
        if (!economy.withdraw(buyer.getUniqueId(), price, "spawner:buy:" + type.name())) {
            return "Insufficient funds (Need " + MoneyUtil.format(economy.symbol(), price) + ").";
        }
        mailbox.deliverOrMail(buyer, createSpawnerItem(type, 1), "Spawner Purchase");
        buyer.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "Purchased <white>1x " + pretty(type) + " Spawner"
                + GuiTheme.SUCCESS + " for " + GuiTheme.GOLD + MoneyUtil.format(economy.symbol(), price)));
        return null;
    }

    public ItemStack createSpawnerItem(EntityType type, int stackCount) {
        int safeCount = Math.max(1, stackCount);
        ItemStack stack = new ItemStack(Material.SPAWNER, 1);
        stack.editMeta(meta -> {
            meta.displayName(GuiTheme.mm(GuiTheme.GOLD + "<bold>" + safeCount + "x " + pretty(type) + " Spawner</bold>"));
            meta.lore(List.of(
                    GuiTheme.mm(GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━"),
                    GuiTheme.mm(GuiTheme.MUTED + "Right-click a matching spawner to stack!"),
                    GuiTheme.mm(GuiTheme.MUTED + "Mine with <white>Silk Touch</white> to steal or move."),
                    GuiTheme.mm(GuiTheme.ACCENT + "MSPT-Safe: Multiplies loot without lag.")
            ));
            meta.getPersistentDataContainer().set(itemTypeKey, PersistentDataType.STRING, type.name());
            meta.getPersistentDataContainer().set(itemCountKey, PersistentDataType.INTEGER, safeCount);
        });
        return stack;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        ItemStack item = event.getItemInHand();
        if (item.getType() != Material.SPAWNER || !item.hasItemMeta()) return;
        String typeStr = item.getItemMeta().getPersistentDataContainer().get(itemTypeKey, PersistentDataType.STRING);
        if (typeStr == null) return;
        EntityType type;
        try { type = EntityType.valueOf(typeStr); } catch (IllegalArgumentException ex) { return; }
        int count = Math.max(1, item.getItemMeta().getPersistentDataContainer().getOrDefault(itemCountKey, PersistentDataType.INTEGER, 1));

        Block b = event.getBlockPlaced();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (b.getState() instanceof CreatureSpawner cs) {
                cs.setSpawnedType(type);
                cs.update(true, false);
            }
            String key = locKey(b.getLocation());
            StackedSpawner s = new StackedSpawner(key, b.getWorld().getName(), b.getX(), b.getY(), b.getZ(), type, count);
            placed.put(key, s);
            saveAsync(s);
            updateHologram(b.getLocation(), s);
        });
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onStackInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND || event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Block b = event.getClickedBlock();
        if (b == null || b.getType() != Material.SPAWNER) return;
        ItemStack hand = event.getItem();
        if (hand == null || hand.getType() != Material.SPAWNER || !hand.hasItemMeta()) return;

        String addTypeStr = hand.getItemMeta().getPersistentDataContainer().get(itemTypeKey, PersistentDataType.STRING);
        if (addTypeStr == null) return;
        EntityType addType;
        try { addType = EntityType.valueOf(addTypeStr); } catch (IllegalArgumentException ex) { return; }
        int addCount = Math.max(1, hand.getItemMeta().getPersistentDataContainer().getOrDefault(itemCountKey, PersistentDataType.INTEGER, 1));

        String key = locKey(b.getLocation());
        StackedSpawner cur = placed.get(key);
        if (cur == null && b.getState() instanceof CreatureSpawner cs && cs.getSpawnedType() != null) {
            cur = new StackedSpawner(key, b.getWorld().getName(), b.getX(), b.getY(), b.getZ(), cs.getSpawnedType(), 1);
        }
        if (cur == null || cur.type() != addType) return;

        int maxStack = Math.max(1, plugin.getConfig().getInt("spawners.max-stack-size", 64));
        if (cur.count() + addCount > maxStack) {
            event.setCancelled(true);
            event.getPlayer().sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Max spawner stack size is " + maxStack + "x!"));
            return;
        }

        event.setCancelled(true);
        if (hand.getAmount() > 1) hand.setAmount(hand.getAmount() - 1);
        else event.getPlayer().getInventory().setItemInMainHand(null);

        StackedSpawner next = new StackedSpawner(key, cur.world(), cur.x(), cur.y(), cur.z(), cur.type(), cur.count() + addCount);
        placed.put(key, next);
        saveAsync(next);
        updateHologram(b.getLocation(), next);
        event.getPlayer().sendActionBar(GuiTheme.mm(GuiTheme.SUCCESS + "Stacked " + pretty(next.type()) + " Spawner -> <white>" + next.count() + "x"));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        Block b = event.getBlock();
        if (b.getType() != Material.SPAWNER) return;
        Player p = event.getPlayer();
        boolean requireSilk = plugin.getConfig().getBoolean("spawners.require-silk-touch", true);
        ItemStack tool = p.getInventory().getItemInMainHand();
        boolean hasSilk = tool.containsEnchantment(Enchantment.SILK_TOUCH);

        String key = locKey(b.getLocation());
        StackedSpawner cur = placed.get(key);
        EntityType type = cur != null ? cur.type()
                : (b.getState() instanceof CreatureSpawner cs && cs.getSpawnedType() != null ? cs.getSpawnedType() : EntityType.PIG);
        int count = cur != null ? cur.count() : 1;

        if (requireSilk && !hasSilk) {
            placed.remove(key);
            deleteAsync(key);
            removeHologram(b.getLocation(), key);
            p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Spawner shattered! Use a Silk Touch pickaxe to recover spawners."));
            return;
        }

        event.setExpToDrop(0);
        // Sneak-break removes 1 spawner from the stack cleanly; normal break picks up the whole stack!
        if (p.isSneaking() && count > 1) {
            event.setCancelled(true);
            StackedSpawner remaining = new StackedSpawner(key, b.getWorld().getName(), b.getX(), b.getY(), b.getZ(), type, count - 1);
            placed.put(key, remaining);
            saveAsync(remaining);
            updateHologram(b.getLocation(), remaining);
            b.getWorld().dropItemNaturally(b.getLocation().add(0.5, 0.5, 0.5), createSpawnerItem(type, 1));
            p.sendActionBar(GuiTheme.mm(GuiTheme.GOLD + "Unstacked 1x " + pretty(type) + " Spawner (<white>" + remaining.count() + "x left" + GuiTheme.GOLD + ")"));
            return;
        }

        placed.remove(key);
        deleteAsync(key);
        removeHologram(b.getLocation(), key);
        b.getWorld().dropItemNaturally(b.getLocation().add(0.5, 0.5, 0.5), createSpawnerItem(type, count));
    }

    @EventHandler(ignoreCancelled = true)
    public void onSpawnerSpawn(SpawnerSpawnEvent event) {
        if (event.getSpawner() == null) return;
        StackedSpawner s = placed.get(locKey(event.getSpawner().getLocation()));
        if (s == null || s.count() <= 1) return;
        Entity ent = event.getEntity();
        ent.getPersistentDataContainer().set(mobMultKey, PersistentDataType.INTEGER, s.count());
        ent.customName(GuiTheme.mm(GuiTheme.GOLD + "<bold>" + s.count() + "x</bold> <white>" + pretty(s.type())));
        ent.setCustomNameVisible(true);
    }

    @EventHandler
    public void onStackedMobDeath(EntityDeathEvent event) {
        LivingEntity ent = event.getEntity();
        Integer mult = ent.getPersistentDataContainer().get(mobMultKey, PersistentDataType.INTEGER);
        if (mult == null || mult <= 1) return;

        int safeMult = Math.min(mult, 64);
        event.setDroppedExp(event.getDroppedExp() * Math.min(safeMult, 12));
        List<ItemStack> extra = new ArrayList<>();
        for (ItemStack drop : event.getDrops()) {
            if (drop == null || drop.getType().isAir()) continue;
            int totalExtra = drop.getAmount() * (safeMult - 1);
            int maxStack = Math.max(1, drop.getType().getMaxStackSize());
            while (totalExtra > 0) {
                int amt = Math.min(totalExtra, maxStack);
                ItemStack clone = drop.clone();
                clone.setAmount(amt);
                extra.add(clone);
                totalExtra -= amt;
            }
        }
        event.getDrops().addAll(extra);
    }

    private void updateHologram(Location blockLoc, StackedSpawner s) {
        removeHologram(blockLoc, s.locKey());
        if (blockLoc.getWorld() == null) return;
        Location holoLoc = blockLoc.clone().add(0.5, 1.35, 0.5);
        blockLoc.getWorld().spawn(holoLoc, TextDisplay.class, td -> {
            td.text(GuiTheme.mm(GuiTheme.GOLD + "<bold>⚡ " + s.count() + "x " + pretty(s.type()) + " Spawner</bold>"));
            td.setBillboard(Display.Billboard.CENTER);
            td.setShadowed(true);
            td.setBackgroundColor(Color.fromARGB(130, 15, 23, 42));
            td.getPersistentDataContainer().set(holoLocKey, PersistentDataType.STRING, s.locKey());
        });
    }

    private void removeHologram(Location blockLoc, String key) {
        if (blockLoc.getWorld() == null) return;
        for (Entity e : blockLoc.getWorld().getNearbyEntities(blockLoc.clone().add(0.5, 1.2, 0.5), 1.5, 2.0, 1.5)) {
            if (e instanceof TextDisplay td && key.equals(td.getPersistentDataContainer().get(holoLocKey, PersistentDataType.STRING))) {
                td.remove();
            }
        }
    }

    private void saveAsync(StackedSpawner s) {
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            String sql = db.isMysql()
                    ? "INSERT INTO stacked_spawners (loc_key, world, x, y, z, entity_type, stack_count) VALUES (?, ?, ?, ?, ?, ?, ?) ON DUPLICATE KEY UPDATE entity_type=VALUES(entity_type), stack_count=VALUES(stack_count)"
                    : "INSERT INTO stacked_spawners (loc_key, world, x, y, z, entity_type, stack_count) VALUES (?, ?, ?, ?, ?, ?, ?) ON CONFLICT(loc_key) DO UPDATE SET entity_type=excluded.entity_type, stack_count=excluded.stack_count";
            try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
                ps.setString(1, s.locKey());
                ps.setString(2, s.world());
                ps.setInt(3, s.x());
                ps.setInt(4, s.y());
                ps.setInt(5, s.z());
                ps.setString(6, s.type().name());
                ps.setInt(7, s.count());
                ps.executeUpdate();
            } catch (SQLException ignored) {}
        });
    }

    private void deleteAsync(String key) {
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try (Connection c = db.getConnection();
                 PreparedStatement ps = c.prepareStatement("DELETE FROM stacked_spawners WHERE loc_key = ?")) {
                ps.setString(1, key);
                ps.executeUpdate();
            } catch (SQLException ignored) {}
        });
    }

    private static String locKey(Location l) {
        return (l.getWorld() == null ? "world" : l.getWorld().getName()) + ":" + l.getBlockX() + ":" + l.getBlockY() + ":" + l.getBlockZ();
    }

    public static String pretty(EntityType type) {
        String[] parts = type.name().toLowerCase(Locale.ROOT).split("_");
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (!sb.isEmpty()) sb.append(' ');
            sb.append(Character.toUpperCase(p.charAt(0))).append(p.substring(1));
        }
        return sb.toString();
    }
}
