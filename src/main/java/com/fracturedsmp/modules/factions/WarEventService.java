package com.fracturedsmp.modules.factions;

import com.fracturedsmp.core.config.SoundProfile;
import com.fracturedsmp.core.integrations.DiscordBridge;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.economy.EconomyService;
import com.fracturedsmp.economy.MoneyUtil;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class WarEventService implements Listener {
    public static final class ActiveWar {
        public final String title;
        public final Set<String> attackerFactions = ConcurrentHashMap.newKeySet();
        public final Set<String> defenderFactions = ConcurrentHashMap.newKeySet();
        public final long startedAt;
        public final long endsAt;
        public int attackerScore = 0;
        public int defenderScore = 0;
        public final Map<UUID, Integer> playerKills = new ConcurrentHashMap<>();
        public final Map<UUID, String> playerNames = new ConcurrentHashMap<>();

        public ActiveWar(String title, String attacker, String defender, long durationMs) {
            this.title = title;
            this.attackerFactions.add(attacker.toLowerCase(Locale.ROOT));
            this.defenderFactions.add(defender.toLowerCase(Locale.ROOT));
            this.startedAt = System.currentTimeMillis();
            this.endsAt = this.startedAt + durationMs;
        }
    }

    private final Plugin plugin;
    private final FactionService factions;
    private final EconomyService economy;
    private final SoundProfile sounds;
    private DiscordBridge discord;

    private volatile ActiveWar activeWar;
    private BossBar warBar;
    private BukkitTask ticker;

    public WarEventService(Plugin plugin, FactionService factions, EconomyService economy, SoundProfile sounds) {
        this.plugin = plugin;
        this.factions = factions;
        this.economy = economy;
        this.sounds = sounds;
    }

    public void setDiscord(DiscordBridge discord) { this.discord = discord; }
    public ActiveWar getActiveWar() { return activeWar; }

    public String startWar(String attackerId, String defenderId, int durationMinutes, String customTitle) {
        if (activeWar != null) return "A Dimension War is already running! Use /war stop first.";
        FactionService.FactionDef atk = factions.getFaction(attackerId);
        FactionService.FactionDef def = factions.getFaction(defenderId);
        if (atk == null || def == null || atk.id().equals(def.id())) {
            return "Choose two different Dimension Armies (vsaders, executors, arcs).";
        }
        int mins = Math.clamp(durationMinutes, 2, 180);
        String title = (customTitle == null || customTitle.isBlank())
                ? atk.dimensionName() + " Attacked " + def.dimensionName()
                : customTitle.trim();

        this.activeWar = new ActiveWar(title, atk.id(), def.id(), mins * 60_000L);
        this.warBar = BossBar.bossBar(GuiTheme.mm(buildBarText()), 1.0f, BossBar.Color.RED, BossBar.Overlay.NOTCHED_10);

        for (Player p : Bukkit.getOnlinePlayers()) {
            p.showBossBar(warBar);
            p.playSound(p.getLocation(), Sound.ENTITY_WITHER_SPAWN, 0.75f, 0.9f);
            p.showTitle(Title.title(
                    GuiTheme.mm(GuiTheme.UNSTABLE + "<bold>⚔ DIMENSION WAR ⚔</bold>"),
                    GuiTheme.mm(GuiTheme.GOLD + title),
                    Title.Times.times(Duration.ofMillis(300), Duration.ofSeconds(4), Duration.ofMillis(500))
            ));
        }

        Bukkit.broadcast(GuiTheme.mm(
                GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━\n"
                + GuiTheme.UNSTABLE + "<bold>⚔ DIMENSION WAR BEGINS: " + title.toUpperCase(Locale.ROOT) + "</bold>\n"
                + GuiTheme.DANGER + "Attackers: " + atk.tag() + GuiTheme.DARK + "  vs  " + GuiTheme.SUCCESS + "Defenders: " + def.tag() + "\n"
                + GuiTheme.MUTED + "Duration: <white>" + mins + "m" + GuiTheme.MUTED + " · Recruit & deploy with <white>/faction\n"
                + GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"
        ));

        if (discord != null) discord.sendEmbed(DiscordBridge.Channel.EVENTS, "⚔ DIMENSION WAR STARTED: " + title, "Attackers: **" + atk.display() + "** vs Defenders: **" + def.display() + "** (" + mins + "m)\nJoin now on `fracturedsmp.mcsh.gg`!", 15158332);
        ticker = Bukkit.getScheduler().runTaskTimer(plugin, this::tickWar, 20L, 20L);
        return null;
    }

    public String joinWarAsAlly(String joiningFactionId, String sideFactionId) {
        ActiveWar war = activeWar;
        if (war == null) return "No Dimension War is currently running.";
        FactionService.FactionDef joining = factions.getFaction(joiningFactionId);
        FactionService.FactionDef side = factions.getFaction(sideFactionId);
        if (joining == null || side == null) return "Invalid faction ID.";

        boolean added;
        String sideLabel;
        if (war.defenderFactions.contains(side.id())) {
            war.attackerFactions.remove(joining.id());
            added = war.defenderFactions.add(joining.id());
            sideLabel = "DEFENDERS (" + side.display() + ")";
        } else if (war.attackerFactions.contains(side.id())) {
            war.defenderFactions.remove(joining.id());
            added = war.attackerFactions.add(joining.id());
            sideLabel = "ATTACKERS (" + side.display() + ")";
        } else {
            return side.display() + " is not currently in this war.";
        }
        if (!added) return joining.display() + " is already fighting on that side!";

        for (Player p : Bukkit.getOnlinePlayers()) {
            p.playSound(p.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 0.8f, 1.1f);
            p.showTitle(Title.title(
                    GuiTheme.mm(joining.tag() + " <white>ENTERED THE WAR!"),
                    GuiTheme.mm(GuiTheme.GOLD + "Reinforcing " + sideLabel + "!"),
                    Title.Times.times(Duration.ofMillis(200), Duration.ofSeconds(3), Duration.ofMillis(400))
            ));
        }
        if (discord != null) discord.sendEmbed(DiscordBridge.Channel.EVENTS, "⚡ WAR REINFORCEMENTS!", "**" + joining.display() + "** (" + joining.leaderIgn() + ") entered the war to reinforce **" + sideLabel + "**!", 10181046);
        Bukkit.broadcast(GuiTheme.mm(GuiTheme.GOLD + "⚡ WAR REINFORCEMENTS! " + joining.tag()
                + GuiTheme.MUTED + " (" + joining.leaderTitle() + GuiTheme.MUTED + ") joined the war to help <white>" + sideLabel + GuiTheme.MUTED + "!"));
        return null;
    }

    public String stopWar(boolean announce) {
        ActiveWar war = activeWar;
        if (war == null) return "No Dimension War is currently running.";
        activeWar = null;
        if (ticker != null) { ticker.cancel(); ticker = null; }
        if (warBar != null) {
            for (Player p : Bukkit.getOnlinePlayers()) p.hideBossBar(warBar);
            warBar = null;
        }
        if (!announce) return null;

        boolean atkWon = war.attackerScore > war.defenderScore;
        boolean tie = war.attackerScore == war.defenderScore;
        Set<String> winners = tie ? Set.of() : (atkWon ? war.attackerFactions : war.defenderFactions);

        long winBonus = readMoneySetting("war-events.win-bonus-per-player", "15000.00");
        for (String wId : winners) {
            factions.recordWarStats(wId, 1, 0);
            for (Player online : factions.getOnlineMembers(wId)) {
                if (winBonus > 0) {
                    economy.deposit(online.getUniqueId(), winBonus, "war:victory:" + wId);
                    online.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "🏆 War Victory Bonus: " + GuiTheme.GOLD + "+" + MoneyUtil.format(economy.symbol(), winBonus)));
                }
            }
        }

        // Find MVP
        String mvpStr = "None";
        var best = war.playerKills.entrySet().stream().max(Comparator.comparingInt(Map.Entry::getValue));
        if (best.isPresent()) {
            mvpStr = war.playerNames.getOrDefault(best.get().getKey(), "Hero") + " (" + best.get().getValue() + " kills)";
        }

        String winnerLabel = tie ? GuiTheme.GOLD + "STALEMATE (DRAW)"
                : (atkWon ? GuiTheme.DANGER + "ATTACKERS VICTORY: " + formatSideTags(war.attackerFactions)
                : GuiTheme.SUCCESS + "DEFENDERS VICTORY: " + formatSideTags(war.defenderFactions));

        for (Player p : Bukkit.getOnlinePlayers()) {
            sounds.play(p, SoundProfile.Cue.PURCHASE);
            p.showTitle(Title.title(
                    GuiTheme.mm(GuiTheme.GOLD + "<bold>🏆 DIMENSION WAR ENDED</bold>"),
                    GuiTheme.mm(winnerLabel),
                    Title.Times.times(Duration.ofMillis(300), Duration.ofSeconds(4), Duration.ofMillis(600))
            ));
        }

        if (discord != null) discord.sendEmbed(DiscordBridge.Channel.EVENTS, "🏆 WAR ENDED: " + war.title, "Final Score: Attackers **" + war.attackerScore + "** vs Defenders **" + war.defenderScore + "**\nWar MVP: **" + mvpStr + "**", 3066993);
        Bukkit.broadcast(GuiTheme.mm(
                GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━\n"
                + GuiTheme.GOLD + "<bold>🏆 WAR RECAP: " + war.title.toUpperCase(Locale.ROOT) + "</bold>\n"
                + GuiTheme.MUTED + "Result: " + winnerLabel + "\n"
                + GuiTheme.MUTED + "Final Score: " + GuiTheme.DANGER + "Attackers " + war.attackerScore
                + GuiTheme.DARK + " vs " + GuiTheme.SUCCESS + "Defenders " + war.defenderScore + "\n"
                + GuiTheme.MUTED + "War MVP: " + GuiTheme.ACCENT + mvpStr + "\n"
                + GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"
        ));
        return null;
    }

    private void tickWar() {
        ActiveWar war = activeWar;
        if (war == null) return;
        long rem = war.endsAt - System.currentTimeMillis();
        if (rem <= 0) {
            stopWar(true);
            return;
        }
        if (warBar != null) {
            long total = Math.max(1L, war.endsAt - war.startedAt);
            warBar.name(GuiTheme.mm(buildBarText()));
            warBar.progress(Math.clamp((float) rem / total, 0f, 1f));
        }
    }

    private String buildBarText() {
        ActiveWar war = activeWar;
        if (war == null) return "";
        long secs = Math.max(0L, (war.endsAt - System.currentTimeMillis()) / 1000L);
        String timeStr = String.format("%02d:%02d", secs / 60, secs % 60);
        return GuiTheme.UNSTABLE + "<bold>⚔ " + war.title + "</bold> "
                + GuiTheme.DARK + "| " + GuiTheme.DANGER + "ATK " + war.attackerScore
                + GuiTheme.DARK + " vs " + GuiTheme.SUCCESS + "DEF " + war.defenderScore
                + GuiTheme.DARK + " | <white>" + timeStr;
    }

    public String formatSideTags(Set<String> ids) {
        List<String> parts = new ArrayList<>();
        for (String id : ids) {
            FactionService.FactionDef d = factions.getFaction(id);
            parts.add(d != null ? d.tag() : id);
        }
        return String.join(" <white>+ ", parts);
    }

    private boolean sameWarSide(String fA, String fB) {
        ActiveWar war = activeWar;
        if (war == null || fA == null || fB == null) return false;
        return (war.attackerFactions.contains(fA) && war.attackerFactions.contains(fB))
                || (war.defenderFactions.contains(fA) && war.defenderFactions.contains(fB));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFriendlyFire(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player victim)) return;
        Player attacker = null;
        if (event.getDamager() instanceof Player p) attacker = p;
        else if (event.getDamager() instanceof Projectile proj && proj.getShooter() instanceof Player p) attacker = p;
        if (attacker == null || attacker.equals(victim)) return;

        String fAtk = factions.getPlayerFactionId(attacker.getUniqueId());
        String fVic = factions.getPlayerFactionId(victim.getUniqueId());
        if (fAtk == null || fVic == null) return;

        if (factions.areAllied(fAtk, fVic) || sameWarSide(fAtk, fVic)) {
            event.setCancelled(true);
            attacker.sendActionBar(GuiTheme.mm(GuiTheme.GOLD + "Friendly fire disabled between allied armies!"));
        }
    }

    @EventHandler
    public void onWarKill(PlayerDeathEvent event) {
        ActiveWar war = activeWar;
        if (war == null) return;
        Player victim = event.getEntity();
        Player killer = victim.getKiller();
        if (killer == null || killer.equals(victim)) return;

        String fKiller = factions.getPlayerFactionId(killer.getUniqueId());
        String fVictim = factions.getPlayerFactionId(victim.getUniqueId());
        if (fKiller == null || fVictim == null || sameWarSide(fKiller, fVictim)) return;

        boolean scored = false;
        if (war.attackerFactions.contains(fKiller) && war.defenderFactions.contains(fVictim)) {
            war.attackerScore++;
            scored = true;
        } else if (war.defenderFactions.contains(fKiller) && war.attackerFactions.contains(fVictim)) {
            war.defenderScore++;
            scored = true;
        }

        if (scored) {
            war.playerKills.merge(killer.getUniqueId(), 1, Integer::sum);
            war.playerNames.put(killer.getUniqueId(), killer.getName());
            factions.recordWarStats(fKiller, 0, 1);

            long killCash = readMoneySetting("war-events.kill-reward-money", "2500.00");
            if (killCash > 0) {
                economy.deposit(killer.getUniqueId(), killCash, "war:kill:" + victim.getName());
                killer.sendMessage(GuiTheme.mm(GuiTheme.GOLD + "⚔ War Kill! " + GuiTheme.SUCCESS + "+" + MoneyUtil.format(economy.symbol(), killCash)));
            }
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        if (activeWar != null && warBar != null) {
            event.getPlayer().showBossBar(warBar);
        }
    }

    private long readMoneySetting(String path, String fallback) {
        File f = new File(plugin.getDataFolder(), "factions.yml");
        if (!f.exists()) return MoneyUtil.parseCents(fallback);
        YamlConfiguration yml = YamlConfiguration.loadConfiguration(f);
        return Math.max(0L, MoneyUtil.parseCents(yml.getString(path, fallback)));
    }
}
