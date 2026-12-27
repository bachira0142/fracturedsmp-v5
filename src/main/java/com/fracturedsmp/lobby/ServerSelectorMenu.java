package com.fracturedsmp.lobby;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

/** Built-in Server Selector Chest GUI with live (and vanish-aware) proxy player counts. */
public final class ServerSelectorMenu implements Listener {
    private final FracturedLobbyPlugin plugin;
    private final ProxyBridge proxy;
    private final LeaderboardService leaderboards;

    public ServerSelectorMenu(
            FracturedLobbyPlugin plugin, ProxyBridge proxy, LeaderboardService leaderboards) {
        this.plugin = plugin;
        this.proxy = proxy;
        this.leaderboards = leaderboards;
    }

    public void open(Player player) {
        int rows = Math.max(1, Math.min(6, plugin.getConfig().getInt("selector.rows", 3)));
        String titleRaw = plugin.getConfig().getString(
                "selector.title", "<gradient:#3fe0d0:#7c5cff><bold>✦ FRACTURED NETWORK ✦</bold></gradient>");
        SelectorHolder holder = new SelectorHolder();
        Inventory inv = Bukkit.createInventory(holder, rows * 9, TextUtil.parse(titleRaw));
        holder.inventory = inv;

        ItemStack filler = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        ItemMeta fMeta = filler.getItemMeta();
        if (fMeta != null) {
            fMeta.displayName(Component.empty());
            filler.setItemMeta(fMeta);
        }
        for (int i = 0; i < inv.getSize(); i++) {
            inv.setItem(i, filler);
        }

        String defaultSmp = plugin.getConfig().getString("proxy.default-smp-server", "smp");
        ConfigurationSection servers = plugin.getConfig().getConfigurationSection("selector.servers");
        if (servers != null) {
            for (String key : servers.getKeys(false)) {
                ConfigurationSection entry = servers.getConfigurationSection(key);
                if (entry == null) continue;
                int slot = entry.getInt("slot", 13);
                if (slot < 0 || slot >= inv.getSize()) continue;
                String targetServer = entry.getString("target-server", key);
                Material mat = Material.matchMaterial(entry.getString("material", "GRASS_BLOCK"));
                if (mat == null || mat.isAir()) mat = Material.GRASS_BLOCK;

                int online = proxy.onlineCount(targetServer);
                int visibleOnline = targetServer.equalsIgnoreCase(defaultSmp)
                        ? LeaderboardService.visibleOnline(online, leaderboards.vanishedCount())
                        : online;

                ItemStack icon = new ItemStack(mat);
                ItemMeta meta = icon.getItemMeta();
                if (meta != null) {
                    meta.displayName(TextUtil.itemText(entry.getString("name", "<green>" + key)));
                    List<Component> lore = new ArrayList<>();
                    for (String line : entry.getStringList("lore")) {
                        String rendered = line
                                .replace("{online_visible}", String.valueOf(visibleOnline))
                                .replace("{online}", String.valueOf(online));
                        lore.add(TextUtil.itemText(rendered));
                    }
                    meta.lore(lore);
                    meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS);
                    icon.setItemMeta(meta);
                }
                inv.setItem(slot, icon);
                holder.slotTargets.put(slot, targetServer);
            }
        }
        player.openInventory(inv);
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.2f);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof SelectorHolder holder)) {
            return;
        }
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        String target = holder.slotTargets.get(event.getRawSlot());
        if (target != null) {
            player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.3f);
            player.closeInventory();
            proxy.connect(player, target);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof SelectorHolder) {
            event.setCancelled(true);
        }
    }

    private static final class SelectorHolder implements InventoryHolder {
        private Inventory inventory;
        private final Map<Integer, String> slotTargets = new HashMap<>();

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }
}
