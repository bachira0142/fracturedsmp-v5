package com.fracturedsmp.modules.clans;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.permission.PermissionNodes;
import com.fracturedsmp.core.ui.GuiLayout;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.core.ui.Menu;
import com.fracturedsmp.modules.clans.ClanModule.Clan;
import com.fracturedsmp.util.ItemBuilder;
import com.fracturedsmp.util.Text;
import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;

/** Main /clan GUI menu backed by GUI/clan.yml. */
public final class ClanMenu extends Menu {
  private static final LegacyComponentSerializer LEGACY =
      LegacyComponentSerializer.legacyAmpersand();

  private final ClanModule module;
  private final GuiLayout layout;
  private final int infoSlot;
  private final int selectSlot;
  private final int listSlot;
  private final int homeSlot;
  private final int statsSlot;
  private final int capitalSlot;
  private final int rtpSlot;
  private final int warsSlot;

  public ClanMenu(FracturedSMPPlugin plugin, ClanModule module, Player viewer) {
    super(
        plugin,
        new GuiLayout(plugin, "clan").title("&3Clan Menu"),
        new GuiLayout(plugin, "clan").size(45));
    this.module = module;
    this.layout = new GuiLayout(plugin, "clan");
    this.infoSlot = layout.slot("info", 4);
    this.selectSlot = layout.slot("select", 20);
    this.listSlot = layout.slot("list", 24);
    this.homeSlot = layout.slot("home", 29);
    this.statsSlot = layout.slot("stats", 30);
    this.capitalSlot = layout.slot("capital", 31);
    this.rtpSlot = layout.slot("rtp", 32);
    this.warsSlot = layout.slot("wars", 33);
    render(viewer);
  }

  private void render(Player player) {
    GuiTheme.frame(this);
    GuiTheme.fillBackground(this);
    Clan clan = module.getPlayerClan(player.getUniqueId()).orElse(null);

    if (clan == null) {
      set(
          infoSlot,
          new ItemBuilder(layout.buttonMaterial("info", Material.NETHER_STAR))
              .name(plugin.messages().get("clan.menu.info.name-no-clan"))
              .lore(plugin.messages().getList("clan.menu.info.no-clan-lore"))
              .glow(true)
              .hideAll()
              .build());
    } else {
      String dimension = module.dimensionOf(clan);
      String dimensionName =
          dimension == null ? "None" : plugin.messages().raw("clan.dimension-" + dimension);
      String capitalState =
          plugin
              .messages()
              .raw(module.hasCapital(clan) ? "clan.menu.capital-set" : "clan.menu.capital-unset");
      set(
          infoSlot,
          new ItemBuilder(layout.buttonMaterial("info", Material.NETHER_STAR))
              .name(
                  plugin
                      .messages()
                      .get("clan.menu.info.name-in-clan", "clan", Text.escape(clan.displayName)))
              .lore(
                  plugin
                      .messages()
                      .getList(
                          "clan.menu.info.in-clan-lore",
                          "dimension",
                          dimensionName,
                          "rank",
                          clan.rankOf(player.getUniqueId()).name(),
                          "members",
                          clan.memberCount(),
                          "leader",
                          Text.escape(module.leaderDisplayName(clan)),
                          "capital",
                          capitalState,
                          "war",
                          Text.escape(module.warSummary(clan))))
              .glow(true)
              .hideAll()
              .build());
    }

    int homeCount = clan == null ? 0 : clan.homes.size();
    set(
        selectSlot,
        menuButton(
            "select",
            Material.COMPASS,
            plugin.messages().get("clan.menu.select.name"),
            plugin.messages().getList("clan.menu.select.lore"),
            homeCount));
    set(
        listSlot,
        menuButton(
            "list",
            Material.WRITABLE_BOOK,
            plugin.messages().get("clan.menu.list.name"),
            plugin.messages().getList("clan.menu.list.lore"),
            homeCount));
    set(
        homeSlot,
        menuButton(
            "home",
            Material.RED_BED,
            plugin.messages().get("clan.menu.home.name"),
            plugin.messages().getList("clan.menu.home.lore", "homes", homeCount),
            homeCount));
    set(
        statsSlot,
        menuButton(
            "stats",
            Material.PAPER,
            plugin.messages().get("clan.menu.stats.name"),
            plugin.messages().getList("clan.menu.stats.lore"),
            homeCount));
    set(
        capitalSlot,
        menuButton(
            "capital",
            Material.LODESTONE,
            plugin.messages().get("clan.menu.capital.name"),
            plugin.messages().getList("clan.menu.capital.lore"),
            homeCount));
    set(
        rtpSlot,
        menuButton(
            "rtp",
            Material.ENDER_PEARL,
            plugin.messages().get("clan.menu.rtp.name"),
            plugin.messages().getList("clan.menu.rtp.lore"),
            homeCount));
    set(
        warsSlot,
        menuButton(
            "wars",
            Material.IRON_SWORD,
            plugin.messages().get("clan.menu.wars.name"),
            plugin.messages().getList("clan.menu.wars.lore"),
            homeCount));

    GuiTheme.simpleNavigation(this, plugin);
  }

  private ItemStack menuButton(
      String key,
      Material fallbackMaterial,
      Component fallbackName,
      List<Component> fallbackLore,
      int homeCount) {
    Material material = layout.buttonMaterial(key, fallbackMaterial);
    String configuredName = layout.buttonName(key, "");
    Component name =
        configuredName != null && !configuredName.isBlank()
            ? LEGACY.deserialize(configuredName)
            : fallbackName;
    List<String> configuredLore = layout.buttonLore(key);
    List<Component> lore = fallbackLore;
    if (configuredLore != null && !configuredLore.isEmpty()) {
      String homes = String.valueOf(homeCount);
      lore =
          configuredLore.stream()
              .map(line -> (Component) LEGACY.deserialize(line.replace("{homes}", homes)))
              .toList();
    }
    return new ItemBuilder(material).name(name).lore(lore).hideAll().build();
  }

  @Override
  public void handleClick(Player player, int slot, ClickType clickType, InventoryClickEvent event) {
    if (slot == GuiTheme.closeSlot(this) || slot == GuiTheme.backSlot(this)) {
      player.closeInventory();
      return;
    }
    if (slot == selectSlot) {
      player.closeInventory();
      if (module.getPlayerClan(player.getUniqueId()).isPresent()) {
        plugin.messages().send(player, "clan.already-in-clan");
        return;
      }
      if (!module.selectionEnabled()) {
        plugin.messages().send(player, "clan.no-clan-selection");
        return;
      }
      List<Clan> selectable = module.selectableClans();
      if (selectable.isEmpty()) {
        plugin.messages().send(player, "clan.no-clan-selection");
        return;
      }
      new ClanSelectionMenu(plugin, module, selectable).open(player);
      return;
    }
    if (slot == listSlot) {
      player.closeInventory();
      module.sendClanList(player);
      return;
    }
    if (slot == warsSlot) {
      player.closeInventory();
      new ClanWarsMenu(plugin, module).open(player);
      return;
    }

    Clan clan = module.getPlayerClan(player.getUniqueId()).orElse(null);
    if (slot == homeSlot) {
      player.closeInventory();
      if (!player.hasPermission(PermissionNodes.CLAN_HOME)) {
        plugin.messages().send(player, "command.no-permission");
        return;
      }
      if (clan == null) {
        plugin.messages().send(player, "clan.not-member");
        return;
      }
      module.teleportToFirstHome(player, clan);
      return;
    }
    if (slot == statsSlot) {
      player.closeInventory();
      if (!player.hasPermission(PermissionNodes.CLAN_STATS)) {
        plugin.messages().send(player, "command.no-permission");
        return;
      }
      if (clan == null) {
        plugin.messages().send(player, "clan.not-member");
        return;
      }
      module.sendClanStats(player, clan);
      return;
    }
    if (slot == capitalSlot) {
      player.closeInventory();
      if (clan == null) {
        plugin.messages().send(player, "clan.not-member");
        return;
      }
      module.teleportToCapital(player, clan);
      return;
    }
    if (slot == rtpSlot) {
      player.closeInventory();
      if (!player.hasPermission(PermissionNodes.CLAN_RTP)) {
        plugin.messages().send(player, "command.no-permission");
        return;
      }
      module.rtpToClanDimension(player);
    }
  }
}
