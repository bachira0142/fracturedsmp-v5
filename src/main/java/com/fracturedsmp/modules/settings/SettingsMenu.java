package com.fracturedsmp.modules.settings;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.config.SoundProfile;
import com.fracturedsmp.core.player.PlayerData;
import com.fracturedsmp.core.player.PlayerSettings;
import com.fracturedsmp.core.ui.GuiLayout;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.core.ui.Menu;
import com.fracturedsmp.util.ItemBuilder;
import java.util.List;
import java.util.Locale;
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

  private final GuiLayout layout;

  public SettingsMenu(FracturedSMPPlugin plugin) {
    super(
        plugin,
        new GuiLayout(plugin, "settings").title(plugin.messages().raw("settings.title")),
        new GuiLayout(plugin, "settings").size(27));
    this.layout = new GuiLayout(plugin, "settings");
    useLayout(layout);
    GuiTheme.frame(this);
    GuiTheme.fillBackground(this);
    GuiTheme.simpleNavigation(this, plugin);
  }

  @Override
  public void open(Player player) {
    render(player);
    super.open(player);
    if (plugin.playerService().get(player.getUniqueId()).isEmpty()) {
      plugin.feedback().error(player, "general.data-loading");
    }
  }

  private void render(Player player) {
    PlayerData data = plugin.playerService().get(player.getUniqueId()).orElse(null);
    if (data == null) {
      set(
          13,
          GuiTheme.markDecorative(
              new ItemBuilder(Material.CLOCK)
                  .name(plugin.messages().get("general.data-loading"))
                  .lore(plugin.messages().getList("gui.common.error.lore"))
                  .hideAll()
                  .build()));
      return;
    }
    PlayerSettings settings = data.settings();
    for (int index = 0; index < TOGGLES.length; index++) {
      PlayerSettings.Toggle toggle = TOGGLES[index];
      String id = toggle.name().toLowerCase(Locale.ROOT).replace('_', '-');
      if (!layout.isButtonEnabled(id)) {
        continue;
      }
      boolean enabled = settings.get(toggle);
      Component state =
          plugin.messages().get(enabled ? "settings.toggle-on" : "settings.toggle-off");
      List<Component> lore = plugin.messages().getList("settings.entry-lore", "state", state);
      set(
          layout.slot(id, 10 + index),
          layout.button(
              id, material(toggle), plugin.messages().get("settings." + id), lore, "state", state));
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
    PlayerSettings.Toggle toggle = null;
    for (int index = 0; index < TOGGLES.length; index++) {
      String id = TOGGLES[index].name().toLowerCase(Locale.ROOT).replace('_', '-');
      if (layout.isButtonEnabled(id) && layout.slot(id, 10 + index) == slot) {
        toggle = TOGGLES[index];
        break;
      }
    }
    if (toggle == null) {
      return;
    }
    PlayerData data = plugin.playerService().get(player.getUniqueId()).orElse(null);
    if (data == null) {
      plugin.feedback().error(player, "general.data-loading");
      render(player);
      return;
    }
    PlayerSettings next = data.settings().with(toggle, !data.settings().get(toggle));
    plugin.playerService().updateSettings(player.getUniqueId(), next);
    String id = toggle.name().toLowerCase(Locale.ROOT).replace('_', '-');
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
            next.get(toggle) ? SoundProfile.Event.SUCCESS : SoundProfile.Event.NOTIFICATION);
    render(player);
  }
}
