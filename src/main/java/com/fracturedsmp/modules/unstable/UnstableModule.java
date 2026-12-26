package com.fracturedsmp.modules.unstable;

import com.fracturedsmp.core.compat.OptionalPluginBridge;
import com.fracturedsmp.core.integrations.CoreProtectBridge;
import com.fracturedsmp.core.integrations.CustomItemBridge;
import com.fracturedsmp.core.integrations.WorldGuardBridge;
import com.fracturedsmp.core.perf.PerformanceGuardrail;
import com.fracturedsmp.core.security.VanishService;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.economy.EconomyService;
import com.fracturedsmp.economy.MoneyUtil;
import com.fracturedsmp.modules.grace.GracePeriodService;
import com.fracturedsmp.modules.mailbox.MailboxService;
import com.fracturedsmp.modules.shards.ShardsService;
import com.fracturedsmp.modules.teams.TeamService;
import com.fracturedsmp.modules.zones.ZoneService;
import com.fracturedsmp.storage.DatabaseManager;
import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.input.DialogInput;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickCallback;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.OfflinePlayer;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.EnderPearl;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Wither;
import org.bukkit.entity.WitherSkull;
import org.bukkit.entity.Wolf;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.player.PlayerAdvancementDoneEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.io.File;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class UnstableModule implements Listener {
    public record BlackMarketOffer(
            String id,
            String name,
            Material icon,
            long priceCents,
            long shardsCost,
            int maxStock,
            long cooldownSec,
            boolean msptGated,
            String command,
            String customItemId,
            List<String> lore
    ) {}

    private final Plugin plugin;
    private final DatabaseManager db;
    private final EconomyService economy;
    private final MailboxService mailbox;
    private final PerformanceGuardrail guardrail;
    private final OptionalPluginBridge bridge;
    private final TeamService teams;
    private WorldGuardBridge worldGuard;
    private CoreProtectBridge coreProtect;
    private CustomItemBridge customItems;
    private ShardsService shards;
    private VanishService vanish;
    private GracePeriodService grace;
    private ZoneService zones;
    private final NamespacedKey weaponKey;

    private YamlConfiguration cfg;
    private final Map<String, BlackMarketOffer> offers = new LinkedHashMap<>();
    private final Map<String, Integer> remainingStock = new ConcurrentHashMap<>();
    private final Map<String, Long> cooldowns = new ConcurrentHashMap<>();
    private final Set<UUID> immortalPlayers = ConcurrentHashMap.newKeySet();
    private final Set<UUID> soulLinkArmed = ConcurrentHashMap.newKeySet();
    private volatile long nextRestockAt = 0L;
    private BukkitTask restockTask;

    public UnstableModule(Plugin plugin, DatabaseManager db, EconomyService economy, MailboxService mailbox, PerformanceGuardrail guardrail, OptionalPluginBridge bridge, TeamService teams) {
        this.plugin = plugin;
        this.db = db;
        this.economy = economy;
        this.mailbox = mailbox;
        this.guardrail = guardrail;
        this.bridge = bridge;
        this.teams = teams;
        this.weaponKey = new NamespacedKey(plugin, "unstable_item_id");
    }

    public void setWorldBridges(WorldGuardBridge worldGuard, CoreProtectBridge coreProtect) {
        this.worldGuard = worldGuard;
        this.coreProtect = coreProtect;
    }

    public void setBlackMarketExtras(CustomItemBridge customItems, ShardsService shards) {
        this.customItems = customItems;
        this.shards = shards;
    }

    public void setTrackerServices(VanishService vanish, GracePeriodService grace, ZoneService zones) {
        this.vanish = vanish;
        this.grace = grace;
        this.zones = zones;
    }

    public void start() {
        if (restockTask != null) restockTask.cancel();
        restockTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (nextRestockAt > 0L && System.currentTimeMillis() >= nextRestockAt) {
                restockBlackMarket(true);
            }
        }, 200L, 200L);
    }

    public void shutdown() {
        if (restockTask != null) { restockTask.cancel(); restockTask = null; }
    }

    public ItemStack createContrabandItemById(String id) {
        if (id == null || id.isBlank()) return null;
        BlackMarketOffer offer = offers.get(id.toLowerCase(java.util.Locale.ROOT));
        if (offer != null) {
            ItemStack custom = (customItems != null && offer.customItemId() != null && !offer.customItemId().isBlank())
                    ? customItems.resolve(offer.customItemId()) : null;
            return custom != null ? custom : buildNativeContrabandItem(offer);
        }
        // Fallback built-in Orbital weapons even if removed from BM config
        return switch (id.toLowerCase(java.util.Locale.ROOT)) {
            case "orbital_stab" -> tagContraband(GuiTheme.button(Material.LIGHTNING_ROD, "<gradient:#38bdf8:#ef4444><bold>⚡ Orbital Stab Shot</bold></gradient>", true,
                    "<#94a3b8>Right-click to fire a deep vertical piercing", "<#f87171>orbital stab beam straight through bases!"), "orbital_stab");
            case "orbital_wither" -> tagContraband(GuiTheme.button(Material.WITHER_SKELETON_SKULL, "<gradient:#a855f7:#1e1b4b><bold>☠ Orbital Wither Shot</bold></gradient>", true,
                    "<#94a3b8>Right-click to summon an orbital Wither barrage", "<#c084fc>+ enraged Orbital Wither (45s, MSPT Guarded)!"), "orbital_wither");
            case "orbital_nuke" -> tagContraband(GuiTheme.button(Material.TNT, "<gradient:#ff2222:#fbbf24><bold>☢ ORBITAL NUKE SHOT ☢</bold></gradient>", true,
                    "<#94a3b8>Right-click to arm a multi-stage high-yield", "<#ff3b3b>Orbital Nuke Strike (6s siren, MSPT Guarded)!"), "orbital_nuke");
            case "tracker_compass" -> createTrackerCompassItem();
            default -> null;
        };
    }

    private ItemStack tagContraband(ItemStack item, String id) {
        item.editMeta(meta -> meta.getPersistentDataContainer().set(weaponKey, PersistentDataType.STRING, id));
        return item;
    }

    public ItemStack createTrackerCompassItem() {
        ItemStack custom = GuiTheme.button(Material.RECOVERY_COMPASS, "<gradient:#38bdf8:#ef4444><bold>Player Tracker Compass</bold></gradient>", true,
                "<#94a3b8>Right-click to lock onto nearest player (500m).",
                "<#f87171>Lock lasts 20 seconds · 1-use base hunting charge.");
        custom.editMeta(meta -> meta.getPersistentDataContainer().set(weaponKey, PersistentDataType.STRING, "tracker_compass"));
        return custom;
    }

    public void reload() {
        offers.clear();
        File f = new File(plugin.getDataFolder(), "unstable.yml");
        if (!f.exists()) plugin.saveResource("unstable.yml", false);
        this.cfg = YamlConfiguration.loadConfiguration(f);

        ConfigurationSection bm = cfg.getConfigurationSection("blackmarket");
        if (bm != null) {
            for (String id : bm.getKeys(false)) {
                ConfigurationSection s = bm.getConfigurationSection(id);
                if (s == null) continue;
                Material icon = Material.matchMaterial(s.getString("icon", "NETHER_STAR"));
                if (icon == null) icon = Material.NETHER_STAR;
                long price = Math.max(0L, MoneyUtil.parseCents(s.getString("price", "100000")));
                long shardsCost = Math.max(0L, s.getLong("shards-price", 0L));
                int maxStock = Math.max(0, s.getInt("stock", 3)); // 0 = unlimited
                offers.put(id, new BlackMarketOffer(
                        id,
                        s.getString("name", id),
                        icon,
                        price,
                        shardsCost,
                        maxStock,
                        s.getLong("cooldown-seconds", 600),
                        s.getBoolean("mspt-gated", false),
                        s.getString("unstablecore-command", ""),
                        s.getString("custom-item-id", ""),
                        s.getStringList("lore")
                ));
            }
        }
        restockBlackMarket(false);
    }

    public void restockBlackMarket(boolean announce) {
        long hours = cfg == null ? 6L : Math.max(1L, cfg.getLong("blackmarket-settings.restock-hours", 6L));
        this.nextRestockAt = System.currentTimeMillis() + (hours * 3_600_000L);
        remainingStock.clear();
        for (BlackMarketOffer o : offers.values()) {
            if (o.maxStock() > 0) {
                remainingStock.put(o.id(), o.maxStock());
            }
        }
        if (announce) {
            Bukkit.broadcast(GuiTheme.mm(
                    GuiTheme.UNSTABLE + "<bold>☠ BLACK MARKET RESTOCKED!</bold> "
                    + GuiTheme.MUTED + "Fresh contraband stock is live in <white>/bm</white> — limited supply for the next <white>" + hours + "h</white>!"
            ));
        }
    }

    public int getRemainingStock(BlackMarketOffer offer) {
        if (offer.maxStock() <= 0) return Integer.MAX_VALUE;
        return remainingStock.getOrDefault(offer.id(), offer.maxStock());
    }

    public String formattedRestockCountdown() {
        long remSec = Math.max(0L, (nextRestockAt - System.currentTimeMillis()) / 1000L);
        long h = remSec / 3600L;
        long m = (remSec % 3600L) / 60L;
        long s = remSec % 60L;
        return h > 0 ? String.format("%dh %02dm", h, m) : String.format("%02dm %02ds", m, s);
    }

    public String customItemProviderLabel() {
        return customItems != null ? customItems.activeProviderLabel() : "Native Paper PDC";
    }

    public boolean isUnstableCoreDetected() { return bridge.isHooked("UnstableCore"); }

    public double getWorldEconomyMultiplier(String worldName) {
        if (cfg == null) return 1.0;
        return cfg.getDouble("unstable.dimension-economy-multipliers." + worldName, 1.0);
    }

    public List<BlackMarketOffer> getOffers() { return new ArrayList<>(offers.values()); }

    public long getCooldownRemainingSeconds(UUID buyer, String offerId) {
        long nextAllowed = cooldowns.getOrDefault(buyer + ":" + offerId, 0L);
        long rem = nextAllowed - System.currentTimeMillis();
        return rem > 0 ? (rem + 999L) / 1000L : 0L;
    }

    public boolean toggleImmortal(UUID uuid) {
        if (immortalPlayers.contains(uuid)) { immortalPlayers.remove(uuid); return false; }
        immortalPlayers.add(uuid);
        return true;
    }

    public boolean hasSoulLinkArmed(UUID uuid) { return soulLinkArmed.contains(uuid); }

    public String purchaseOffer(Player buyer, BlackMarketOffer offer) {
        if (offer.msptGated() && guardrail.isThrottled()) {
            return "Blocked by MSPT Guardrail (" + String.format("%.1f", guardrail.getMspt()) + "ms). Wait for load to normalize.";
        }
        if (offer.id().equals("soul_link_charge") && soulLinkArmed.contains(buyer.getUniqueId())) {
            return "Your Soul Link Stasis is ALREADY armed! Use it before buying another.";
        }
        int stock = getRemainingStock(offer);
        if (offer.maxStock() > 0 && stock <= 0) {
            return "SOLD OUT for this cycle! Next Black Market restock in " + formattedRestockCountdown() + ".";
        }
        long cdRem = getCooldownRemainingSeconds(buyer.getUniqueId(), offer.id());
        if (cdRem > 0) {
            return "Black Market cooldown: " + cdRem + "s remaining.";
        }
        if (offer.shardsCost() > 0 && (shards == null || shards.getShards(buyer.getUniqueId()) < offer.shardsCost())) {
            return "Insufficient Shards (Need " + offer.shardsCost() + " Shards).";
        }
        if (offer.priceCents() > 0 && !economy.withdraw(buyer.getUniqueId(), offer.priceCents(), "blackmarket:" + offer.id())) {
            return "Insufficient funds (Need " + MoneyUtil.format(economy.symbol(), offer.priceCents()) + ").";
        }
        if (offer.shardsCost() > 0 && shards != null) {
            if (!shards.takeShards(buyer.getUniqueId(), buyer.getName(), offer.shardsCost(), "blackmarket:" + offer.id())) {
                if (offer.priceCents() > 0) economy.deposit(buyer.getUniqueId(), offer.priceCents(), "blackmarket:refund");
                return "Insufficient Shards (Need " + offer.shardsCost() + " Shards).";
            }
        }

        if (offer.maxStock() > 0) {
            remainingStock.put(offer.id(), Math.max(0, stock - 1));
        }
        cooldowns.put(buyer.getUniqueId() + ":" + offer.id(), System.currentTimeMillis() + (offer.cooldownSec() * 1000L));

        if (offer.id().equals("soul_link_charge")) {
            soulLinkArmed.add(buyer.getUniqueId());
            buyer.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "Soul Link Stasis ARMED! Dropping to 1 heart will auto-recall you."));
            return null;
        }

        // 1. Try UnstableCore dispatch if configured & hooked
        if (isUnstableCoreDetected() && offer.command() != null && !offer.command().isBlank()) {
            try {
                boolean dispatched = Bukkit.dispatchCommand(Bukkit.getConsoleSender(), offer.command().replace("{player}", buyer.getName()));
                if (dispatched) return null;
            } catch (Exception ex) {
                plugin.getLogger().warning("UnstableCore command failed for " + offer.id() + ", falling back: " + ex.getMessage());
            }
        }

        // 2. Try ItemsAdder / Oraxen / Nexo custom item if configured
        ItemStack custom = (customItems != null && offer.customItemId() != null && !offer.customItemId().isBlank())
                ? customItems.resolve(offer.customItemId())
                : null;

        // 3. Otherwise build our rich native playable contraband item!
        if (custom == null) {
            custom = buildNativeContrabandItem(offer);
        }
        mailbox.deliverOrMail(buyer, custom, "Black Market: " + offer.id());
        return null;
    }

    private ItemStack buildNativeContrabandItem(BlackMarketOffer offer) {
        if (offer.id().equals("sharp6_tome")) {
            ItemStack book = new ItemStack(Material.ENCHANTED_BOOK);
            book.editMeta(EnchantmentStorageMeta.class, m -> {
                m.addStoredEnchant(Enchantment.SHARPNESS, 6, true);
                m.displayName(GuiTheme.mm(offer.name()));
                m.lore(offer.lore().stream().map(GuiTheme::mm).toList());
            });
            return book;
        }
        if (offer.id().equals("eff6_tome")) {
            ItemStack book = new ItemStack(Material.ENCHANTED_BOOK);
            book.editMeta(EnchantmentStorageMeta.class, m -> {
                m.addStoredEnchant(Enchantment.EFFICIENCY, 6, true);
                m.displayName(GuiTheme.mm(offer.name()));
                m.lore(offer.lore().stream().map(GuiTheme::mm).toList());
            });
            return book;
        }
        if (offer.id().equals("phantom_elixir")) {
            ItemStack pot = new ItemStack(Material.POTION);
            pot.editMeta(PotionMeta.class, m -> {
                m.displayName(GuiTheme.mm(offer.name()));
                m.lore(offer.lore().stream().map(GuiTheme::mm).toList());
                m.addCustomEffect(new PotionEffect(PotionEffectType.INVISIBILITY, 6000, 0), true);
                m.addCustomEffect(new PotionEffect(PotionEffectType.SPEED, 6000, 1), true);
            });
            return pot;
        }
        ItemStack item = GuiTheme.button(offer.icon(), offer.name(), true, offer.lore());
        item.editMeta(meta -> meta.getPersistentDataContainer().set(weaponKey, PersistentDataType.STRING, offer.id()));
        return item;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onUseUnstableItem(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        if (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        ItemStack item = event.getItem();
        if (item == null || !item.hasItemMeta()) return;
        String id = item.getItemMeta().getPersistentDataContainer().get(weaponKey, PersistentDataType.STRING);
        if (id == null) return;

        event.setCancelled(true);
        event.setUseInteractedBlock(Event.Result.DENY);
        event.setUseItemInHand(Event.Result.DENY);

        Player p = event.getPlayer();

        switch (id) {
            case "orbital_strike" -> {
                if (guardrail.isThrottled()) {
                    p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Orbital Strike blocked by MSPT Guardrail!"));
                    return;
                }
                Block targetBlock = p.getTargetBlockExact(80);
                Location strikeLoc = targetBlock != null ? targetBlock.getLocation().add(0.5, 1.0, 0.5) : p.getLocation();
                if (isOrbitalProtected(strikeLoc)) {
                    p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Orbital Strike blocked inside SafeZone / WorldGuard protected area!"));
                    return;
                }
                consumeOne(p, item);
                triggerNativeOrbitalStrike(p, strikeLoc);
            }
            case "orbital_stab" -> {
                if (guardrail.isThrottled()) {
                    p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Orbital Stab Shot blocked by MSPT Guardrail!"));
                    return;
                }
                Block targetBlock = p.getTargetBlockExact(90);
                Location strikeLoc = targetBlock != null ? targetBlock.getLocation().add(0.5, 1.0, 0.5) : p.getLocation();
                if (isOrbitalProtected(strikeLoc)) {
                    p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Orbital Stab Shot blocked inside SafeZone / WorldGuard protected area!"));
                    return;
                }
                consumeOne(p, item);
                triggerOrbitalStabShot(p, strikeLoc);
            }
            case "orbital_wither" -> {
                if (guardrail.isThrottled()) {
                    p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Orbital Wither Shot blocked by MSPT Guardrail!"));
                    return;
                }
                Block targetBlock = p.getTargetBlockExact(90);
                Location strikeLoc = targetBlock != null ? targetBlock.getLocation().add(0.5, 1.0, 0.5) : p.getLocation();
                if (isOrbitalProtected(strikeLoc)) {
                    p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Orbital Wither Shot blocked inside SafeZone / WorldGuard protected area!"));
                    return;
                }
                consumeOne(p, item);
                triggerOrbitalWitherShot(p, strikeLoc);
            }
            case "orbital_nuke" -> {
                if (guardrail.isThrottled()) {
                    p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Orbital Nuke Shot blocked by MSPT Guardrail!"));
                    return;
                }
                Block targetBlock = p.getTargetBlockExact(90);
                Location strikeLoc = targetBlock != null ? targetBlock.getLocation().add(0.5, 1.0, 0.5) : p.getLocation();
                if (isOrbitalProtected(strikeLoc)) {
                    p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Orbital Nuke Shot blocked inside SafeZone / WorldGuard protected area!"));
                    return;
                }
                consumeOne(p, item);
                triggerOrbitalNukeShot(p, strikeLoc);
            }
            case "pearl_cannon" -> {
                consumeOne(p, item);
                EnderPearl pearl = p.launchProjectile(EnderPearl.class);
                pearl.setVelocity(p.getLocation().getDirection().multiply(2.8));
                p.playSound(p.getLocation(), Sound.ENTITY_FIREWORK_ROCKET_LAUNCH, 1.0f, 0.8f);
                p.sendMessage(GuiTheme.mm(GuiTheme.ACCENT + "Pearl Cannon fired!"));
            }
            case "void_totem" -> {
                consumeOne(p, item);
                p.setVelocity(new Vector(0, 1.45, 0));
                p.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 120, 1));
                p.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_FALLING, 120, 0));
                p.getWorld().spawnParticle(Particle.PORTAL, p.getLocation().add(0, 1, 0), 40, 0.6, 0.8, 0.6, 0.15);
                p.playSound(p.getLocation(), Sound.ITEM_TOTEM_USE, 0.85f, 1.35f);
                p.sendActionBar(GuiTheme.mm(GuiTheme.UNSTABLE + "✦ VOID ESCAPE TOTEM ACTIVATED!"));
            }
            case "wolf_pack" -> {
                consumeOne(p, item);
                for (int i = 0; i < 4; i++) {
                    Wolf w = (Wolf) p.getWorld().spawnEntity(p.getLocation(), EntityType.WOLF);
                    w.setOwner(p);
                    w.setAdult();
                    w.customName(GuiTheme.mm(GuiTheme.GOLD + p.getName() + "'s Alpha Wolf"));
                    w.addPotionEffect(new PotionEffect(PotionEffectType.STRENGTH, 2400, 1));
                    w.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 2400, 1));
                }
                p.playSound(p.getLocation(), "entity.wolf.ambient", 1.0f, 0.9f);
                p.sendMessage(GuiTheme.mm(GuiTheme.GOLD + "Summoned 4 Alpha Combat Wolves!"));
            }
            case "chunk_ban_shulker" -> {
                consumeOne(p, item);
                mailbox.deliverOrMail(p, new ItemStack(Material.TOTEM_OF_UNDYING, 1), "Contraband Crate");
                mailbox.deliverOrMail(p, new ItemStack(Material.END_CRYSTAL, 16), "Contraband Crate");
                mailbox.deliverOrMail(p, new ItemStack(Material.OBSIDIAN, 32), "Contraband Crate");
                mailbox.deliverOrMail(p, new ItemStack(Material.ENCHANTED_GOLDEN_APPLE, 2), "Contraband Crate");
                p.playSound(p.getLocation(), Sound.BLOCK_SHULKER_BOX_OPEN, 1.0f, 0.9f);
                p.sendMessage(GuiTheme.mm(GuiTheme.UNSTABLE + "<bold>CONTRABAND CRATE OPENED!</bold> " + GuiTheme.MUTED + "High-tier raid kit delivered (overflow sent to /mailbox)."));
            }
            case "revive_token" -> openReviveTokenDialog(p);
            case "tracker_compass" -> {
                Player nearest = null;
                double bestDistSq = 500.0 * 500.0;
                Location from = p.getLocation();
                for (Player cand : p.getWorld().getPlayers()) {
                    if (cand.equals(p)) continue;
                    if (vanish != null && !vanish.canSee(p, cand)) continue;
                    if (grace != null && grace.isProtected(cand.getUniqueId())) continue;
                    if (zones != null && zones.getZoneTypeAt(cand.getLocation()) == ZoneService.ZoneType.SAFEZONE) continue;
                    double dSq = from.distanceSquared(cand.getLocation());
                    if (dSq <= bestDistSq) {
                        bestDistSq = dSq;
                        nearest = cand;
                    }
                }
                if (nearest == null) {
                    p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "🧭 No huntable players detected within 500 blocks! (Charge NOT consumed)"));
                    return;
                }
                consumeOne(p, item);
                Location targetLoc = nearest.getLocation().clone();
                int dist = (int) Math.round(Math.sqrt(bestDistSq));
                String dir = cardinalDirection(from, targetLoc);
                p.setCompassTarget(targetLoc);
                p.playSound(from, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1.0f, 1.2f);
                p.sendMessage(GuiTheme.mm(GuiTheme.ACCENT + "<bold>🧭 TRACKER LOCKED!</bold> "
                        + GuiTheme.MUTED + "Nearest player detected <white>~" + dist + " blocks " + dir + GuiTheme.MUTED + "! Compass locked for 20s."));
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    if (p.isOnline()) {
                        p.setCompassTarget(p.getWorld().getSpawnLocation());
                        p.sendActionBar(GuiTheme.mm(GuiTheme.MUTED + "🧭 Tracker Compass signal faded."));
                    }
                }, 400L);
            }
        }
    }

    private void openReviveTokenDialog(Player holder) {
        ClickCallback.Options opts = ClickCallback.Options.builder().uses(1).lifetime(Duration.ofMinutes(3)).build();
        ActionButton confirm = ActionButton.builder(GuiTheme.mm(GuiTheme.SUCCESS + "✔ Revive Player"))
                .width(150)
                .action(DialogAction.customClick((resp, audience) -> {
                    if (!(audience instanceof Player p) || !p.isOnline()) return;
                    String targetName = resp.getText("target");
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        if (targetName == null || targetName.isBlank()) {
                            p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Enter a player name to revive."));
                            return;
                        }
                        ItemStack hand = p.getInventory().getItemInMainHand();
                        if (hand.getType().isAir() || !hand.hasItemMeta()
                                || !"revive_token".equals(hand.getItemMeta().getPersistentDataContainer().get(weaponKey, PersistentDataType.STRING))) {
                            p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Hold your Revive Token in your main hand!"));
                            return;
                        }
                        OfflinePlayer target = Bukkit.getOfflinePlayer(targetName.trim());
                        consumeOne(p, hand);
                        pardonDeathban(target.getUniqueId());
                        p.playSound(p.getLocation(), Sound.ITEM_TOTEM_USE, 0.9f, 1.2f);
                        Bukkit.broadcast(GuiTheme.mm(GuiTheme.SUCCESS + "<bold>✦ REVIVED!</bold> <white>" + p.getName()
                                + GuiTheme.MUTED + " used a Revive Token to unban <white>" + targetName.trim() + GuiTheme.MUTED + "!"));
                    });
                }, opts))
                .build();
        ActionButton cancel = ActionButton.builder(GuiTheme.mm(GuiTheme.DANGER + "✕ Cancel")).width(150).build();

        Dialog dialog = Dialog.create(b -> b.empty()
                .base(DialogBase.builder(GuiTheme.mm(GuiTheme.SUCCESS + "<bold>Use Unstable Revive Token</bold>"))
                        .canCloseWithEscape(true)
                        .afterAction(DialogBase.DialogAfterAction.CLOSE)
                        .body(List.of(DialogBody.plainMessage(GuiTheme.mm(GuiTheme.MUTED + "Enter the username of a deathbanned player to pardon them immediately."))))
                        .inputs(List.of(DialogInput.text("target", GuiTheme.mm(GuiTheme.ACCENT + "Player Name")).width(220).initial("").maxLength(24).build()))
                        .build())
                .type(DialogType.confirmation(confirm, cancel)));
        holder.showDialog(dialog);
    }

    private void triggerNativeOrbitalStrike(Player caller, Location center) {
        caller.sendMessage(GuiTheme.mm(GuiTheme.PRIMARY + "<bold>ORBITAL STRIKE LOCKED!</bold> " + GuiTheme.MUTED + "Impact in 5 seconds..."));
        center.getWorld().playSound(center, Sound.BLOCK_BEACON_ACTIVATE, 2.0f, 0.6f);

        new BukkitRunnable() {
            int ticks = 0;
            @Override
            public void run() {
                if (center.getWorld() == null) { cancel(); return; }
                if (ticks >= 100) {
                    if (!guardrail.isThrottled()) {
                        center.getWorld().strikeLightningEffect(center);
                        boolean allowBreak = worldGuard == null || worldGuard.isBuildAllowed(center);
                        if (coreProtect != null && allowBreak) coreProtect.logRemoval("#orbital:" + caller.getName(), center, center.getBlock().getType(), center.getBlock().getBlockData());
                        center.getWorld().createExplosion(center, 4.5f, false, allowBreak, caller.isOnline() ? caller : null);
                    }
                    cancel();
                    return;
                }
                for (double y = 0; y < 40; y += 2.0) {
                    center.getWorld().spawnParticle(Particle.END_ROD, center.clone().add(0, y, 0), 2, 0.1, 0.1, 0.1, 0.01);
                }
                ticks += 10;
            }
        }.runTaskTimer(plugin, 0L, 10L);
    }

    private boolean isOrbitalProtected(Location loc) {
        if (zones != null && zones.getZoneTypeAt(loc) == ZoneService.ZoneType.SAFEZONE) return true;
        return worldGuard != null && (!worldGuard.isPvpAllowed(loc) || !worldGuard.isBuildAllowed(loc));
    }

    /** Orbital Stab Shot: Pinpoint piercing vertical blast column drilling 18 blocks straight down! */
    private void triggerOrbitalStabShot(Player caller, Location center) {
        caller.sendMessage(GuiTheme.mm("<gradient:#38bdf8:#ef4444><bold>⚡ ORBITAL STAB LOCKED!</bold></gradient> " + GuiTheme.MUTED + "Piercing beam fires in 3.5 seconds..."));
        center.getWorld().playSound(center, Sound.BLOCK_BEACON_ACTIVATE, 2.0f, 1.4f);

        new BukkitRunnable() {
            int ticks = 0;
            @Override
            public void run() {
                if (center.getWorld() == null) { cancel(); return; }
                if (ticks >= 70) {
                    if (!guardrail.isThrottled() && !isOrbitalProtected(center)) {
                        center.getWorld().strikeLightningEffect(center);
                        boolean allowBreak = worldGuard == null || worldGuard.isBuildAllowed(center);
                        // 6 focused descending vertical blasts every 3 blocks straight down (pierces vaults!)
                        for (int depth = 0; depth < 6; depth++) {
                            final int d = depth;
                            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                                Location drill = center.clone().subtract(0, d * 3.0, 0);
                                if (drill.getY() <= center.getWorld().getMinHeight() + 5) return;
                                if (coreProtect != null && allowBreak) {
                                    coreProtect.logRemoval("#orbital_stab:" + caller.getName(), drill, drill.getBlock().getType(), drill.getBlock().getBlockData());
                                }
                                drill.getWorld().spawnParticle(Particle.SONIC_BOOM, drill, 2, 0.2, 0.2, 0.2, 0.01);
                                drill.getWorld().createExplosion(drill, 3.6f, false, allowBreak, caller.isOnline() ? caller : null);
                            }, d * 3L);
                        }
                    }
                    cancel();
                    return;
                }
                for (double y = 0; y < 50; y += 1.8) {
                    center.getWorld().spawnParticle(Particle.ELECTRIC_SPARK, center.clone().add(0, y, 0), 3, 0.08, 0.08, 0.08, 0.01);
                }
                ticks += 10;
            }
        }.runTaskTimer(plugin, 0L, 10L);
    }

    /** Orbital Wither Shot: Dark orbital beam + 6-Wither-Skull barrage + temporary 45s enraged Orbital Wither! */
    private void triggerOrbitalWitherShot(Player caller, Location center) {
        caller.sendMessage(GuiTheme.mm("<gradient:#a855f7:#1e1b4b><bold>☠ ORBITAL WITHER LOCKED!</bold></gradient> " + GuiTheme.MUTED + "Dark bombardment in 4 seconds..."));
        center.getWorld().playSound(center, Sound.ENTITY_WITHER_SPAWN, 1.8f, 0.75f);

        new BukkitRunnable() {
            int ticks = 0;
            @Override
            public void run() {
                if (center.getWorld() == null) { cancel(); return; }
                if (ticks >= 80) {
                    if (!guardrail.isThrottled() && !isOrbitalProtected(center)) {
                        center.getWorld().strikeLightningEffect(center);
                        // Drop 6 Wither Skulls in a tight ring from orbit
                        for (int i = 0; i < 6; i++) {
                            final boolean charged = (i % 2 == 0);
                            double angle = (Math.PI * 2.0 * i) / 6.0;
                            Location sky = center.clone().add(Math.cos(angle) * 3.5, 22.0, Math.sin(angle) * 3.5);
                            center.getWorld().spawn(sky, WitherSkull.class, sk -> {
                                sk.setCharged(charged);
                                sk.setDirection(new Vector(0, -1, 0));
                                sk.setVelocity(new Vector(0, -1.6, 0));
                                if (caller.isOnline()) sk.setShooter(caller);
                            });
                        }
                        // Inflict Wither II shockwave on nearby entities
                        for (Entity near : center.getWorld().getNearbyEntities(center, 10.0, 8.0, 10.0)) {
                            if (near instanceof LivingEntity le && !near.equals(caller)) {
                                le.addPotionEffect(new PotionEffect(PotionEffectType.WITHER, 140, 1));
                                le.addPotionEffect(new PotionEffect(PotionEffectType.DARKNESS, 100, 0));
                            }
                        }
                        // Spawn a temporary 45s Orbital Wither boss minion (auto-despawns cleanly so zero lag!)
                        Wither orbWither = center.getWorld().spawn(center.clone().add(0, 3.0, 0), Wither.class, w -> {
                            w.customName(GuiTheme.mm("<gradient:#a855f7:#ef4444><bold>☠ ORBITAL WITHER</bold></gradient> " + GuiTheme.MUTED + "(" + caller.getName() + ")"));
                            w.setCustomNameVisible(true);
                            w.setRemoveWhenFarAway(true);
                        });
                        Bukkit.getScheduler().runTaskLater(plugin, () -> {
                            if (orbWither.isValid() && !orbWither.isDead()) {
                                orbWither.getWorld().spawnParticle(Particle.SOUL_FIRE_FLAME, orbWither.getLocation(), 35, 1.0, 1.0, 1.0, 0.08);
                                orbWither.remove();
                            }
                        }, 900L);
                    }
                    cancel();
                    return;
                }
                for (double y = 0; y < 45; y += 2.0) {
                    center.getWorld().spawnParticle(Particle.SOUL_FIRE_FLAME, center.clone().add(0, y, 0), 3, 0.25, 0.1, 0.25, 0.01);
                }
                ticks += 10;
            }
        }.runTaskTimer(plugin, 0L, 10L);
    }

    /** Orbital Nuke Shot: Dramatic 6s siren + concentric high-yield multi-blast Orbital Nuke! */
    private void triggerOrbitalNukeShot(Player caller, Location center) {
        String coords = center.getBlockX() + ", " + center.getBlockY() + ", " + center.getBlockZ();
        for (Player near : center.getWorld().getPlayers()) {
            if (near.getLocation().distanceSquared(center) <= 6400.0) {
                near.sendMessage(GuiTheme.mm("<gradient:#ff2222:#fbbf24><bold>☢ WARNING: ORBITAL NUKE INCOMING!</bold></gradient> "
                        + GuiTheme.MUTED + "Impact at <white>" + coords + GuiTheme.MUTED + " in <red>6 seconds</red>! EVACUATE!"));
                near.playSound(near.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 1.0f, 0.6f);
            }
        }

        new BukkitRunnable() {
            int ticks = 0;
            @Override
            public void run() {
                if (center.getWorld() == null) { cancel(); return; }
                if (ticks >= 120) {
                    if (!guardrail.isThrottled() && !isOrbitalProtected(center)) {
                        boolean allowBreak = worldGuard == null || worldGuard.isBuildAllowed(center);
                        if (coreProtect != null && allowBreak) {
                            coreProtect.logRemoval("#orbital_nuke:" + caller.getName(), center, center.getBlock().getType(), center.getBlock().getBlockData());
                        }
                        center.getWorld().strikeLightningEffect(center);
                        center.getWorld().playSound(center, Sound.ENTITY_GENERIC_EXPLODE, 2.5f, 0.45f);
                        center.getWorld().createExplosion(center, 7.5f, true, allowBreak, caller.isOnline() ? caller : null);

                        // 4 concentric secondary shockwave blasts staggered by 4 ticks for MSPT safety
                        double[][] offsets = {{5.0, 0.0}, {-5.0, 0.0}, {0.0, 5.0}, {0.0, -5.0}};
                        for (int i = 0; i < offsets.length; i++) {
                            final double ox = offsets[i][0];
                            final double oz = offsets[i][1];
                            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                                Location ring = center.clone().add(ox, 0.0, oz);
                                if (!isOrbitalProtected(ring) && !guardrail.isThrottled()) {
                                    ring.getWorld().createExplosion(ring, 4.8f, false, allowBreak, caller.isOnline() ? caller : null);
                                }
                            }, (i + 1) * 4L);
                        }

                        // Mushroom cloud particles + radiation shockwave
                        for (double y = 0; y <= 24; y += 2.0) {
                            double r = y > 16 ? 4.5 : 1.2;
                            center.getWorld().spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, center.clone().add(0, y, 0), 14, r, 0.6, r, 0.02);
                            center.getWorld().spawnParticle(Particle.FLAME, center.clone().add(0, y * 0.6, 0), 8, r * 0.7, 0.5, r * 0.7, 0.05);
                        }
                        for (Entity near : center.getWorld().getNearbyEntities(center, 18.0, 14.0, 18.0)) {
                            if (near instanceof LivingEntity le && !near.equals(caller)) {
                                le.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 80, 0));
                                le.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 120, 1));
                            }
                        }
                        Bukkit.broadcast(GuiTheme.mm("<gradient:#ff2222:#fbbf24><bold>☢ ORBITAL NUKE DETONATED!</bold></gradient> "
                                + GuiTheme.MUTED + "<white>" + caller.getName() + GuiTheme.MUTED + " nuked coordinates <white>" + coords + GuiTheme.MUTED + "!"));
                    }
                    cancel();
                    return;
                }
                // Expanding red/gold orbital targeting rings during 6s countdown
                double radius = Math.max(1.5, 8.0 - (ticks / 18.0));
                for (int i = 0; i < 16; i++) {
                    double a = (Math.PI * 2.0 * i) / 16.0;
                    center.getWorld().spawnParticle(Particle.FLAME, center.clone().add(Math.cos(a) * radius, 0.5, Math.sin(a) * radius), 1, 0, 0, 0, 0);
                }
                for (double y = 0; y < 55; y += 2.5) {
                    center.getWorld().spawnParticle(Particle.END_ROD, center.clone().add(0, y, 0), 2, 0.15, 0.15, 0.15, 0.01);
                }
                if (ticks % 20 == 0) {
                    center.getWorld().playSound(center, Sound.BLOCK_NOTE_BLOCK_PLING, 2.0f, 0.6f + (ticks / 120.0f));
                }
                ticks += 10;
            }
        }.runTaskTimer(plugin, 0L, 10L);
    }

    private static String cardinalDirection(Location from, Location to) {
        double dx = to.getX() - from.getX();
        double dz = to.getZ() - from.getZ();
        String ns = Math.abs(dz) < 15 ? "" : (dz < 0 ? "North" : "South");
        String ew = Math.abs(dx) < 15 ? "" : (dx > 0 ? "East" : "West");
        if (ns.isEmpty() && ew.isEmpty()) return "Nearby";
        if (!ns.isEmpty() && !ew.isEmpty()) return ns + "-" + ew;
        return ns + ew;
    }

    private void consumeOne(Player p, ItemStack stack) {
        if (stack.getAmount() > 1) stack.setAmount(stack.getAmount() - 1);
        else p.getInventory().setItemInMainHand(null);
    }

    public void pardonDeathban(UUID uuid) {
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("DELETE FROM deathbans WHERE uuid = ?")) {
            ps.setString(1, uuid.toString());
            ps.executeUpdate();
        } catch (SQLException ignored) {}
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        double finalHealth = player.getHealth() - event.getFinalDamage();

        if (finalHealth <= 2.0 && soulLinkArmed.remove(player.getUniqueId())) {
            event.setCancelled(true);
            player.setHealth(Math.max(2.0, player.getHealth()));
            player.setNoDamageTicks(40);
            Location dest = resolveRecallDestination(player);
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (!player.isOnline()) return;
                player.teleport(dest);
                player.playSound(dest, Sound.ITEM_TOTEM_USE, 0.9f, 1.2f);
                player.sendMessage(GuiTheme.mm(GuiTheme.PRIMARY + "<bold>SOUL LINK TRIGGERED!</bold> " + GuiTheme.MUTED + "Emergency stasis recalled you safely."));
            });
            return;
        }

        if (cfg != null && cfg.getBoolean("unstable.smart-totem-immortality.enabled", true) && immortalPlayers.contains(player.getUniqueId())) {
            boolean holdingTotem = player.getInventory().getItemInMainHand().getType() == Material.TOTEM_OF_UNDYING
                    || player.getInventory().getItemInOffHand().getType() == Material.TOTEM_OF_UNDYING;
            if (!holdingTotem && finalHealth <= 1.0) {
                event.setDamage(Math.max(0.0, player.getHealth() - 1.0));
            }
        }
    }

    private Location resolveRecallDestination(Player player) {
        String teamName = teams.getPlayerTeam(player.getUniqueId());
        if (teamName != null) {
            List<String> tHomes = teams.listLocations(teamName, "HOME");
            if (!tHomes.isEmpty()) {
                Location l = teams.getLocation(teamName, "HOME", tHomes.getFirst());
                if (l != null) return l;
            }
        }
        Location respawn = player.getRespawnLocation(false);
        return respawn != null ? respawn : player.getWorld().getSpawnLocation();
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDeath(PlayerDeathEvent event) {
        if (cfg == null) return;
        Player victim = event.getEntity();
        Location loc = victim.getLocation();

        if (cfg.getBoolean("unstable.wither-death-sound.enabled", true)) {
            double r = cfg.getDouble("unstable.wither-death-sound.radius-blocks", 100.0);
            double rSq = r * r;
            for (Player near : loc.getWorld().getPlayers()) {
                if (near.getLocation().distanceSquared(loc) <= rSq) {
                    near.playSound(loc, Sound.ENTITY_WITHER_SPAWN, 0.7f, 0.9f);
                }
            }
        }

        if (cfg.getBoolean("unstable.proximity-stealth.enabled", true)
                && cfg.getBoolean("unstable.proximity-stealth.hide-global-deaths", true)) {
            Component deathMsg = event.deathMessage();
            event.deathMessage(null);
            if (deathMsg != null) {
                double r = cfg.getDouble("unstable.proximity-stealth.radius-blocks", 100.0);
                double rSq = r * r;
                for (Player near : loc.getWorld().getPlayers()) {
                    if (near.getLocation().distanceSquared(loc) <= rSq) {
                        near.sendMessage(deathMsg);
                    }
                }
            }
        }

        if (cfg.getBoolean("unstable.deathban.enabled", false) && !victim.hasPermission("fractured.unstable.admin")) {
            long mins = cfg.getLong("unstable.deathban.duration-minutes", 60);
            long expiresAt = System.currentTimeMillis() + (mins * 60_000L);
            String sql = db.isMysql()
                    ? "INSERT INTO deathbans (uuid, expires_at, reason) VALUES (?, ?, 'Deathban') ON DUPLICATE KEY UPDATE expires_at = VALUES(expires_at)"
                    : "INSERT INTO deathbans (uuid, expires_at, reason) VALUES (?, ?, 'Deathban') ON CONFLICT(uuid) DO UPDATE SET expires_at = excluded.expires_at";
            try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
                ps.setString(1, victim.getUniqueId().toString());
                ps.setLong(2, expiresAt);
                ps.executeUpdate();
            } catch (SQLException ignored) {}

            String kickRaw = cfg.getString("unstable.deathban.kick-message", "<#ff3b3b>Deathbanned for {remaining}")
                    .replace("{remaining}", mins + "m");
            Bukkit.getScheduler().runTaskLater(plugin, () -> victim.kick(GuiTheme.mm(kickRaw)), 2L);
        }
    }

    @EventHandler
    public void onAdvancement(PlayerAdvancementDoneEvent event) {
        if (cfg == null) return;
        if (cfg.getBoolean("unstable.proximity-stealth.enabled", true)
                && cfg.getBoolean("unstable.proximity-stealth.hide-global-advancements", true)) {
            Component msg = event.message();
            if (msg == null) return;
            event.message(null);
            Location loc = event.getPlayer().getLocation();
            double r = cfg.getDouble("unstable.proximity-stealth.radius-blocks", 100.0);
            double rSq = r * r;
            for (Player near : loc.getWorld().getPlayers()) {
                if (near.getLocation().distanceSquared(loc) <= rSq) {
                    near.sendMessage(msg);
                }
            }
        }
    }

    @EventHandler
    public void onPreLogin(AsyncPlayerPreLoginEvent event) {
        if (cfg == null || !cfg.getBoolean("unstable.deathban.enabled", false)) return;
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("SELECT expires_at FROM deathbans WHERE uuid = ?")) {
            ps.setString(1, event.getUniqueId().toString());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    long exp = rs.getLong(1);
                    long rem = exp - System.currentTimeMillis();
                    if (rem > 0) {
                        long mins = Math.max(1L, rem / 60_000L);
                        String kickRaw = cfg.getString("unstable.deathban.kick-message", "<#ff3b3b>Deathbanned ({remaining})")
                                .replace("{remaining}", mins + "m");
                        event.disallow(AsyncPlayerPreLoginEvent.Result.KICK_BANNED, GuiTheme.mm(kickRaw));
                    } else {
                        pardonDeathban(event.getUniqueId());
                    }
                }
            }
        } catch (SQLException ignored) {}
    }
}
