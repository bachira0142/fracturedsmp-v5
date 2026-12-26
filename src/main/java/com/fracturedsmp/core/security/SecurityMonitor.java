package com.fracturedsmp.core.security;

import com.fracturedsmp.core.integrations.DiscordBridge;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.economy.MoneyUtil;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Velocity-based anti-dupe & item-stack anomaly detector ported from FracturedSMP v3.
 * Works alongside v5's ExploitGuardService to flag rapid balance gain spikes and impossible stacks.
 */
public final class SecurityMonitor implements Listener {
    private record Gain(long atMillis, long amountCents) {}

    private final Plugin plugin;
    private final AuditService audit;
    private final DiscordBridge discord;

    private final Map<UUID, Deque<Gain>> recentGains = new ConcurrentHashMap<>();
    private final Map<UUID, Long> itemAlertCooldown = new ConcurrentHashMap<>();
    private final Map<UUID, Long> spikeCooldown = new ConcurrentHashMap<>();
    private final AtomicLong flaggedStacks = new AtomicLong(0L);
    private final AtomicLong flaggedSpikes = new AtomicLong(0L);

    public SecurityMonitor(Plugin plugin, AuditService audit, DiscordBridge discord) {
        this.plugin = plugin;
        this.audit = audit;
        this.discord = discord;
    }

    public long getFlaggedStacks() { return flaggedStacks.get(); }
    public long getFlaggedSpikes() { return flaggedSpikes.get(); }

    /** Called on economy credits to detect rapid dupe-style velocity bursts. */
    public boolean recordCredit(UUID beneficiary, String playerName, long amountCents, String reason) {
        if (beneficiary == null || amountCents <= 0L) return false;
        long threshold = Math.max(100_00L, MoneyUtil.parseCents(
                plugin != null ? plugin.getConfig().getString("economy.security-spike-threshold", "250000.00") : "250000.00"));
        long windowMs = (plugin != null ? Math.max(10L, plugin.getConfig().getLong("security.dupe-detection.spike-window-seconds", 60L)) : 60L) * 1000L;
        int spikeCount = plugin != null ? Math.max(2, plugin.getConfig().getInt("security.dupe-detection.spike-count", 6)) : 6;
        return recordCreditAt(beneficiary, playerName, amountCents, reason, System.currentTimeMillis(), threshold, windowMs, spikeCount);
    }

    public boolean recordCreditAt(UUID beneficiary, String playerName, long amountCents, String reason, long now, long threshold, long windowMs, int spikeCount) {
        long minGain = Math.max(1L, threshold / 10L);
        if (amountCents < minGain) return false;

        Deque<Gain> gains = recentGains.computeIfAbsent(beneficiary, k -> new ArrayDeque<>());
        int suspicious = 0;
        long totalWindowCents = 0L;
        synchronized (gains) {
            gains.addLast(new Gain(now, amountCents));
            while (!gains.isEmpty() && gains.peekFirst().atMillis() < now - windowMs) {
                gains.pollFirst();
            }
            for (Gain g : gains) {
                if (g.amountCents() >= minGain) {
                    suspicious++;
                    totalWindowCents += g.amountCents();
                }
            }
        }

        Long lastAlert = spikeCooldown.get(beneficiary);
        if (suspicious >= spikeCount && (lastAlert == null || now - lastAlert > 120_000L)) {
            spikeCooldown.put(beneficiary, now);
            flaggedSpikes.incrementAndGet();
            String safeName = (playerName == null || playerName.isBlank()) ? beneficiary.toString().substring(0, 8) : playerName;
            String detail = suspicious + " rapid large credits totaling " + MoneyUtil.format("$", totalWindowCents)
                    + " within " + (windowMs / 1000L) + "s (last: " + reason + ")";
            if (audit != null) audit.log(safeName, "VELOCITY_SPIKE", detail);
            if (discord != null) {
                discord.sendEmbed(DiscordBridge.Channel.STAFF, "🚨 Anti-Dupe Velocity Alert", "**" + safeName + "** triggered " + detail, 15158332);
            }
            if (plugin != null) {
                String msg = GuiTheme.DANGER + "<bold>🚨 [ANTI-DUPE]</bold> <white>" + safeName + GuiTheme.MUTED + " — " + detail;
                for (Player staff : Bukkit.getOnlinePlayers()) {
                    if (staff.hasPermission("fractured.staff.alerts") || staff.hasPermission("fractured.staff.menu")) {
                        staff.sendMessage(GuiTheme.mm(msg));
                    }
                }
            }
            return true;
        }
        return false;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onInventoryClick(InventoryClickEvent event) {
        if (event.getWhoClicked() instanceof Player p) {
            inspect(p, event.getCurrentItem());
            inspect(p, event.getCursor());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent event) {
        if (event.getEntity() instanceof Player p) {
            inspect(p, event.getItem().getItemStack());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent event) {
        inspect(event.getPlayer(), event.getItemDrop().getItemStack());
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player p = event.getPlayer();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!p.isOnline()) return;
            for (ItemStack item : p.getInventory().getContents()) {
                inspect(p, item);
            }
        }, 40L);
    }

    private void inspect(Player player, ItemStack item) {
        if (item == null || item.getType().isAir()) return;
        if (player.hasPermission("fractured.exploit.bypass")) return;

        int maxStack = Math.max(1, item.getMaxStackSize());
        String reason = null;
        if (item.getAmount() > maxStack) {
            reason = "oversized stack " + item.getAmount() + " > max " + maxStack;
        } else if (item.getAmount() <= 0) {
            reason = "non-positive stack " + item.getAmount();
        }
        if (reason == null) return;

        long now = System.currentTimeMillis();
        Long last = itemAlertCooldown.get(player.getUniqueId());
        if (last != null && now - last < 30_000L) return;
        itemAlertCooldown.put(player.getUniqueId(), now);
        flaggedStacks.incrementAndGet();

        String detail = item.getType().name() + " (" + reason + ")";
        if (audit != null) audit.log(player.getName(), "STACK_ANOMALY", detail);
        if (discord != null) {
            discord.sendEmbed(DiscordBridge.Channel.STAFF, "⚠ Suspicious Item Stack", "**" + player.getName() + "** held `" + detail + "`", 16753920);
        }
        String msg = GuiTheme.GOLD + "⚠ [SecurityMonitor] <white>" + player.getName() + GuiTheme.MUTED + " flagged for <white>" + detail;
        for (Player staff : Bukkit.getOnlinePlayers()) {
            if (staff.hasPermission("fractured.staff.alerts") || staff.hasPermission("fractured.staff.menu")) {
                staff.sendMessage(GuiTheme.mm(msg));
            }
        }
    }
}
