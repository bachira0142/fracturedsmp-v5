package com.fracturedsmp.core.ui;

import com.fracturedsmp.FracturedSMPPlugin;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

/** Base class for all plugin menus. Menus never allow item movement. */
public abstract class Menu implements InventoryHolder {
  private static final Set<UUID> ANIMATED = ConcurrentHashMap.newKeySet();

  /** Forgets which menus a player already saw so the next session animates again. */
  public static void clearSession(UUID uuid) {
    ANIMATED.remove(uuid);
  }

  protected final FracturedSMPPlugin plugin;
  private final Inventory inventory;
  private final Component title;
  private GuiLayout layout;

  protected Menu(FracturedSMPPlugin plugin, Component title, int size) {
    if (size % 9 != 0 || size < 9 || size > 54) {
      throw new IllegalArgumentException("Invalid inventory size: " + size);
    }
    this.plugin = plugin;
    this.title = title;
    this.inventory = Bukkit.createInventory(this, size, title);
  }

  @Override
  public Inventory getInventory() {
    return inventory;
  }

  public Component title() {
    return title;
  }

  public int size() {
    return inventory.getSize();
  }

  /** Optional GUI definition backing this menu, used for configurable frame and navigation. */
  public GuiLayout layout() {
    return layout;
  }

  /** Associates a GUI definition with this menu so theme frame/navigation honour its settings. */
  protected final void useLayout(GuiLayout guiLayout) {
    this.layout = guiLayout;
  }

  /** True for menus that let players place and take real items (the sell GUI). */
  public boolean allowsItemMovement() {
    return false;
  }

  public void open(Player player) {
    player.openInventory(inventory);
    plugin.feedback().sound(player, com.fracturedsmp.core.config.SoundProfile.Event.OPEN);
    animateFirstOpen(player);
  }

  /** Fills the decorative border from the centre outward over 4 ticks, once per session. */
  private void animateFirstOpen(Player player) {
    if (!plugin.config().getBoolean("animations.enabled", true)
        || !plugin.config().getBoolean("animations.menu-open", true)
        || !ANIMATED.add(player.getUniqueId())) {
      return;
    }
    int rows = size() / 9;
    List<Integer> border = new ArrayList<>();
    for (int slot = 0; slot < size(); slot++) {
      int row = slot / 9;
      int column = slot % 9;
      if (row == 0 || row == rows - 1 || column == 0 || column == 8) {
        ItemStack item = inventory.getItem(slot);
        if (item != null && GuiTheme.isDecorative(item)) {
          border.add(slot);
        }
      }
    }
    if (border.size() < 4) {
      return;
    }
    double centreRow = (rows - 1) / 2.0D;
    border.sort(
        Comparator.comparingDouble(
            slot -> {
              double dr = slot / 9 - centreRow;
              double dc = slot % 9 - 4.0D;
              return dr * dr + dc * dc;
            }));
    Map<Integer, ItemStack> saved = new HashMap<>();
    for (int slot : border) {
      saved.put(slot, inventory.getItem(slot).clone());
      inventory.setItem(slot, null);
    }
    int perStep = (border.size() + 3) / 4;
    int[] cursor = {0};
    plugin
        .animations()
        .add(
            () -> {
              if (!player.isOnline() || !isViewing(player)) {
                return true;
              }
              for (int count = 0; count < perStep && cursor[0] < border.size(); count++) {
                int slot = border.get(cursor[0]++);
                if (inventory.getItem(slot) == null) {
                  inventory.setItem(slot, saved.get(slot));
                }
              }
              return cursor[0] >= border.size();
            });
  }

  public boolean isViewing(Player player) {
    return player.getOpenInventory().getTopInventory().getHolder() == this;
  }

  public abstract void handleClick(
      Player player, int slot, ClickType clickType, InventoryClickEvent event);

  public void onClose(Player player) {}

  protected void set(int slot, org.bukkit.inventory.ItemStack item) {
    if (slot >= 0 && slot < inventory.getSize()) {
      inventory.setItem(slot, item);
    }
  }

  protected void fillEmpty(org.bukkit.inventory.ItemStack item) {
    for (int slot = 0; slot < inventory.getSize(); slot++) {
      if (inventory.getItem(slot) == null) {
        inventory.setItem(slot, item);
      }
    }
  }
}
