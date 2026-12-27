package com.fracturedlobby.gui;

import com.fracturedlobby.config.LobbyConfig;
import com.fracturedlobby.proxy.ProxyService;
import com.fracturedlobby.util.TextFormatter;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Configurable Chest GUI Server Selector with live player counts and Bedrock SimpleForm routing.
 */
public final class ServerSelectorMenu implements Listener {

    private final Plugin plugin;
    private volatile LobbyConfig config;
    private final ProxyService proxyService;
    private final BedrockFormBridge bedrockBridge;
    private final NamespacedKey serverKey;

    public ServerSelectorMenu(
        Plugin plugin,
        LobbyConfig config,
        ProxyService proxyService,
        BedrockFormBridge bedrockBridge
    ) {
        this.plugin = plugin;
        this.config = config;
        this.proxyService = proxyService;
        this.bedrockBridge = bedrockBridge;
        this.serverKey = new NamespacedKey(plugin, "selector_server");
    }

    public void reload(LobbyConfig newConfig) {
        this.config = newConfig;
    }

    public void open(Player player) {
        if (player == null || !player.isOnline()) {
            return;
        }
        if (bedrockBridge.tryOpenServerForm(player, config)) {
            return;
        }
        openJavaGui(player);
    }

    public void openJavaGui(Player player) {
        LobbyConfig cfg = this.config;
        SelectorHolder holder = new SelectorHolder();
        Inventory inv = Bukkit.createInventory(holder, cfg.getSelectorSize(), TextFormatter.mini(cfg.getSelectorTitle()));
        holder.setInventory(inv);

        if (cfg.getSelectorFillerMaterial() != Material.AIR) {
            ItemStack filler = ItemStack.of(cfg.getSelectorFillerMaterial());
            ItemMeta meta = filler.getItemMeta();
            if (meta != null) {
                meta.displayName(Component.empty());
                filler.setItemMeta(meta);
            }
            for (int i = 0; i < inv.getSize(); i++) {
                inv.setItem(i, filler);
            }
        }

        int networkOnline = proxyService.getNetworkOnline();
        int smpOnline = proxyService.getSmpOnline();

        for (LobbyConfig.ServerItemConfig srv : cfg.getServers().values()) {
            if (srv.slot() < 0 || srv.slot() >= inv.getSize()) {
                continue;
            }
            int serverOnline = proxyService.getServerCount(srv.proxyName());
            Map<String, String> placeholders = Map.of(
                "{online}", String.valueOf(serverOnline),
                "{network_online}", String.valueOf(networkOnline),
                "{smp_online}", String.valueOf(smpOnline)
            );

            ItemStack item = ItemStack.of(srv.material());
            ItemMeta meta = item.getItemMeta();
            if (meta != null) {
                meta.displayName(TextFormatter.mini(srv.displayName(), placeholders));
                List<Component> loreComponents = new ArrayList<>(srv.lore().size());
                for (String line : srv.lore()) {
                    loreComponents.add(TextFormatter.mini(line, placeholders));
                }
                meta.lore(loreComponents);
                meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS);
                meta.getPersistentDataContainer().set(serverKey, PersistentDataType.STRING, srv.proxyName());
                item.setItemMeta(meta);
            }
            inv.setItem(srv.slot(), item);
        }

        player.openInventory(inv);
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof SelectorHolder)) {
            return;
        }
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || clicked.getType() == Material.AIR || !clicked.hasItemMeta()) {
            return;
        }
        String targetServer = clicked.getItemMeta().getPersistentDataContainer().get(serverKey, PersistentDataType.STRING);
        if (targetServer != null && !targetServer.isBlank()) {
            player.closeInventory();
            proxyService.connect(player, targetServer);
        }
    }

    private static final class SelectorHolder implements InventoryHolder {
        private Inventory inventory;

        public void setInventory(Inventory inventory) {
            this.inventory = inventory;
        }

        @Override
        public @NotNull Inventory getInventory() {
            return inventory;
        }
    }
}
