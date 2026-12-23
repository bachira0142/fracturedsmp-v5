package com.fracturedsmp.modules.bounty;

import com.fracturedsmp.core.integrations.DiscordBridge;
import com.fracturedsmp.core.combat.CombatTagService;
import com.fracturedsmp.modules.cosmetics.CosmeticsService;
import com.fracturedsmp.modules.settings.SettingsService;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import com.fracturedsmp.modules.events.CommunityMilestoneService;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.economy.EconomyService;
import com.fracturedsmp.economy.MoneyUtil;
import com.fracturedsmp.storage.DatabaseManager;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import com.fracturedsmp.core.integrations.PacketVisualBridge;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.Plugin;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class BountyService implements Listener {
    public record BountyEntry(UUID targetUuid, String targetName, long amountCents) {}

    private static final String[] CLIP_VERBS = {
            "shattered", "obliterated", "fractured", "executed", "folded", "eliminated"
    };

    private final Plugin plugin;
    private final DatabaseManager db;
    private final EconomyService economy;
    private DiscordBridge discord;
    private CosmeticsService cosmetics;
    private CommunityMilestoneService milestones;
    private final Object lock = new Object();
    private final Map<UUID, Integer> killStreaks = new ConcurrentHashMap<>();
    private final Map<UUID, String> lastDimensions = new ConcurrentHashMap<>();
    private PacketVisualBridge packetVisuals;
    private SettingsService settings;
    private CombatTagService combat;
    private final Random random = new Random();

    public BountyService(Plugin plugin, DatabaseManager db, EconomyService economy) {
        this.plugin = plugin;
        this.db = db;
        this.economy = economy;
    }

    public void setDiscord(DiscordBridge discord) {
        this.discord = discord;
    }

    public void setCosmetics(CosmeticsService cosmetics) {
        this.cosmetics = cosmetics;
    }

    public void setMilestones(CommunityMilestoneService milestones) {
        this.milestones = milestones;
    }

    public void setPacketVisuals(PacketVisualBridge packetVisuals) {
        this.packetVisuals = packetVisuals;
    }

    public void setQolHelpers(SettingsService settings, CombatTagService combat) {
        this.settings = settings;
        this.combat = combat;
    }

    public long getBountyAmount(UUID uuid) {
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("SELECT amount_cents FROM bounties WHERE target_uuid = ?")) {
            ps.setString(1, uuid.toString());
            try (ResultSet rs = ps.executeQuery()) { if (rs.next()) return rs.getLong(1); }
        } catch (SQLException ignored) {}
        return 0L;
    }

    public String getLastKnownDimension(UUID uuid) {
        Player online = Bukkit.getPlayer(uuid);
        if (online != null) {
            String pretty = prettyWorld(online.getWorld().getName());
            lastDimensions.put(uuid, pretty);
            return pretty;
        }
        return lastDimensions.getOrDefault(uuid, "Unknown");
    }

    private static String prettyWorld(String worldName) {
        return switch (worldName.toLowerCase()) {
            case "world" -> "Overworld";
            case "world_nether" -> "The Nether";
            case "world_the_end" -> "The End";
            case "underworld", "world_underworld" -> "UnderWorld";
            case "farlands", "world_farlands" -> "FarLands";
            default -> worldName;
        };
    }

    @EventHandler
    public void onJoinTrackDim(PlayerJoinEvent e) {
        lastDimensions.put(e.getPlayer().getUniqueId(), prettyWorld(e.getPlayer().getWorld().getName()));
    }

    @EventHandler
    public void onChangeWorldTrackDim(PlayerChangedWorldEvent e) {
        lastDimensions.put(e.getPlayer().getUniqueId(), prettyWorld(e.getPlayer().getWorld().getName()));
    }

    public int getKillStreak(UUID uuid) {
        return killStreaks.getOrDefault(uuid, 0);
    }

    public String addBounty(Player placer, OfflinePlayer target, long cents) {
        if (placer.getUniqueId().equals(target.getUniqueId())) return "You cannot place a bounty on yourself.";
        long min = Math.max(100L, MoneyUtil.parseCents(plugin.getConfig().getString("economy.bounty-minimum", "5000.00")));
        if (cents < min) return "Minimum bounty is " + MoneyUtil.format(economy.symbol(), min) + ".";

        synchronized (lock) {
            if (!economy.withdraw(placer.getUniqueId(), cents, "bounty:place:" + target.getName())) {
                return "Insufficient funds to place this bounty.";
            }
            String tName = target.getName() == null ? target.getUniqueId().toString().substring(0, 8) : target.getName();
            if (!upsertBounty(target.getUniqueId(), tName, cents)) {
                economy.deposit(placer.getUniqueId(), cents, "bounty:refund-error");
                return "Database error placing bounty.";
            }
            Bukkit.broadcast(GuiTheme.mm(GuiTheme.UNSTABLE + "<bold>⚔ BOUNTY!</bold> <white>" + placer.getName()
                    + GuiTheme.MUTED + " added " + GuiTheme.GOLD + MoneyUtil.format(economy.symbol(), cents)
                    + GuiTheme.MUTED + " onto <white>" + tName + GuiTheme.MUTED + "'s head!"));
            return null;
        }
    }

    public void addSystemBounty(Player target, long cents, String reason) {
        if (target == null || cents <= 0) return;
        synchronized (lock) {
            if (upsertBounty(target.getUniqueId(), target.getName(), cents)) {
                if (packetVisuals != null) packetVisuals.highlightBountyTarget(target, 30);
                Bukkit.broadcast(GuiTheme.mm(GuiTheme.UNSTABLE + "<bold>⚔ AUTO-BOUNTY!</bold> "
                        + GuiTheme.GOLD + MoneyUtil.format(economy.symbol(), cents)
                        + GuiTheme.MUTED + " placed on <white>" + target.getName() + GuiTheme.MUTED + " (" + reason + ")!"));
            }
        }
    }

    private boolean upsertBounty(UUID targetUuid, String targetName, long cents) {
        String sql = db.isMysql()
                ? "INSERT INTO bounties (target_uuid, target_name, amount_cents, updated_at) VALUES (?, ?, ?, ?) ON DUPLICATE KEY UPDATE amount_cents = amount_cents + VALUES(amount_cents), target_name = VALUES(target_name), updated_at = VALUES(updated_at)"
                : "INSERT INTO bounties (target_uuid, target_name, amount_cents, updated_at) VALUES (?, ?, ?, ?) ON CONFLICT(target_uuid) DO UPDATE SET amount_cents = amount_cents + excluded.amount_cents, target_name = excluded.target_name, updated_at = excluded.updated_at";
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, targetUuid.toString());
            ps.setString(2, targetName);
            ps.setLong(3, cents);
            ps.setLong(4, System.currentTimeMillis());
            ps.executeUpdate();
            return true;
        } catch (SQLException e) {
            return false;
        }
    }

    public List<BountyEntry> getActiveBounties() {
        List<BountyEntry> list = new ArrayList<>();
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("SELECT target_uuid, target_name, amount_cents FROM bounties WHERE amount_cents > 0 ORDER BY amount_cents DESC");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                list.add(new BountyEntry(UUID.fromString(rs.getString(1)), rs.getString(2), rs.getLong(3)));
            }
        } catch (SQLException ignored) {}
        return list;
    }

    @EventHandler
    public void onPlayerKill(PlayerDeathEvent event) {
        Player victim = event.getEntity();
        killStreaks.remove(victim.getUniqueId());
        Player killer = victim.getKiller();

        // PvE Death Coordinates (Newbie-Friendly — strictly skipped on PvP deaths or combat-tagged deaths!)
        if (killer == null || killer.equals(victim)) {
            boolean inPvpCombat = combat != null && combat.isInCombat(victim.getUniqueId());
            if (!inPvpCombat && plugin.getConfig().getBoolean("pve-death-coords.enabled", true)) {
                Location dl = victim.getLocation();
                victim.sendMessage(GuiTheme.mm(
                        GuiTheme.ACCENT + "<bold>☠ PvE DEATH COORDS:</bold> "
                        + GuiTheme.MUTED + "You died at <white>" + dl.getBlockX() + ", " + dl.getBlockY() + ", " + dl.getBlockZ()
                        + GuiTheme.MUTED + " in <white>" + prettyWorld(dl.getWorld().getName()) + GuiTheme.MUTED + " — hurry back for your gear!"
                ));
            }
            if (settings != null && event.deathMessage() != null) {
                Component msg = event.deathMessage();
                event.deathMessage(null);
                for (Player online : Bukkit.getOnlinePlayers()) {
                    if (online.equals(victim) || settings.isEnabled(online.getUniqueId(), SettingsService.Toggle.DEATH_MESSAGES)) {
                        online.sendMessage(msg);
                    }
                }
            }
            return;
        }

        // Cosmetic Kill Effect + Custom Kill Message Theme (100% Non-P2W!)
        if (cosmetics != null) {
            cosmetics.playKillEffect(killer, victim.getLocation());
        }
        if (plugin.getConfig().getBoolean("kill-streaks.clip-death-messages", true)) {
            String weapon = killer.getInventory().getItemInMainHand().getType().isAir()
                    ? "their bare hands"
                    : killer.getInventory().getItemInMainHand().getType().name().toLowerCase().replace('_', ' ');
            String themed = cosmetics != null
                    ? cosmetics.formatThemedKillMessage(killer, victim, weapon)
                    : (GuiTheme.UNSTABLE + "☠ <white>" + killer.getName() + " " + GuiTheme.MUTED + CLIP_VERBS[random.nextInt(CLIP_VERBS.length)]
                    + " <white>" + victim.getName() + GuiTheme.MUTED + " with " + GuiTheme.GOLD + weapon + GuiTheme.MUTED + "!");
            Component deathComp = GuiTheme.mm(themed);
            if (settings != null) {
                event.deathMessage(null);
                for (Player online : Bukkit.getOnlinePlayers()) {
                    if (online.equals(victim) || online.equals(killer)
                            || settings.isEnabled(online.getUniqueId(), SettingsService.Toggle.DEATH_MESSAGES)) {
                        online.sendMessage(deathComp);
                    }
                }
            } else {
                event.deathMessage(deathComp);
            }
        }

        claimBountyFor(killer, victim);

        // Escalating Kill-Streak Auto-Bounties (3, 5, 10 kills)
        if (plugin.getConfig().getBoolean("kill-streaks.enabled", true)) {
            int streak = killStreaks.merge(killer.getUniqueId(), 1, Integer::sum);
            long autoCents = 0L;
            if (streak == 3) autoCents = MoneyUtil.parseCents(plugin.getConfig().getString("kill-streaks.bounty-at-3", "5000.00"));
            else if (streak == 5) autoCents = MoneyUtil.parseCents(plugin.getConfig().getString("kill-streaks.bounty-at-5", "15000.00"));
            else if (streak == 10) autoCents = MoneyUtil.parseCents(plugin.getConfig().getString("kill-streaks.bounty-at-10", "50000.00"));
            if (autoCents > 0) {
                addSystemBounty(killer, autoCents, streak + "x Kill Streak");
            }
        }
    }

    public void claimBountyFor(Player killer, Player victim) {
        if (killer == null || victim == null || killer.equals(victim)) return;

        synchronized (lock) {
            long reward = 0L;
            try (Connection c = db.getConnection()) {
                try (PreparedStatement sel = c.prepareStatement("SELECT amount_cents FROM bounties WHERE target_uuid = ?")) {
                    sel.setString(1, victim.getUniqueId().toString());
                    try (ResultSet rs = sel.executeQuery()) {
                        if (rs.next()) reward = rs.getLong(1);
                    }
                }
                if (reward <= 0) return;
                try (PreparedStatement del = c.prepareStatement("DELETE FROM bounties WHERE target_uuid = ?")) {
                    del.setString(1, victim.getUniqueId().toString());
                    del.executeUpdate();
                }
            } catch (SQLException ignored) {
                return;
            }
            economy.deposit(killer.getUniqueId(), reward, "bounty:claim:" + victim.getName());
            if (milestones != null) milestones.recordBountyClaim(killer);
            victim.getWorld().strikeLightningEffect(victim.getLocation());
            String fmt = MoneyUtil.format(economy.symbol(), reward);
            Bukkit.broadcast(GuiTheme.mm(GuiTheme.GOLD + "<bold>☠ BOUNTY CLAIMED!</bold> <white>" + killer.getName()
                    + GuiTheme.MUTED + " eliminated <white>" + victim.getName()
                    + GuiTheme.MUTED + " for " + GuiTheme.SUCCESS + fmt + GuiTheme.MUTED + "!"));
            if (discord != null) {
                discord.sendEmbed(DiscordBridge.Channel.EVENTS,
                        "☠ PvP Bounty Claimed!",
                        "**" + killer.getName() + "** hunted down **" + victim.getName() + "** and claimed **" + fmt + "**!",
                        15105570);
            }
        }
    }
}
