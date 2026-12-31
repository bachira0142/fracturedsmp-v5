package com.fracturedsmp.core.moderation;

import com.fracturedsmp.FracturedSMPPlugin;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

/**
 * Reads active chat mutes from LightBans 2.4.1, the server's only mute system.
 *
 * <p>LightBans has no public API for other plugins. Its {@code PunishmentService} is stored in the
 * private field {@code punishments} on its main plugin class, so this class reads that field and
 * calls the public {@code active(uuid, ip)} method with reflection. The same query is used by
 * LightBans in its own chat listener.
 */
public final class LightBansMutes {
  /** Result of a LightBans mute lookup. */
  public record MuteState(boolean muted, boolean permanent, long minutesLeft) {
    public static final MuteState NONE = new MuteState(false, false, 0L);
  }

  private static final String PLUGIN_NAME = "LightBans";
  private static final String SERVICE_FIELD = "punishments";
  private static final long QUERY_TIMEOUT_SECONDS = 3L;
  private static final long MILLIS_PER_MINUTE = 60_000L;

  private final FracturedSMPPlugin plugin;
  private Object punishmentService;
  private String lastWarning;

  public LightBansMutes(FracturedSMPPlugin plugin) {
    this.plugin = plugin;
  }

  /** True when the LightBans plugin is installed and enabled. */
  public boolean available() {
    return punishmentService() != null;
  }

  /** Returns the active mute for the player, or {@link MuteState#NONE} when not muted. */
  public MuteState activeMute(Player player) {
    if (player == null) {
      return MuteState.NONE;
    }
    Object service = punishmentService();
    if (service == null) {
      return MuteState.NONE;
    }
    try {
      Method active = service.getClass().getMethod("active", UUID.class, String.class);
      Object pending = active.invoke(service, player.getUniqueId(), ipOf(player));
      if (!(pending instanceof CompletableFuture<?> future)) {
        return MuteState.NONE;
      }
      Object result = future.get(QUERY_TIMEOUT_SECONDS, TimeUnit.SECONDS);
      if (!(result instanceof List<?> punishments)) {
        return MuteState.NONE;
      }
      long now = System.currentTimeMillis();
      for (Object punishment : punishments) {
        MuteState state = stateOf(punishment, now);
        if (state.muted()) {
          return state;
        }
      }
    } catch (InterruptedException exception) {
      Thread.currentThread().interrupt();
      warnOnce("LightBans mute check was interrupted.");
    } catch (Exception exception) {
      warnOnce("Could not read LightBans mutes: " + exception.getMessage());
    }
    return MuteState.NONE;
  }

  /**
   * Turns one LightBans punishment into a mute state. A chat-blocking punishment is MUTE or
   * IP_MUTE; both report {@code blocksChat() == true}.
   */
  static MuteState stateOf(Object punishment, long nowMillis) throws ReflectiveOperationException {
    Object type = punishment.getClass().getMethod("type").invoke(punishment);
    Object blocksChat = type.getClass().getMethod("blocksChat").invoke(type);
    if (!Boolean.TRUE.equals(blocksChat)) {
      return MuteState.NONE;
    }
    Object permanent = punishment.getClass().getMethod("permanent").invoke(punishment);
    if (Boolean.TRUE.equals(permanent)) {
      return new MuteState(true, true, 0L);
    }
    Object expiresAt = punishment.getClass().getMethod("expiresAt").invoke(punishment);
    if (!(expiresAt instanceof Instant instant)) {
      return new MuteState(true, true, 0L);
    }
    long millisLeft = Duration.between(Instant.ofEpochMilli(nowMillis), instant).toMillis();
    if (millisLeft <= 0L) {
      return MuteState.NONE;
    }
    long minutes = Math.max(1L, (millisLeft + MILLIS_PER_MINUTE - 1L) / MILLIS_PER_MINUTE);
    return new MuteState(true, false, minutes);
  }

  private static String ipOf(Player player) {
    if (player.getAddress() == null || player.getAddress().getAddress() == null) {
      return null;
    }
    return player.getAddress().getAddress().getHostAddress();
  }

  private synchronized Object punishmentService() {
    if (punishmentService != null) {
      return punishmentService;
    }
    Plugin lightBans;
    try {
      lightBans = Bukkit.getPluginManager().getPlugin(PLUGIN_NAME);
    } catch (RuntimeException exception) {
      return null;
    }
    if (lightBans == null || !lightBans.isEnabled()) {
      return null;
    }
    try {
      Field field = lightBans.getClass().getDeclaredField(SERVICE_FIELD);
      field.setAccessible(true);
      Object service = field.get(lightBans);
      if (service != null) {
        punishmentService = service;
      }
    } catch (ReflectiveOperationException | RuntimeException exception) {
      warnOnce("Could not hook LightBans: " + exception.getMessage());
    }
    return punishmentService;
  }

  private void warnOnce(String message) {
    if (message == null || message.equals(lastWarning)) {
      return;
    }
    lastWarning = message;
    if (plugin != null && plugin.getLogger() != null) {
      plugin.getLogger().warning(message);
    }
  }
}
