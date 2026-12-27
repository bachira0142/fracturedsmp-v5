package com.fracturedsmp.lobby;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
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
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

/** Gives every joining player a locked hotbar compass that opens the server selector. */
public final class JoinCompassListener implements Listener {
    private final FracturedLobbyPlugin plugin;
    private final ServerSelectorMenu selector;
    private final NamespacedKey key;
    private final Map<UUID, Long> clickCooldowns = new ConcurrentHashMap<>();

    public JoinCompassListener(FracturedLobbyPlugin plugin, ServerSelectorMenu selector) {
        this.plugin = plugin;
        this.selector = selector;
        this.key = new NamespacedKey(plugin, "join_compass");
    }

    private boolean enabled() {
        return plugin.getConfig().getBoolean("join-compass.enabled", true);
    }

    private boolean canBypass(Player player) {
        return player != null && player.hasPermission("fracturedlobby.build");
    }

    private boolean isCompass(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return false;
        return item.getItemMeta().getPersistentDataContainer().has(key, PersistentDataType.BYTE);
    }

    public void giveCompass(Player player) {
        if (!enabled() || player == null) return;
        FileConfiguration c = plugin.getConfig();
        Material material = Material.matchMaterial(c.getString("join-compass.material", "COMPASS"));
        if (material == null || material.isAir()) material = Material.COMPASS;
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(TextUtil.itemText(c.getString("join-compass.name", "<green>Server Selector")));
            List<Component> lore = new ArrayList<>();
            for (String line : c.getStringList("join-compass.lore")) {
                lore.add(TextUtil.itemText(line));
            }
            if (!lore.isEmpty()) {
                meta.lore(lore);
            }
            meta.getPersistentDataContainer().set(key, PersistentDataType.BYTE, (byte) 1);
            item.setItemMeta(meta);
        }
        int slot = Math.max(0, Math.min(8, c.getInt("join-compass.slot", 4)));
        player.getInventory().setItem(slot, item);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        giveCompass(event.getPlayer());
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent event) {
        Player player = event.getPlayer();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline()) {
                giveCompass(player);
            }
        }, 1L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        clickCooldowns.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        if (!enabled() || (event.getHand() != EquipmentSlot.HAND && event.getHand() != EquipmentSlot.OFF_HAND)) {
            return;
        }
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) return;
        if (!isCompass(event.getItem())) return;
        event.setCancelled(true);

        Player player = event.getPlayer();
        long now = System.currentTimeMillis();
        Long last = clickCooldowns.get(player.getUniqueId());
        if (last != null && (now - last) < 750L) {
            return;
        }
        clickCooldowns.put(player.getUniqueId(), now);

        String command = plugin.getConfig().getString("join-compass.command", "servers").trim();
        if (command.isEmpty() || command.equalsIgnoreCase("servers")) {
            selector.open(player);
        } else {
            player.performCommand(command);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onClick(InventoryClickEvent event) {
        if (!enabled()) return;
        if (event.getWhoClicked() instanceof Player player && canBypass(player)) return;
        if (isCompass(event.getCurrentItem()) || isCompass(event.getCursor())) {
            event.setCancelled(true);
            return;
        }
        int hotbar = event.getHotbarButton();
        if (hotbar >= 0 && event.getWhoClicked() instanceof Player player) {
            if (isCompass(player.getInventory().getItem(hotbar))) {
                event.setCancelled(true);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDrag(InventoryDragEvent event) {
        if (!enabled()) return;
        if (event.getWhoClicked() instanceof Player player && canBypass(player)) return;
        if (isCompass(event.getOldCursor()) || isCompass(event.getCursor())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onSwapHand(PlayerSwapHandItemsEvent event) {
        if (!enabled() || canBypass(event.getPlayer())) return;
        if (isCompass(event.getMainHandItem()) || isCompass(event.getOffHandItem())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onDrop(PlayerDropItemEvent event) {
        if (!enabled() || canBypass(event.getPlayer())) return;
        if (isCompass(event.getItemDrop().getItemStack())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        event.getDrops().removeIf(this::isCompass);
    }
}
