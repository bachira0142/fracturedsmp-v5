package com.fracturedsmp.core.ui;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

public final class ChatInputService implements Listener {
    private record Prompt(Consumer<String> onInput, Runnable onCancel, long expiresAt) {}

    private final Plugin plugin;
    private final Map<UUID, Prompt> prompts = new ConcurrentHashMap<>();

    public ChatInputService(Plugin plugin) {
        this.plugin = plugin;
    }

    public void prompt(Player player, String instruction, Consumer<String> onInput, Runnable onCancel) {
        player.closeInventory();
        prompts.put(player.getUniqueId(), new Prompt(onInput, onCancel, System.currentTimeMillis() + 30_000L));
        player.sendMessage(GuiTheme.mm(GuiTheme.ACCENT + "▸ " + instruction + " " + GuiTheme.MUTED + "(Type 'cancel' to abort)"));
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncChatEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        Prompt p = prompts.remove(id);
        if (p == null) return;
        event.setCancelled(true);
        if (System.currentTimeMillis() > p.expiresAt()) {
            Bukkit.getScheduler().runTask(plugin, () -> {
                event.getPlayer().sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Input prompt timed out."));
                if (p.onCancel() != null) p.onCancel().run();
            });
            return;
        }
        String text = PlainTextComponentSerializer.plainText().serialize(event.message()).trim();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (text.equalsIgnoreCase("cancel")) {
                event.getPlayer().sendMessage(GuiTheme.mm(GuiTheme.GOLD + "Cancelled."));
                if (p.onCancel() != null) p.onCancel().run();
            } else {
                p.onInput().accept(text);
            }
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        prompts.remove(e.getPlayer().getUniqueId());
    }
}
