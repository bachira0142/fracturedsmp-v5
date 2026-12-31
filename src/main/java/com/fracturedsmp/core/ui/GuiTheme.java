package com.fracturedsmp.core.ui;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.util.ItemBuilder;
import java.util.List;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

/** Shared theme: dark frame, cyan accents, consistent navigation and page controls. */
public final class GuiTheme {
  public static final Material BORDER = Material.BLACK_STAINED_GLASS_PANE;
  public static final Material LIGHT = Material.GRAY_STAINED_GLASS_PANE;
  public static final Material ACCENT = Material.CYAN_STAINED_GLASS_PANE;
  public static final Material HIGHLIGHT = Material.LIGHT_BLUE_STAINED_GLASS_PANE;
  public static final Material CONFIRM = Material.LIME_STAINED_GLASS_PANE;
  public static final Material CANCEL = Material.RED_STAINED_GLASS_PANE;
  public static final Material BACK = Material.ARROW;
  public static final Material CLOSE = Material.BARRIER;
  public static final Material PAGE = Material.PAPER;
  private static final NamespacedKey DECORATIVE_KEY =
      new NamespacedKey("fracturedsmp", "decorative");

  private GuiTheme() {}

  /** Marks an item as decorative so the central click listener can skip click sounds. */
  public static ItemStack markDecorative(ItemStack item) {
    if (item == null) {
      return null;
    }
    ItemMeta meta = item.getItemMeta();
    if (meta != null) {
      meta.getPersistentDataContainer().set(DECORATIVE_KEY, PersistentDataType.BYTE, (byte) 1);
      item.setItemMeta(meta);
    }
    return item;
  }

  /** Returns true when the item is a border, filler or non-interactive placeholder. */
  public static boolean isDecorative(ItemStack item) {
    if (item == null || !item.hasItemMeta()) {
      return false;
    }
    ItemMeta meta = item.getItemMeta();
    return meta != null
        && meta.getPersistentDataContainer().has(DECORATIVE_KEY, PersistentDataType.BYTE);
  }

  public static ItemStack border() {
    return border(BORDER);
  }

  public static ItemStack border(Material material) {
    return markDecorative(
        new ItemBuilder(material == null ? BORDER : material)
            .name(Component.empty())
            .hideAll()
            .build());
  }

  public static void frame(Menu menu) {
    frame(menu, borderMaterial(menu));
  }

  public static void frame(Menu menu, Material border) {
    ItemStack item = border(border);
    for (int slot = 0; slot < menu.size(); slot++) {
      int row = slot / 9;
      int column = slot % 9;
      if (row == 0 || row == menu.size() / 9 - 1 || column == 0 || column == 8) {
        menu.set(slot, item.clone());
      }
    }
  }

  public static Material borderMaterial(Menu menu) {
    GuiLayout layout = menu.layout();
    return layout == null ? BORDER : layout.frame(BORDER);
  }

  public static void fillBackground(Menu menu) {
    GuiLayout layout = menu.layout();
    fillBackground(menu, layout == null ? LIGHT : layout.filler(LIGHT));
  }

  public static void fillBackground(Menu menu, Material material) {
    ItemStack light =
        markDecorative(
            new ItemBuilder(material == null ? LIGHT : material)
                .name(Component.empty())
                .hideAll()
                .build());
    for (int slot = 0; slot < menu.size(); slot++) {
      if (menu.getInventory().getItem(slot) == null) {
        menu.set(slot, light.clone());
      }
    }
  }

  public static int previousSlot(Menu menu) {
    GuiLayout layout = menu.layout();
    int fallback = menu.size() - 7;
    return layout == null ? fallback : layout.navigationSlot("previous", fallback);
  }

  public static int pageSlot(Menu menu) {
    GuiLayout layout = menu.layout();
    int fallback = menu.size() - 6;
    return layout == null ? fallback : layout.navigationSlot("page", fallback);
  }

  public static int backSlot(Menu menu) {
    GuiLayout layout = menu.layout();
    int fallback = menu.size() - 9;
    return layout == null ? fallback : layout.navigationSlot("back", fallback);
  }

  public static int closeSlot(Menu menu) {
    GuiLayout layout = menu.layout();
    int fallback = menu.size() - 5;
    return layout == null ? fallback : layout.navigationSlot("close", fallback);
  }

  public static int nextSlot(Menu menu) {
    GuiLayout layout = menu.layout();
    int fallback = menu.size() - 4;
    return layout == null ? fallback : layout.navigationSlot("next", fallback);
  }

  public static void navigation(Menu menu, FracturedSMPPlugin plugin, int page, int totalPages) {
    navigation(menu, plugin, page, totalPages, false);
  }

  public static void navigationGlow(
      Menu menu, FracturedSMPPlugin plugin, int page, int totalPages) {
    navigation(menu, plugin, page, totalPages, true);
  }

  private static void navigation(
      Menu menu, FracturedSMPPlugin plugin, int page, int totalPages, boolean glow) {
    GuiLayout layout = menu.layout();
    ItemStack border = border(borderMaterial(menu));
    boolean previousEnabled = layout == null || layout.isButtonEnabled("previous");
    boolean nextEnabled = layout == null || layout.isButtonEnabled("next");
    boolean pageEnabled = layout == null || layout.isButtonEnabled("page");
    menu.set(
        previousSlot(menu),
        page > 1 && previousEnabled
            ? navItem(
                menu,
                layout,
                plugin,
                "previous",
                Material.ARROW,
                "gui.nav.previous",
                glow,
                "page",
                page - 1)
            : border.clone());
    menu.set(
        nextSlot(menu),
        page < totalPages && nextEnabled
            ? navItem(
                menu,
                layout,
                plugin,
                "next",
                Material.ARROW,
                "gui.nav.next",
                glow,
                "page",
                page + 1)
            : border.clone());
    menu.set(
        pageSlot(menu),
        pageEnabled
            ? navItem(
                menu,
                layout,
                plugin,
                "page",
                PAGE,
                "gui.nav.page",
                glow,
                "page",
                Math.max(1, page),
                "pages",
                Math.max(1, totalPages))
            : border.clone());
    boolean backEnabled = layout == null || layout.isButtonEnabled("back");
    boolean closeEnabled = layout == null || layout.isButtonEnabled("close");
    menu.set(
        backSlot(menu),
        backEnabled
            ? navItem(menu, layout, plugin, "back", BACK, "gui.nav.back", glow)
            : border.clone());
    menu.set(
        closeSlot(menu),
        closeEnabled
            ? navItem(menu, layout, plugin, "close", CLOSE, "gui.nav.close", glow)
            : border.clone());
  }

  private static ItemStack navItem(
      Menu menu,
      GuiLayout layout,
      FracturedSMPPlugin plugin,
      String button,
      Material fallbackMaterial,
      String messageKey,
      boolean glow,
      Object... placeholders) {
    List<Component> fallbackLore = plugin.messages().getList(messageKey + ".lore", placeholders);
    Component fallbackName = plugin.messages().get(messageKey + ".name", placeholders);
    if (layout != null) {
      ItemStack configured =
          layout.navigationButton(
              button, fallbackMaterial, fallbackName, fallbackLore, placeholders);
      if (configured != null) {
        if (glow) {
          return new ItemBuilder(configured).glow(true).build();
        }
        return configured;
      }
    }
    return glow
        ? GuiItems.glowItem(plugin, fallbackMaterial, messageKey, placeholders)
        : GuiItems.item(plugin, fallbackMaterial, messageKey, placeholders);
  }

  public static void simpleNavigation(Menu menu, FracturedSMPPlugin plugin) {
    ItemStack border = border(borderMaterial(menu));
    GuiLayout layout = menu.layout();
    if (layout == null || layout.isButtonEnabled("back")) {
      menu.set(
          backSlot(menu),
          layout == null
              ? GuiItems.item(plugin, BACK, "gui.nav.back")
              : layout.navigationButton(
                  "back",
                  BACK,
                  plugin.messages().get("gui.nav.back.name"),
                  plugin.messages().getList("gui.nav.back.lore")));
    } else {
      menu.set(backSlot(menu), border.clone());
    }
    if (layout == null || layout.isButtonEnabled("close")) {
      menu.set(
          closeSlot(menu),
          layout == null
              ? GuiItems.item(plugin, CLOSE, "gui.nav.close")
              : layout.navigationButton(
                  "close",
                  CLOSE,
                  plugin.messages().get("gui.nav.close.name"),
                  plugin.messages().getList("gui.nav.close.lore")));
    } else {
      menu.set(closeSlot(menu), border.clone());
    }
  }

  public static List<Component> lore(String... lines) {
    return java.util.Arrays.stream(lines).map(com.fracturedsmp.util.Text::parse).toList();
  }
}
