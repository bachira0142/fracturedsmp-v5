package com.fracturedsmp.core.player;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.config.SoundProfile;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

/** Player-facing feedback that respects the per-player sound preference. */
public final class FeedbackService {
  private final FracturedSMPPlugin plugin;
  private final PlayerService players;

  public FeedbackService(FracturedSMPPlugin plugin, PlayerService players) {
    this.plugin = plugin;
    this.players = players;
  }

  public void sound(Player player, SoundProfile.Event event) {
    if (player == null) {
      return;
    }
    boolean enabled =
        players.get(player.getUniqueId()).map(data -> data.settings().sounds()).orElse(true);
    if (enabled) {
      plugin.sounds().play(player, event);
    }
  }

  /** Plays a sound with a pitch override, for example a rising teleport countdown. */
  public void sound(Player player, SoundProfile.Event event, float pitch) {
    if (player == null) {
      return;
    }
    boolean enabled =
        players.get(player.getUniqueId()).map(data -> data.settings().sounds()).orElse(true);
    if (enabled) {
      plugin.sounds().playPitch(player, event, pitch);
    }
  }

  public void success(Player player, String key, Object... placeholders) {
    plugin.messages().send(player, key, placeholders);
    sound(player, SoundProfile.Event.SUCCESS);
  }

  public void error(Player player, String key, Object... placeholders) {
    plugin.messages().send(player, key, placeholders);
    sound(player, SoundProfile.Event.ERROR);
  }

  public void purchase(Player player, String key, Object... placeholders) {
    plugin.messages().send(player, key, placeholders);
    sound(player, SoundProfile.Event.PURCHASE);
  }

  public void notify(Player player, String key, Object... placeholders) {
    plugin.messages().send(player, key, placeholders);
    sound(player, SoundProfile.Event.NOTIFICATION);
  }

  public void actionBar(Player player, String key, Object... placeholders) {
    plugin.messages().sendActionBar(player, key, placeholders);
  }

  public void title(Player player, String titleKey, String subtitleKey, Object... placeholders) {
    plugin.messages().sendTitle(player, titleKey, subtitleKey, placeholders);
  }

  public void component(Player player, Component component) {
    player.sendMessage(component);
  }
}
