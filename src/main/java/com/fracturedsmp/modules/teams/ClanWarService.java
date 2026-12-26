package com.fracturedsmp.modules.teams;

import com.fracturedsmp.core.config.SoundProfile;
import com.fracturedsmp.core.integrations.DiscordBridge;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.economy.EconomyService;
import com.fracturedsmp.economy.MoneyUtil;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Full Clan-vs-Clan Wars System ported from FracturedSMP v3:
 *  - Leaders declare wars (/clan war declare <clan> [mins] [wager])
 *  - Defenders accept via /clan war accept OR click inside /clanwars GUI
 *  - Live BossBar scoreboard for fighting clans, PvP kill tracking, surrender, and +250 Clan XP + Wager Pot!
 */
public final class ClanWarService implements Listener {
    public record PendingWar(String attackerClan, String defenderClan, int durationMins, long wagerCents, long expiresAt) {}

    public static final class ActiveClanWar {
        public final String attackerClan;
        public final String defenderClan;
        public final long startedAt;
        public final long endsAt;
        public final long wagerPotCents;
        public int attackerKills = 0;
        public int defenderKills = 0;
        public final BossBar bar;

        public ActiveClanWar(String attackerClan, String defenderClan, long durationMs, long wagerPotCents, BossBar bar) {
            this.attackerClan = attackerClan;
            this.defenderClan = defenderClan;
            this.startedAt = System.currentTimeMillis();
            this.endsAt = this.startedAt + durationMs;
            this.wagerPotCents = wagerPotCents;
            this.bar = bar;
        }
    }

    public record WarEntry(
            boolean pending,
            String attackerClan,
            String defenderClan,
            int attackerKills,
            int defenderKills,
            long wagerCents,
            long endsAt
    ) {}

    private final Plugin plugin;
    private final TeamService clans;
    private final EconomyService economy;
    private final SoundProfile sounds;
    private final DiscordBridge discord;

    private final Map<String, PendingWar> pendingByDefender = new ConcurrentHashMap<>();
    private final Map<String, ActiveClanWar> activeWars = new ConcurrentHashMap<>(); // key = clanA:clanB
    private BukkitTask ticker;

    public ClanWarService(Plugin plugin, TeamService clans, EconomyService economy, SoundProfile sounds, DiscordBridge discord) {
        this.plugin = plugin;
        this.clans = clans;
        this.economy = economy;
        this.sounds = sounds;
        this.discord = discord;
    }

    public void start() {
        ticker = Bukkit.getScheduler().runTaskTimer(plugin, this::tickWars, 20L, 20L);
    }

    public void shutdown() {
        if (ticker != null) { ticker.cancel(); ticker = null; }
        for (ActiveClanWar w : List.copyOf(activeWars.values())) {
            endWar(w, null, "Server shutting down — war wager refunded.");
        }
        pendingByDefender.clear();
    }

    public String declareWar(Player leader, String targetClanRaw, int durationMins, long wagerCents) {
        String ownName = clans.getPlayerTeam(leader.getUniqueId());
        if (ownName == null) return "You must be in a Clan to declare a Clan War.";
        TeamService.TeamInfo own = clans.getTeam(ownName);
        if (own == null || !own.leaderUuid().equals(leader.getUniqueId())) {
            return "Only the Clan Leader can declare a Clan War.";
        }
        TeamService.TeamInfo target = clans.getTeam(targetClanRaw);
        if (target == null) return "Clan '" + targetClanRaw + "' does not exist.";
        if (target.name().equalsIgnoreCase(own.name())) return "You cannot declare war on your own clan.";
        if (clans.getRelation(own.name(), target.name()) == TeamService.Relation.ALLY) {
            return "You are allied with [" + target.displayTag() + "]! Break the alliance first with /clan neutral.";
        }
        if (findActiveWarForClan(own.name()) != null) return "Your clan is already fighting an active Clan War!";
        if (findActiveWarForClan(target.name()) != null) return "[" + target.displayTag() + "] is already in an active Clan War!";

        int mins = Math.clamp(durationMins, 5, 60);
        long safeWager = Math.max(0L, wagerCents);
        if (safeWager > 0L && own.bankCents() < safeWager) {
            return "Your Clan Bank needs at least " + MoneyUtil.format(economy.symbol(), safeWager) + " for that war wager.";
        }

        long expireMs = 5L * 60_000L;
        PendingWar pw = new PendingWar(own.name(), target.name(), mins, safeWager, System.currentTimeMillis() + expireMs);
        pendingByDefender.put(target.name().toLowerCase(Locale.ROOT), pw);

        String wagerLabel = safeWager > 0 ? MoneyUtil.format(economy.symbol(), safeWager) + " bank wager" : "Honor War ($0)";
        notifyClan(own, GuiTheme.DANGER + "⚔ Declared Clan War on <white>[" + target.displayTag() + "]</white> (" + mins + "m · " + wagerLabel + ")! Waiting for their leader to accept...");
        notifyClan(target, GuiTheme.DANGER + "<bold>⚔ CLAN WAR CHALLENGE!</bold> <white>[" + own.displayTag() + "]</white> "
                + GuiTheme.MUTED + "challenged your clan (" + mins + "m · " + wagerLabel + ")! Leader: "
                + "<#4ade80><click:run_command:'/clan war accept'>[Accept]</click></#4ade80> "
                + "<#f87171><click:run_command:'/clan war decline'>[Decline]</click></#f87171> "
                + GuiTheme.ACCENT + "or open /clanwars!");
        return null;
    }

    public String acceptWar(Player defenderLeader) {
        String ownName = clans.getPlayerTeam(defenderLeader.getUniqueId());
        if (ownName == null) return "You are not in a clan.";
        TeamService.TeamInfo def = clans.getTeam(ownName);
        if (def == null || !def.leaderUuid().equals(defenderLeader.getUniqueId())) {
            return "Only the Clan Leader can accept a Clan War.";
        }
        PendingWar pw = pendingByDefender.remove(def.name().toLowerCase(Locale.ROOT));
        if (pw == null || System.currentTimeMillis() > pw.expiresAt()) {
            return "No active Clan War challenge to accept.";
        }
        TeamService.TeamInfo atk = clans.getTeam(pw.attackerClan());
        if (atk == null) return "Attacking clan no longer exists.";
        if (findActiveWarForClan(atk.name()) != null || findActiveWarForClan(def.name()) != null) {
            return "One of the clans is already in an active war.";
        }

        long pot = 0L;
        if (pw.wagerCents() > 0L) {
            if (!clans.deductBankForWar(atk.name(), pw.wagerCents(), "ClanWar Wager")) {
                return "[" + atk.displayTag() + "] no longer has enough Clan Bank funds for the wager.";
            }
            if (!clans.deductBankForWar(def.name(), pw.wagerCents(), "ClanWar Wager")) {
                clans.creditBankForWar(atk.name(), pw.wagerCents(), "ClanWar Refund");
                return "Your Clan Bank needs " + MoneyUtil.format(economy.symbol(), pw.wagerCents()) + " to match the wager.";
            }
            pot = pw.wagerCents() * 2L;
        }

        BossBar bar = BossBar.bossBar(
                GuiTheme.mm(GuiTheme.DANGER + "<bold>⚔ CLAN WAR:</bold> [" + atk.displayTag() + "] 0 - 0 [" + def.displayTag() + "]"),
                1.0f, BossBar.Color.RED, BossBar.Overlay.NOTCHED_10);
        ActiveClanWar war = new ActiveClanWar(atk.name(), def.name(), pw.durationMins() * 60_000L, pot, bar);
        activeWars.put(warKey(atk.name(), def.name()), war);

        showWarStartEffects(atk, def, war);
        String potStr = pot > 0 ? " for a " + GuiTheme.GOLD + MoneyUtil.format(economy.symbol(), pot) + GuiTheme.MUTED + " bank pot" : "";
        Bukkit.broadcast(GuiTheme.mm(
                GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━\n"
                + GuiTheme.DANGER + "<bold>⚔ CLAN WAR STARTED!</bold> "
                + atk.formattedColoredTag() + " <white>" + atk.name() + GuiTheme.DARK + " vs " + def.formattedColoredTag() + " <white>" + def.name() + "\n"
                + GuiTheme.MUTED + "Duration: <white>" + pw.durationMins() + "m" + potStr + " · Watch status in <white>/clanwars\n"
                + GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"
        ));
        if (discord != null) {
            discord.sendEmbed(DiscordBridge.Channel.EVENTS, "⚔ Clan War Started!",
                    "**[" + atk.displayTag() + "] " + atk.name() + "** vs **[" + def.displayTag() + "] " + def.name() + "** (" + pw.durationMins() + "m)", 15158332);
        }
        return null;
    }

    public String declineWar(Player defenderLeader) {
        String ownName = clans.getPlayerTeam(defenderLeader.getUniqueId());
        if (ownName == null) return "You are not in a clan.";
        TeamService.TeamInfo def = clans.getTeam(ownName);
        if (def == null || !def.leaderUuid().equals(defenderLeader.getUniqueId())) {
            return "Only the Clan Leader can decline a Clan War.";
        }
        PendingWar pw = pendingByDefender.remove(def.name().toLowerCase(Locale.ROOT));
        if (pw == null) return "No pending Clan War challenge found.";
        TeamService.TeamInfo atk = clans.getTeam(pw.attackerClan());
        if (atk != null) notifyClan(atk, GuiTheme.GOLD + "[" + def.displayTag() + "] declined your Clan War declaration.");
        notifyClan(def, GuiTheme.GOLD + "Declined Clan War challenge from [" + pw.attackerClan() + "].");
        return null;
    }

    public String surrenderWar(Player leader) {
        String ownName = clans.getPlayerTeam(leader.getUniqueId());
        if (ownName == null) return "You are not in a clan.";
        TeamService.TeamInfo own = clans.getTeam(ownName);
        if (own == null || !own.leaderUuid().equals(leader.getUniqueId())) {
            return "Only the Clan Leader can surrender a Clan War.";
        }
        ActiveClanWar war = findActiveWarForClan(own.name());
        if (war == null) return "Your clan is not currently in an active Clan War.";
        String winner = war.attackerClan.equalsIgnoreCase(own.name()) ? war.defenderClan : war.attackerClan;
        endWar(war, winner, own.name() + " surrendered!");
        return null;
    }

    public ActiveClanWar findActiveWarForClan(String clanName) {
        if (clanName == null) return null;
        for (ActiveClanWar w : activeWars.values()) {
            if (w.attackerClan.equalsIgnoreCase(clanName) || w.defenderClan.equalsIgnoreCase(clanName)) return w;
        }
        return null;
    }

    public List<WarEntry> getWarEntries() {
        long now = System.currentTimeMillis();
        pendingByDefender.entrySet().removeIf(e -> now > e.getValue().expiresAt());
        List<WarEntry> out = new ArrayList<>();
        for (PendingWar pw : pendingByDefender.values()) {
            out.add(new WarEntry(true, pw.attackerClan(), pw.defenderClan(), 0, 0, pw.wagerCents(), pw.expiresAt()));
        }
        for (ActiveClanWar w : activeWars.values()) {
            out.add(new WarEntry(false, w.attackerClan, w.defenderClan, w.attackerKills, w.defenderKills, w.wagerPotCents, w.endsAt));
        }
        return out;
    }

    private void tickWars() {
        long now = System.currentTimeMillis();
        pendingByDefender.entrySet().removeIf(e -> now > e.getValue().expiresAt());
        for (ActiveClanWar w : List.copyOf(activeWars.values())) {
            long rem = w.endsAt - now;
            if (rem <= 0L) {
                String winner = w.attackerKills > w.defenderKills ? w.attackerClan
                        : (w.defenderKills > w.attackerKills ? w.defenderClan : null);
                endWar(w, winner, "Time expired!");
                continue;
            }
            long secs = rem / 1000L;
            w.bar.name(GuiTheme.mm(GuiTheme.DANGER + "<bold>⚔ CLAN WAR:</bold> <white>" + w.attackerClan + " "
                    + GuiTheme.GOLD + w.attackerKills + GuiTheme.DARK + " - " + GuiTheme.GOLD + w.defenderKills
                    + " <white>" + w.defenderClan + GuiTheme.DARK + " | <white>" + String.format("%02d:%02d", secs / 60, secs % 60)));
            w.bar.progress(Math.clamp((float) rem / Math.max(1L, w.endsAt - w.startedAt), 0f, 1f));
        }
    }

    private void endWar(ActiveClanWar w, String winnerClan, String reason) {
        activeWars.remove(warKey(w.attackerClan, w.defenderClan));
        for (Player p : Bukkit.getOnlinePlayers()) p.hideBossBar(w.bar);

        if (winnerClan == null) {
            if (w.wagerPotCents > 0L) {
                long half = w.wagerPotCents / 2L;
                clans.creditBankForWar(w.attackerClan, half, "ClanWar Draw Refund");
                clans.creditBankForWar(w.defenderClan, half, "ClanWar Draw Refund");
            }
            Bukkit.broadcast(GuiTheme.mm(GuiTheme.GOLD + "⚔ CLAN WAR DRAW! <white>" + w.attackerClan + " (" + w.attackerKills + ") vs "
                    + w.defenderClan + " (" + w.defenderKills + ")" + GuiTheme.MUTED + " — " + reason));
            return;
        }

        if (w.wagerPotCents > 0L) {
            clans.creditBankForWar(winnerClan, w.wagerPotCents, "ClanWar Victory Pot");
        }
        clans.addClanXp(winnerClan, 250L, "Won Clan War");
        String potMsg = w.wagerPotCents > 0L ? " + " + GuiTheme.GOLD + MoneyUtil.format(economy.symbol(), w.wagerPotCents) + " Bank Pot" : "";
        Bukkit.broadcast(GuiTheme.mm(
                GuiTheme.SUCCESS + "<bold>🏆 CLAN WAR VICTORY!</bold> <white>" + winnerClan
                + GuiTheme.MUTED + " won (" + w.attackerClan + " " + w.attackerKills + " - " + w.defenderKills + " " + w.defenderClan + ")! "
                + GuiTheme.ACCENT + "+250 Clan XP" + potMsg + GuiTheme.MUTED + " (" + reason + ")"
        ));
        if (discord != null) {
            discord.sendEmbed(DiscordBridge.Channel.EVENTS, "🏆 Clan War Victory!",
                    "**" + winnerClan + "** won the Clan War (" + w.attackerClan + " " + w.attackerKills + " - " + w.defenderKills + " " + w.defenderClan + ")!", 3066993);
        }
    }

    @EventHandler
    public void onWarKill(PlayerDeathEvent event) {
        Player victim = event.getEntity();
        Player killer = victim.getKiller();
        if (killer == null || killer.equals(victim)) return;

        String kClan = clans.getPlayerTeam(killer.getUniqueId());
        String vClan = clans.getPlayerTeam(victim.getUniqueId());
        if (kClan == null || vClan == null || kClan.equalsIgnoreCase(vClan)) return;

        ActiveClanWar war = activeWars.get(warKey(kClan, vClan));
        if (war == null) return;
        if (war.attackerClan.equalsIgnoreCase(kClan)) war.attackerKills++;
        else war.defenderKills++;

        clans.addClanXp(kClan, 30L, "Clan War Kill");
        killer.sendActionBar(GuiTheme.mm(GuiTheme.DANGER + "⚔ Clan War Kill! " + GuiTheme.GOLD + war.attackerClan + " " + war.attackerKills + " - " + war.defenderKills + " " + war.defenderClan));
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        String cName = clans.getPlayerTeam(event.getPlayer().getUniqueId());
        if (cName == null) return;
        ActiveClanWar war = findActiveWarForClan(cName);
        if (war != null) event.getPlayer().showBossBar(war.bar);
    }

    private void showWarStartEffects(TeamService.TeamInfo atk, TeamService.TeamInfo def, ActiveClanWar war) {
        for (TeamService.TeamInfo t : List.of(atk, def)) {
            for (UUID m : t.members()) {
                Player p = Bukkit.getPlayer(m);
                if (p != null && p.isOnline()) {
                    p.showBossBar(war.bar);
                    p.playSound(p.getLocation(), Sound.ENTITY_WITHER_SPAWN, 0.7f, 1.0f);
                    p.showTitle(Title.title(
                            GuiTheme.mm(GuiTheme.DANGER + "<bold>⚔ CLAN WAR! ⚔</bold>"),
                            GuiTheme.mm(atk.formattedColoredTag() + " <white>vs " + def.formattedColoredTag()),
                            Title.Times.times(Duration.ofMillis(200), Duration.ofSeconds(3), Duration.ofMillis(400))));
                }
            }
        }
    }

    private void notifyClan(TeamService.TeamInfo info, String mm) {
        for (UUID m : info.members()) {
            Player p = Bukkit.getPlayer(m);
            if (p != null && p.isOnline()) {
                p.sendMessage(GuiTheme.mm(mm));
                sounds.play(p, SoundProfile.Cue.BROADCAST);
            }
        }
    }

    private static String warKey(String a, String b) {
        String la = a.toLowerCase(Locale.ROOT);
        String lb = b.toLowerCase(Locale.ROOT);
        return la.compareTo(lb) < 0 ? la + ":" + lb : lb + ":" + la;
    }
}
