package com.fracturedsmp.core.effect;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.util.Text;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.kyori.adventure.text.Component;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;
import org.bukkit.entity.Player;

/**
 * Manages custom boss bars per player. Boss bars are lightweight, persistent UI elements drawn
 * above the player's health bar. Useful for staff panel cooldowns, match timers, or role-based
 * status.
 */
public final class BossBarService {
  private final FracturedSMPPlugin plugin;
  private final Map<UUID, BossBar> bars = new ConcurrentHashMap<>();

  public BossBarService(FracturedSMPPlugin plugin) {
    this.plugin = plugin;
  }

  public BossBar show(
      UUID playerId, Component title, float progress, BarColor color, BarStyle style) {
    Player player = plugin.getServer().getPlayer(playerId);
    if (player == null) {
      return null;
    }
    BossBar existing = bars.get(playerId);
    if (existing != null) {
      existing.removeAll();
    }
    BossBar bar = plugin.getServer().createBossBar(Text.plain(title), color, style);
    bar.setProgress(progress);
    bar.addPlayer(player);
    bars.put(playerId, bar);
    return bar;
  }

  public void update(UUID playerId, Component title, float progress) {
    BossBar bar = bars.get(playerId);
    if (bar == null) {
      return;
    }
    if (progress >= 0) {
      bar.setProgress(progress);
    }
  }

  public void hide(UUID playerId) {
    BossBar bar = bars.remove(playerId);
    if (bar != null) {
      bar.removeAll();
    }
  }

  public void hideAll() {
    for (UUID playerId : new java.util.HashSet<>(bars.keySet())) {
      hide(playerId);
    }
  }

  public boolean hasBar(UUID playerId) {
    return bars.containsKey(playerId);
  }
}
