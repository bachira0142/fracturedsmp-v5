package com.fracturedsmp.modules.clans;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.core.ui.Menu;
import com.fracturedsmp.modules.clans.ClanModule.Clan;
import com.fracturedsmp.util.ItemBuilder;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;

/** After choosing a clan: ask if the player wants to teleport to the clan capital or stay. */
public final class ClanTeleportMenu extends Menu {
  private final ClanModule module;
  private final Clan clan;

  public ClanTeleportMenu(FracturedSMPPlugin plugin, ClanModule module, Clan clan) {
    super(plugin, plugin.messages().get("clan.teleport-confirm-title"), 27);
    this.module = module;
    this.clan = clan;
    GuiTheme.frame(this);
    GuiTheme.fillBackground(this);
    set(
        13,
        new ItemBuilder(Material.FILLED_MAP)
            .name(plugin.messages().get("clan.teleport-confirm-name", "clan", clan.displayName))
            .lore(plugin.messages().getList("clan.teleport-confirm-lore", "clan", clan.displayName))
            .glow(true)
            .hideAll()
            .build());
    set(
        11,
        new ItemBuilder(Material.ENDER_PEARL)
            .name(plugin.messages().get("clan.teleport-yes"))
            .lore(plugin.messages().getList("clan.teleport-yes-lore"))
            .glow(true)
            .hideAll()
            .build());
    set(
        15,
        new ItemBuilder(Material.OAK_DOOR)
            .name(plugin.messages().get("clan.teleport-no"))
            .lore(plugin.messages().getList("clan.teleport-no-lore"))
            .hideAll()
            .build());
  }

  @Override
  public void handleClick(Player player, int slot, ClickType clickType, InventoryClickEvent event) {
    if (slot == 11) {
      player.closeInventory();
      if (module.hasCapital(clan)) {
        plugin.feedback().sound(player, com.fracturedsmp.core.config.SoundProfile.Event.TELEPORT);
        module.teleportToCapital(player, clan);
      } else {
        plugin.messages().send(player, "clan.capital-missing");
        plugin.feedback().sound(player, com.fracturedsmp.core.config.SoundProfile.Event.ERROR);
      }
      return;
    }
    if (slot == 15) {
      player.closeInventory();
      plugin.messages().send(player, "clan.stay-lobby");
      plugin.feedback().sound(player, com.fracturedsmp.core.config.SoundProfile.Event.CLICK);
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
