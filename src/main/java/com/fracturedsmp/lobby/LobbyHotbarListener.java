package com.fracturedsmp.lobby;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.persistence.PersistentDataType;

/**
 * Locked Lobby Hotbar Kit:
 *  - Slot 0: Player Profile Head (live FracturedSMP stats GUI)
 *  - Slot 4: Server Selector Compass (/servers or configured command)
 *  - Slot 8: Player Visibility Toggle (show/hide other lobby players for FPS)
 */
public final class LobbyHotbarListener implements Listener {
    private static final String TAG_PROFILE = "profile";
    private static final String TAG_COMPASS = "compass";
    private static final String TAG_VISIBILITY = "visibility";

    private final FracturedLobbyPlugin plugin;
    private final ServerSelectorMenu selector;
    private final ProfileStatsMenu profileMenu;
    private final NamespacedKey itemKey;
    private final Set<UUID> hidingPlayers = ConcurrentHashMap.newKeySet();
    private final Map<UUID, Long> clickCooldowns = new ConcurrentHashMap<>();
    private final Map<UUID, Long> visibilityCooldowns = new ConcurrentHashMap<>();

    public LobbyHotbarListener(
            FracturedLobbyPlugin plugin,
            ServerSelectorMenu selector,
            ProfileStatsMenu profileMenu) {
        this.plugin = plugin;
        this.selector = selector;
        this.profileMenu = profileMenu;
        this.itemKey = new NamespacedKey(plugin, "lobby_hotbar_item");
    }

    private boolean canBypass(Player player) {
        return player != null && player.hasPermission("fracturedlobby.build");
    }

    private String hotbarTag(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return null;
        return item.getItemMeta().getPersistentDataContainer().get(itemKey, PersistentDataType.STRING);
    }

    public void giveHotbar(Player player) {
        if (player == null || !player.isOnline()) return;
        FileConfiguration c = plugin.getConfig();

        if (c.getBoolean("hotbar.profile.enabled", true)) {
            int slot = clampSlot(c.getInt("hotbar.profile.slot", 0));
            ItemStack head = new ItemStack(Material.PLAYER_HEAD);
            if (head.getItemMeta() instanceof SkullMeta skull) {
                skull.setOwningPlayer(player);
                skull.displayName(TextUtil.itemText(
                        c.getString("hotbar.profile.name", "<aqua><bold>My SMP Stats</bold></aqua>")));
                List<String> loreCfg = c.getStringList("hotbar.profile.lore");
                if (!loreCfg.isEmpty()) {
                    skull.lore(loreCfg.stream().map(TextUtil::itemText).toList());
                }
                skull.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
                skull.getPersistentDataContainer().set(itemKey, PersistentDataType.STRING, TAG_PROFILE);
                head.setItemMeta(skull);
            }
            player.getInventory().setItem(slot, head);
        }

        if (c.getBoolean("hotbar.compass.enabled", true)) {
            int slot = clampSlot(c.getInt("hotbar.compass.slot", 4));
            Material mat = Material.matchMaterial(c.getString("hotbar.compass.material", "COMPASS"));
            if (mat == null || mat.isAir()) mat = Material.COMPASS;
            ItemStack compass = new ItemStack(mat);
            ItemMeta meta = compass.getItemMeta();
            if (meta != null) {
                meta.displayName(TextUtil.itemText(
                        c.getString("hotbar.compass.name", "<green>Server Selector")));
                List<Component> lore = new ArrayList<>();
                for (String line : c.getStringList("hotbar.compass.lore")) {
                    lore.add(TextUtil.itemText(line));
                }
                if (!lore.isEmpty()) {
                    meta.lore(lore);
                }
                meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
                meta.getPersistentDataContainer().set(itemKey, PersistentDataType.STRING, TAG_COMPASS);
                compass.setItemMeta(meta);
            }
            player.getInventory().setItem(slot, compass);
        }

        if (c.getBoolean("hotbar.visibility.enabled", true)) {
            updateVisibilityItem(player);
        }
    }

    private void updateVisibilityItem(Player player) {
        FileConfiguration c = plugin.getConfig();
        boolean hidden = hidingPlayers.contains(player.getUniqueId());
        int slot = clampSlot(c.getInt("hotbar.visibility.slot", 8));
        ItemStack dye = new ItemStack(hidden ? Material.GRAY_DYE : Material.LIME_DYE);
        ItemMeta meta = dye.getItemMeta();
        if (meta != null) {
            String name = hidden
                    ? c.getString("hotbar.visibility.hidden-name", "<gray>Players: Hidden")
                    : c.getString("hotbar.visibility.visible-name", "<green>Players: Visible");
            meta.displayName(TextUtil.itemText(name));
            List<String> loreCfg = c.getStringList("hotbar.visibility.lore");
            if (!loreCfg.isEmpty()) {
                meta.lore(loreCfg.stream().map(TextUtil::itemText).toList());
            }
            meta.getPersistentDataContainer().set(itemKey, PersistentDataType.STRING, TAG_VISIBILITY);
            dye.setItemMeta(meta);
        }
        player.getInventory().setItem(slot, dye);
    }

    private void applyVisibilityFor(Player viewer) {
        boolean hidden = hidingPlayers.contains(viewer.getUniqueId());
        for (Player other : Bukkit.getOnlinePlayers()) {
            if (viewer.equals(other)) continue;
            if (hidden) {
                viewer.hidePlayer(plugin, other);
            } else {
                viewer.showPlayer(plugin, other);
            }
        }
    }

    private static int clampSlot(int slot) {
        return Math.max(0, Math.min(8, slot));
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player joining = event.getPlayer();
        giveHotbar(joining);
        for (UUID viewerId : hidingPlayers) {
            Player viewer = Bukkit.getPlayer(viewerId);
            if (viewer != null && !viewer.equals(joining)) {
                viewer.hidePlayer(plugin, joining);
            }
        }
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent event) {
        Player player = event.getPlayer();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline()) {
                giveHotbar(player);
            }
        }, 1L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        hidingPlayers.remove(id);
        clickCooldowns.remove(id);
        visibilityCooldowns.remove(id);
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND && event.getHand() != EquipmentSlot.OFF_HAND) {
            return;
        }
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) return;
        String tag = hotbarTag(event.getItem());
        if (tag == null) return;
        event.setCancelled(true);

        Player player = event.getPlayer();
        long now = System.currentTimeMillis();
        Long last = clickCooldowns.get(player.getUniqueId());
        if (last != null && (now - last) < 500L) {
            return;
        }
        clickCooldowns.put(player.getUniqueId(), now);

        switch (tag) {
            case TAG_COMPASS -> {
                String cmd = plugin.getConfig().getString("hotbar.compass.command", "servers").trim();
                if (cmd.isEmpty() || cmd.equalsIgnoreCase("servers")) {
                    selector.open(player);
                } else {
                    player.performCommand(cmd);
                }
            }
            case TAG_PROFILE -> profileMenu.open(player);
            case TAG_VISIBILITY -> toggleVisibility(player, now);
            default -> {
                // Unknown tag.
            }
        }
    }

    private void toggleVisibility(Player player, long now) {
        long cd = Math.max(0L, plugin.getConfig().getLong("hotbar.visibility.cooldown-ms", 1500L));
        Long last = visibilityCooldowns.get(player.getUniqueId());
        if (cd > 0L && last != null && (now - last) < cd) {
            return;
        }
        visibilityCooldowns.put(player.getUniqueId(), now);

        boolean nowHidden;
        if (hidingPlayers.contains(player.getUniqueId())) {
            hidingPlayers.remove(player.getUniqueId());
            nowHidden = false;
        } else {
            hidingPlayers.add(player.getUniqueId());
            nowHidden = true;
        }
        applyVisibilityFor(player);
        updateVisibilityItem(player);
        player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, nowHidden ? 0.8f : 1.3f);
        player.sendMessage(TextUtil.parse(nowHidden
                ? "<gray>✦ Lobby players are now <red>hidden</red>.</gray>"
                : "<gray>✦ Lobby players are now <green>visible</green>.</gray>"));
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onClick(InventoryClickEvent event) {
        if (event.getWhoClicked() instanceof Player player && canBypass(player)) return;
        if (hotbarTag(event.getCurrentItem()) != null || hotbarTag(event.getCursor()) != null) {
            event.setCancelled(true);
            return;
        }
        int hotbar = event.getHotbarButton();
        if (hotbar >= 0 && event.getWhoClicked() instanceof Player player) {
            if (hotbarTag(player.getInventory().getItem(hotbar)) != null) {
                event.setCancelled(true);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDrag(InventoryDragEvent event) {
        if (event.getWhoClicked() instanceof Player player && canBypass(player)) return;
        if (hotbarTag(event.getOldCursor()) != null || hotbarTag(event.getCursor()) != null) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onSwapHand(PlayerSwapHandItemsEvent event) {
        if (canBypass(event.getPlayer())) return;
        if (hotbarTag(event.getMainHandItem()) != null || hotbarTag(event.getOffHandItem()) != null) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onDrop(PlayerDropItemEvent event) {
        if (canBypass(event.getPlayer())) return;
        if (hotbarTag(event.getItemDrop().getItemStack()) != null) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        event.getDrops().removeIf(item -> hotbarTag(item) != null);
    }
}
