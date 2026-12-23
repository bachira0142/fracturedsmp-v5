package com.fracturedsmp.modules.world;

import com.fracturedsmp.core.bossbar.BossBarAnnouncer;
import com.fracturedsmp.core.integrations.DiscordBridge;
import com.fracturedsmp.core.ui.GuiTheme;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.WorldBorder;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.time.Duration;

public final class WorldBorderService {
    private final Plugin plugin;
    private final BossBarAnnouncer announcer;
    private final DiscordBridge discord;

    public WorldBorderService(Plugin plugin, BossBarAnnouncer announcer, DiscordBridge discord) {
        this.plugin = plugin;
        this.announcer = announcer;
        this.discord = discord;
    }

    public World getTargetWorld() {
        String name = plugin.getConfig().getString("world-border.world", "world");
        World w = Bukkit.getWorld(name);
        return w != null ? w : (Bukkit.getWorlds().isEmpty() ? null : Bukkit.getWorlds().getFirst());
    }

    public double getCurrentSize() {
        World w = getTargetWorld();
        return w == null ? 0.0 : w.getWorldBorder().getSize();
    }

    public String initTightBorder(double customSize) {
        World w = getTargetWorld();
        if (w == null) return "Target world not loaded.";
        double size = customSize > 0 ? customSize : plugin.getConfig().getDouble("world-border.initial-size", 5000.0);
        WorldBorder wb = w.getWorldBorder();
        wb.setCenter(w.getSpawnLocation());
        wb.setSize(size);
        wb.setDamageAmount(0.5);
        wb.setWarningDistance(16);
        Bukkit.broadcast(GuiTheme.mm(GuiTheme.ACCENT + "<bold>🌍 SMART WORLD BORDER!</bold> "
                + GuiTheme.MUTED + "Overworld border initialized to a dense <white>" + (int) size + " × " + (int) size + "</white> arena!"));
        return null;
    }

    public String setSize(double size, long seconds) {
        World w = getTargetWorld();
        if (w == null) return "Target world not loaded.";
        if (size < 100.0) return "Border size must be at least 100 blocks.";
        w.getWorldBorder().setSize(size, Math.max(0L, seconds));
        return null;
    }

    public String triggerBorderFracture(double addBlocks, long durationSeconds) {
        World w = getTargetWorld();
        if (w == null) return "Target world not loaded.";
        double add = addBlocks > 0 ? addBlocks : plugin.getConfig().getDouble("world-border.weekly-expand-blocks", 2000.0);
        long secs = durationSeconds > 0 ? durationSeconds : plugin.getConfig().getLong("world-border.expand-duration-seconds", 60L);

        WorldBorder wb = w.getWorldBorder();
        double oldSize = wb.getSize();
        double newSize = Math.min(59_000_000.0, oldSize + add);
        wb.setSize(newSize, secs);

        for (Player p : Bukkit.getOnlinePlayers()) {
            p.playSound(p.getLocation(), Sound.ENTITY_WITHER_SPAWN, 0.7f, 1.15f);
            p.showTitle(Title.title(
                    GuiTheme.mm(GuiTheme.PRIMARY + "<bold>⚡ BORDER FRACTURE! ⚡</bold>"),
                    GuiTheme.mm(GuiTheme.GOLD + "+" + (int) add + " Blocks Unlocked → " + (int) newSize + " × " + (int) newSize),
                    Title.Times.times(Duration.ofMillis(250), Duration.ofSeconds(4), Duration.ofMillis(500))
            ));
        }

        Bukkit.broadcast(GuiTheme.mm(
                GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━\n"
                + GuiTheme.PRIMARY + "<bold>⚡ BORDER FRACTURE EVENT!</bold>\n"
                + GuiTheme.MUTED + "The World Border is expanding by <green>+" + (int) add + " blocks</green> to <white>" + (int) newSize + " × " + (int) newSize + "</white>!\n"
                + GuiTheme.GOLD + "Race into fresh, untouched terrain for new structures & ores!\n"
                + GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"
        ));
        announcer.broadcastTimed(GuiTheme.PRIMARY + "<bold>⚡ BORDER FRACTURE: " + (int) newSize + " × " + (int) newSize + " UNLOCKED!</bold>", BossBar.Color.BLUE, 15);
        if (discord != null) {
            discord.sendEmbed(DiscordBridge.Channel.EVENTS,
                    "⚡ BORDER FRACTURE — World Expanded!",
                    "The Overworld border just expanded by **+" + (int) add + " blocks** to **" + (int) newSize + " × " + (int) newSize + "**!\nFresh untouched structures & ores are waiting on `fracturedsmp.mcsh.gg`!",
                    3447003);
        }
        return null;
    }
}
