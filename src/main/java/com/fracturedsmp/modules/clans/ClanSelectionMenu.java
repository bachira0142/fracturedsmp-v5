package com.fracturedsmp.modules.clans;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.ui.GuiLayout;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.core.ui.Menu;
import com.fracturedsmp.modules.clans.ClanModule.Clan;
import com.fracturedsmp.util.ItemBuilder;
import com.fracturedsmp.util.Text;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;

/** Clan selection UI: End, Overworld and Nether clans with their block icons. */
public final class ClanSelectionMenu extends Menu {
  private static final int[] SLOTS = {20, 22, 24};
  private static final Material[] ICONS = {
    Material.END_STONE, Material.GRASS_BLOCK, Material.NETHERRACK
  };
  private static final Material[] DIMENSION_ICONS = {
    Material.ENDER_PEARL, Material.OAK_SAPLING, Material.FLINT_AND_STEEL
  };
  private final ClanModule module;
  private final Map<Integer, Clan> slotClans = new LinkedHashMap<>();

  private final GuiLayout layout;

  public ClanSelectionMenu(FracturedSMPPlugin plugin, ClanModule module, List<Clan> clans) {
    super(
        plugin,
        new GuiLayout(plugin, "clanselection").title("&6Clan Selection"),
        new GuiLayout(plugin, "clanselection").size(45));
    this.layout = new GuiLayout(plugin, "clanselection");
    this.module = module;
    GuiTheme.frame(this);
    GuiTheme.fillBackground(this);
    set(
        4,
        new ItemBuilder(Material.COMPASS)
            .name(plugin.messages().get("clan.selection-title"))
            .lore(plugin.messages().getList("clan.selection-lore-header"))
            .glow(true)
            .hideAll()
            .build());
    int index = 0;
    for (Clan clan : clans) {
      if (index >= SLOTS.length) {
        break;
      }
      int slot = SLOTS[index];
      String dimension = module.dimensionOf(clan);
      String dimensionName =
          dimension == null ? "" : plugin.messages().raw("clan.dimension-" + dimension);
      set(
          slot,
          new ItemBuilder(ICONS[index])
              .name(
                  plugin
                      .messages()
                      .get("clan.selection-name", "clan", Text.escape(clan.displayName)))
              .lore(
                  plugin
                      .messages()
                      .getList(
                          "clan.selection-lore",
                          "clan",
                          Text.escape(clan.displayName),
                          "dimension",
                          dimensionName,
                          "leader",
                          leaderName(clan)))
              .glow(true)
              .hideAll()
              .build());
      slotClans.put(slot, clan);
      index++;
    }
    GuiTheme.simpleNavigation(this, plugin);
  }

  private String displayName(java.util.UUID uuid) {
    String name = org.bukkit.Bukkit.getOfflinePlayer(uuid).getName();
    return name == null ? uuid.toString().substring(0, 8) : name;
  }

  @Override
  public void handleClick(Player player, int slot, ClickType clickType, InventoryClickEvent event) {
    Clan clan = slotClans.get(slot);
    if (clan == null) {
      if (slot == GuiTheme.closeSlot(this) || slot == GuiTheme.backSlot(this)) {
        player.closeInventory();
      }
      return;
    }
    if (module.getPlayerClan(player.getUniqueId()).isPresent()) {
      player.closeInventory();
      return;
    }
    module.selectClan(player, clan);
    player.closeInventory();
    plugin.feedback().sound(player, com.fracturedsmp.core.config.SoundProfile.Event.SUCCESS);
    plugin
        .scheduler()
        .syncLater(
            () -> {
              if (player.isOnline()) {
                new ClanTeleportMenu(plugin, module, clan).open(player);
              }
            },
            1L);
  }

  private String leaderName(Clan clan) {
    String dimension = module.dimensionOf(clan);
    if (dimension != null) {
      String name = plugin.config().getString("clans.dimensions." + dimension + ".leader", "");
      if (name != null && !name.isBlank()) {
        return name;
      }
    }
    return displayName(clan.createdBy);
  }
}
