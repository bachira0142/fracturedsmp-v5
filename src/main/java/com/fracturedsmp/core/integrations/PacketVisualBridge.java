package com.fracturedsmp.core.integrations;

import com.fracturedsmp.core.compat.OptionalPluginBridge;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

/**
 * Unified visual highlight bridge supporting PacketEvents, ProtocolLib,
 * and zero-entity-bloat Paper 1.21.11 fallback effects for bounty targets
 * and Fracture Rift chests.
 */
public final class PacketVisualBridge {
    private final Plugin plugin;
    private final OptionalPluginBridge bridge;

    public PacketVisualBridge(Plugin plugin, OptionalPluginBridge bridge) {
        this.plugin = plugin;
        this.bridge = bridge;
    }

    public String activeBackend() {
        if (bridge.isHooked("PacketEvents")) return "PacketEvents";
        if (bridge.isHooked("ProtocolLib")) return "ProtocolLib";
        return "Paper-Native";
    }

    /** Temporarily highlights a high-value bounty target with a glowing outline. */
    public void highlightBountyTarget(Player target, int seconds) {
        if (target == null || !target.isOnline()) return;
        int ticks = Math.clamp(seconds, 5, 120) * 20;
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (target.isOnline()) {
                target.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, ticks, 0, true, false, false));
            }
        });
    }

    /** Sends a lightweight client-side beacon beam particle pulse for Fracture Rift chests without spawning entities. */
    public void pulseRiftBeacon(Location loc) {
        if (loc == null || loc.getWorld() == null) return;
        for (double y = 1.0; y <= 28.0; y += 2.0) {
            loc.getWorld().spawnParticle(Particle.END_ROD, loc.clone().add(0.5, y, 0.5), 1, 0.05, 0.05, 0.05, 0.01);
        }
    }
}
