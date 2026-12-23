package com.fracturedsmp.core.ui;

import com.fracturedsmp.core.config.SoundProfile;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.MenuType;
import org.bukkit.inventory.view.AnvilView;
import org.bukkit.plugin.Plugin;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Native Paper 1.21.11 Anvil Input GUI (works seamlessly on Java & Bedrock/Geyser)
 * with transparent automatic fallback to ChatInputService if disabled or unavailable.
 */
public final class AnvilInputService implements Listener {
    private static final class Session {
        final AnvilView view;
        final String placeholder;
        final Consumer<String> onSubmit;
        final Runnable onCancel;
        String latestText;
        boolean completed = false;

        Session(AnvilView view, String placeholder, Consumer<String> onSubmit, Runnable onCancel) {
            this.view = view;
            this.placeholder = placeholder;
            this.onSubmit = onSubmit;
            this.onCancel = onCancel;
            this.latestText = placeholder;
        }
    }

    private final Plugin plugin;
    private final ChatInputService chatFallback;
    private final SoundProfile sounds;
    private final Map<UUID, Session> sessions = new ConcurrentHashMap<>();

    public AnvilInputService(Plugin plugin, ChatInputService chatFallback, SoundProfile sounds) {
        this.plugin = plugin;
        this.chatFallback = chatFallback;
        this.sounds = sounds;
    }

    public void prompt(Player player, String title, String initialText, Consumer<String> onSubmit, Runnable onCancel) {
        if (!plugin.getConfig().getBoolean("input-ui.use-anvil-gui", true)) {
            chatFallback.prompt(player, title, onSubmit, onCancel);
            return;
        }
        String safeTitle = title.length() > 32 ? title.substring(0, 32) : title;
        String hint = (initialText == null || initialText.isBlank()) ? "Type here..." : initialText;
        try {
            AnvilView view = MenuType.ANVIL.create(player, GuiTheme.mm(GuiTheme.PRIMARY + "<bold>" + safeTitle + "</bold>"));
            ItemStack paper = new ItemStack(Material.PAPER);
            paper.editMeta(meta -> {
                meta.displayName(GuiTheme.mm("<white>" + hint));
                meta.lore(List.of(
                        GuiTheme.mm(GuiTheme.MUTED + "Type your value in the rename box above,"),
                        GuiTheme.mm(GuiTheme.SUCCESS + "then click the output slot on the right!")
                ));
            });
            view.setItem(0, paper);
            view.setRepairCost(0);

            Session s = new Session(view, hint, onSubmit, onCancel);
            sessions.put(player.getUniqueId(), s);
            player.openInventory(view);
            sounds.play(player, SoundProfile.Cue.OPEN);
        } catch (Throwable ignored) {
            sessions.remove(player.getUniqueId());
            chatFallback.prompt(player, title, onSubmit, onCancel);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPrepareAnvil(PrepareAnvilEvent event) {
        if (event.getViewers().isEmpty() || !(event.getViewers().getFirst() instanceof Player p)) return;
        Session s = sessions.get(p.getUniqueId());
        if (s == null || event.getView() != s.view) return;

        String typed = event.getView().getRenameText();
        s.latestText = typed == null ? "" : typed.trim();
        event.getView().setRepairCost(0);

        ItemStack result = new ItemStack(Material.LIME_STAINED_GLASS_PANE);
        String preview = s.latestText.isEmpty() ? "(Empty)" : s.latestText;
        result.editMeta(meta -> {
            meta.displayName(GuiTheme.mm(GuiTheme.SUCCESS + "<bold>✔ Confirm: </bold><white>" + preview));
            meta.lore(List.of(GuiTheme.mm(GuiTheme.ACCENT + "▸ Click to submit!")));
        });
        event.setResult(result);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player p)) return;
        Session s = sessions.get(p.getUniqueId());
        if (s == null) return;
        InventoryView open = event.getView();
        if (open != s.view) return;

        event.setCancelled(true);
        if (event.getRawSlot() != 2) return;

        String raw = s.view.getRenameText();
        String finalVal = (raw != null && !raw.isBlank()) ? raw.trim() : (s.latestText == null ? "" : s.latestText.trim());
        if (finalVal.isEmpty() || finalVal.equalsIgnoreCase("Type here...")) {
            sounds.play(p, SoundProfile.Cue.ERROR);
            p.sendActionBar(GuiTheme.mm(GuiTheme.DANGER + "Please type a value in the Anvil box first!"));
            return;
        }

        s.completed = true;
        sessions.remove(p.getUniqueId());
        s.view.setItem(0, null);
        s.view.setItem(2, null);
        sounds.play(p, SoundProfile.Cue.CLICK);
        Bukkit.getScheduler().runTask(plugin, () -> {
            p.closeInventory();
            s.onSubmit.accept(finalVal);
        });
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (!(event.getPlayer() instanceof Player p)) return;
        Session s = sessions.remove(p.getUniqueId());
        if (s == null) return;
        s.view.setItem(0, null);
        s.view.setItem(2, null);
        if (!s.completed && s.onCancel != null) {
            Bukkit.getScheduler().runTask(plugin, s.onCancel);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        sessions.remove(event.getPlayer().getUniqueId());
    }
}
