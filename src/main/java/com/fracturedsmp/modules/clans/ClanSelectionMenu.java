package com.fracturedsmp.modules.clans;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.config.SoundProfile;
import com.fracturedsmp.core.ui.GuiLayout;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.core.ui.Menu;
import com.fracturedsmp.util.ItemBuilder;
import com.fracturedsmp.util.Text;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;

/** Clan selection UI: End, Overworld and Nether clans with their block icons. */
public final class ClanSelectionMenu extends Menu {
  private static final int[] COMPACT_SLOTS = {20, 22, 24};
  private static final int[] GRID_SLOTS = {
    10, 11, 12, 13, 14, 15, 16,
    19, 20, 21, 22, 23, 24, 25,
    28, 29, 30, 31, 32, 33, 34,
    37, 38, 39, 40, 41, 42, 43
  };
  private static final Material[] FALLBACK_ICONS = {
    Material.END_STONE, Material.GRASS_BLOCK, Material.NETHERRACK
  };

  private final ClanModule module;
  private final List<Clan> clans;
  private final Map<Integer, Clan> slotClans = new LinkedHashMap<>();
  private final List<Integer> occupiedSlots = new ArrayList<>();
  private final GuiLayout layout;
  private final int totalPages;
  private int page = 1;

  private static GuiLayout prepareLayout(FracturedSMPPlugin plugin) {
    return new GuiLayout(plugin, "clanselection");
  }

  private static org.bukkit.configuration.file.YamlConfiguration conf(
      FracturedSMPPlugin plugin, String path) {
    return plugin.guiConfig().get("clanselection");
  }

  private static net.kyori.adventure.text.Component titleFor(FracturedSMPPlugin plugin) {
    return prepareLayout(plugin).title(plugin.messages().get("clan.selection-title"));
  }

  private static int sizeFor(FracturedSMPPlugin plugin) {
    return prepareLayout(plugin).size(54);
  }

  public ClanSelectionMenu(FracturedSMPPlugin plugin, ClanModule module, List<Clan> clans) {
    super(plugin, titleFor(plugin), sizeFor(plugin));
    this.layout = prepareLayout(plugin);
    useLayout(layout);
    this.module = module;
    this.clans = List.copyOf(clans);
    int pageSize = GRID_SLOTS.length;
    this.totalPages =
        this.clans.size() <= COMPACT_SLOTS.length
            ? 1
            : Math.max(1, (int) Math.ceil(this.clans.size() / (double) pageSize));
    GuiTheme.frame(this);
    GuiTheme.fillBackground(this);
    int headerSlot = layout.slot("header", 4);
    var configuredHeader =
        layout.button(
            "header",
            Material.COMPASS,
            plugin.messages().get("clan.selection-title"),
            plugin.messages().getList("clan.selection-lore-header"));
    if (configuredHeader != null) {
      set(headerSlot, new ItemBuilder(configuredHeader).glow(true).build());
    }
    renderPage();
  }

  private void renderPage() {
    for (int slot : occupiedSlots) {
      set(slot, layout.fillerItem(GuiTheme.LIGHT));
    }
    occupiedSlots.clear();
    slotClans.clear();
    int[] slots;
    List<Clan> visible;
    if (clans.size() <= COMPACT_SLOTS.length) {
      slots = COMPACT_SLOTS;
      visible = clans;
    } else {
      slots = GRID_SLOTS;
      int pageSize = GRID_SLOTS.length;
      int from = Math.min(clans.size(), (page - 1) * pageSize);
      int to = Math.min(clans.size(), from + pageSize);
      visible = clans.subList(from, to);
    }
    int index = 0;
    for (Clan clan : visible) {
      if (index >= slots.length) {
        break;
      }
      int slot = slots[index];
      String dimension = module.dimensionOf(clan);
      String dimensionName =
          dimension == null ? "" : plugin.messages().raw("clan.dimension-" + dimension);
      set(
          slot,
          new ItemBuilder(iconFor(dimension, index))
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
                          module.leaderName(clan)))
              .glow(true)
              .hideAll()
              .build());
      slotClans.put(slot, clan);
      occupiedSlots.add(slot);
      index++;
    }
    updateNavigation();
  }

  private Material iconFor(String dimension, int index) {
    if (dimension != null) {
      switch (dimension.toLowerCase(Locale.ROOT)) {
        case "end":
          return Material.END_STONE;
        case "overworld":
          return Material.GRASS_BLOCK;
        case "nether":
          return Material.NETHERRACK;
        default:
          break;
      }
    }
    return FALLBACK_ICONS[index % FALLBACK_ICONS.length];
  }

  private void updateNavigation() {
    ItemStack border = GuiTheme.border(GuiTheme.borderMaterial(this)).clone();
    if (totalPages <= 1) {
      set(GuiTheme.previousSlot(this), border.clone());
      set(GuiTheme.pageSlot(this), border.clone());
      set(GuiTheme.nextSlot(this), border.clone());
    } else {
      set(
          GuiTheme.previousSlot(this),
          page > 1
              ? navigationItem("previous", Material.ARROW, "gui.nav.previous", "page", page - 1)
              : border.clone());
      set(
          GuiTheme.pageSlot(this),
          navigationItem(
              "page", Material.PAPER, "gui.nav.page", "page", page, "pages", totalPages));
      set(
          GuiTheme.nextSlot(this),
          page < totalPages
              ? navigationItem("next", Material.ARROW, "gui.nav.next", "page", page + 1)
              : border.clone());
    }
    GuiTheme.simpleNavigation(this, plugin);
  }

  private ItemStack navigationItem(
      String button, Material fallbackMaterial, String fallbackKey, Object... placeholders) {
    if (!layout.isButtonEnabled(button)) {
      return GuiTheme.border(GuiTheme.borderMaterial(this)).clone();
    }
    ItemStack configured =
        layout.navigationButton(
            button,
            fallbackMaterial,
            plugin.messages().get(fallbackKey + ".name", placeholders),
            plugin.messages().getList(fallbackKey + ".lore", placeholders),
            placeholders);
    return configured == null ? GuiTheme.border(GuiTheme.borderMaterial(this)).clone() : configured;
  }

  @Override
  public void handleClick(Player player, int slot, ClickType clickType, InventoryClickEvent event) {
    if (totalPages > 1) {
      if (slot == GuiTheme.previousSlot(this) && page > 1 && layout.isButtonEnabled("previous")) {
        page--;
        renderPage();
        plugin.feedback().sound(player, SoundProfile.Event.PAGE);
        return;
      }
      if (slot == GuiTheme.nextSlot(this) && page < totalPages && layout.isButtonEnabled("next")) {
        page++;
        renderPage();
        plugin.feedback().sound(player, SoundProfile.Event.PAGE);
        return;
      }
    }
    Clan clan = slotClans.get(slot);
    if (clan == null) {
      if ((slot == GuiTheme.closeSlot(this) && layout.isButtonEnabled("close"))
          || (slot == GuiTheme.backSlot(this) && layout.isButtonEnabled("back"))) {
        player.closeInventory();
      }
      return;
    }
    if (module.getPlayerClan(player.getUniqueId()).isPresent()) {
      player.closeInventory();
      plugin.feedback().error(player, "clan.already-in-clan");
      return;
    }
    module.selectClan(player, clan);
    player.closeInventory();
    plugin.feedback().sound(player, SoundProfile.Event.SUCCESS);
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
}
