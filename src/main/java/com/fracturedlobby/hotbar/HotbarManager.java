package com.fracturedlobby.hotbar;

import com.fracturedlobby.config.LobbyConfig;
import com.fracturedlobby.gui.ServerSelectorMenu;
import com.fracturedlobby.util.CooldownMap;
import com.fracturedlobby.util.TextFormatter;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Manages locked lobby hotbar items (Compass Server Selector & Player Visibility Lime/Gray Dye toggle).
 */
public final class HotbarManager implements Listener {

    public static final String BUILD_PERMISSION = "fracturedlobby.build";
    private static final String TAG_COMPASS = "compass";
    private static final String TAG_VISIBILITY = "visibility";

    private final Plugin plugin;
    private volatile LobbyConfig config;
    private final ServerSelectorMenu selectorMenu;
    private final NamespacedKey hotbarKey;

    private final Set<UUID> hiddenPlayers = ConcurrentHashMap.newKeySet();
    private final CooldownMap visibilityCooldown = new CooldownMap();

    public HotbarManager(Plugin plugin, LobbyConfig config, ServerSelectorMenu selectorMenu) {
        this.plugin = plugin;
        this.config = config;
        this.selectorMenu = selectorMenu;
        this.hotbarKey = new NamespacedKey(plugin, "hotbar_item");
    }

    public void reload(LobbyConfig newConfig) {
        this.config = newConfig;
        for (Player player : Bukkit.getOnlinePlayers()) {
            giveHotbarItems(player);
        }
    }

    public void giveHotbarItems(Player player) {
        LobbyConfig cfg = this.config;
        PlayerInventory inv = player.getInventory();
        if (!player.hasPermission(BUILD_PERMISSION)) {
            inv.clear();
        }
        if (cfg.isCompassEnabled()) {
            inv.setItem(cfg.getCompassSlot(), createCompassItem(cfg));
        }
        if (cfg.isVisibilityEnabled()) {
            boolean hiding = hiddenPlayers.contains(player.getUniqueId());
            inv.setItem(cfg.getVisibilitySlot(), createVisibilityItem(cfg, hiding));
        }
        player.updateInventory();
    }

    public void applyVisibilityOnJoin(Player joining) {
        // Ensure any player who currently has players hidden does not see the newly joined player
        for (UUID hiderId : hiddenPlayers) {
            Player hider = Bukkit.getPlayer(hiderId);
            if (hider != null && hider.isOnline() && !hider.equals(joining)) {
                hider.hidePlayer(plugin, joining);
            }
        }
        // Reset joining player's own hidden state cleanly
        hiddenPlayers.remove(joining.getUniqueId());
        for (Player other : Bukkit.getOnlinePlayers()) {
            if (!other.equals(joining)) {
                joining.showPlayer(plugin, other);
            }
        }
    }

    public void evictPlayer(UUID uuid) {
        hiddenPlayers.remove(uuid);
        visibilityCooldown.clear(uuid);
    }

    private ItemStack createCompassItem(LobbyConfig cfg) {
        return buildTaggedItem(cfg.getCompassMaterial(), cfg.getCompassName(), cfg.getCompassLore(), TAG_COMPASS);
    }

    private ItemStack createVisibilityItem(LobbyConfig cfg, boolean hiding) {
        Material mat = hiding ? cfg.getHiddenMaterial() : cfg.getVisibleMaterial();
        String name = hiding ? cfg.getHiddenName() : cfg.getVisibleName();
        List<String> lore = hiding ? cfg.getHiddenLore() : cfg.getVisibleLore();
        return buildTaggedItem(mat, name, lore, TAG_VISIBILITY);
    }

    private ItemStack buildTaggedItem(Material material, String name, List<String> lore, String tag) {
        ItemStack item = ItemStack.of(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(TextFormatter.mini(name));
            List<Component> loreComponents = new ArrayList<>(lore.size());
            for (String line : lore) {
                loreComponents.add(TextFormatter.mini(line));
            }
            meta.lore(loreComponents);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS);
            meta.getPersistentDataContainer().set(hotbarKey, PersistentDataType.STRING, tag);
            item.setItemMeta(meta);
        }
        return item;
    }

    private String getHotbarTag(ItemStack item) {
        if (item == null || item.getType() == Material.AIR || !item.hasItemMeta()) {
            return null;
        }
        return item.getItemMeta().getPersistentDataContainer().get(hotbarKey, PersistentDataType.STRING);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        Player player = event.getPlayer();
        String tag = getHotbarTag(event.getItem());
        if (tag == null) {
            return;
        }
        event.setCancelled(true);
        if (TAG_COMPASS.equals(tag)) {
            selectorMenu.open(player);
        } else if (TAG_VISIBILITY.equals(tag)) {
            toggleVisibility(player);
        }
    }

    private void toggleVisibility(Player player) {
        LobbyConfig cfg = this.config;
        long cooldownMs = cfg.getVisibilityCooldownSeconds() * 1000L;
        if (!visibilityCooldown.tryAcquire(player.getUniqueId(), cooldownMs)) {
            player.sendMessage(TextFormatter.mini(cfg.message("visibility-cooldown")));
            return;
        }
        boolean nowHiding;
        if (hiddenPlayers.contains(player.getUniqueId())) {
            hiddenPlayers.remove(player.getUniqueId());
            nowHiding = false;
            for (Player other : Bukkit.getOnlinePlayers()) {
                if (!other.equals(player)) {
                    player.showPlayer(plugin, other);
                }
            }
            player.sendMessage(TextFormatter.mini(cfg.message("visibility-shown")));
        } else {
            hiddenPlayers.add(player.getUniqueId());
            nowHiding = true;
            for (Player other : Bukkit.getOnlinePlayers()) {
                if (!other.equals(player)) {
                    player.hidePlayer(plugin, other);
                }
            }
            player.sendMessage(TextFormatter.mini(cfg.message("visibility-hidden")));
        }
        if (cfg.isVisibilityEnabled()) {
            player.getInventory().setItem(cfg.getVisibilitySlot(), createVisibilityItem(cfg, nowHiding));
            player.updateInventory();
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInventoryClick(InventoryClickEvent event) {
        if (event.getWhoClicked() instanceof Player player && !player.hasPermission(BUILD_PERMISSION)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInventoryDrag(InventoryDragEvent event) {
        if (event.getWhoClicked() instanceof Player player && !player.hasPermission(BUILD_PERMISSION)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDropItem(PlayerDropItemEvent event) {
        if (!event.getPlayer().hasPermission(BUILD_PERMISSION)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSwapHands(PlayerSwapHandItemsEvent event) {
        if (!event.getPlayer().hasPermission(BUILD_PERMISSION)) {
            event.setCancelled(true);
        }
    }
}
