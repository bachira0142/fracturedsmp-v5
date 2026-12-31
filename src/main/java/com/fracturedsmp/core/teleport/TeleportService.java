package com.fracturedsmp.core.teleport;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.config.SoundProfile;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scheduler.BukkitTask;

/**
 * Safe teleport countdown with title, action bar, move/damage cancellation and async chunk load.
 */
public final class TeleportService implements Listener {
  public enum CancelReason {
    MOVED("teleport.cancelled-move"),
    DAMAGED("teleport.cancelled-damage"),
    QUIT("teleport.cancelled-quit"),
    SUPERSEDED("teleport.cancelled-superseded"),
    UNSAFE("teleport.cancelled-unsafe"),
    FAILED("teleport.cancelled-failed"),
    SHUTDOWN("teleport.cancelled-shutdown");

    private final String messageKey;

    CancelReason(String messageKey) {
      this.messageKey = messageKey;
    }

    public String messageKey() {
      return messageKey;
    }
  }

  private static final class Pending {
    private final Player player;
    private final Location origin;
    private final Location destination;
    private final Runnable onSuccess;
    private final Consumer<CancelReason> onCancel;
    private BukkitTask task;
    private int seconds;
    private boolean resolved;

    private Pending(
        Player player,
        Location origin,
        Location destination,
        int seconds,
        Runnable onSuccess,
        Consumer<CancelReason> onCancel) {
      this.player = player;
      this.origin = origin;
      this.destination = destination;
      this.seconds = seconds;
      this.onSuccess = onSuccess;
      this.onCancel = onCancel;
    }
  }

  private final FracturedSMPPlugin plugin;
  private final Map<UUID, Pending> pending = new ConcurrentHashMap<>();

  public TeleportService(FracturedSMPPlugin plugin) {
    this.plugin = plugin;
    plugin.getServer().getPluginManager().registerEvents(this, plugin);
  }

  public boolean isPending(Player player) {
    return pending.containsKey(player.getUniqueId());
  }

  public void start(
      Player player,
      Location destination,
      int countdownSeconds,
      Runnable onSuccess,
      Consumer<CancelReason> onCancel) {
    Pending previous = pending.get(player.getUniqueId());
    if (previous != null) {
      cancel(player.getUniqueId(), CancelReason.SUPERSEDED, true);
    }
    if (inCombat(player)) {
      plugin.messages().send(player, "command.combat-blocked");
      if (onCancel != null) {
        onCancel.accept(CancelReason.DAMAGED);
      }
      return;
    }
    if (destination == null || destination.getWorld() == null) {
      plugin.messages().send(player, "teleport.invalid-world");
      if (onCancel != null) {
        onCancel.accept(CancelReason.FAILED);
      }
      return;
    }
    World world = destination.getWorld();
    if (!world.getWorldBorder().isInside(destination)) {
      plugin.messages().send(player, "teleport.outside-border");
      if (onCancel != null) {
        onCancel.accept(CancelReason.UNSAFE);
      }
      return;
    }
    if (world.isChunkLoaded(destination.getBlockX() >> 4, destination.getBlockZ() >> 4)) {
      validateAndStart(player, destination, countdownSeconds, onSuccess, onCancel);
      return;
    }
    world.getChunkAtAsync(
        destination,
        chunk ->
            plugin
                .scheduler()
                .sync(
                    () ->
                        validateAndStart(
                            player, destination, countdownSeconds, onSuccess, onCancel)));
  }

  private boolean inCombat(Player player) {
    return plugin.combat() != null && plugin.combat().isInCombat(player.getUniqueId());
  }

  private void validateAndStart(
      Player player,
      Location destination,
      int countdownSeconds,
      Runnable onSuccess,
      Consumer<CancelReason> onCancel) {
    if (!player.isOnline()) {
      if (onCancel != null) {
        onCancel.accept(CancelReason.QUIT);
      }
      return;
    }
    if (!plugin.isEnabled()) {
      if (onCancel != null) {
        onCancel.accept(CancelReason.SHUTDOWN);
      }
      return;
    }
    if (!isSafe(destination)) {
      plugin.messages().send(player, "teleport.unsafe");
      if (onCancel != null) {
        onCancel.accept(CancelReason.UNSAFE);
      }
      return;
    }
    int seconds = Math.max(0, Math.min(10, countdownSeconds));
    Pending state =
        new Pending(
            player,
            player.getLocation().clone(),
            destination.clone(),
            seconds,
            onSuccess,
            onCancel);
    pending.put(player.getUniqueId(), state);
    if (seconds == 0) {
      finish(state);
      return;
    }
    showCountdown(state);
    state.task =
        plugin
            .scheduler()
            .timer(
                () -> {
                  if (state.resolved || !player.isOnline()) {
                    return;
                  }
                  state.seconds--;
                  if (state.seconds <= 0) {
                    finish(state);
                  } else {
                    showCountdown(state);
                  }
                },
                20L,
                20L);
  }

  private void showCountdown(Pending state) {
    plugin
        .messages()
        .sendTitle(
            state.player,
            "teleport.countdown-title",
            "teleport.countdown-subtitle",
            "seconds",
            state.seconds);
    plugin
        .messages()
        .sendActionBar(state.player, "teleport.countdown-actionbar", "seconds", state.seconds);
    float pitch = 0.8F + (10 - Math.min(10, Math.max(0, state.seconds))) * 0.08F;
    plugin.feedback().sound(state.player, SoundProfile.Event.COUNTDOWN, pitch);
    ringParticles(state.player);
  }

  private boolean particlesEnabled() {
    return plugin.config().getBoolean("animations.enabled", true)
        && plugin.config().getBoolean("animations.teleport-particles", true);
  }

  /** A small ring around the player during warmup, sent only to nearby players. */
  private void ringParticles(Player player) {
    if (!particlesEnabled() || player.getWorld() == null) {
      return;
    }
    Location centre = player.getLocation();
    for (int index = 0; index < 10; index++) {
      double angle = Math.PI * 2.0D * index / 10.0D;
      Location point = centre.clone().add(Math.cos(angle) * 0.8D, 0.2D, Math.sin(angle) * 0.8D);
      for (Player nearby : centre.getWorld().getPlayers()) {
        if (nearby.getLocation().distanceSquared(centre) <= 256.0D) {
          nearby.spawnParticle(Particle.END_ROD, point, 1, 0.0D, 0.0D, 0.0D, 0.0D);
        }
      }
    }
  }

  /** A short burst when the teleport completes. */
  private void arrivalParticles(Player player) {
    if (!particlesEnabled() || player.getWorld() == null) {
      return;
    }
    Location centre = player.getLocation().add(0.0D, 1.0D, 0.0D);
    for (Player nearby : centre.getWorld().getPlayers()) {
      if (nearby.getLocation().distanceSquared(centre) <= 256.0D) {
        nearby.spawnParticle(Particle.END_ROD, centre, 24, 0.4D, 0.5D, 0.4D, 0.02D);
      }
    }
  }

  private void finish(Pending state) {
    if (state.resolved) {
      return;
    }
    state.resolved = true;
    if (state.task != null) {
      state.task.cancel();
    }
    pending.remove(state.player.getUniqueId(), state);
    if (!state.player.isOnline()) {
      if (state.onCancel != null) {
        state.onCancel.accept(CancelReason.QUIT);
      }
      return;
    }
    state
        .player
        .teleportAsync(state.destination)
        .thenAccept(
            success ->
                plugin
                    .scheduler()
                    .sync(
                        () -> {
                          if (success) {
                            plugin.feedback().sound(state.player, SoundProfile.Event.TELEPORT);
                            arrivalParticles(state.player);
                            if (state.onSuccess != null) {
                              state.onSuccess.run();
                            }
                          } else {
                            plugin.messages().send(state.player, "teleport.failed");
                            if (state.onCancel != null) {
                              state.onCancel.accept(CancelReason.FAILED);
                            }
                          }
                        }))
        .exceptionally(
            error -> {
              plugin
                  .scheduler()
                  .sync(
                      () -> {
                        plugin.messages().send(state.player, "teleport.failed");
                        if (state.onCancel != null) {
                          state.onCancel.accept(CancelReason.FAILED);
                        }
                      });
              return null;
            });
  }

  public void teleportNow(Player player, Location destination, Runnable onSuccess) {
    if (destination == null || destination.getWorld() == null) {
      plugin.messages().send(player, "teleport.invalid-world");
      return;
    }
    if (!isSafe(destination)) {
      plugin.messages().send(player, "teleport.unsafe");
      return;
    }
    player
        .teleportAsync(destination)
        .thenAccept(
            success ->
                plugin
                    .scheduler()
                    .sync(
                        () -> {
                          if (success) {
                            plugin.feedback().sound(player, SoundProfile.Event.TELEPORT);
                            arrivalParticles(player);
                            if (onSuccess != null) {
                              onSuccess.run();
                            }
                          } else {
                            plugin.messages().send(player, "teleport.failed");
                          }
                        }));
  }

  public void cancel(UUID uuid, CancelReason reason, boolean notify) {
    Pending state = pending.remove(uuid);
    if (state == null || state.resolved) {
      return;
    }
    state.resolved = true;
    if (state.task != null) {
      state.task.cancel();
    }
    if (notify && state.player.isOnline()) {
      plugin.messages().send(state.player, reason.messageKey());
    }
    if (state.onCancel != null) {
      state.onCancel.accept(reason);
    }
  }

  public void cancelAll() {
    for (UUID uuid : java.util.List.copyOf(pending.keySet())) {
      cancel(uuid, CancelReason.SHUTDOWN, false);
    }
  }

  @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void onMove(PlayerMoveEvent event) {
    Pending state = pending.get(event.getPlayer().getUniqueId());
    if (state == null || event.getTo() == null) {
      return;
    }
    Location origin = state.origin;
    Location to = event.getTo();
    if (origin.getWorld() != to.getWorld() || origin.distanceSquared(to) > 1.0D) {
      cancel(event.getPlayer().getUniqueId(), CancelReason.MOVED, true);
    }
  }

  @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void onDamage(EntityDamageEvent event) {
    if (event.getEntity() instanceof Player player && pending.containsKey(player.getUniqueId())) {
      cancel(player.getUniqueId(), CancelReason.DAMAGED, true);
    }
  }

  @EventHandler
  public void onQuit(PlayerQuitEvent event) {
    cancel(event.getPlayer().getUniqueId(), CancelReason.QUIT, false);
  }

  public boolean isSafe(Location location) {
    if (location == null || location.getWorld() == null) {
      return false;
    }
    World world = location.getWorld();
    if (!world.getWorldBorder().isInside(location)) {
      return false;
    }
    if (!world.isChunkLoaded(location.getBlockX() >> 4, location.getBlockZ() >> 4)) {
      return false;
    }
    if (location.getY() < world.getMinHeight() + 1 || location.getY() >= world.getMaxHeight() - 1) {
      return false;
    }
    Block feet = location.getBlock();
    Block head = feet.getRelative(0, 1, 0);
    Block ground = feet.getRelative(0, -1, 0);
    if (feet.isLiquid()
        || head.isLiquid()
        || !feet.isPassable()
        || !head.isPassable()
        || dangerous(feet.getType())
        || dangerous(head.getType())) {
      return false;
    }
    return ground.getType().isSolid() && !dangerous(ground.getType());
  }

  private boolean dangerous(Material material) {
    return switch (material) {
      case LAVA,
          FIRE,
          SOUL_FIRE,
          CAMPFIRE,
          SOUL_CAMPFIRE,
          MAGMA_BLOCK,
          CACTUS,
          SWEET_BERRY_BUSH,
          POWDER_SNOW,
          WITHER_ROSE,
          NETHER_PORTAL,
          END_PORTAL ->
          true;
      default -> false;
    };
  }
}
