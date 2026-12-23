package com.fracturedsmp.core.bossbar;

import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.modules.events.FractureEventService;
import com.fracturedsmp.modules.settings.SettingsService;
import com.fracturedsmp.modules.zones.ZoneService;
import net.kyori.adventure.bossbar.BossBar;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Clean Dynamic BossBar Stacking:
 *  - Subtle thin progress bar for Next Fracture Event countdown (auto-hides while an event is live)
 *  - Contextual red/purple bar appearing ONLY while a player stands inside a high-risk FRACTUREZONE
 */
public final class BossBarStackService implements Listener {
    private final Plugin plugin;
    private final FractureEventService fractureEvents;
    private final ZoneService zones;
    private SettingsService settings;

    private BossBar nextEventBar;
    private final Map<UUID, BossBar> fractureZoneBars = new ConcurrentHashMap<>();
    private BukkitTask ticker;

    public BossBarStackService(Plugin plugin, FractureEventService fractureEvents, ZoneService zones) {
        this.plugin = plugin;
        this.fractureEvents = fractureEvents;
        this.zones = zones;
    }

    public void setSettings(SettingsService settings) { this.settings = settings; }

    public void start() {
        this.nextEventBar = BossBar.bossBar(
                GuiTheme.mm(GuiTheme.ACCENT + "⚡ Next Fracture Event: <white>Calculating..."),
                1.0f,
                BossBar.Color.BLUE,
                BossBar.Overlay.PROGRESS
        );
        this.ticker = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 40L, 40L);
    }

    public void shutdown() {
        if (ticker != null) { ticker.cancel(); ticker = null; }
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (nextEventBar != null) p.hideBossBar(nextEventBar);
            BossBar zBar = fractureZoneBars.remove(p.getUniqueId());
            if (zBar != null) p.hideBossBar(zBar);
        }
        fractureZoneBars.clear();
    }

    private void tick() {
        if (!plugin.getConfig().getBoolean("bossbar-stack.enabled", true)) return;
        boolean showNext = plugin.getConfig().getBoolean("bossbar-stack.show-next-event-bar", true)
                && fractureEvents.getActiveType() == null;
        boolean showZone = plugin.getConfig().getBoolean("bossbar-stack.show-fracture-zone-bar", true);

        if (showNext && nextEventBar != null) {
            long remSec = fractureEvents.getSecondsUntilNextEvent();
            long totalSec = Math.max(60L, plugin.getConfig().getLong("fracture-events.auto-interval-minutes", 45L) * 60L);
            String label = GuiTheme.ACCENT + "⚡ Next Fracture Event in <white>"
                    + String.format(Locale.US, "%02d:%02d", remSec / 60, remSec % 60);
            nextEventBar.name(GuiTheme.mm(label));
            nextEventBar.progress(Math.clamp((float) remSec / totalSec, 0f, 1f));
        }

        for (Player p : Bukkit.getOnlinePlayers()) {
            boolean wantsBars = settings == null || settings.isEnabled(p.getUniqueId(), SettingsService.Toggle.BOSSBARS);
            if (nextEventBar != null) {
                if (showNext && wantsBars) p.showBossBar(nextEventBar);
                else p.hideBossBar(nextEventBar);
            }
            if (showZone) {
                boolean inFracture = zones.getZoneTypeAt(p.getLocation()) == ZoneService.ZoneType.FRACTUREZONE;
                if (inFracture && wantsBars) {
                    fractureZoneBars.computeIfAbsent(p.getUniqueId(), k -> {
                        BossBar b = BossBar.bossBar(
                                GuiTheme.mm(GuiTheme.UNSTABLE + "<bold>⚡ FRACTURE ZONE</bold> " + GuiTheme.DARK + "· <white>PvP ON · 2x Cash · No Elytras"),
                                1.0f,
                                BossBar.Color.RED,
                                BossBar.Overlay.PROGRESS
                        );
                        p.showBossBar(b);
                        return b;
                    });
                } else {
                    BossBar existing = fractureZoneBars.remove(p.getUniqueId());
                    if (existing != null) p.hideBossBar(existing);
                }
            }
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        BossBar b = fractureZoneBars.remove(event.getPlayer().getUniqueId());
        if (b != null) event.getPlayer().hideBossBar(b);
    }
}
