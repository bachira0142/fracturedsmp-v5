package com.fracturedsmp.modules.coinflip;

import com.fracturedsmp.core.config.SoundProfile;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.economy.EconomyService;
import com.fracturedsmp.economy.MoneyUtil;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class CoinflipService implements Listener {
    public record Wager(UUID creatorUuid, String creatorName, long amountCents, long createdAt) {}

    private final Plugin plugin;
    private final EconomyService economy;
    private final SoundProfile sounds;
    private final SecureRandom rng = new SecureRandom();
    private final Map<UUID, Wager> activeWagers = new ConcurrentHashMap<>();

    public CoinflipService(Plugin plugin, EconomyService economy, SoundProfile sounds) {
        this.plugin = plugin;
        this.economy = economy;
        this.sounds = sounds;
    }

    public void shutdown() {
        for (Wager w : List.copyOf(activeWagers.values())) {
            activeWagers.remove(w.creatorUuid());
            economy.deposit(w.creatorUuid(), w.amountCents(), "coinflip:shutdown-refund");
        }
    }

    public List<Wager> listWagers() {
        List<Wager> out = new ArrayList<>(activeWagers.values());
        out.sort(Comparator.comparingLong(Wager::amountCents).reversed());
        return out;
    }

    public String createWager(Player creator, long cents) {
        if (!plugin.getConfig().getBoolean("coinflip.enabled", true)) return "Coinflip is currently disabled.";
        if (activeWagers.containsKey(creator.getUniqueId())) return "You already have an active Coinflip! Cancel it with /cf cancel.";
        long min = Math.max(100L, MoneyUtil.parseCents(plugin.getConfig().getString("coinflip.min-wager", "1000.00")));
        long max = Math.max(min, MoneyUtil.parseCents(plugin.getConfig().getString("coinflip.max-wager", "10000000.00")));
        if (cents < min || cents > max) {
            return "Wager must be between " + MoneyUtil.format(economy.symbol(), min) + " and " + MoneyUtil.format(economy.symbol(), max) + ".";
        }
        if (!economy.withdraw(creator.getUniqueId(), cents, "coinflip:escrow")) {
            return "Insufficient funds for that Coinflip wager.";
        }
        activeWagers.put(creator.getUniqueId(), new Wager(creator.getUniqueId(), creator.getName(), cents, System.currentTimeMillis()));
        sounds.play(creator, SoundProfile.Cue.SUCCESS);
        String fmt = MoneyUtil.format(economy.symbol(), cents);
        creator.sendMessage(GuiTheme.mm(GuiTheme.GOLD + "<bold>🪙 COINFLIP POSTED!</bold> " + GuiTheme.MUTED + "Wager: <white>" + fmt + GuiTheme.MUTED + " — Waiting for an opponent (/cf cancel to refund)."));
        if (cents >= 5_000_000L) {
            Bukkit.broadcast(GuiTheme.mm(GuiTheme.GOLD + "🪙 <white>" + creator.getName() + GuiTheme.MUTED + " posted a high-roller " + GuiTheme.SUCCESS + fmt + GuiTheme.MUTED + " Coinflip! <#38bdf8><click:run_command:'/cf'>[Open /cf]</click></#38bdf8>"));
        }
        return null;
    }

    public String cancelWager(Player creator) {
        Wager removed = activeWagers.remove(creator.getUniqueId());
        if (removed == null) return "You do not have an active Coinflip wager.";
        economy.deposit(creator.getUniqueId(), removed.amountCents(), "coinflip:cancel-refund");
        creator.sendMessage(GuiTheme.mm(GuiTheme.GOLD + "🪙 Cancelled your Coinflip and refunded " + MoneyUtil.format(economy.symbol(), removed.amountCents()) + "."));
        return null;
    }

    public String acceptWager(Player challenger, UUID creatorUuid) {
        if (!plugin.getConfig().getBoolean("coinflip.enabled", true)) return "Coinflip is currently disabled.";
        if (challenger.getUniqueId().equals(creatorUuid)) return "Click /cf cancel to refund your own Coinflip.";

        Wager w = activeWagers.remove(creatorUuid);
        if (w == null) return "That Coinflip was already accepted or cancelled!";

        if (!economy.withdraw(challenger.getUniqueId(), w.amountCents(), "coinflip:match")) {
            activeWagers.putIfAbsent(creatorUuid, w);
            return "You need " + MoneyUtil.format(economy.symbol(), w.amountCents()) + " to match this Coinflip!";
        }

        double taxPct = Math.clamp(plugin.getConfig().getDouble("coinflip.tax-percent", 2.0), 0.0, 25.0);
        long grossPot = Math.multiplyExact(w.amountCents(), 2L);
        long tax = Math.round(grossPot * (taxPct / 100.0));
        long netPayout = Math.max(1L, grossPot - tax);

        boolean creatorWins = rng.nextBoolean();
        UUID winnerId = creatorWins ? w.creatorUuid() : challenger.getUniqueId();
        String winnerName = creatorWins ? w.creatorName() : challenger.getName();
        String loserName = creatorWins ? challenger.getName() : w.creatorName();

        Player p1 = Bukkit.getPlayer(w.creatorUuid());
        Player p2 = challenger;

        // Crisp 3-step suspense animation before payout
        for (int step = 0; step < 3; step++) {
            final int tickStep = step;
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                String flip = (tickStep % 2 == 0) ? w.creatorName() : challenger.getName();
                String bar = GuiTheme.GOLD + "🪙 Flipping coin... <white>" + flip + "...";
                if (p1 != null && p1.isOnline()) {
                    p1.sendActionBar(GuiTheme.mm(bar));
                    p1.playSound(p1.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 0.7f, 1.0f + (tickStep * 0.25f));
                }
                if (p2.isOnline()) {
                    p2.sendActionBar(GuiTheme.mm(bar));
                    p2.playSound(p2.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 0.7f, 1.0f + (tickStep * 0.25f));
                }
            }, step * 10L);
        }

        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            economy.deposit(winnerId, netPayout, "coinflip:win-vs-" + loserName);
            String sym = economy.symbol();
            String msg = GuiTheme.GOLD + "<bold>🪙 COINFLIP RESULT:</bold> <white>" + winnerName
                    + GuiTheme.SUCCESS + " won " + GuiTheme.GOLD + MoneyUtil.format(sym, netPayout)
                    + GuiTheme.MUTED + " against <white>" + loserName + GuiTheme.DARK + " (" + String.format("%.0f%%", taxPct) + " tax)";
            if (netPayout >= 10_000_000L) {
                Bukkit.broadcast(GuiTheme.mm(msg));
            } else {
                if (p1 != null && p1.isOnline()) p1.sendMessage(GuiTheme.mm(msg));
                if (p2.isOnline()) p2.sendMessage(GuiTheme.mm(msg));
            }
            Player winnerOnline = Bukkit.getPlayer(winnerId);
            if (winnerOnline != null && winnerOnline.isOnline()) sounds.play(winnerOnline, SoundProfile.Cue.PURCHASE);
        }, 32L);
        return null;
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Wager w = activeWagers.remove(event.getPlayer().getUniqueId());
        if (w != null) {
            economy.deposit(w.creatorUuid(), w.amountCents(), "coinflip:quit-refund");
        }
    }
}
