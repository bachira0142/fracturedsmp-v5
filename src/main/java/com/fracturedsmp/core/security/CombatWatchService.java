package com.fracturedsmp.core.security;

import com.fracturedsmp.core.ui.GuiTheme;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.Vector;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Lightweight Combat-Flag Replay & Staff Alerts:
 *  - Tracks suspicious Reach, Burst CPS, and impossible behind-the-back hit angles
 *  - Also hooks GrimAC FlagEvent via reflection if GrimAC is installed
 *  - Silently alerts online staff with clickable [TP] & [Freeze] buttons on repeated flags
 */
public final class CombatWatchService implements Listener {
    public record FlagRecord(String checkName, String details, long timestamp) {}

    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault());

    private final Plugin plugin;
    private final Map<UUID, Deque<Long>> hitTimestamps = new ConcurrentHashMap<>();
    private final Map<UUID, Deque<FlagRecord>> flagHistory = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastAlertSent = new ConcurrentHashMap<>();

    public CombatWatchService(Plugin plugin) {
        this.plugin = plugin;
    }

    @SuppressWarnings("unchecked")
    public void hookGrimIfPresent() {
        if (!Bukkit.getPluginManager().isPluginEnabled("GrimAC")) return;
        try {
            Class<? extends Event> flagClass = (Class<? extends Event>) Class.forName("ac.grim.grimac.events.FlagEvent");
            Bukkit.getPluginManager().registerEvent(flagClass, this, EventPriority.MONITOR, (listener, event) -> {
                try {
                    Object gp = flagClass.getMethod("getPlayer").invoke(event);
                    Object chk = flagClass.getMethod("getCheck").invoke(event);
                    UUID uid = (UUID) gp.getClass().getMethod("getUniqueId").invoke(gp);
                    String checkName = String.valueOf(chk.getClass().getMethod("getCheckName").invoke(chk));
                    double vl = (Double) flagClass.getMethod("getViolations").invoke(event);
                    Player p = Bukkit.getPlayer(uid);
                    if (p != null) {
                        recordFlag(p, "Grim:" + checkName, String.format(Locale.US, "VL %.1f", vl));
                    }
                } catch (Throwable ignored) {}
            }, plugin, true);
            plugin.getLogger().info("Hooked into GrimAC for clickable staff combat-flag alerts!");
        } catch (Throwable ignored) {}
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCombatHit(EntityDamageByEntityEvent event) {
        if (!plugin.getConfig().getBoolean("combat-watch.enabled", true)) return;
        if (!(event.getDamager() instanceof Player attacker)) return;
        if (!(event.getEntity() instanceof LivingEntity target)) return;
        if (attacker.getGameMode() == GameMode.CREATIVE || attacker.hasPermission("fractured.staff.alerts")) return;

        UUID id = attacker.getUniqueId();
        long now = System.currentTimeMillis();

        // 1. High-CPS Burst check (rolling 1-second window)
        Deque<Long> hits = hitTimestamps.computeIfAbsent(id, k -> new ArrayDeque<>());
        hits.addLast(now);
        while (!hits.isEmpty() && (now - hits.peekFirst()) > 1000L) hits.removeFirst();
        int maxCps = Math.max(12, plugin.getConfig().getInt("combat-watch.max-cps-threshold", 18));
        if (hits.size() >= maxCps) {
            recordFlag(attacker, "AutoClicker/CPS", hits.size() + " hits/sec");
        }

        // 2. Reach check (eye-to-hitbox center distance minus generous lag buffer)
        double maxReach = Math.max(3.3, plugin.getConfig().getDouble("combat-watch.max-reach-blocks", 3.65));
        double dist = attacker.getEyeLocation().distance(target.getLocation().add(0, target.getHeight() * 0.5, 0)) - 0.45;
        double pingBuffer = Math.min(0.65, attacker.getPing() / 350.0);
        if (dist > (maxReach + pingBuffer)) {
            recordFlag(attacker, "Reach", String.format(Locale.US, "%.2f blocks (ping %dms)", dist, attacker.getPing()));
        }

        // 3. Impossible Behind-the-Back Angle check (KillAura indicator)
        if (dist > 1.35) {
            Vector look = attacker.getEyeLocation().getDirection().setY(0).normalize();
            Vector toTarget = target.getLocation().toVector().subtract(attacker.getLocation().toVector()).setY(0);
            if (toTarget.lengthSquared() > 0.2) {
                double dot = look.dot(toTarget.normalize());
                if (dot < -0.35) {
                    recordFlag(attacker, "KillAura/Angle", String.format(Locale.US, "dot=%.2f", dot));
                }
            }
        }
    }

    public void recordFlag(Player suspect, String checkName, String details) {
        UUID id = suspect.getUniqueId();
        long now = System.currentTimeMillis();
        Deque<FlagRecord> hist = flagHistory.computeIfAbsent(id, k -> new ArrayDeque<>());
        hist.addLast(new FlagRecord(checkName, details, now));
        while (hist.size() > 25) hist.removeFirst();

        // Count recent flags in last 15 seconds
        int recent = 0;
        for (FlagRecord fr : hist) {
            if (now - fr.timestamp() <= 15_000L) recent++;
        }

        int threshold = Math.max(2, plugin.getConfig().getInt("combat-watch.alert-flag-threshold", 3));
        if (recent >= threshold && (now - lastAlertSent.getOrDefault(id, 0L)) >= 8_000L) {
            lastAlertSent.put(id, now);
            String alert = GuiTheme.DANGER + "<bold>🛡 [AC-FLAG]</bold> <white>" + suspect.getName()
                    + GuiTheme.MUTED + " flagged <gold>" + checkName + "</gold> (" + details + ", x" + recent + ") "
                    + "<#38bdf8><click:run_command:'/tp " + suspect.getName() + "'>[TP]</click></#38bdf8> "
                    + "<#fbbf24><click:run_command:'/freeze " + suspect.getName() + "'>[Freeze]</click></#fbbf24> "
                    + "<#94a3b8><click:run_command:'/fs flags " + suspect.getName() + "'>[Replay]</click></#94a3b8>";
            for (Player staff : Bukkit.getOnlinePlayers()) {
                if (staff.hasPermission("fractured.staff.alerts")) {
                    staff.sendMessage(GuiTheme.mm(alert));
                }
            }
        }
    }

    public List<String> getFormattedReplay(UUID uuid) {
        Deque<FlagRecord> hist = flagHistory.get(uuid);
        if (hist == null || hist.isEmpty()) return List.of();
        List<String> out = new ArrayList<>();
        for (FlagRecord fr : hist) {
            out.add(GuiTheme.DARK + "[" + FMT.format(Instant.ofEpochMilli(fr.timestamp())) + "] "
                    + GuiTheme.GOLD + fr.checkName() + " " + GuiTheme.MUTED + "— " + fr.details());
        }
        return out;
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        hitTimestamps.remove(event.getPlayer().getUniqueId());
    }
}
