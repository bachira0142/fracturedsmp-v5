package com.fracturedsmp.modules.enchants;

import com.fracturedsmp.core.config.SoundProfile;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.economy.EconomyService;
import com.fracturedsmp.economy.MoneyUtil;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.block.data.Ageable;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Queue;
import java.util.Set;

/**
 * 6 Balanced, 100% Non-P2W Quality-of-Life Custom Enchants:
 *  Auto-Smelt, Telepathy, Timber, Replanter, Experience Boost, Magnet
 */
public final class QoLEnchantService implements Listener {
    public enum QoLEnchant {
        AUTO_SMELT("auto_smelt", "Auto-Smelt", Material.FURNACE, "Pickaxes", "Auto-smelts Iron, Gold, Copper & Ancient Debris."),
        TELEPATHY("telepathy", "Telepathy", Material.ENDER_EYE, "Tools & Weapons", "Mined blocks & mob drops go straight into your inventory."),
        TIMBER("timber", "Timber", Material.DIAMOND_AXE, "Axes", "Sneak-chop to cleanly fell connected tree logs (max 32)."),
        REPLANTER("replanter", "Replanter", Material.DIAMOND_HOE, "Hoes", "Auto-replants mature crops using seeds from your inventory."),
        EXP_BOOST("exp_boost", "Experience Boost", Material.EXPERIENCE_BOTTLE, "Pickaxes & Swords", "Grants +50% bonus XP orbs from ores and mobs."),
        MAGNET("magnet", "Magnet", Material.IRON_BOOTS, "Boots", "Gently pulls nearby dropped items within 4.5 blocks.");

        public final String id;
        public final String display;
        public final Material icon;
        public final String targetLabel;
        public final String description;

        QoLEnchant(String id, String display, Material icon, String targetLabel, String description) {
            this.id = id;
            this.display = display;
            this.icon = icon;
            this.targetLabel = targetLabel;
            this.description = description;
        }
    }

    private static final Map<Material, Material> SMELT_MAP = Map.of(
            Material.RAW_IRON, Material.IRON_INGOT,
            Material.RAW_GOLD, Material.GOLD_INGOT,
            Material.RAW_COPPER, Material.COPPER_INGOT,
            Material.ANCIENT_DEBRIS, Material.NETHERITE_SCRAP,
            Material.COBBLESTONE, Material.STONE
    );

    private static final Map<Material, Material> CROP_SEEDS = Map.of(
            Material.WHEAT, Material.WHEAT_SEEDS,
            Material.CARROTS, Material.CARROT,
            Material.POTATOES, Material.POTATO,
            Material.BEETROOTS, Material.BEETROOT_SEEDS,
            Material.NETHER_WART, Material.NETHER_WART
    );

    private final Plugin plugin;
    private final EconomyService economy;
    private final SoundProfile sounds;
    private final NamespacedKey enchantKey;
    private BukkitTask magnetTask;
    private final Set<String> timberRecursionGuard = new HashSet<>();

    public QoLEnchantService(Plugin plugin, EconomyService economy, SoundProfile sounds) {
        this.plugin = plugin;
        this.economy = economy;
        this.sounds = sounds;
        this.enchantKey = new NamespacedKey(plugin, "qol_enchants");
    }

    public void start() {
        magnetTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickMagnetBoots, 20L, 10L);
    }

    public void shutdown() {
        if (magnetTask != null) { magnetTask.cancel(); magnetTask = null; }
    }

    public long getPriceCents(QoLEnchant ench) {
        return Math.max(1000L, MoneyUtil.parseCents(plugin.getConfig().getString("qol-enchants.prices." + ench.id, "40000.00")));
    }

    public static boolean isCompatible(Material mat, QoLEnchant ench) {
        if (mat == null || mat.isAir()) return false;
        String n = mat.name();
        return switch (ench) {
            case AUTO_SMELT -> n.endsWith("_PICKAXE");
            case TELEPATHY -> n.endsWith("_PICKAXE") || n.endsWith("_AXE") || n.endsWith("_SHOVEL") || n.endsWith("_HOE") || n.endsWith("_SWORD");
            case TIMBER -> n.endsWith("_AXE");
            case REPLANTER -> n.endsWith("_HOE");
            case EXP_BOOST -> n.endsWith("_PICKAXE") || n.endsWith("_SWORD");
            case MAGNET -> n.endsWith("_BOOTS");
        };
    }

    public Set<String> getEnchants(ItemStack item) {
        Set<String> set = new LinkedHashSet<>();
        if (item == null || !item.hasItemMeta()) return set;
        String csv = item.getItemMeta().getPersistentDataContainer().get(enchantKey, PersistentDataType.STRING);
        if (csv != null && !csv.isBlank()) {
            for (String s : csv.split(",")) if (!s.isBlank()) set.add(s.trim().toLowerCase(Locale.ROOT));
        }
        return set;
    }

    public boolean hasEnchant(ItemStack item, QoLEnchant ench) {
        return getEnchants(item).contains(ench.id);
    }

    public String applyToHeldItem(Player player, QoLEnchant ench) {
        if (!plugin.getConfig().getBoolean("qol-enchants.enabled", true)) return "QoL Enchants are currently disabled.";
        ItemStack hand = player.getInventory().getItemInMainHand();
        if (!isCompatible(hand.getType(), ench)) {
            return "Hold a compatible item (" + ench.targetLabel + ") in your main hand!";
        }
        Set<String> cur = getEnchants(hand);
        if (cur.contains(ench.id)) {
            return "This item already has " + ench.display + "!";
        }
        long price = getPriceCents(ench);
        if (!economy.withdraw(player.getUniqueId(), price, "qolenchant:" + ench.id)) {
            return "Insufficient funds (Need " + MoneyUtil.format(economy.symbol(), price) + ").";
        }

        cur.add(ench.id);
        String newCsv = String.join(",", cur);
        hand.editMeta(meta -> {
            meta.getPersistentDataContainer().set(enchantKey, PersistentDataType.STRING, newCsv);
            List<Component> lore = meta.hasLore() && meta.lore() != null ? new ArrayList<>(meta.lore()) : new ArrayList<>();
            lore.add(GuiTheme.mm("<!italic>" + GuiTheme.ACCENT + "✦ " + ench.display + " I"));
            meta.lore(lore);
            meta.setEnchantmentGlintOverride(true);
        });
        sounds.play(player, SoundProfile.Cue.PURCHASE);
        player.sendActionBar(GuiTheme.mm(GuiTheme.SUCCESS + "✦ Applied <white>" + ench.display + " I" + GuiTheme.SUCCESS + " for " + GuiTheme.GOLD + MoneyUtil.format(economy.symbol(), price) + "!"));
        return null;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        if (!plugin.getConfig().getBoolean("qol-enchants.enabled", true)) return;
        Player p = event.getPlayer();
        ItemStack tool = p.getInventory().getItemInMainHand();
        Set<String> enchs = getEnchants(tool);
        if (enchs.isEmpty()) return;

        Block block = event.getBlock();

        // 1. Experience Boost (+50% XP on ores)
        if (enchs.contains(QoLEnchant.EXP_BOOST.id) && event.getExpToDrop() > 0) {
            event.setExpToDrop((int) Math.round(event.getExpToDrop() * 1.5));
        }

        // 2. Replanter (Mature Crops)
        if (enchs.contains(QoLEnchant.REPLANTER.id) && CROP_SEEDS.containsKey(block.getType())
                && block.getBlockData() instanceof Ageable age && age.getAge() >= age.getMaximumAge()) {
            Material cropType = block.getType();
            Material seedMat = CROP_SEEDS.get(cropType);
            if (consumeOneItem(p, seedMat)) {
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (block.getType().isAir()) {
                        block.setType(cropType, false);
                        if (block.getBlockData() instanceof Ageable fresh) {
                            fresh.setAge(0);
                            block.setBlockData(fresh, false);
                        }
                    }
                });
            }
        }

        // 3. Auto-Smelt & Telepathy Drop Handling
        boolean smelt = enchs.contains(QoLEnchant.AUTO_SMELT.id);
        boolean telepathy = enchs.contains(QoLEnchant.TELEPATHY.id);
        if (smelt || telepathy) {
            Collection<ItemStack> drops = block.getDrops(tool, p);
            if (!drops.isEmpty()) {
                event.setDropItems(false);
                for (ItemStack drop : drops) {
                    ItemStack out = drop;
                    if (smelt && SMELT_MAP.containsKey(drop.getType())) {
                        out = new ItemStack(SMELT_MAP.get(drop.getType()), drop.getAmount());
                    }
                    if (telepathy) {
                        Map<Integer, ItemStack> overflow = p.getInventory().addItem(out);
                        for (ItemStack rem : overflow.values()) {
                            block.getWorld().dropItemNaturally(block.getLocation().add(0.5, 0.5, 0.5), rem);
                        }
                    } else {
                        block.getWorld().dropItemNaturally(block.getLocation().add(0.5, 0.5, 0.5), out);
                    }
                }
            }
        }

        // 4. Timber (Sneak-chop connected logs up to max-timber-logs)
        if (enchs.contains(QoLEnchant.TIMBER.id) && p.isSneaking() && Tag.LOGS.isTagged(block.getType())) {
            String guardKey = block.getWorld().getName() + ":" + block.getX() + ":" + block.getY() + ":" + block.getZ();
            if (timberRecursionGuard.contains(guardKey)) return;
            fellConnectedLogs(p, block, tool, telepathy);
        }
    }

    private void fellConnectedLogs(Player p, Block start, ItemStack tool, boolean telepathy) {
        int cap = Math.clamp(plugin.getConfig().getInt("qol-enchants.max-timber-logs", 32), 4, 48);
        Material logType = start.getType();
        Queue<Block> queue = new ArrayDeque<>();
        Set<Block> visited = new HashSet<>();
        queue.add(start);
        visited.add(start);

        int felled = 0;
        while (!queue.isEmpty() && felled < cap) {
            Block cur = queue.poll();
            if (!cur.equals(start)) {
                String k = cur.getWorld().getName() + ":" + cur.getX() + ":" + cur.getY() + ":" + cur.getZ();
                timberRecursionGuard.add(k);
                try {
                    Collection<ItemStack> drops = cur.getDrops(tool, p);
                    cur.setType(Material.AIR, true);
                    for (ItemStack d : drops) {
                        if (telepathy) {
                            Map<Integer, ItemStack> ov = p.getInventory().addItem(d);
                            for (ItemStack rem : ov.values()) cur.getWorld().dropItemNaturally(cur.getLocation().add(0.5, 0.5, 0.5), rem);
                        } else {
                            cur.getWorld().dropItemNaturally(cur.getLocation().add(0.5, 0.5, 0.5), d);
                        }
                    }
                    felled++;
                } finally {
                    timberRecursionGuard.remove(k);
                }
            }
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = 0; dy <= 1; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        if (dx == 0 && dy == 0 && dz == 0) continue;
                        Block nb = cur.getRelative(dx, dy, dz);
                        if (nb.getType() == logType && visited.add(nb)) {
                            queue.add(nb);
                        }
                    }
                }
            }
        }
    }

    @EventHandler
    public void onMobDeath(EntityDeathEvent event) {
        if (!plugin.getConfig().getBoolean("qol-enchants.enabled", true)) return;
        Player killer = event.getEntity().getKiller();
        if (killer == null) return;
        Set<String> enchs = getEnchants(killer.getInventory().getItemInMainHand());
        if (enchs.contains(QoLEnchant.EXP_BOOST.id) && event.getDroppedExp() > 0) {
            event.setDroppedExp((int) Math.round(event.getDroppedExp() * 1.5));
        }
        if (enchs.contains(QoLEnchant.TELEPATHY.id) && !(event.getEntity() instanceof Player)) {
            List<ItemStack> remaining = new ArrayList<>();
            for (ItemStack drop : event.getDrops()) {
                if (drop == null || drop.getType().isAir()) continue;
                Map<Integer, ItemStack> ov = killer.getInventory().addItem(drop);
                remaining.addAll(ov.values());
            }
            event.getDrops().clear();
            event.getDrops().addAll(remaining);
        }
    }

    private void tickMagnetBoots() {
        if (!plugin.getConfig().getBoolean("qol-enchants.enabled", true)) return;
        for (Player p : Bukkit.getOnlinePlayers()) {
            ItemStack boots = p.getInventory().getBoots();
            if (!hasEnchant(boots, QoLEnchant.MAGNET)) continue;
            for (Entity near : p.getNearbyEntities(4.5, 3.0, 4.5)) {
                if (near instanceof Item item && item.getPickupDelay() <= 0) {
                    Vector pull = p.getLocation().add(0, 0.5, 0).toVector().subtract(item.getLocation().toVector());
                    if (pull.lengthSquared() > 0.25) {
                        item.setVelocity(pull.normalize().multiply(0.35));
                    }
                }
            }
        }
    }

    private static boolean consumeOneItem(Player p, Material mat) {
        ItemStack[] contents = p.getInventory().getStorageContents();
        for (int i = 0; i < contents.length; i++) {
            ItemStack s = contents[i];
            if (s != null && s.getType() == mat) {
                if (s.getAmount() > 1) s.setAmount(s.getAmount() - 1);
                else contents[i] = null;
                p.getInventory().setStorageContents(contents);
                return true;
            }
        }
        return false;
    }

    public List<QoLEnchant> allEnchants() {
        return Arrays.asList(QoLEnchant.values());
    }
}
