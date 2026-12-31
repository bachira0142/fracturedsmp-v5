package com.fracturedsmp.core.ui;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.util.ItemBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;

/** Paginated menu with a shared frame, navigation bar and stale-load protection. */
public abstract class PaginatedMenu<T> extends Menu {
  public record PageData<T>(List<T> entries, int totalPages) {
    public PageData {
      entries = List.copyOf(entries);
    }
  }

  protected static final int[] CONTENT_SLOTS = {
    10, 11, 12, 13, 14, 15, 16,
    19, 20, 21, 22, 23, 24, 25,
    28, 29, 30, 31, 32, 33, 34,
    37, 38, 39, 40, 41, 42, 43
  };

  private final Map<Integer, T> entryBySlot = new HashMap<>();
  private final int[] contentSlots;
  private int page = 1;
  private int totalPages = 1;
  private int loadToken;

  protected PaginatedMenu(FracturedSMPPlugin plugin, Component title) {
    this(plugin, title, 54);
  }

  protected PaginatedMenu(FracturedSMPPlugin plugin, Component title, int size) {
    super(plugin, title, normalizeSize(size));
    this.contentSlots = buildContentSlots(this.size());
    GuiTheme.frame(this);
  }

  /** Builds a paginated menu whose title and size come from the given GUI definition. */
  protected PaginatedMenu(FracturedSMPPlugin plugin, GuiLayout guiLayout, Component fallbackTitle) {
    super(
        plugin,
        guiLayout == null ? fallbackTitle : guiLayout.title(fallbackTitle),
        normalizeSize(guiLayout == null ? 54 : guiLayout.size(54)));
    this.contentSlots = buildContentSlots(this.size());
    if (guiLayout != null) {
      useLayout(guiLayout);
    }
    GuiTheme.frame(this);
  }

  private static int normalizeSize(int size) {
    if (size < 27 || size % 9 != 0 || size > 54) {
      return 54;
    }
    return size;
  }

  private static int[] buildContentSlots(int size) {
    int rows = size / 9;
    List<Integer> slots = new ArrayList<>();
    for (int row = 1; row < rows - 1; row++) {
      for (int column = 1; column < 8; column++) {
        slots.add(row * 9 + column);
      }
    }
    return slots.stream().mapToInt(Integer::intValue).toArray();
  }

  /** Slots used for entries in the current menu size. */
  protected final int[] contentSlots() {
    return contentSlots;
  }

  protected final int pageSize() {
    return contentSlots.length;
  }

  @Override
  public final void open(Player player) {
    openPage(player, 1);
  }

  public final int page() {
    return page;
  }

  public final void openPage(Player player, int requestedPage) {
    this.page = Math.max(1, requestedPage);
    if (!isViewing(player)) {
      player.openInventory(getInventory());
      plugin.feedback().sound(player, com.fracturedsmp.core.config.SoundProfile.Event.OPEN);
    }
    load(player, page);
  }

  public final void refresh(Player player) {
    load(player, page);
  }

  private void load(Player player, int requestedPage) {
    int token = ++loadToken;
    entryBySlot.clear();
    for (int slot : contentSlots) {
      set(slot, GuiTheme.border(GuiTheme.borderMaterial(this)).clone());
    }
    set(
        centerSlot(),
        GuiTheme.markDecorative(
            new ItemBuilder(Material.CLOCK)
                .name(plugin.messages().get("gui.common.loading.name"))
                .build()));
    CompletableFuture<PageData<T>> future;
    try {
      future = loadPage(player, requestedPage);
    } catch (RuntimeException exception) {
      renderError(player);
      return;
    }
    future.whenComplete(
        (data, error) ->
            plugin
                .scheduler()
                .sync(
                    () -> {
                      if (token != loadToken || !player.isOnline() || !isViewing(player)) {
                        return;
                      }
                      if (error != null || data == null) {
                        renderError(player);
                        return;
                      }
                      totalPages = Math.max(1, data.totalPages());
                      if (page > totalPages) {
                        openPage(player, totalPages);
                        return;
                      }
                      renderPage(player, data.entries());
                      GuiTheme.navigation(this, plugin, page, totalPages);
                      decoratePage(player);
                    }));
  }

  private int centerSlot() {
    int rows = size() / 9;
    int middleRow = rows / 2;
    return middleRow * 9 + 4;
  }

  private void renderPage(Player player, List<T> entries) {
    entryBySlot.clear();
    for (int slot : contentSlots) {
      set(slot, null);
    }
    if (entries.isEmpty()) {
      set(centerSlot(), GuiTheme.markDecorative(emptyItem(player)));
    } else {
      int limit = Math.min(entries.size(), contentSlots.length);
      for (int index = 0; index < limit; index++) {
        T entry = entries.get(index);
        int slot = contentSlots[index];
        entryBySlot.put(slot, entry);
        set(slot, renderEntry(entry));
      }
    }
    GuiTheme.navigation(this, plugin, page, totalPages);
  }

  /** Item shown in the centre when the current page has no entries. */
  protected ItemStack emptyItem(Player player) {
    return GuiItems.item(plugin, Material.PAPER, "gui.common.empty");
  }

  private void renderError(Player player) {
    for (int slot : contentSlots) {
      set(slot, null);
    }
    set(
        centerSlot(),
        GuiTheme.markDecorative(GuiItems.item(plugin, Material.BARRIER, "gui.common.error")));
    plugin.feedback().error(player, "general.error");
    GuiTheme.navigation(this, plugin, page, totalPages);
  }

  protected abstract CompletableFuture<PageData<T>> loadPage(Player player, int page);

  protected abstract ItemStack renderEntry(T entry);

  protected abstract void onEntryClick(Player player, T entry);

  protected void onEntryClick(Player player, T entry, ClickType clickType) {
    onEntryClick(player, entry);
  }

  protected void onBack(Player player) {
    player.closeInventory();
  }

  protected void decoratePage(Player player) {}

  protected void onCustomClick(Player player, int slot, ClickType clickType) {}

  @Override
  public final void handleClick(
      Player player, int slot, ClickType clickType, InventoryClickEvent event) {
    T entry = entryBySlot.get(slot);
    if (entry != null) {
      onEntryClick(player, entry, clickType);
      return;
    }
    GuiLayout layout = layout();
    boolean previousEnabled = layout == null || layout.isButtonEnabled("previous");
    boolean nextEnabled = layout == null || layout.isButtonEnabled("next");
    boolean backEnabled = layout == null || layout.isButtonEnabled("back");
    boolean closeEnabled = layout == null || layout.isButtonEnabled("close");
    if (slot == GuiTheme.previousSlot(this) && page > 1 && previousEnabled) {
      openPage(player, page - 1);
      plugin.feedback().sound(player, com.fracturedsmp.core.config.SoundProfile.Event.PAGE);
      return;
    }
    if (slot == GuiTheme.nextSlot(this) && page < totalPages && nextEnabled) {
      openPage(player, page + 1);
      plugin.feedback().sound(player, com.fracturedsmp.core.config.SoundProfile.Event.PAGE);
      return;
    }
    if ((slot == GuiTheme.backSlot(this) && backEnabled)
        || (slot == GuiTheme.closeSlot(this) && closeEnabled)) {
      boolean back = slot == GuiTheme.backSlot(this);
      player.closeInventory();
      if (back) {
        onBack(player);
      }
      return;
    }
    if ((slot == GuiTheme.backSlot(this) || slot == GuiTheme.closeSlot(this))
        || (slot == GuiTheme.previousSlot(this) || slot == GuiTheme.nextSlot(this))) {
      return;
    }
    onCustomClick(player, slot, clickType);
  }

  @Override
  public void onClose(Player player) {
    loadToken++;
    entryBySlot.clear();
  }
}
