package com.fracturedsmp.core.effect;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.util.Text;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.EntityType;

/**
 * Minimal hologram service using invisible, gravity-less armor stands with custom names. Holograms
 * are tracked by UUID and despawned on hide or plugin disable.
 */
public final class HologramService {
  private final FracturedSMPPlugin plugin;
  private final Map<UUID, ArmorStand> holograms = new ConcurrentHashMap<>();

  public HologramService(FracturedSMPPlugin plugin) {
    this.plugin = plugin;
  }

  public ArmorStand spawn(UUID id, Location location, Component text) {
    ArmorStand existing = holograms.get(id);
    if (existing != null && !existing.isDead()) {
      existing.remove();
    }
    ArmorStand stand =
        (ArmorStand) location.getWorld().spawnEntity(location, EntityType.ARMOR_STAND);
    stand.setCustomName(Text.plain(text));
    stand.setCustomNameVisible(true);
    stand.setGravity(false);
    stand.setCollidable(false);
    stand.setMarker(true);
    stand.setVisible(false);
    stand.setInvulnerable(true);
    stand.setSilent(true);
    holograms.put(id, stand);
    return stand;
  }

  public void update(UUID id, Component text) {
    ArmorStand stand = holograms.get(id);
    if (stand != null && !stand.isDead()) {
      stand.customName(text);
    }
  }

  public void remove(UUID id) {
    ArmorStand stand = holograms.remove(id);
    if (stand != null && !stand.isDead()) {
      stand.remove();
    }
  }

  public void removeAll() {
    for (UUID id : new java.util.HashSet<>(holograms.keySet())) {
      remove(id);
    }
  }

  public boolean exists(UUID id) {
    ArmorStand stand = holograms.get(id);
    return stand != null && !stand.isDead();
  }
}
