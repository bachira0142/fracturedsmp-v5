package com.fracturedsmp.core.ui;

import com.fracturedsmp.core.config.SoundProfile;
import com.fracturedsmp.core.perf.PerformanceGuardrail;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

public final class MenuManager implements Listener {
    private final Plugin plugin;
    private final PerformanceGuardrail guardrail;
    private final ChatInputService chatInput;
    private AnvilInputService anvilInput;
    private final SoundProfile sounds;
    private final Map<UUID, Deque<ReactiveMenu>> history = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastRefreshTick = new ConcurrentHashMap<>();
    private final Map<UUID, Boolean> transitioning = new ConcurrentHashMap<>();
    private BukkitTask tickerTask;
    private long tickCounter = 0L;

    public MenuManager(Plugin plugin, PerformanceGuardrail guardrail, ChatInputService chatInput, SoundProfile sounds) {
        this.plugin = plugin;
        this.guardrail = guardrail;
        this.chatInput = chatInput;
        this.sounds = sounds;
    }

    public void start() {
        Bukkit.getPluginManager().registerEvents(this, plugin);
        this.tickerTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickLiveMenus, 5L, 5L);
    }

    public void shutdown() {
        if (tickerTask != null) { tickerTask.cancel(); tickerTask = null; }
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.getOpenInventory().getTopInventory().getHolder() instanceof ReactiveMenu) {
                player.closeInventory();
            }
        }
        history.clear();
        lastRefreshTick.clear();
        transitioning.clear();
    }

    public void setAnvilInput(AnvilInputService anvilInput) { this.anvilInput = anvilInput; }
    public SoundProfile sounds() { return sounds; }
    public boolean allowAnimations() { return guardrail.allowAnimations(); }

    public void openRoot(Player player, ReactiveMenu menu) {
        Deque<ReactiveMenu> stack = history.computeIfAbsent(player.getUniqueId(), id -> new ArrayDeque<>());
        stack.clear();
        stack.push(menu);
        sounds.play(player, SoundProfile.Cue.OPEN);
        scheduleDisplay(player, menu);
    }

    public void push(Player player, ReactiveMenu menu) {
        Deque<ReactiveMenu> stack = history.computeIfAbsent(player.getUniqueId(), id -> new ArrayDeque<>());
        if (stack.size() >= 12) stack.removeLast();
        stack.push(menu);
        scheduleDisplay(player, menu);
    }

    public void reopenCurrent(Player player) {
        Deque<ReactiveMenu> stack = history.get(player.getUniqueId());
        if (stack != null && !stack.isEmpty()) scheduleDisplay(player, stack.peek());
    }

    public void back(Player player) {
        Deque<ReactiveMenu> stack = history.get(player.getUniqueId());
        if (stack == null || stack.size() <= 1) {
            Bukkit.getScheduler().runTask(plugin, () -> player.closeInventory());
            return;
        }
        stack.pop();
        ReactiveMenu previous = stack.peek();
        if (previous != null) scheduleDisplay(player, previous);
        else Bukkit.getScheduler().runTask(plugin, () -> player.closeInventory());
    }

    public boolean hasPrevious(Player player) {
        Deque<ReactiveMenu> stack = history.get(player.getUniqueId());
        return stack != null && stack.size() > 1;
    }

    public void preserveStackForInput(Player player, String prompt, Consumer<String> onInput) {
        UUID id = player.getUniqueId();
        transitioning.put(id, true);
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!player.isOnline()) {
                transitioning.remove(id);
                return;
            }
            chatInput.prompt(player, prompt, text -> {
                transitioning.remove(id);
                onInput.accept(text);
            }, () -> {
                transitioning.remove(id);
                reopenCurrent(player);
            });
        });
    }

    // Always schedule openInventory on the next tick so InventoryClickEvent never corrupts cursor/close state!
    private void scheduleDisplay(Player player, ReactiveMenu menu) {
        UUID id = player.getUniqueId();
        transitioning.put(id, true);
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!player.isOnline()) {
                transitioning.remove(id);
                return;
            }
            try {
                menu.renderBuffered(player);
                player.openInventory(menu.getInventory());
                lastRefreshTick.put(id, tickCounter);
            } finally {
                transitioning.remove(id);
            }
        });
    }

    private void tickLiveMenus() {
        tickCounter += 5L;
        int throttleMultiplier = switch (guardrail.getState()) {
            case NORMAL -> 1;
            case ELEVATED -> 2;
            case CRITICAL -> 3;
        };

        for (Player player : Bukkit.getOnlinePlayers()) {
            if (!(player.getOpenInventory().getTopInventory().getHolder() instanceof ReactiveMenu menu)) continue;
            if (!menu.isLiveTicking()) continue;

            UUID id = player.getUniqueId();
            long effectiveInterval = (long) menu.refreshIntervalTicks() * throttleMultiplier;
            long last = lastRefreshTick.getOrDefault(id, 0L);

            if (tickCounter - last >= effectiveInterval) {
                menu.refresh(player);
                lastRefreshTick.put(id, tickCounter);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof ReactiveMenu menu)) return;
        if (menu.allowPlayerSlotInteraction(event)) {
            if (event.getWhoClicked() instanceof Player p) {
                Bukkit.getScheduler().runTask(plugin, () -> menu.refresh(p));
            }
            return;
        }
        event.setCancelled(true);
        if (event.getWhoClicked() instanceof Player) menu.handleClick(event);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof ReactiveMenu menu) {
            if (!(menu instanceof SellBoxMenu)) {
                event.setCancelled(true);
            } else if (event.getWhoClicked() instanceof Player p) {
                for (int slot : event.getRawSlots()) {
                    if (slot >= 45 && slot < 54) {
                        event.setCancelled(true);
                        return;
                    }
                }
                Bukkit.getScheduler().runTask(plugin, () -> menu.refresh(p));
            }
        }
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (!(event.getPlayer() instanceof Player player)) return;
        UUID id = player.getUniqueId();
        if (event.getInventory().getHolder() instanceof ReactiveMenu menu) menu.onClose(player);
        if (!Boolean.TRUE.equals(transitioning.get(id))) {
            history.remove(id);
            lastRefreshTick.remove(id);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerDamaged(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player p)) return;
        if (p.getOpenInventory().getTopInventory().getHolder() instanceof ReactiveMenu) {
            Bukkit.getScheduler().runTask(plugin, () -> p.closeInventory());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerTeleport(PlayerTeleportEvent event) {
        Player p = event.getPlayer();
        if (p.getOpenInventory().getTopInventory().getHolder() instanceof ReactiveMenu) {
            Bukkit.getScheduler().runTask(plugin, () -> p.closeInventory());
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        history.remove(id);
        lastRefreshTick.remove(id);
        transitioning.remove(id);
    }
}
