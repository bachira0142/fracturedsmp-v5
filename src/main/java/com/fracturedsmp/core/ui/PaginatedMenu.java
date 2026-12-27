package com.fracturedsmp.core.ui;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.util.ItemBuilder;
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

/** 54-slot paginated menu with a shared frame, navigation bar and stale-load protection. */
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
  private int page = 1;
  private int totalPages = 1;
  private int loadToken;

  protected PaginatedMenu(FracturedSMPPlugin plugin, Component title) {
    super(plugin, title, 54);
    GuiTheme.frame(this);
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
    for (int slot : CONTENT_SLOTS) {
      set(slot, GuiTheme.border().clone());
    }
    set(
        22,
        new ItemBuilder(Material.CLOCK)
            .name(plugin.messages().get("gui.common.loading.name"))
            .build());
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

  private void renderPage(Player player, List<T> entries) {
    entryBySlot.clear();
    for (int slot : CONTENT_SLOTS) {
      set(slot, null);
    }
    if (entries.isEmpty()) {
      set(22, GuiItems.item(plugin, Material.PAPER, "gui.common.empty"));
    } else {
      int limit = Math.min(entries.size(), CONTENT_SLOTS.length);
      for (int index = 0; index < limit; index++) {
        T entry = entries.get(index);
        int slot = CONTENT_SLOTS[index];
        entryBySlot.put(slot, entry);
        set(slot, renderEntry(entry));
      }
    }
    // Always render navigation so empty pages still show back/close/page controls.
    GuiTheme.navigation(this, plugin, page, totalPages);
  }

  private void renderError(Player player) {
    for (int slot : CONTENT_SLOTS) {
      set(slot, null);
    }
    set(22, GuiItems.item(plugin, Material.BARRIER, "gui.common.error"));
    plugin.messages().send(player, "general.error");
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
    if (slot == GuiTheme.previousSlot(this) && page > 1) {
      openPage(player, page - 1);
      plugin.feedback().sound(player, com.fracturedsmp.core.config.SoundProfile.Event.PAGE);
      return;
    }
    if (slot == GuiTheme.nextSlot(this) && page < totalPages) {
      openPage(player, page + 1);
      plugin.feedback().sound(player, com.fracturedsmp.core.config.SoundProfile.Event.PAGE);
      return;
    }
    if (slot == GuiTheme.backSlot(this) || slot == GuiTheme.closeSlot(this)) {
      boolean back = slot == GuiTheme.backSlot(this);
      player.closeInventory();
      if (back) {
        onBack(player);
      }
      return;
    }
    T entry = entryBySlot.get(slot);
    if (entry != null) {
      onEntryClick(player, entry, clickType);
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
