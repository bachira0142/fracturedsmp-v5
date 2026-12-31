package com.fracturedsmp.core.event;

import com.fracturedsmp.FracturedSMPPlugin;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/** Small typed internal event bus. Events are always delivered on the server thread. */
public final class EventBus {
  private final FracturedSMPPlugin plugin;
  private final Map<Class<?>, List<Consumer<?>>> listeners = new ConcurrentHashMap<>();

  public EventBus(FracturedSMPPlugin plugin) {
    this.plugin = plugin;
  }

  public <T> void subscribe(Class<T> type, Consumer<T> listener) {
    listeners.computeIfAbsent(type, ignored -> new CopyOnWriteArrayList<>()).add(listener);
  }

  public <T> void unsubscribe(Class<T> type, Consumer<T> listener) {
    List<Consumer<?>> registered = listeners.get(type);
    if (registered != null) {
      registered.remove(listener);
    }
  }

  @SuppressWarnings("unchecked")
  public <T> void publish(T event) {
    if (!plugin.isEnabled()) {
      return;
    }
    Runnable dispatch =
        () -> {
          for (Consumer<?> consumer : listeners.getOrDefault(event.getClass(), List.of())) {
            try {
              ((Consumer<T>) consumer).accept(event);
            } catch (RuntimeException exception) {
              plugin
                  .getLogger()
                  .warning("Event listener failed for " + event.getClass().getSimpleName());
            }
          }
        };
    if (org.bukkit.Bukkit.isPrimaryThread()) {
      dispatch.run();
    } else {
      plugin.scheduler().sync(dispatch);
    }
  }
}
