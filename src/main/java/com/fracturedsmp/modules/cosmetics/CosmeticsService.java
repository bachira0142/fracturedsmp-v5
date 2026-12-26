package com.fracturedsmp.modules.cosmetics;

import com.fracturedsmp.economy.EconomyService;
import com.fracturedsmp.economy.MoneyUtil;
import com.fracturedsmp.core.security.VanishService;
import com.fracturedsmp.modules.settings.SettingsService;
import com.fracturedsmp.storage.DatabaseManager;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class CosmeticsService implements Listener {
    public record SpecialTag(String id, String display, String description, Material icon, long priceCents, String permission) {}
    public record ChatColorDef(String id, String name, String miniMessageTag, Material icon, String permission) {}
    public enum KillEffect { NONE, LIGHTNING, FIREWORK, SOUL_VORTEX, HEART_POP, FLAME_BURST }
    public enum KillMessageTheme { DEFAULT, UNSTABLE, ROYAL, SHADOW, COMIC }
    public record PlayerCosmetics(String activeTagId, String customTag, String chatColorId, Set<String> unlockedTags, KillEffect killEffect, KillMessageTheme killMsg) {}

    private final Plugin plugin;
    private final DatabaseManager db;
    private SettingsService settings;
    private VanishService vanish;
    private BukkitTask trailTask;
    private final EconomyService economy;

    private final Map<String, SpecialTag> specialTags = new LinkedHashMap<>();
    private final Map<String, ChatColorDef> chatColors = new LinkedHashMap<>();
    private final Map<UUID, PlayerCosmetics> cache = new ConcurrentHashMap<>();
    private int maxCustomLength = 14;
    private long customTagCost = 50_000_00L;

    public CosmeticsService(Plugin plugin, DatabaseManager db, EconomyService economy) {
        this.plugin = plugin;
        this.db = db;
        this.economy = economy;
    }

    public void reload() {
        specialTags.clear();
        chatColors.clear();
        File f = new File(plugin.getDataFolder(), "tags.yml");
        if (!f.exists()) plugin.saveResource("tags.yml", false);
        YamlConfiguration yml = YamlConfiguration.loadConfiguration(f);

        this.maxCustomLength = Math.clamp(yml.getInt("custom-tag.max-length", 14), 3, 24);
        long parsedCost = MoneyUtil.parseCents(yml.getString("custom-tag.cost", "50000.00"));
        this.customTagCost = Math.max(0L, parsedCost);

        ConfigurationSection tagSec = yml.getConfigurationSection("special-tags");
        if (tagSec != null) {
            for (String id : tagSec.getKeys(false)) {
                ConfigurationSection s = tagSec.getConfigurationSection(id);
                if (s == null) continue;
                Material icon = Material.matchMaterial(s.getString("icon", "NAME_TAG"));
                if (icon == null) icon = Material.NAME_TAG;
                long price = Math.max(0L, MoneyUtil.parseCents(s.getString("price", "0")));
                specialTags.put(id.toLowerCase(Locale.ROOT), new SpecialTag(
                        id.toLowerCase(Locale.ROOT),
                        s.getString("display", "[" + id + "]"),
                        s.getString("description", ""),
                        icon,
                        price,
                        s.getString("permission", "")
                ));
            }
        }

        ConfigurationSection ccSec = yml.getConfigurationSection("chat-colors");
        if (ccSec != null) {
            for (String id : ccSec.getKeys(false)) {
                ConfigurationSection s = ccSec.getConfigurationSection(id);
                if (s == null) continue;
                Material icon = Material.matchMaterial(s.getString("icon", "WHITE_DYE"));
                if (icon == null) icon = Material.WHITE_DYE;
                chatColors.put(id.toLowerCase(Locale.ROOT), new ChatColorDef(
                        id.toLowerCase(Locale.ROOT),
                        s.getString("name", id),
                        s.getString("tag", ""),
                        icon,
                        s.getString("permission", "")
                ));
            }
        }
    }

    public List<SpecialTag> getSpecialTags() { return new ArrayList<>(specialTags.values()); }
    public SpecialTag getSpecialTag(String id) { return id == null ? null : specialTags.get(id.toLowerCase(Locale.ROOT)); }
    public List<ChatColorDef> getChatColors() { return new ArrayList<>(chatColors.values()); }
    public ChatColorDef getChatColor(String id) { return id == null ? null : chatColors.get(id.toLowerCase(Locale.ROOT)); }
    public long getCustomTagCost() { return customTagCost; }
    public int getMaxCustomLength() { return maxCustomLength; }

    public PlayerCosmetics get(UUID uuid) {
        return cache.computeIfAbsent(uuid, this::loadFromDb);
    }

    public boolean hasUnlocked(Player player, SpecialTag tag) {
        if (player.hasPermission("fractured.tag.admin")) return true;
        if (tag.permission() != null && !tag.permission().isBlank() && player.hasPermission(tag.permission())) return true;
        return get(player.getUniqueId()).unlockedTags().contains(tag.id());
    }

    public boolean canUseChatColor(Player player, ChatColorDef cc) {
        if (cc.permission() == null || cc.permission().isBlank()) return true;
        return player.hasPermission(cc.permission()) || player.hasPermission("fractured.tag.admin");
    }

    public String getFormattedActiveTag(UUID uuid) {
        PlayerCosmetics pc = get(uuid);
        if (pc.activeTagId() == null || pc.activeTagId().isBlank()) return "";
        if ("__custom__".equals(pc.activeTagId())) {
            return (pc.customTag() != null && !pc.customTag().isBlank()) ? pc.customTag() : "";
        }
        SpecialTag st = specialTags.get(pc.activeTagId().toLowerCase(Locale.ROOT));
        return st != null ? st.display() : "";
    }

    public String getEffectiveChatColorTag(UUID uuid, String roleDefaultColor) {
        PlayerCosmetics pc = get(uuid);
        if (pc.chatColorId() == null || pc.chatColorId().equalsIgnoreCase("default")) {
            return roleDefaultColor;
        }
        ChatColorDef cc = chatColors.get(pc.chatColorId().toLowerCase(Locale.ROOT));
        if (cc == null || cc.miniMessageTag().isBlank()) return roleDefaultColor;
        return cc.miniMessageTag();
    }

    public String equipOrBuySpecialTag(Player player, String tagId) {
        SpecialTag tag = getSpecialTag(tagId);
        if (tag == null) return "Unknown tag '" + tagId + "'.";
        UUID id = player.getUniqueId();
        PlayerCosmetics cur = get(id);

        if (!hasUnlocked(player, tag)) {
            if (tag.priceCents() <= 0) {
                return "This is a Special Event/Staff tag (Requires permission: " + tag.permission() + ").";
            }
            if (!economy.withdraw(id, tag.priceCents(), "tag:buy:" + tag.id())) {
                return "Insufficient balance (Need " + MoneyUtil.format(economy.symbol(), tag.priceCents()) + ").";
            }
            cur.unlockedTags().add(tag.id());
        }

        PlayerCosmetics next = new PlayerCosmetics(tag.id(), cur.customTag(), cur.chatColorId(), new HashSet<>(cur.unlockedTags()), cur.killEffect(), cur.killMsg());
        cache.put(id, next);
        saveAsync(id, next);
        return null;
    }

    public boolean grantSpecialTag(UUID uuid, String tagId) {
        SpecialTag tag = getSpecialTag(tagId);
        if (tag == null) return false;
        PlayerCosmetics cur = get(uuid);
        Set<String> unlocked = new HashSet<>(cur.unlockedTags());
        unlocked.add(tag.id());
        PlayerCosmetics next = new PlayerCosmetics(tag.id(), cur.customTag(), cur.chatColorId(), unlocked, cur.killEffect(), cur.killMsg());
        cache.put(uuid, next);
        saveAsync(uuid, next);
        return true;
    }

    public String setCustomTag(Player player, String rawInput, boolean bypassChecks) {
        String sanitized = sanitizeCustomTag(rawInput, maxCustomLength);
        if (sanitized == null) {
            return "Invalid custom tag! Keep visible text between 2 and " + maxCustomLength + " characters (no click/hover/obfuscated tags).";
        }
        UUID id = player.getUniqueId();
        if (!bypassChecks && !player.hasPermission("fractured.tag.custom") && !player.hasPermission("fractured.tag.admin")) {
            if (customTagCost <= 0) return "Custom tags require Apex rank or higher.";
            if (!economy.withdraw(id, customTagCost, "tag:custom")) {
                return "Custom tag costs " + MoneyUtil.format(economy.symbol(), customTagCost) + " (or Apex rank for free).";
            }
        }
        PlayerCosmetics cur = get(id);
        String wrapped = sanitized.startsWith("[") || sanitized.contains("[") ? sanitized : "<#38bdf8>[" + sanitized + "]</#38bdf8>";
        PlayerCosmetics next = new PlayerCosmetics("__custom__", wrapped, cur.chatColorId(), new HashSet<>(cur.unlockedTags()), cur.killEffect(), cur.killMsg());
        cache.put(id, next);
        saveAsync(id, next);
        return null;
    }

    public void setCustomTagAdmin(UUID target, String rawInput) {
        String sanitized = sanitizeCustomTag(rawInput, 24);
        if (sanitized == null) return;
        PlayerCosmetics cur = get(target);
        String wrapped = sanitized.contains("[") ? sanitized : "<#fbbf24>[" + sanitized + "]</#fbbf24>";
        PlayerCosmetics next = new PlayerCosmetics("__custom__", wrapped, cur.chatColorId(), new HashSet<>(cur.unlockedTags()), cur.killEffect(), cur.killMsg());
        cache.put(target, next);
        saveAsync(target, next);
    }

    public void clearActiveTag(UUID uuid) {
        PlayerCosmetics cur = get(uuid);
        PlayerCosmetics next = new PlayerCosmetics("", cur.customTag(), cur.chatColorId(), new HashSet<>(cur.unlockedTags()), cur.killEffect(), cur.killMsg());
        cache.put(uuid, next);
        saveAsync(uuid, next);
    }

    public String setChatColor(Player player, String colorId) {
        ChatColorDef cc = getChatColor(colorId);
        if (cc == null) return "Unknown chat color '" + colorId + "'.";
        if (!canUseChatColor(player, cc)) return "That chat color requires " + cc.permission() + " (Apex+ rank).";
        UUID id = player.getUniqueId();
        PlayerCosmetics cur = get(id);
        PlayerCosmetics next = new PlayerCosmetics(cur.activeTagId(), cur.customTag(), cc.id(), new HashSet<>(cur.unlockedTags()), cur.killEffect(), cur.killMsg());
        cache.put(id, next);
        saveAsync(id, next);
        return null;
    }


    public void setKillEffect(UUID uuid, KillEffect effect) {
        PlayerCosmetics cur = get(uuid);
        PlayerCosmetics next = new PlayerCosmetics(cur.activeTagId(), cur.customTag(), cur.chatColorId(), new HashSet<>(cur.unlockedTags()), effect, cur.killMsg());
        cache.put(uuid, next);
        saveAsync(uuid, next);
    }

    public void setKillMessageTheme(UUID uuid, KillMessageTheme theme) {
        PlayerCosmetics cur = get(uuid);
        PlayerCosmetics next = new PlayerCosmetics(cur.activeTagId(), cur.customTag(), cur.chatColorId(), new HashSet<>(cur.unlockedTags()), cur.killEffect(), theme);
        cache.put(uuid, next);
        saveAsync(uuid, next);
    }

    public void setParticleHelpers(SettingsService settings, VanishService vanish) {
        this.settings = settings;
        this.vanish = vanish;
    }

    public void startTrails() {
        stopTrails();
        trailTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickBoosterTrails, 40L, 16L);
    }

    public void stopTrails() {
        if (trailTask != null) { trailTask.cancel(); trailTask = null; }
    }

    private void tickBoosterTrails() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!p.hasPermission("fractured.discord.booster")) continue;
            if (vanish != null && vanish.isVanished(p.getUniqueId())) continue;
            org.bukkit.Location loc = p.getLocation().add(0, 0.25, 0);
            for (Player viewer : p.getWorld().getPlayers()) {
                if (viewer.getLocation().distanceSquared(loc) > 900.0) continue;
                if (settings != null && !settings.isEnabled(viewer.getUniqueId(), SettingsService.Toggle.PARTICLES)) continue;
                viewer.spawnParticle(org.bukkit.Particle.CHERRY_LEAVES, loc, 2, 0.25, 0.1, 0.25, 0.01);
            }
        }
    }

    private void spawnForParticleViewers(org.bukkit.Location loc, org.bukkit.Particle particle, int count, double ox, double oy, double oz, double speed) {
        if (loc == null || loc.getWorld() == null) return;
        for (Player viewer : loc.getWorld().getPlayers()) {
            if (viewer.getLocation().distanceSquared(loc) > 2500.0) continue;
            if (settings != null && !settings.isEnabled(viewer.getUniqueId(), SettingsService.Toggle.PARTICLES)) continue;
            viewer.spawnParticle(particle, loc, count, ox, oy, oz, speed);
        }
    }

    public void playKillEffect(Player killer, org.bukkit.Location loc) {
        if (killer == null || loc == null || loc.getWorld() == null) return;
        switch (get(killer.getUniqueId()).killEffect()) {
            case LIGHTNING -> loc.getWorld().strikeLightningEffect(loc);
            case FIREWORK -> spawnForParticleViewers(loc.clone().add(0, 1.0, 0), org.bukkit.Particle.FIREWORK, 25, 0.5, 0.6, 0.5, 0.12);
            case SOUL_VORTEX -> spawnForParticleViewers(loc.clone().add(0, 1.0, 0), org.bukkit.Particle.SOUL_FIRE_FLAME, 30, 0.6, 0.8, 0.6, 0.05);
            case HEART_POP -> spawnForParticleViewers(loc.clone().add(0, 1.2, 0), org.bukkit.Particle.HEART, 14, 0.5, 0.5, 0.5, 0.05);
            case FLAME_BURST -> spawnForParticleViewers(loc.clone().add(0, 1.0, 0), org.bukkit.Particle.FLAME, 28, 0.5, 0.6, 0.5, 0.08);
            case NONE -> {}
        }
    }

    public String formatThemedKillMessage(Player killer, Player victim, String weaponName) {
        return switch (get(killer.getUniqueId()).killMsg()) {
            case UNSTABLE -> "<gradient:#ef4444:#a855f7>⚡</gradient> <white>" + killer.getName() + " <#94a3b8>fractured <white>" + victim.getName() + " <#94a3b8>into the Void with <#fbbf24>" + weaponName + "<#94a3b8>!";
            case ROYAL -> "<#fbbf24>👑 <white>" + killer.getName() + " <#94a3b8>crowned victory over <white>" + victim.getName() + " <#94a3b8>using <#fbbf24>" + weaponName + "<#94a3b8>!";
            case SHADOW -> "<#c084fc>☠ <white>" + killer.getName() + " <#94a3b8>erased <white>" + victim.getName() + " <#94a3b8>from the shadows with <#38bdf8>" + weaponName + "<#94a3b8>!";
            case COMIC -> "<#4ade80>💥 <white>" + killer.getName() + " <#94a3b8>sent <white>" + victim.getName() + " <#94a3b8>back to Spawn with <#fbbf24>" + weaponName + "<#94a3b8>!";
            case DEFAULT -> "<gradient:#ef4444:#a855f7>☠</gradient> <white>" + killer.getName() + " <#94a3b8>eliminated <white>" + victim.getName() + " <#94a3b8>with <#fbbf24>" + weaponName + "<#94a3b8>!";
        };
    }

    public static String sanitizeCustomTag(String raw, int maxVisibleLen) {
        if (raw == null || raw.isBlank()) return null;
        String trimmed = raw.trim();
        String lower = trimmed.toLowerCase(Locale.ROOT);
        // Block dangerous/abusive MiniMessage tags
        if (lower.contains("<click") || lower.contains("<hover") || lower.contains("<obf")
                || lower.contains("<obfuscated") || lower.contains("<newline") || lower.contains("\\n")
                || lower.contains("<insertion") || lower.contains("<selector") || lower.contains("<nbt")) {
            return null;
        }
        String visible = trimmed.replaceAll("<[^>]+>", "").trim();
        if (visible.length() < 2 || visible.length() > maxVisibleLen) return null;
        return trimmed;
    }

    private PlayerCosmetics loadFromDb(UUID uuid) {
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("SELECT active_tag, custom_tag, chat_color, unlocked_tags, kill_effect, kill_msg FROM player_cosmetics WHERE uuid = ?")) {
            ps.setString(1, uuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    Set<String> unlocked = new HashSet<>();
                    String csv = rs.getString(4);
                    if (csv != null && !csv.isBlank()) {
                        for (String part : csv.split(",")) {
                            if (!part.isBlank()) unlocked.add(part.trim().toLowerCase(Locale.ROOT));
                        }
                    }
                    String cc = rs.getString(3);
                    KillEffect ke = KillEffect.NONE;
                    KillMessageTheme km = KillMessageTheme.DEFAULT;
                    try { ke = KillEffect.valueOf(rs.getString(5)); } catch (Exception ignored) {}
                    try { km = KillMessageTheme.valueOf(rs.getString(6)); } catch (Exception ignored) {}
                    return new PlayerCosmetics(
                            rs.getString(1) == null ? "" : rs.getString(1),
                            rs.getString(2) == null ? "" : rs.getString(2),
                            (cc == null || cc.isBlank()) ? "default" : cc,
                            unlocked, ke, km
                    );
                }
            }
        } catch (SQLException ignored) {}
        return new PlayerCosmetics("", "", "default", new HashSet<>(), KillEffect.NONE, KillMessageTheme.DEFAULT);
    }

    private void saveAsync(UUID uuid, PlayerCosmetics pc) {
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            String csv = String.join(",", pc.unlockedTags());
            String sql = db.isMysql()
                    ? "INSERT INTO player_cosmetics (uuid, active_tag, custom_tag, chat_color, unlocked_tags, kill_effect, kill_msg) VALUES (?, ?, ?, ?, ?, ?, ?) ON DUPLICATE KEY UPDATE active_tag=VALUES(active_tag), custom_tag=VALUES(custom_tag), chat_color=VALUES(chat_color), unlocked_tags=VALUES(unlocked_tags), kill_effect=VALUES(kill_effect), kill_msg=VALUES(kill_msg)"
                    : "INSERT INTO player_cosmetics (uuid, active_tag, custom_tag, chat_color, unlocked_tags, kill_effect, kill_msg) VALUES (?, ?, ?, ?, ?, ?, ?) ON CONFLICT(uuid) DO UPDATE SET active_tag=excluded.active_tag, custom_tag=excluded.custom_tag, chat_color=excluded.chat_color, unlocked_tags=excluded.unlocked_tags, kill_effect=excluded.kill_effect, kill_msg=excluded.kill_msg";
            try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
                ps.setString(1, uuid.toString());
                ps.setString(2, pc.activeTagId());
                ps.setString(3, pc.customTag());
                ps.setString(4, pc.chatColorId());
                ps.setString(5, csv);
                ps.setString(6, pc.killEffect().name());
                ps.setString(7, pc.killMsg().name());
                ps.executeUpdate();
            } catch (SQLException ignored) {}
        });
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> cache.put(e.getPlayer().getUniqueId(), loadFromDb(e.getPlayer().getUniqueId())));
    }
}
