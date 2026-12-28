package com.fracturedsmp.modules.settings;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.player.PlayerData;
import com.fracturedsmp.core.player.PlayerSettings;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.core.ui.Menu;
import com.fracturedsmp.util.ItemBuilder;
import java.util.List;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;

/** Six player preference toggles. Changes are cached and flushed in batches. */
public final class SettingsMenu extends Menu {
  private static final PlayerSettings.Toggle[] TOGGLES = {
    PlayerSettings.Toggle.SCOREBOARD,
    PlayerSettings.Toggle.SOUNDS,
    PlayerSettings.Toggle.PRIVATE_MESSAGES,
    PlayerSettings.Toggle.TELEPORT_REQUESTS,
    PlayerSettings.Toggle.AUCTION_NOTIFICATIONS,
    PlayerSettings.Toggle.SHOW_OTHER_CHAT
  };

  public SettingsMenu(FracturedSMPPlugin plugin) {
    super(plugin, plugin.messages().get("settings.title"), 27);
    GuiTheme.frame(this);
    GuiTheme.fillBackground(this);
    GuiTheme.simpleNavigation(this, plugin);
  }

  @Override
  public void open(Player player) {
    render(player);
    super.open(player);
  }

  private void render(Player player) {
    PlayerData data = plugin.playerService().get(player.getUniqueId()).orElse(null);
    if (data == null) {
      return;
    }
    PlayerSettings settings = data.settings();
    for (int index = 0; index < TOGGLES.length; index++) {
      PlayerSettings.Toggle toggle = TOGGLES[index];
      boolean enabled = settings.get(toggle);
      String id = toggle.name().toLowerCase(java.util.Locale.ROOT).replace('_', '-');
      Component state =
          plugin.messages().get(enabled ? "settings.toggle-on" : "settings.toggle-off");
      List<Component> lore = plugin.messages().getList("settings.entry-lore", "state", state);
      set(
          10 + index,
          new ItemBuilder(material(toggle))
              .name(plugin.messages().get("settings." + id))
              .lore(lore)
              .glow(enabled)
              .hideAll()
              .build());
    }
  }

  private Material material(PlayerSettings.Toggle toggle) {
    return switch (toggle) {
      case SCOREBOARD -> Material.CLOCK;
      case SOUNDS -> Material.NOTE_BLOCK;
      case PRIVATE_MESSAGES -> Material.PAPER;
      case TELEPORT_REQUESTS -> Material.ENDER_PEARL;
      case AUCTION_NOTIFICATIONS -> Material.GOLD_INGOT;
      case SHOW_OTHER_CHAT -> Material.WRITABLE_BOOK;
    };
  }

  @Override
  public void handleClick(Player player, int slot, ClickType clickType, InventoryClickEvent event) {
    if (slot == GuiTheme.backSlot(this) || slot == GuiTheme.closeSlot(this)) {
      player.closeInventory();
      return;
    }
    int index = slot - 10;
    if (index < 0 || index >= TOGGLES.length) {
      return;
    }
    PlayerData data = plugin.playerService().get(player.getUniqueId()).orElse(null);
    if (data == null) {
      plugin.messages().send(player, "general.data-loading");
      return;
    }
    PlayerSettings.Toggle toggle = TOGGLES[index];
    PlayerSettings next = data.settings().with(toggle, !data.settings().get(toggle));
    plugin.playerService().updateSettings(player.getUniqueId(), next);
    String id = toggle.name().toLowerCase(java.util.Locale.ROOT).replace('_', '-');
    plugin
        .messages()
        .send(
            player,
            "settings.updated",
            "setting",
            plugin.messages().get("settings." + id),
            "state",
            plugin.messages().get(next.get(toggle) ? "settings.toggle-on" : "settings.toggle-off"));
    plugin
        .feedback()
        .sound(
            player,
            next.get(toggle)
                ? com.fracturedsmp.core.config.SoundProfile.Event.SUCCESS
                : com.fracturedsmp.core.config.SoundProfile.Event.CLICK);
    render(player);
  }
}
