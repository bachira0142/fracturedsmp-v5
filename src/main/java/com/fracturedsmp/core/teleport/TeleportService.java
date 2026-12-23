package com.fracturedsmp.core.teleport;

import com.fracturedsmp.core.combat.CombatTagService;
import com.fracturedsmp.core.config.SoundProfile;
import com.fracturedsmp.core.ui.GuiTheme;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class TeleportService implements Listener {
    private final Plugin plugin;
    private final SoundProfile sounds;
    private final CombatTagService combat;
    private final Map<UUID, BukkitTask> pending = new ConcurrentHashMap<>();

    public TeleportService(Plugin plugin, SoundProfile sounds, CombatTagService combat) {
        this.plugin = plugin;
        this.sounds = sounds;
        this.combat = combat;
    }

    public boolean teleport(Player player, Location destination, String label) {
        if (plugin.getConfig().getBoolean("combat.block-teleports-in-combat", true) && combat.isInCombat(player.getUniqueId())) {
            player.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Cannot teleport while in PvP combat (" + combat.remainingSeconds(player.getUniqueId()) + "s left)!"));
            sounds.play(player, SoundProfile.Cue.ERROR);
            return false;
        }
        cancel(player.getUniqueId(), null);
        int warmupSec = player.hasPermission("fractured.staff.menu") ? 0 : plugin.getConfig().getInt("teleport.warmup-seconds", 3);
        if (warmupSec <= 0) {
            executeNow(player, destination, label);
            return true;
        }

        int totalTicks = warmupSec * 20;
        BukkitTask task = new BukkitRunnable() {
            int left = totalTicks;
            @Override
            public void run() {
                if (!player.isOnline()) {
                    pending.remove(player.getUniqueId());
                    cancel();
                    return;
                }
                if (left <= 0) {
                    pending.remove(player.getUniqueId());
                    executeNow(player, destination, label);
                    cancel();
                    return;
                }
                double secs = left / 20.0;
                player.sendActionBar(GuiTheme.mm(GuiTheme.ACCENT + "Teleporting to <white>" + label + GuiTheme.ACCENT + " in " + GuiTheme.GOLD + String.format("%.1fs", secs)));
                left -= 5;
            }
        }.runTaskTimer(plugin, 0L, 5L);

        pending.put(player.getUniqueId(), task);
        return true;
    }

    private void executeNow(Player player, Location destination, String label) {
        player.teleport(destination);
        player.getWorld().spawnParticle(Particle.PORTAL, destination.clone().add(0, 1, 0), 20, 0.4, 0.6, 0.4, 0.1);
        sounds.play(player, SoundProfile.Cue.TELEPORT);
        player.sendActionBar(GuiTheme.mm(GuiTheme.SUCCESS + "Arrived at <white>" + label));
    }

    public void cancel(UUID uuid, Player notify) {
        BukkitTask old = pending.remove(uuid);
        if (old != null) {
            old.cancel();
            if (notify != null) {
                notify.sendActionBar(GuiTheme.mm(GuiTheme.DANGER + "Teleport cancelled!"));
                sounds.play(notify, SoundProfile.Cue.ERROR);
            }
        }
    }

    @EventHandler
    public void onMove(PlayerMoveEvent e) {
        if (!plugin.getConfig().getBoolean("teleport.cancel-on-move", true)) return;
        if (!pending.containsKey(e.getPlayer().getUniqueId())) return;
        if (e.getFrom().getBlockX() != e.getTo().getBlockX()
                || e.getFrom().getBlockY() != e.getTo().getBlockY()
                || e.getFrom().getBlockZ() != e.getTo().getBlockZ()) {
            cancel(e.getPlayer().getUniqueId(), e.getPlayer());
        }
    }

    @EventHandler
    public void onDamage(EntityDamageEvent e) {
        if (!plugin.getConfig().getBoolean("teleport.cancel-on-damage", true)) return;
        if (e.getEntity() instanceof Player p && pending.containsKey(p.getUniqueId())) {
            cancel(p.getUniqueId(), p);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        cancel(e.getPlayer().getUniqueId(), null);
    }
}
