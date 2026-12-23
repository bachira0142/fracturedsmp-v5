package com.fracturedsmp.modules.unstable;

import com.fracturedsmp.core.compat.OptionalPluginBridge;
import com.fracturedsmp.core.integrations.CoreProtectBridge;
import com.fracturedsmp.core.integrations.WorldGuardBridge;
import com.fracturedsmp.core.security.VanishService;
import com.fracturedsmp.modules.grace.GracePeriodService;
import com.fracturedsmp.modules.zones.ZoneService;
import com.fracturedsmp.core.perf.PerformanceGuardrail;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.economy.EconomyService;
import com.fracturedsmp.economy.MoneyUtil;
import com.fracturedsmp.modules.mailbox.MailboxService;
import com.fracturedsmp.modules.teams.TeamService;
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
import org.bukkit.entity.EnderPearl;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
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
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;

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
    public record BlackMarketOffer(String id, String name, Material icon, long priceCents, long cooldownSec, boolean msptGated, String command, List<String> lore) {}

    private final Plugin plugin;
    private final DatabaseManager db;
    private final EconomyService economy;
    private final MailboxService mailbox;
    private final PerformanceGuardrail guardrail;
    private final OptionalPluginBridge bridge;
    private final TeamService teams;
    private WorldGuardBridge worldGuard;
    private CoreProtectBridge coreProtect;
    private VanishService vanish;
    private GracePeriodService grace;
    private ZoneService zones;
    private final NamespacedKey weaponKey;

    private YamlConfiguration cfg;
    private final Map<String, BlackMarketOffer> offers = new LinkedHashMap<>();
    private final Map<String, Long> cooldowns = new ConcurrentHashMap<>();
    private final Set<UUID> immortalPlayers = ConcurrentHashMap.newKeySet();
    private final Set<UUID> soulLinkArmed = ConcurrentHashMap.newKeySet();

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

    public void setTrackerServices(VanishService vanish, GracePeriodService grace, ZoneService zones) {
        this.vanish = vanish;
        this.grace = grace;
        this.zones = zones;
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
                offers.put(id, new BlackMarketOffer(
                        id,
                        s.getString("name", id),
                        icon,
                        price,
                        s.getLong("cooldown-seconds", 600),
                        s.getBoolean("mspt-gated", false),
                        s.getString("unstablecore-command", ""),
                        s.getStringList("lore")
                ));
            }
        }
    }

    public boolean isUnstableCoreDetected() {
        return bridge.isHooked("UnstableCore");
    }

    public double getWorldEconomyMultiplier(String worldName) {
        if (cfg == null) return 1.0;
        return cfg.getDouble("unstable.dimension-economy-multipliers." + worldName, 1.0);
    }

    public List<BlackMarketOffer> getOffers() {
        return new ArrayList<>(offers.values());
    }

    public long getCooldownRemainingSeconds(UUID buyer, String offerId) {
        long nextAllowed = cooldowns.getOrDefault(buyer + ":" + offerId, 0L);
        long rem = nextAllowed - System.currentTimeMillis();
        return rem > 0 ? (rem + 999L) / 1000L : 0L;
    }

    public boolean toggleImmortal(UUID uuid) {
        if (immortalPlayers.contains(uuid)) {
            immortalPlayers.remove(uuid);
            return false;
        }
        immortalPlayers.add(uuid);
        return true;
    }

    public boolean hasSoulLinkArmed(UUID uuid) {
        return soulLinkArmed.contains(uuid);
    }

    public String purchaseOffer(Player buyer, BlackMarketOffer offer) {
        if (offer.msptGated() && guardrail.isThrottled()) {
            return "Blocked by MSPT Guardrail (" + String.format("%.1f", guardrail.getMspt()) + "ms). Wait for load to normalize.";
        }
        if (offer.id().equals("soul_link_charge") && soulLinkArmed.contains(buyer.getUniqueId())) {
            return "Your Soul Link Stasis is ALREADY armed! Use it before buying another.";
        }
        long cdRem = getCooldownRemainingSeconds(buyer.getUniqueId(), offer.id());
        if (cdRem > 0) {
            return "Black Market cooldown: " + cdRem + "s remaining.";
        }
        if (!economy.withdraw(buyer.getUniqueId(), offer.priceCents(), "blackmarket:" + offer.id())) {
            return "Insufficient funds (Need " + MoneyUtil.format(economy.symbol(), offer.priceCents()) + ").";
        }
        cooldowns.put(buyer.getUniqueId() + ":" + offer.id(), System.currentTimeMillis() + (offer.cooldownSec() * 1000L));

        if (offer.id().equals("soul_link_charge")) {
            soulLinkArmed.add(buyer.getUniqueId());
            buyer.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "Soul Link Stasis ARMED! Dropping to 1 heart will auto-recall you."));
            return null;
        }

        // Try UnstableCore dispatch safely; if command returns false or throws, fall back to native playable PDC item!
        if (isUnstableCoreDetected() && offer.command() != null && !offer.command().isBlank()) {
            try {
                boolean dispatched = Bukkit.dispatchCommand(Bukkit.getConsoleSender(), offer.command().replace("{player}", buyer.getName()));
                if (dispatched) return null;
            } catch (Exception ex) {
                plugin.getLogger().warning("UnstableCore command failed for " + offer.id() + ", falling back to native item: " + ex.getMessage());
            }
        }

        ItemStack custom = GuiTheme.button(offer.icon(), offer.name(), true, offer.lore());
        custom.editMeta(meta -> meta.getPersistentDataContainer().set(weaponKey, PersistentDataType.STRING, offer.id()));
        // Deliver safely via MailboxService so a full inventory NEVER deletes a $500k contraband item!
        mailbox.deliverOrMail(buyer, custom, "Black Market: " + offer.id());
        return null;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onUseUnstableItem(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        if (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        ItemStack item = event.getItem();
        if (item == null || !item.hasItemMeta()) return;
        String id = item.getItemMeta().getPersistentDataContainer().get(weaponKey, PersistentDataType.STRING);
        if (id == null) return;

        // Completely block vanilla placement/throwing (Beacon, Shulker, Ender Eye, Totem)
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
                if (worldGuard != null && (!worldGuard.isPvpAllowed(strikeLoc) || !worldGuard.isBuildAllowed(strikeLoc))) {
                    p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Orbital Strike blocked by WorldGuard protected region!"));
                    return;
                }
                consumeOne(p, item);
                triggerNativeOrbitalStrike(p, strikeLoc);
            }
            case "pearl_cannon" -> {
                consumeOne(p, item);
                EnderPearl pearl = p.launchProjectile(EnderPearl.class);
                pearl.setVelocity(p.getLocation().getDirection().multiply(2.8));
                p.playSound(p.getLocation(), Sound.ENTITY_FIREWORK_ROCKET_LAUNCH, 1.0f, 0.8f);
                p.sendMessage(GuiTheme.mm(GuiTheme.ACCENT + "Pearl Cannon fired!"));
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
                if (center.getWorld() == null) {
                    cancel();
                    return;
                }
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

        // Soul Link Emergency Stasis Recall at <= 1 Heart (2.0 HP) — scheduled safely next tick with brief immunity!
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

        // Smart Totem Immortality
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
