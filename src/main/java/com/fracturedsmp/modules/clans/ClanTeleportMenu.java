package com.fracturedsmp.modules.clans;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.ui.GuiLayout;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.core.ui.Menu;
import com.fracturedsmp.util.ItemBuilder;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;

/** After choosing a clan: ask if the player wants to teleport to the clan capital or stay. */
public final class ClanTeleportMenu extends Menu {
  private final ClanModule module;
  private final Clan clan;
  private final GuiLayout layout;
  private final int confirmSlot;
  private final int cancelSlot;
  private final int itemSlot;

  public ClanTeleportMenu(FracturedSMPPlugin plugin, ClanModule module, Clan clan) {
    super(
        plugin,
        new GuiLayout(plugin, "clanteleport")
            .title(plugin.messages().raw("clan.teleport-confirm-title")),
        new GuiLayout(plugin, "clanteleport").size(27));
    this.layout = new GuiLayout(plugin, "clanteleport");
    useLayout(layout);
    this.module = module;
    this.clan = clan;
    this.confirmSlot = layout.slot("confirm", 11);
    this.cancelSlot = layout.slot("cancel", 15);
    this.itemSlot = layout.slot("item", 13);
    GuiTheme.frame(this);
    GuiTheme.fillBackground(this);
    set(
        itemSlot,
        new ItemBuilder(Material.FILLED_MAP)
            .name(plugin.messages().get("clan.teleport-confirm-name", "clan", clan.displayName))
            .lore(plugin.messages().getList("clan.teleport-confirm-lore", "clan", clan.displayName))
            .glow(true)
            .hideAll()
            .build());
    var confirm =
        layout.button(
            "confirm",
            Material.ENDER_PEARL,
            plugin.messages().get("clan.teleport-yes"),
            plugin.messages().getList("clan.teleport-yes-lore"));
    if (confirm != null) {
      set(confirmSlot, new ItemBuilder(confirm).glow(true).build());
    }
    var cancel =
        layout.button(
            "cancel",
            Material.OAK_DOOR,
            plugin.messages().get("clan.teleport-no"),
            plugin.messages().getList("clan.teleport-no-lore"));
    if (cancel != null) {
      set(cancelSlot, cancel);
    }
  }

  @Override
  public void handleClick(Player player, int slot, ClickType clickType, InventoryClickEvent event) {
    if (slot == confirmSlot && layout.isButtonEnabled("confirm")) {
      player.closeInventory();
      if (module.hasCapital(clan)) {
        plugin.feedback().sound(player, com.fracturedsmp.core.config.SoundProfile.Event.TELEPORT);
        module.teleportToCapital(player, clan);
      } else {
        plugin.feedback().error(player, "clan.capital-missing");
      }
      return;
    }
    if (slot == cancelSlot && layout.isButtonEnabled("cancel")) {
      player.closeInventory();
      plugin.messages().send(player, "clan.stay-lobby");
      return;
    }
    if (slot == GuiTheme.backSlot(this) || slot == GuiTheme.closeSlot(this)) {
      player.closeInventory();
      plugin.messages().send(player, "clan.stay-lobby");
    }
  }

  @Override
  public void onClose(Player player) {
    // Closing without a choice keeps the player in the lobby.
    if (module.getPlayerClan(player.getUniqueId()).isEmpty()) {
      return;
    }
  }
}
