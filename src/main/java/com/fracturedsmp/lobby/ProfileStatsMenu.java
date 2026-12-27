package com.fracturedsmp.lobby;

import com.fracturedsmp.lobby.LeaderboardService.PlayerSnapshot;
import com.fracturedsmp.lobby.LeaderboardService.RoleMeta;
import java.util.List;
import java.util.Locale;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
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
import org.bukkit.inventory.meta.SkullMeta;

/** 27-slot My SMP Stats GUI displaying a player's live FracturedSMP v4.0.0 data. */
public final class ProfileStatsMenu implements Listener {
    private static final int JOIN_SMP_SLOT = 21;
    private static final int CLOSE_SLOT = 23;

    private final FracturedLobbyPlugin plugin;
    private final LeaderboardService leaderboards;
    private final ProxyBridge proxy;

    public ProfileStatsMenu(
            FracturedLobbyPlugin plugin, LeaderboardService leaderboards, ProxyBridge proxy) {
        this.plugin = plugin;
        this.leaderboards = leaderboards;
        this.proxy = proxy;
    }

    public void open(Player player) {
        ProfileHolder holder = new ProfileHolder();
        Inventory inv = Bukkit.createInventory(
                holder, 27, TextUtil.parse("<gradient:#3fe0d0:#7c5cff><bold>✦ YOUR SMP PROFILE ✦</bold></gradient>"));
        holder.inventory = inv;

        ItemStack filler = simpleItem(Material.BLACK_STAINED_GLASS_PANE, "", List.of());
        for (int i = 0; i < 27; i++) {
            inv.setItem(i, filler);
        }

        PlayerSnapshot snap = leaderboards.playerStats(player.getUniqueId());
        RoleMeta roleMeta = LeaderboardService.roleMeta(snap == null ? "member" : snap.roleId());
        String balance = leaderboards.formatMoney(snap == null ? 0L : snap.balanceCents());
        String shards = String.format(Locale.US, "%,d", snap == null ? 0L : snap.shards());
        long kills = snap == null ? 0L : snap.kills();
        long deaths = snap == null ? 0L : snap.deaths();
        String kdr = LeaderboardService.formatKdr(kills, deaths);
        String playtime = LeaderboardService.duration(snap == null ? 0L : snap.playtimeSeconds());
        String clan = snap == null ? "None" : snap.clan();

        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        if (head.getItemMeta() instanceof SkullMeta skull) {
            skull.setOwningPlayer(player);
            skull.displayName(TextUtil.itemText("<aqua><bold>" + TextUtil.escape(player.getName()) + "</bold></aqua>"));
            skull.lore(List.of(
                    TextUtil.itemText("<gray>Role: " + roleMeta.prefix()),
                    TextUtil.itemText("<gray>Clan: <aqua>" + TextUtil.escape(clan) + "</aqua>"),
                    TextUtil.itemText("<gray>Playtime: <white>" + playtime + "</white>")));
            skull.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            head.setItemMeta(skull);
        }
        inv.setItem(4, head);

        inv.setItem(10, simpleItem(
                Material.EMERALD,
                "<green><bold>Economy</bold></green>",
                List.of(
                        "<gray>Balance: <green>" + balance + "</green>",
                        "<gray>Shards: <light_purple>" + shards + "</light_purple>")));

        inv.setItem(12, simpleItem(
                Material.DIAMOND_SWORD,
                "<red><bold>Combat</bold></red>",
                List.of(
                        "<gray>Kills: <green>" + String.format(Locale.US, "%,d", kills) + "</green>",
                        "<gray>Deaths: <red>" + String.format(Locale.US, "%,d", deaths) + "</red>",
                        "<gray>K/D Ratio: <yellow>" + kdr + "</yellow>")));

        inv.setItem(14, simpleItem(
                Material.SHIELD,
                "<aqua><bold>Clan & Rank</bold></aqua>",
                List.of(
                        "<gray>Clan: <aqua>" + TextUtil.escape(clan) + "</aqua>",
                        "<gray>Role: <" + roleMeta.color() + ">" + roleMeta.display() + "</" + roleMeta.color() + ">")));

        inv.setItem(16, simpleItem(
                Material.CLOCK,
                "<gold><bold>Playtime</bold></gold>",
                List.of(
                        "<gray>SMP Time: <white>" + playtime + "</white>",
                        "<gray>Synced live from SMP DB")));

        String smpServer = plugin.getConfig().getString("proxy.default-smp-server", "smp");
        int smpVisible = LeaderboardService.visibleOnline(proxy.onlineCount(smpServer), leaderboards.vanishedCount());
        inv.setItem(JOIN_SMP_SLOT, simpleItem(
                Material.NETHERITE_SWORD,
                "<green><bold>Join FracturedSMP</bold></green>",
                List.of(
                        "<gray>Online: <green>" + smpVisible + "</green>",
                        "<yellow>Click to connect!")));

        inv.setItem(CLOSE_SLOT, simpleItem(
                Material.BARRIER,
                "<red><bold>Close</bold></red>",
                List.of("<gray>Return to the lobby.")));

        player.openInventory(inv);
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.2f);
    }

    private static ItemStack simpleItem(Material material, String name, List<String> loreLines) {
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(name.isEmpty() ? Component.empty() : TextUtil.itemText(name));
            if (!loreLines.isEmpty()) {
                meta.lore(loreLines.stream().map(TextUtil::itemText).toList());
            }
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS);
            stack.setItemMeta(meta);
        }
        return stack;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof ProfileHolder)) {
            return;
        }
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        int slot = event.getRawSlot();
        if (slot == JOIN_SMP_SLOT) {
            player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.3f);
            player.closeInventory();
            proxy.connect(player, plugin.getConfig().getString("proxy.default-smp-server", "smp"));
        } else if (slot == CLOSE_SLOT) {
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 0.9f);
            player.closeInventory();
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof ProfileHolder) {
            event.setCancelled(true);
        }
    }

    private static final class ProfileHolder implements InventoryHolder {
        private Inventory inventory;

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }
}
