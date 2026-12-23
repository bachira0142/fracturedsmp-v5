package com.fracturedsmp.modules.unstable;

import com.fracturedsmp.core.integrations.DiscordBridge;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.economy.MoneyUtil;
import com.fracturedsmp.modules.bounty.BountyService;
import com.fracturedsmp.modules.mailbox.MailboxService;
import com.fracturedsmp.storage.DatabaseManager;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class ArtifactService implements Listener {
    public record ArtifactDef(String id, String display, Material material, int customModelData, String abilityDesc, int cooldownSec) {}
    public record ArtifactState(String id, UUID holderUuid, String holderName, boolean active) {}

    private final Plugin plugin;
    private final DatabaseManager db;
    private final BountyService bounties;
    private final MailboxService mailbox;
    private final DiscordBridge discord;
    private final NamespacedKey artifactKey;

    private final Map<String, ArtifactDef> defs = new LinkedHashMap<>();
    private final Map<String, ArtifactState> states = new ConcurrentHashMap<>();
    private final Map<String, Long> abilityCooldowns = new ConcurrentHashMap<>();

    public ArtifactService(Plugin plugin, DatabaseManager db, BountyService bounties, MailboxService mailbox, DiscordBridge discord) {
        this.plugin = plugin;
        this.db = db;
        this.bounties = bounties;
        this.mailbox = mailbox;
        this.discord = discord;
        this.artifactKey = new NamespacedKey(plugin, "fractured_artifact_id");

        defs.put("fractured_mace", new ArtifactDef(
                "fractured_mace",
                "<gradient:#fbbf24:#ef4444><bold>⚡ Fractured Mace</bold></gradient>",
                Material.MACE,
                1001,
                "Hits trigger a Fracture Shockwave knocking enemies back (12s CD).",
                12
        ));
        defs.put("void_scythe", new ArtifactDef(
                "void_scythe",
                "<gradient:#a855f7:#312e81><bold>☠ Void Scythe</bold></gradient>",
                Material.NETHERITE_HOE,
                1002,
                "Right-Click to Void Blink 10 blocks forward & inflict Wither (15s CD).",
                15
        ));
        defs.put("chrono_blade", new ArtifactDef(
                "chrono_blade",
                "<gradient:#3fe0d0:#38bdf8><bold>⏳ Chrono Blade</bold></gradient>",
                Material.NETHERITE_SWORD,
                1003,
                "Right-Click to Time-Freeze nearby enemies in 6 blocks for 4s (20s CD).",
                20
        ));
        defs.put("solar_bow", new ArtifactDef(
                "solar_bow",
                "<gradient:#fde047:#f97316><bold>☀ Solar Bow</bold></gradient>",
                Material.BOW,
                1004,
                "Arrows strike enemies with Solar Lightning on hit (10s CD).",
                10
        ));
    }

    public void reload() {
        states.clear();
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("SELECT artifact_id, holder_uuid, holder_name, active FROM server_artifacts");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                String id = rs.getString(1).toLowerCase(Locale.ROOT);
                String u = rs.getString(2);
                states.put(id, new ArtifactState(id, (u == null || u.isBlank()) ? null : UUID.fromString(u), rs.getString(3), rs.getBoolean(4)));
            }
        } catch (SQLException ignored) {}
    }

    public List<ArtifactDef> getDefinitions() { return new ArrayList<>(defs.values()); }
    public ArtifactDef getDefinition(String id) { return id == null ? null : defs.get(id.toLowerCase(Locale.ROOT)); }
    public ArtifactState getState(String id) { return states.get(id.toLowerCase(Locale.ROOT)); }

    public String getArtifactId(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return null;
        return item.getItemMeta().getPersistentDataContainer().get(artifactKey, PersistentDataType.STRING);
    }

    public String spawnUniqueArtifact(String artifactId, Player recipient) {
        ArtifactDef def = getDefinition(artifactId);
        if (def == null) return "Unknown artifact. Choose: fractured_mace, void_scythe, chrono_blade, solar_bow.";
        ArtifactState existing = states.get(def.id());
        if (existing != null && existing.active()) {
            return def.display().replaceAll("<[^>]+>", "") + " ALREADY exists on the server (Holder: "
                    + (existing.holderName() == null ? "Unclaimed Drop" : existing.holderName()) + ")! Use /artifact reset " + def.id() + " first.";
        }

        ItemStack weapon = buildArtifactItem(def);
        mailbox.deliverOrMail(recipient, weapon, "1-of-1 Artifact: " + def.id());
        updateHolder(def.id(), recipient.getUniqueId(), recipient.getName(), true);
        applyArtifactAutoBounty(recipient, def);

        recipient.getWorld().strikeLightningEffect(recipient.getLocation());
        Bukkit.broadcast(GuiTheme.mm(
                GuiTheme.UNSTABLE + "<bold>⚡ 1-OF-1 ARTIFACT AWAKENED!</bold> <white>" + recipient.getName()
                + GuiTheme.MUTED + " now wields " + def.display() + GuiTheme.MUTED + "!"
        ));
        if (discord != null) {
            discord.sendEmbed(DiscordBridge.Channel.EVENTS,
                    "⚡ 1-of-1 Artifact Claimed!",
                    "**" + recipient.getName() + "** now holds **" + stripTags(def.display()) + "**!\nA cash bounty has been placed on their head.",
                    16753920);
        }
        return null;
    }

    public boolean resetArtifact(String artifactId) {
        ArtifactDef def = getDefinition(artifactId);
        if (def == null) return false;
        states.remove(def.id());
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("DELETE FROM server_artifacts WHERE artifact_id = ?")) {
            ps.setString(1, def.id());
            ps.executeUpdate();
            return true;
        } catch (SQLException e) {
            return false;
        }
    }

    private ItemStack buildArtifactItem(ArtifactDef def) {
        ItemStack stack = new ItemStack(def.material());
        stack.editMeta(meta -> {
            meta.displayName(GuiTheme.mm(def.display()));
            meta.lore(List.of(
                    GuiTheme.mm(GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━━━━"),
                    GuiTheme.mm(GuiTheme.GOLD + "★ SERVER-UNIQUE 1-OF-1 ARTIFACT ★"),
                    GuiTheme.mm(GuiTheme.MUTED + def.abilityDesc()),
                    GuiTheme.mm(GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━━━━"),
                    GuiTheme.mm(GuiTheme.DANGER + "⚠ Drops on death · Attracts Auto-Bounty!")
            ));
            meta.setUnbreakable(true);
            meta.setCustomModelData(def.customModelData());
            meta.setEnchantmentGlintOverride(true);
            meta.addItemFlags(ItemFlag.HIDE_UNBREAKABLE);
            if (def.material() == Material.NETHERITE_SWORD) meta.addEnchant(Enchantment.SHARPNESS, 5, true);
            if (def.material() == Material.BOW) meta.addEnchant(Enchantment.POWER, 5, true);
            meta.getPersistentDataContainer().set(artifactKey, PersistentDataType.STRING, def.id());
        });
        return stack;
    }

    private void updateHolder(String id, UUID uuid, String name, boolean active) {
        ArtifactState st = new ArtifactState(id, uuid, name, active);
        states.put(id, st);
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            String sql = db.isMysql()
                    ? "INSERT INTO server_artifacts (artifact_id, holder_uuid, holder_name, active, updated_at) VALUES (?, ?, ?, ?, ?) ON DUPLICATE KEY UPDATE holder_uuid=VALUES(holder_uuid), holder_name=VALUES(holder_name), active=VALUES(active), updated_at=VALUES(updated_at)"
                    : "INSERT INTO server_artifacts (artifact_id, holder_uuid, holder_name, active, updated_at) VALUES (?, ?, ?, ?, ?) ON CONFLICT(artifact_id) DO UPDATE SET holder_uuid=excluded.holder_uuid, holder_name=excluded.holder_name, active=excluded.active, updated_at=excluded.updated_at";
            try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
                ps.setString(1, id);
                ps.setString(2, uuid == null ? "" : uuid.toString());
                ps.setString(3, name == null ? "" : name);
                ps.setBoolean(4, active);
                ps.setLong(5, System.currentTimeMillis());
                ps.executeUpdate();
            } catch (SQLException ignored) {}
        });
    }

    private void applyArtifactAutoBounty(Player holder, ArtifactDef def) {
        long bounty = MoneyUtil.parseCents(plugin.getConfig().getString("artifacts.holder-auto-bounty", "25000.00"));
        if (bounty > 0) {
            bounties.addSystemBounty(holder, bounty, "Wielding " + stripTags(def.display()));
        }
    }

    private boolean checkCooldown(Player p, ArtifactDef def) {
        String key = p.getUniqueId() + ":" + def.id();
        long now = System.currentTimeMillis();
        long until = abilityCooldowns.getOrDefault(key, 0L);
        if (now < until) {
            p.sendActionBar(GuiTheme.mm(GuiTheme.DANGER + stripTags(def.display()) + " cooldown: <white>" + ((until - now + 999L) / 1000L) + "s"));
            return false;
        }
        abilityCooldowns.put(key, now + (def.cooldownSec() * 1000L));
        return true;
    }

    @EventHandler
    public void onRightClickAbility(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        if (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        String id = getArtifactId(event.getItem());
        if (id == null) return;
        ArtifactDef def = getDefinition(id);
        if (def == null) return;
        Player p = event.getPlayer();

        if (id.equals("void_scythe")) {
            event.setCancelled(true);
            if (!checkCooldown(p, def)) return;
            Location dest = p.getLocation().clone();
            Vector dir = dest.getDirection().normalize();
            for (int step = 1; step <= 10; step++) {
                Location next = p.getLocation().clone().add(dir.clone().multiply(step));
                if (next.getBlock().getType().isSolid() || next.clone().add(0, 1, 0).getBlock().getType().isSolid()) break;
                dest = next;
            }
            p.getWorld().spawnParticle(Particle.PORTAL, p.getLocation().add(0, 1, 0), 25, 0.4, 0.6, 0.4, 0.1);
            p.teleport(dest);
            p.playSound(dest, Sound.ENTITY_ENDERMAN_TELEPORT, 1.0f, 0.7f);
            for (Entity near : p.getNearbyEntities(4, 3, 4)) {
                if (near instanceof LivingEntity le && !near.equals(p)) {
                    le.addPotionEffect(new PotionEffect(PotionEffectType.WITHER, 80, 1));
                }
            }
            p.sendActionBar(GuiTheme.mm(GuiTheme.UNSTABLE + "☠ Void Blink activated!"));
        } else if (id.equals("chrono_blade")) {
            event.setCancelled(true);
            if (!checkCooldown(p, def)) return;
            int frozen = 0;
            for (Entity near : p.getNearbyEntities(6, 4, 6)) {
                if (near instanceof LivingEntity le && !near.equals(p)) {
                    le.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 80, 3));
                    le.addPotionEffect(new PotionEffect(PotionEffectType.MINING_FATIGUE, 80, 2));
                    frozen++;
                }
            }
            p.getWorld().spawnParticle(Particle.END_ROD, p.getLocation().add(0, 1, 0), 35, 2.5, 0.5, 2.5, 0.02);
            p.playSound(p.getLocation(), Sound.BLOCK_BELL_RESONATE, 1.0f, 1.4f);
            p.sendActionBar(GuiTheme.mm(GuiTheme.ACCENT + "⏳ Time-Freeze hit " + frozen + " target(s)!"));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onArtifactAttack(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof LivingEntity target)) return;

        // Fractured Mace melee shockwave
        if (event.getDamager() instanceof Player attacker) {
            String id = getArtifactId(attacker.getInventory().getItemInMainHand());
            if ("fractured_mace".equals(id)) {
                ArtifactDef def = getDefinition(id);
                if (def != null && checkCooldown(attacker, def)) {
                    Vector kb = target.getLocation().toVector().subtract(attacker.getLocation().toVector()).normalize().multiply(1.3).setY(0.55);
                    target.setVelocity(kb);
                    target.getWorld().spawnParticle(Particle.EXPLOSION, target.getLocation().add(0, 1, 0), 3, 0.3, 0.3, 0.3, 0.01);
                    target.getWorld().playSound(target.getLocation(), Sound.ENTITY_GENERIC_EXPLODE, 0.7f, 1.2f);
                    attacker.sendActionBar(GuiTheme.mm(GuiTheme.GOLD + "⚡ Fracture Shockwave!"));
                }
            }
        }

        // Solar Bow lightning arrow
        if (event.getDamager() instanceof Projectile proj && proj.getShooter() instanceof Player shooter) {
            String id = getArtifactId(shooter.getInventory().getItemInMainHand());
            if ("solar_bow".equals(id)) {
                ArtifactDef def = getDefinition(id);
                if (def != null && checkCooldown(shooter, def)) {
                    target.getWorld().strikeLightningEffect(target.getLocation());
                    target.setFireTicks(80);
                    shooter.sendActionBar(GuiTheme.mm(GuiTheme.GOLD + "☀ Solar Lightning Strike!"));
                }
            }
        }
    }

    @EventHandler
    public void onHolderDeath(PlayerDeathEvent event) {
        Player victim = event.getEntity();
        Player killer = victim.getKiller();
        for (ItemStack drop : event.getDrops()) {
            String id = getArtifactId(drop);
            if (id == null) continue;
            ArtifactDef def = getDefinition(id);
            if (def == null) continue;

            updateHolder(id, null, "Unclaimed Drop", true);
            if (plugin.getConfig().getBoolean("artifacts.lightning-on-drop", true)) {
                victim.getWorld().strikeLightningEffect(victim.getLocation());
            }
            String locStr = victim.getLocation().getBlockX() + ", " + victim.getLocation().getBlockY() + ", " + victim.getLocation().getBlockZ();
            String msg = GuiTheme.UNSTABLE + "<bold>⚡ ARTIFACT DROPPED!</bold> <white>" + victim.getName()
                    + GuiTheme.MUTED + (killer != null ? " was slain by <white>" + killer.getName() + GuiTheme.MUTED + " and" : "")
                    + " dropped " + def.display() + GuiTheme.MUTED + " at <white>" + locStr + GuiTheme.MUTED + "!";
            Bukkit.broadcast(GuiTheme.mm(msg));
            if (discord != null) {
                discord.sendEmbed(DiscordBridge.Channel.EVENTS,
                        "⚡ 1-of-1 Artifact Dropped!",
                        "**" + victim.getName() + "**" + (killer != null ? " (slain by **" + killer.getName() + "**)" : "")
                                + " dropped **" + stripTags(def.display()) + "** at `" + locStr + "`!",
                        15158332);
            }
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent event) {
        if (!(event.getEntity() instanceof Player picker)) return;
        String id = getArtifactId(event.getItem().getItemStack());
        if (id == null) return;
        ArtifactDef def = getDefinition(id);
        if (def == null) return;

        ArtifactState prev = states.get(id);
        boolean newOwner = prev == null || !picker.getUniqueId().equals(prev.holderUuid());
        updateHolder(id, picker.getUniqueId(), picker.getName(), true);
        if (newOwner) {
            applyArtifactAutoBounty(picker, def);
            Bukkit.broadcast(GuiTheme.mm(GuiTheme.GOLD + "⚡ <white>" + picker.getName() + GuiTheme.MUTED + " picked up " + def.display() + GuiTheme.MUTED + "!"));
        }
    }

    // Prevent 1-of-1 artifacts from being destroyed by fire, lava, cacti, or explosions while on the ground!
    @EventHandler(ignoreCancelled = true)
    public void onArtifactItemDamage(EntityDamageEvent event) {
        if (event.getEntity() instanceof Item item && getArtifactId(item.getItemStack()) != null) {
            event.setCancelled(true);
        }
    }

    private static String stripTags(String mm) {
        return mm == null ? "" : mm.replaceAll("<[^>]+>", "");
    }
}
