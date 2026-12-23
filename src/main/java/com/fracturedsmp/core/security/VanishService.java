package com.fracturedsmp.core.security;

import com.fracturedsmp.core.ui.GuiTheme;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.EntityTargetLivingEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class VanishService implements Listener {
    private final Plugin plugin;
    private final Set<UUID> vanished = ConcurrentHashMap.newKeySet();
    private BukkitTask indicatorTask;

    public VanishService(Plugin plugin) {
        this.plugin = plugin;
    }

    public void start() {
        indicatorTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            for (UUID id : vanished) {
                Player p = Bukkit.getPlayer(id);
                if (p != null && p.isOnline()) {
                    p.sendActionBar(GuiTheme.mm(GuiTheme.GOLD + "👻 VANISHED " + GuiTheme.DARK + "· " + GuiTheme.MUTED + "Hidden from players & mobs"));
                }
            }
        }, 40L, 40L);
    }

    public void shutdown() {
        if (indicatorTask != null) { indicatorTask.cancel(); indicatorTask = null; }
        for (UUID id : vanished) {
            Player staff = Bukkit.getPlayer(id);
            if (staff != null) {
                for (Player other : Bukkit.getOnlinePlayers()) {
                    other.showPlayer(plugin, staff);
                }
            }
        }
        vanished.clear();
    }

    public boolean isVanished(UUID uuid) {
        return vanished.contains(uuid);
    }

    public int countVisibleOnline(Player viewer) {
        boolean canSeeVanished = viewer != null && viewer.hasPermission("fractured.staff.vanish");
        int count = 0;
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (canSeeVanished || !vanished.contains(p.getUniqueId())) count++;
        }
        return count;
    }

    public boolean canSee(Player viewer, Player target) {
        if (target == null) return false;
        if (!vanished.contains(target.getUniqueId())) return true;
        return viewer == null || viewer.equals(target) || viewer.hasPermission("fractured.staff.vanish");
    }

    public boolean setVanished(Player staff, boolean enable) {
        UUID id = staff.getUniqueId();
        if (enable) {
            vanished.add(id);
            staff.setSleepingIgnored(true);
            staff.addPotionEffect(new PotionEffect(PotionEffectType.NIGHT_VISION, PotionEffect.INFINITE_DURATION, 0, false, false, false));
            for (Player other : Bukkit.getOnlinePlayers()) {
                if (!other.equals(staff) && !other.hasPermission("fractured.staff.vanish")) {
                    other.hidePlayer(plugin, staff);
                }
            }
            staff.sendActionBar(GuiTheme.mm(GuiTheme.GOLD + "👻 VANISHED " + GuiTheme.DARK + "· " + GuiTheme.MUTED + "Hidden from players & mobs"));
            return true;
        } else {
            vanished.remove(id);
            staff.setSleepingIgnored(false);
            staff.removePotionEffect(PotionEffectType.NIGHT_VISION);
            for (Player other : Bukkit.getOnlinePlayers()) {
                other.showPlayer(plugin, staff);
            }
            staff.sendActionBar(GuiTheme.mm(GuiTheme.SUCCESS + "Visible again."));
            return false;
        }
    }

    public boolean toggle(Player staff) {
        return setVanished(staff, !isVanished(staff.getUniqueId()));
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onJoin(PlayerJoinEvent event) {
        Player joining = event.getPlayer();
        if (vanished.contains(joining.getUniqueId())) {
            event.joinMessage(null);
            setVanished(joining, true);
        }
        if (!joining.hasPermission("fractured.staff.vanish")) {
            for (UUID v : vanished) {
                Player staff = Bukkit.getPlayer(v);
                if (staff != null && staff.isOnline()) {
                    joining.hidePlayer(plugin, staff);
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onQuit(PlayerQuitEvent event) {
        if (vanished.contains(event.getPlayer().getUniqueId())) {
            event.quitMessage(null);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onMobTarget(EntityTargetLivingEntityEvent event) {
        if (event.getTarget() instanceof Player p && vanished.contains(p.getUniqueId())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent event) {
        if (event.getEntity() instanceof Player p && vanished.contains(p.getUniqueId())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onPressurePlate(PlayerInteractEvent event) {
        if (event.getAction() == Action.PHYSICAL && vanished.contains(event.getPlayer().getUniqueId())) {
            event.setCancelled(true);
        }
    }
}
