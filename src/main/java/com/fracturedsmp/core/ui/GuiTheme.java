package com.fracturedsmp.core.ui;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.util.ItemBuilder;
import java.util.List;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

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

  private GuiTheme() {}

  public static ItemStack border() {
    return new ItemBuilder(BORDER).name(Component.empty()).build();
  }

  public static void frame(Menu menu) {
    ItemStack border = border();
    for (int slot = 0; slot < menu.size(); slot++) {
      int row = slot / 9;
      int column = slot % 9;
      if (row == 0 || row == menu.size() / 9 - 1 || column == 0 || column == 8) {
        menu.set(slot, border.clone());
      }
    }
  }

  public static void fillBackground(Menu menu) {
    ItemStack light = new ItemBuilder(LIGHT).name(Component.empty()).build();
    for (int slot = 0; slot < menu.size(); slot++) {
      if (menu.getInventory().getItem(slot) == null) {
        menu.set(slot, light.clone());
      }
    }
  }

  public static int previousSlot(Menu menu) {
    return menu.size() - 9;
  }

  public static int pageSlot(Menu menu) {
    return menu.size() - 6;
  }

  public static int backSlot(Menu menu) {
    return menu.size() - 5;
  }

  public static int closeSlot(Menu menu) {
    return menu.size() - 4;
  }

  public static int nextSlot(Menu menu) {
    return menu.size() - 1;
  }

  public static void navigation(Menu menu, FracturedSMPPlugin plugin, int page, int totalPages) {
    int previousSlot = previousSlot(menu);
    int nextSlot = nextSlot(menu);
    int pageSlot = pageSlot(menu);
    int backSlot = backSlot(menu);
    int closeSlot = closeSlot(menu);
    menu.set(
        previousSlot,
        page > 1
            ? GuiItems.item(plugin, Material.ARROW, "gui.nav.previous", "page", page - 1)
            : new ItemBuilder(BORDER).name(Component.empty()).build());
    menu.set(
        nextSlot,
        page < totalPages
            ? GuiItems.item(plugin, Material.ARROW, "gui.nav.next", "page", page + 1)
            : new ItemBuilder(BORDER).name(Component.empty()).build());
    menu.set(
        pageSlot,
        GuiItems.item(
            plugin,
            PAGE,
            "gui.nav.page",
            "page",
            Math.max(1, page),
            "pages",
            Math.max(1, totalPages)));
    menu.set(backSlot, GuiItems.item(plugin, BACK, "gui.nav.back"));
    menu.set(closeSlot, GuiItems.item(plugin, CLOSE, "gui.nav.close"));
  }

  /**
   * Same as navigation but with glowing page controls, intended for shop menus and other special
   * item-driven GUIs.
   */
  public static void navigationGlow(
      Menu menu, FracturedSMPPlugin plugin, int page, int totalPages) {
    int previousSlot = previousSlot(menu);
    int nextSlot = nextSlot(menu);
    int pageSlot = pageSlot(menu);
    int backSlot = backSlot(menu);
    int closeSlot = closeSlot(menu);
    menu.set(
        previousSlot,
        page > 1
            ? GuiItems.glowItem(plugin, Material.ARROW, "gui.nav.previous", "page", page - 1)
            : new ItemBuilder(BORDER).name(Component.empty()).build());
    menu.set(
        nextSlot,
        page < totalPages
            ? GuiItems.glowItem(plugin, Material.ARROW, "gui.nav.next", "page", page + 1)
            : new ItemBuilder(BORDER).name(Component.empty()).build());
    menu.set(
        pageSlot,
        GuiItems.glowItem(
            plugin,
            PAGE,
            "gui.nav.page",
            "page",
            Math.max(1, page),
            "pages",
            Math.max(1, totalPages)));
    menu.set(backSlot, GuiItems.glowItem(plugin, BACK, "gui.nav.back"));
    menu.set(closeSlot, GuiItems.glowItem(plugin, CLOSE, "gui.nav.close"));
  }

  public static void simpleNavigation(Menu menu, FracturedSMPPlugin plugin) {
    menu.set(backSlot(menu), GuiItems.item(plugin, BACK, "gui.nav.back"));
    menu.set(closeSlot(menu), GuiItems.item(plugin, CLOSE, "gui.nav.close"));
  }

  public static List<Component> lore(String... lines) {
    return java.util.Arrays.stream(lines).map(com.fracturedsmp.util.Text::parse).toList();
  }
}
