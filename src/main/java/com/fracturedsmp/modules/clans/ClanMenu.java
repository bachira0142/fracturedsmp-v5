package com.fracturedsmp.modules.clans;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.permission.PermissionNodes;
import com.fracturedsmp.core.ui.GuiLayout;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.core.ui.Menu;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;

/** /clan root menu with configured buttons for clan info, selection, homes and navigation. */
public final class ClanMenu extends Menu {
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

  public ClanMenu(FracturedSMPPlugin plugin, ClanModule module) {
    super(
        plugin,
        new GuiLayout(plugin, "clan").title(plugin.messages().get("clan.menu.title")),
        new GuiLayout(plugin, "clan").size(45));
    this.module = module;
    this.layout = new GuiLayout(plugin, "clan");
    useLayout(layout);
    this.infoSlot = layout.slot("info", 4);
    this.selectSlot = layout.slot("select", 20);
    this.listSlot = layout.slot("list", 24);
    this.homeSlot = layout.slot("home", 29);
    this.statsSlot = layout.slot("stats", 30);
    this.capitalSlot = layout.slot("capital", 31);
    this.rtpSlot = layout.slot("rtp", 32);
    this.warsSlot = layout.slot("wars", 33);
    GuiTheme.frame(this);
    GuiTheme.fillBackground(this);
    GuiTheme.simpleNavigation(this, plugin);
  }

  @Override
  public void open(Player player) {
    render(player);
    super.open(player);
  }

  private void render(Player player) {
    Clan clan = module.getPlayerClan(player.getUniqueId()).orElse(null);
    renderInfo(player, clan);
    renderButtons(player, clan);
  }

  private void renderInfo(Player player, Clan clan) {
    if (clan == null) {
      Component name = plugin.messages().get("clan.menu.info.name-no-clan");
      List<Component> lore = plugin.messages().getList("clan.menu.info.no-clan-lore");
      set(infoSlot, layout.button("info", Material.NETHER_STAR, name, lore));
      return;
    }
    String dimensionKey = module.dimensionOf(clan);
    Component dimension =
        dimensionKey == null
            ? Component.text("—")
            : plugin.messages().get("clan.dimension-" + dimensionKey);
    Component rank = Component.text(prettify(clan.rankOf(player.getUniqueId()).name()));
    Component capital =
        plugin
            .messages()
            .get(module.hasCapital(clan) ? "clan.menu.capital-set" : "clan.menu.capital-unset");
    String war = module.warSummary(clan);
    Component name = plugin.messages().get("clan.menu.info.name-in-clan", "clan", clan.displayName);
    List<Component> lore =
        plugin
            .messages()
            .getList(
                "clan.menu.info.in-clan-lore",
                "dimension",
                dimension,
                "rank",
                rank,
                "members",
                clan.memberCount(),
                "leader",
                module.leaderName(clan),
                "capital",
                capital,
                "war",
                war);
    set(
        infoSlot,
        layout.button(
            "info",
            Material.NETHER_STAR,
            name,
            lore,
            "clan",
            clan.displayName,
            "dimension",
            dimension,
            "rank",
            prettify(clan.rankOf(player.getUniqueId()).name()),
            "members",
            clan.memberCount(),
            "leader",
            module.leaderName(clan),
            "capital",
            plugin
                .messages()
                .get(module.hasCapital(clan) ? "clan.menu.capital-set" : "clan.menu.capital-unset"),
            "war",
            war));
  }

  private void renderButtons(Player player, Clan clan) {
    String homes =
        clan == null || clan.homes.isEmpty()
            ? "—"
            : String.join(", ", new TreeSet<>(clan.homes.keySet()));
    if (layout.isButtonEnabled("select")) {
      set(
          selectSlot,
          layout.button(
              "select",
              Material.COMPASS,
              plugin.messages().get("clan.menu.select.name"),
              plugin.messages().getList("clan.menu.select.lore")));
    }
    if (layout.isButtonEnabled("list")) {
      set(
          listSlot,
          layout.button(
              "list",
              Material.WRITABLE_BOOK,
              plugin.messages().get("clan.menu.list.name"),
              plugin.messages().getList("clan.menu.list.lore")));
    }
    if (layout.isButtonEnabled("home")) {
      set(
          homeSlot,
          layout.button(
              "home",
              Material.RED_BED,
              plugin.messages().get("clan.menu.home.name"),
              plugin.messages().getList("clan.menu.home.lore", "homes", homes),
              "homes",
              homes));
    }
    if (layout.isButtonEnabled("stats")) {
      set(
          statsSlot,
          layout.button(
              "stats",
              Material.PAPER,
              plugin.messages().get("clan.menu.stats.name"),
              plugin.messages().getList("clan.menu.stats.lore")));
    }
    if (layout.isButtonEnabled("capital")) {
      set(
          capitalSlot,
          layout.button(
              "capital",
              Material.LODESTONE,
              plugin.messages().get("clan.menu.capital.name"),
              plugin.messages().getList("clan.menu.capital.lore")));
    }
    if (layout.isButtonEnabled("rtp")) {
      set(
          rtpSlot,
          layout.button(
              "rtp",
              Material.ENDER_PEARL,
              plugin.messages().get("clan.menu.rtp.name"),
              plugin.messages().getList("clan.menu.rtp.lore")));
    }
    if (layout.isButtonEnabled("wars")) {
      set(
          warsSlot,
          layout.button(
              "wars",
              Material.IRON_SWORD,
              plugin.messages().get("clan.menu.wars.name"),
              plugin.messages().getList("clan.menu.wars.lore")));
    }
  }

  @Override
  public void handleClick(Player player, int slot, ClickType clickType, InventoryClickEvent event) {
    if ((slot == GuiTheme.backSlot(this) && layout.isButtonEnabled("back"))
        || (slot == GuiTheme.closeSlot(this) && layout.isButtonEnabled("close"))) {
      player.closeInventory();
      return;
    }
    if (slot == selectSlot && layout.isButtonEnabled("select")) {
      openSelection(player);
      return;
    }
    if (slot == listSlot && layout.isButtonEnabled("list")) {
      player.closeInventory();
      module.sendClanList(player);
      return;
    }
    if (slot == statsSlot && layout.isButtonEnabled("stats")) {
      if (!hasPermission(player, PermissionNodes.CLAN_STATS)) {
        return;
      }
      Clan clan = memberClan(player);
      if (clan == null) {
        return;
      }
      player.closeInventory();
      module.sendClanStats(player, clan);
      return;
    }
    if (slot == homeSlot && layout.isButtonEnabled("home")) {
      if (!hasPermission(player, PermissionNodes.CLAN_HOME)) {
        return;
      }
      Clan clan = memberClan(player);
      if (clan == null) {
        return;
      }
      if (clan.homes.isEmpty()) {
        plugin.messages().send(player, "clan.menu.no-home");
        return;
      }
      String first = new TreeSet<>(clan.homes.keySet()).first();
      player.closeInventory();
      module.teleportToClanHome(player, first);
      return;
    }
    if (slot == capitalSlot && layout.isButtonEnabled("capital")) {
      Clan clan = memberClan(player);
      if (clan == null) {
        return;
      }
      if (!module.hasCapital(clan)) {
        plugin.messages().send(player, "clan.capital-missing");
        return;
      }
      player.closeInventory();
      module.teleportToCapital(player, clan);
      return;
    }
    if (slot == rtpSlot && layout.isButtonEnabled("rtp")) {
      if (!hasPermission(player, PermissionNodes.CLAN_RTP)) {
        return;
      }
      player.closeInventory();
      module.rtpToClanDimension(player);
      return;
    }
    if (slot == warsSlot && layout.isButtonEnabled("wars")) {
      new ClanWarsMenu(plugin, module).open(player);
    }
  }

  private void openSelection(Player player) {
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
  }

  private Clan memberClan(Player player) {
    Clan clan = module.getPlayerClan(player.getUniqueId()).orElse(null);
    if (clan == null) {
      plugin.messages().send(player, "clan.not-member");
    }
    return clan;
  }

  private boolean hasPermission(Player player, String node) {
    if (plugin.permissions().has(player, node)) {
      return true;
    }
    plugin.messages().send(player, "general.no-permission");
    return false;
  }

  private String prettify(String raw) {
    if (raw == null || raw.isBlank()) {
      return "";
    }
    String lower = raw.toLowerCase(Locale.ROOT);
    return Character.toUpperCase(lower.charAt(0)) + lower.substring(1);
  }
}
