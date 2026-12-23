package com.fracturedsmp.core.bossbar;

import com.fracturedsmp.core.config.SoundProfile;
import com.fracturedsmp.core.ui.GuiTheme;
import net.kyori.adventure.bossbar.BossBar;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitRunnable;

public final class BossBarAnnouncer {
    private final Plugin plugin;
    private final SoundProfile sounds;

    public BossBarAnnouncer(Plugin plugin, SoundProfile sounds) {
        this.plugin = plugin;
        this.sounds = sounds;
    }

    public void broadcastTimed(String miniMessageTitle, BossBar.Color color, int durationSeconds) {
        int ticksTotal = Math.max(20, durationSeconds * 20);
        BossBar bar = BossBar.bossBar(GuiTheme.mm(miniMessageTitle), 1.0f, color, BossBar.Overlay.PROGRESS);
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.showBossBar(bar);
            sounds.play(p, SoundProfile.Cue.BROADCAST);
        }

        new BukkitRunnable() {
            int remaining = ticksTotal;
            @Override
            public void run() {
                remaining -= 5;
                if (remaining <= 0) {
                    for (Player p : Bukkit.getOnlinePlayers()) p.hideBossBar(bar);
                    cancel();
                    return;
                }
                bar.progress(Math.clamp((float) remaining / ticksTotal, 0f, 1f));
            }
        }.runTaskTimer(plugin, 5L, 5L);
    }
}
