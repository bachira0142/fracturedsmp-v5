package com.fracturedsmp.core.ui;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.util.Text;
import io.papermc.paper.event.player.AsyncChatEvent;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scheduler.BukkitTask;

/** One-shot chat input prompts, used by auction search and similar text fields. */
public final class ChatInputService implements Listener {
  private record Prompt(
      long id, String key, Object[] placeholders, Consumer<String> callback, int maxLength) {}

  private final FracturedSMPPlugin plugin;
  private final Map<UUID, Prompt> prompts = new ConcurrentHashMap<>();
  private final Map<UUID, BukkitTask> timeouts = new ConcurrentHashMap<>();
  private final AtomicLong sequence = new AtomicLong();

  public ChatInputService(FracturedSMPPlugin plugin) {
    this.plugin = plugin;
    plugin.getServer().getPluginManager().registerEvents(this, plugin);
  }

  public void prompt(
      Player player, String key, int maxLength, Consumer<String> callback, Object... placeholders) {
    cancel(player);
    long id = sequence.incrementAndGet();
    prompts.put(
        player.getUniqueId(), new Prompt(id, key, placeholders, callback, Math.max(1, maxLength)));
    BukkitTask timeout =
        plugin
            .scheduler()
            .syncLater(
                () -> {
                  Prompt current = prompts.get(player.getUniqueId());
                  if (current != null && current.id() == id) {
                    prompts.remove(player.getUniqueId());
                    timeouts.remove(player.getUniqueId());
                    plugin.messages().send(player, "input.timeout");
                  }
                },
                30L * 20L);
    if (timeout != null) {
      timeouts.put(player.getUniqueId(), timeout);
    }
    plugin.messages().send(player, key, placeholders);
    plugin.messages().send(player, "input.cancel-hint");
  }

  public void cancel(Player player) {
    prompts.remove(player.getUniqueId());
    BukkitTask timeout = timeouts.remove(player.getUniqueId());
    if (timeout != null) {
      timeout.cancel();
    }
  }

  public boolean awaiting(Player player) {
    return prompts.containsKey(player.getUniqueId());
  }

  @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
  public void onChat(AsyncChatEvent event) {
    Player player = event.getPlayer();
    Prompt prompt = prompts.remove(player.getUniqueId());
    if (prompt == null) {
      return;
    }
    event.setCancelled(true);
    BukkitTask timeout = timeouts.remove(player.getUniqueId());
    if (timeout != null) {
      timeout.cancel();
    }
    String raw = Text.plain(event.message());
    if (raw.equalsIgnoreCase("cancel")) {
      plugin.scheduler().sync(() -> plugin.messages().send(player, "input.cancelled"));
      return;
    }
    String sanitized = Text.sanitizePlain(raw, prompt.maxLength());
    if (sanitized.isEmpty()) {
      plugin.scheduler().sync(() -> plugin.messages().send(player, "input.empty"));
      return;
    }
    plugin.scheduler().sync(() -> prompt.callback().accept(sanitized));
  }

  @EventHandler
  public void onQuit(PlayerQuitEvent event) {
    cancel(event.getPlayer());
  }
}
