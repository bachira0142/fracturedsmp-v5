package com.fracturedsmp.modules.kits;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.core.ui.Menu;
import com.fracturedsmp.util.ItemBuilder;
import com.fracturedsmp.util.Text;
import java.util.List;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;

/** Read-only kit preview showing every item, custom name and enchantment before claiming. */
public final class KitPreviewMenu extends Menu {
  private static final int[] ITEM_SLOTS = {
    10, 11, 12, 13, 14, 15, 16,
    19, 20, 21, 22, 23, 24, 25,
    28, 29, 30, 31, 32, 33, 34
  };
  private static final int HEADER_SLOT = 4;
  private static final int CLAIM_SLOT = 44;

  private final KitService kits;
  private final Kit kit;
  private final boolean unlocked;

  public KitPreviewMenu(FracturedSMPPlugin plugin, KitService kits, Kit kit, Player viewer) {
    super(
        plugin,
        plugin.messages().get("kits.preview-title", "kit", Text.plain(kit.display())),
        45);
    this.kits = kits;
    this.kit = kit;
    this.unlocked = plugin.permissions().has(viewer, kit.permission());
    render();
  }

  private void render() {
    GuiTheme.frame(this);
    set(
        HEADER_SLOT,
        GuiTheme.markDecorative(
            new ItemBuilder(kit.icon())
                .name(Text.parse(kit.display()))
                .hideAll()
                .build()));

    List<ItemStack> items = kit.clonedItems();
    int limit = Math.min(items.size(), ITEM_SLOTS.length);
    for (int i = 0; i < limit; i++) {
      set(ITEM_SLOTS[i], items.get(i));
    }

    GuiTheme.simpleNavigation(this, plugin);
    if (unlocked) {
      set(
          CLAIM_SLOT,
          new ItemBuilder(Material.LIME_CONCRETE)
              .name(plugin.messages().get("kits.preview-claim-name"))
              .lore(
                  plugin
                      .messages()
                      .getList(
                          "kits.preview-claim-lore",
                          "cost",
                          plugin.config().formatMoney(kit.costCents()),
                          "cooldown",
                          KitsMenu.formatCooldown(kit.cooldownMillis())))
              .hideAll()
              .build());
    } else {
      set(
          CLAIM_SLOT,
          GuiTheme.markDecorative(
              new ItemBuilder(Material.RED_CONCRETE)
                  .name(plugin.messages().get("kits.preview-locked-name"))
                  .lore(plugin.messages().getList("kits.preview-locked-lore"))
                  .hideAll()
                  .build()));
    }
    GuiTheme.fillBackground(this);
  }

  @Override
  public void handleClick(Player player, int slot, ClickType clickType, InventoryClickEvent event) {
    if (slot == GuiTheme.backSlot(this)) {
      new KitsMenu(plugin, kits).open(player);
      return;
    }
    if (slot == GuiTheme.closeSlot(this)) {
      player.closeInventory();
      return;
    }
    if (slot == CLAIM_SLOT && unlocked) {
      KitsMenu.claimKit(plugin, kits, player, kit, player::closeInventory);
    }
  }
}
