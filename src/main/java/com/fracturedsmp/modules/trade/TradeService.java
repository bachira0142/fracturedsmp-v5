package com.fracturedsmp.modules.trade;

import com.fracturedsmp.core.combat.CombatTagService;
import com.fracturedsmp.core.config.SoundProfile;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.economy.EconomyService;
import com.fracturedsmp.economy.MoneyUtil;
import com.fracturedsmp.modules.mailbox.MailboxService;
import com.fracturedsmp.modules.settings.SettingsService;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class TradeService implements Listener {
    private static final int[] LEFT_SLOTS = {
            0, 1, 2, 3,
            9, 10, 11, 12,
            18, 19, 20, 21,
            27, 28, 29, 30
    };
    private static final int[] RIGHT_SLOTS = {
            5, 6, 7, 8,
            14, 15, 16, 17,
            23, 24, 25, 26,
            32, 33, 34, 35
    };
    private static final Set<Integer> LEFT_SET = Set.of(0, 1, 2, 3, 9, 10, 11, 12, 18, 19, 20, 21, 27, 28, 29, 30);

    public record TradeRequest(UUID sender, String senderName, long expiresAt) {}

    private static final class TradeHolder implements InventoryHolder {
        final TradeSession session;
        final boolean isPlayer1;
        Inventory inv;

        TradeHolder(TradeSession session, boolean isPlayer1) {
            this.session = session;
            this.isPlayer1 = isPlayer1;
        }

        @Override
        public Inventory getInventory() { return inv; }
    }

    private final class TradeSession {
        final UUID p1Id;
        final UUID p2Id;
        final String p1Name;
        final String p2Name;
        final TradeHolder h1;
        final TradeHolder h2;
        final ItemStack[] items1 = new ItemStack[16];
        final ItemStack[] items2 = new ItemStack[16];
        long cash1 = 0L;
        long cash2 = 0L;
        boolean ready1 = false;
        boolean ready2 = false;
        int countdown = -1;
        BukkitTask countdownTask;
        boolean closed = false;

        TradeSession(Player p1, Player p2) {
            this.p1Id = p1.getUniqueId();
            this.p2Id = p2.getUniqueId();
            this.p1Name = p1.getName();
            this.p2Name = p2.getName();
            this.h1 = new TradeHolder(this, true);
            this.h2 = new TradeHolder(this, false);
            this.h1.inv = Bukkit.createInventory(h1, 54, GuiTheme.mm(GuiTheme.PRIMARY + "<bold>Safe Trade</bold> <#475569>↔ <white>" + p2Name));
            this.h2.inv = Bukkit.createInventory(h2, 54, GuiTheme.mm(GuiTheme.PRIMARY + "<bold>Safe Trade</bold> <#475569>↔ <white>" + p1Name));
        }

        void openBoth(Player p1, Player p2) {
            renderBoth();
            p1.openInventory(h1.inv);
            p2.openInventory(h2.inv);
            sounds.play(p1, SoundProfile.Cue.OPEN);
            sounds.play(p2, SoundProfile.Cue.OPEN);
        }

        void cancelCountdown() {
            if (countdownTask != null) {
                countdownTask.cancel();
                countdownTask = null;
            }
            countdown = -1;
            ready1 = false;
            ready2 = false;
        }

        void renderBoth() {
            renderView(h1.inv, true);
            renderView(h2.inv, false);
        }

        private void renderView(Inventory inv, boolean viewAsP1) {
            ItemStack[] mine = viewAsP1 ? items1 : items2;
            ItemStack[] theirs = viewAsP1 ? items2 : items1;
            long myCash = viewAsP1 ? cash1 : cash2;
            long theirCash = viewAsP1 ? cash2 : cash1;
            boolean myReady = viewAsP1 ? ready1 : ready2;
            boolean theirReady = viewAsP1 ? ready2 : ready1;
            String partnerName = viewAsP1 ? p2Name : p1Name;
            String sym = economy.symbol();

            // Render trade item slots (mine on left, partner on right)
            for (int i = 0; i < 16; i++) {
                inv.setItem(LEFT_SLOTS[i], mine[i] == null ? null : mine[i].clone());
                inv.setItem(RIGHT_SLOTS[i], theirs[i] == null ? null : theirs[i].clone());
            }

            // Center divider column (4, 13, 22, 31, 40, 49)
            ItemStack div = GuiTheme.filler(countdown > 0 ? Material.LIME_STAINED_GLASS_PANE : Material.BLACK_STAINED_GLASS_PANE);
            for (int s : new int[]{4, 13, 22, 31, 40}) inv.setItem(s, div);

            // Bottom separator row (36..44)
            ItemStack bar = GuiTheme.filler(Material.GRAY_STAINED_GLASS_PANE);
            for (int s = 36; s <= 44; s++) {
                if (s != 40) inv.setItem(s, bar);
            }

            // My Controls (slots 45..48)
            inv.setItem(45, GuiTheme.button(
                    myReady ? Material.LIME_WOOL : Material.RED_WOOL,
                    myReady ? GuiTheme.SUCCESS + "<bold>✔ READY (Click to Unready)</bold>" : GuiTheme.GOLD + "<bold>Click to Lock In & Ready</bold>",
                    myReady,
                    GuiTheme.MUTED + "Your Cash Offer: " + GuiTheme.GOLD + MoneyUtil.format(sym, myCash),
                    GuiTheme.MUTED + "Both players must Ready for 3s countdown."
            ));
            inv.setItem(46, GuiTheme.button(Material.GOLD_NUGGET, GuiTheme.GOLD + "+$1,000 Cash", false,
                    GuiTheme.MUTED + "Add $1,000 to your trade offer.",
                    GuiTheme.MUTED + "Current: " + GuiTheme.GOLD + MoneyUtil.format(sym, myCash)));
            inv.setItem(47, GuiTheme.button(Material.GOLD_INGOT, GuiTheme.GOLD + "+$10,000 Cash", false,
                    GuiTheme.MUTED + "Add $10,000 to your trade offer.",
                    GuiTheme.MUTED + "Current: " + GuiTheme.GOLD + MoneyUtil.format(sym, myCash)));
            inv.setItem(48, GuiTheme.button(Material.GOLD_BLOCK, GuiTheme.GOLD + "+$50,000 Cash", false,
                    GuiTheme.MUTED + "Left-Click: +$50,000 | Right-Click: Reset Cash",
                    GuiTheme.MUTED + "Current: " + GuiTheme.GOLD + MoneyUtil.format(sym, myCash)));

            // Center Countdown / Cancel Button (49)
            if (countdown > 0) {
                ItemStack cd = GuiTheme.button(Material.CLOCK, GuiTheme.SUCCESS + "<bold>⏳ LOCKING IN: " + countdown + "s</bold>", true,
                        GuiTheme.MUTED + "Trade completes automatically in " + countdown + "s.",
                        GuiTheme.DANGER + "Click to cancel trade safely.");
                cd.setAmount(Math.clamp(countdown, 1, 64));
                inv.setItem(49, cd);
            } else {
                inv.setItem(49, GuiTheme.button(Material.BARRIER, GuiTheme.DANGER + "<bold>✕ Cancel Trade</bold>", false,
                        GuiTheme.MUTED + "Returns all items safely to both players."));
            }

            // Partner Status (slots 50..53)
            inv.setItem(50, GuiTheme.filler(Material.BLACK_STAINED_GLASS_PANE));
            inv.setItem(51, GuiTheme.filler(Material.BLACK_STAINED_GLASS_PANE));
            inv.setItem(52, GuiTheme.button(Material.SUNFLOWER, GuiTheme.ACCENT + partnerName + "'s Cash Offer", theirCash > 0,
                    GuiTheme.GOLD + MoneyUtil.format(sym, theirCash)));
            inv.setItem(53, GuiTheme.button(
                    theirReady ? Material.LIME_WOOL : Material.GRAY_WOOL,
                    theirReady ? GuiTheme.SUCCESS + "<bold>✔ " + partnerName + " IS READY</bold>" : GuiTheme.MUTED + "○ Waiting for " + partnerName,
                    theirReady,
                    GuiTheme.MUTED + "Partner's offered items are shown above."
            ));
        }
    }

    private final Plugin plugin;
    private final EconomyService economy;
    private final MailboxService mailbox;
    private final CombatTagService combat;
    private final SoundProfile sounds;
    private SettingsService settings;

    private final Map<UUID, TradeRequest> pending = new ConcurrentHashMap<>();
    private final Map<UUID, TradeSession> activeSessions = new ConcurrentHashMap<>();

    public TradeService(Plugin plugin, EconomyService economy, MailboxService mailbox, CombatTagService combat, SoundProfile sounds) {
        this.plugin = plugin;
        this.economy = economy;
        this.mailbox = mailbox;
        this.combat = combat;
        this.sounds = sounds;
    }

    public void setSettings(SettingsService settings) { this.settings = settings; }

    public void shutdown() {
        for (TradeSession s : Set.copyOf(activeSessions.values())) {
            abortSession(s, "Server shutting down — trade cancelled safely.");
        }
    }

    public String getPartnerName(UUID uuid) {
        TradeSession s = activeSessions.get(uuid);
        if (s == null) return "None";
        return s.p1Id.equals(uuid) ? s.p2Name : s.p1Name;
    }

    public String sendRequest(Player sender, Player target) {
        if (!plugin.getConfig().getBoolean("trade.enabled", true)) return "Safe trading is disabled.";
        if (sender.equals(target)) return "You cannot trade with yourself.";
        if (settings != null && !settings.isEnabled(target.getUniqueId(), SettingsService.Toggle.TRADE_REQUESTS) && !sender.hasPermission("fractured.staff")) {
            return target.getName() + " has trade requests disabled in /settings.";
        }
        if (combat.isInCombat(sender.getUniqueId()) || combat.isInCombat(target.getUniqueId())) {
            return "Cannot trade while in PvP combat!";
        }
        if (activeSessions.containsKey(sender.getUniqueId()) || activeSessions.containsKey(target.getUniqueId())) {
            return "One of you is already in an active trade.";
        }
        double maxDist = plugin.getConfig().getDouble("trade.max-distance-blocks", 0.0);
        if (maxDist > 0.0 && (!sender.getWorld().equals(target.getWorld()) || sender.getLocation().distanceSquared(target.getLocation()) > maxDist * maxDist)) {
            return "You must be within " + (int) maxDist + " blocks of " + target.getName() + " to trade.";
        }

        pending.put(target.getUniqueId(), new TradeRequest(sender.getUniqueId(), sender.getName(), System.currentTimeMillis() + 60_000L));
        sender.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "Sent a safe trade request to <white>" + target.getName() + GuiTheme.SUCCESS + "!"));
        target.sendMessage(GuiTheme.mm(
                GuiTheme.PRIMARY + "<bold>🤝 TRADE REQUEST!</bold> <white>" + sender.getName()
                + GuiTheme.MUTED + " wants to trade with you! "
                + "<#4ade80><click:run_command:'/trade accept'>[Accept]</click></#4ade80> "
                + "<#f87171><click:run_command:'/trade deny'>[Deny]</click></#f87171>"
        ));
        return null;
    }

    public String respond(Player target, boolean accept) {
        TradeRequest req = pending.remove(target.getUniqueId());
        if (req == null || System.currentTimeMillis() > req.expiresAt()) {
            return "No active trade request to respond to.";
        }
        Player sender = Bukkit.getPlayer(req.sender());
        if (!accept) {
            if (sender != null) sender.sendMessage(GuiTheme.mm(GuiTheme.DANGER + target.getName() + " declined your trade request."));
            target.sendMessage(GuiTheme.mm(GuiTheme.GOLD + "Declined trade from " + req.senderName() + "."));
            return null;
        }
        if (sender == null || !sender.isOnline()) return "Trade requester is no longer online.";
        if (activeSessions.containsKey(sender.getUniqueId()) || activeSessions.containsKey(target.getUniqueId())) {
            return "One of you is already in an active trade.";
        }
        if (combat.isInCombat(sender.getUniqueId()) || combat.isInCombat(target.getUniqueId())) {
            return "Cannot trade while in PvP combat!";
        }

        TradeSession session = new TradeSession(sender, target);
        activeSessions.put(sender.getUniqueId(), session);
        activeSessions.put(target.getUniqueId(), session);
        session.openBoth(sender, target);
        return null;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof TradeHolder holder)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player p)) return;

        TradeSession s = holder.session;
        if (s.closed) return;
        boolean isP1 = holder.isPlayer1;
        int raw = event.getRawSlot();
        ItemStack[] mine = isP1 ? s.items1 : s.items2;

        // Clicking player's own bottom inventory -> add item to next open left trade slot!
        if (raw >= 54) {
            ItemStack clicked = event.getCurrentItem();
            if (clicked == null || clicked.getType().isAir()) return;
            int freeIdx = -1;
            for (int i = 0; i < 16; i++) {
                if (mine[i] == null || mine[i].getType().isAir()) { freeIdx = i; break; }
            }
            if (freeIdx == -1) {
                sounds.play(p, SoundProfile.Cue.ERROR);
                p.sendActionBar(GuiTheme.mm(GuiTheme.DANGER + "Your trade grid is full (16 slots max)."));
                return;
            }
            mine[freeIdx] = clicked.clone();
            event.getClickedInventory().setItem(event.getSlot(), null);
            s.cancelCountdown();
            sounds.play(p, SoundProfile.Cue.CLICK);
            s.renderBoth();
            return;
        }

        // Clicking one of MY 16 left slots -> return item back to my inventory!
        if (LEFT_SET.contains(raw)) {
            int idx = indexOfLeftSlot(raw);
            if (idx >= 0 && mine[idx] != null && !mine[idx].getType().isAir()) {
                ItemStack ret = mine[idx].clone();
                mine[idx] = null;
                mailbox.deliverOrMail(p, ret, "Trade Return");
                s.cancelCountdown();
                sounds.play(p, SoundProfile.Cue.CLICK);
                s.renderBoth();
            }
            return;
        }

        // Controls
        if (raw == 49) {
            abortSession(s, p.getName() + " cancelled the trade.");
            return;
        }
        if (raw == 46 || raw == 47 || raw == 48) {
            long add = raw == 46 ? 100_000L : (raw == 47 ? 1_000_000L : 5_000_000L);
            long curCash = isP1 ? s.cash1 : s.cash2;
            long nextCash = (raw == 48 && event.isRightClick()) ? 0L : (curCash + add);
            if (nextCash > economy.getBalance(p.getUniqueId())) {
                sounds.play(p, SoundProfile.Cue.ERROR);
                p.sendActionBar(GuiTheme.mm(GuiTheme.DANGER + "You do not have enough balance for that cash offer!"));
                return;
            }
            if (isP1) s.cash1 = nextCash;
            else s.cash2 = nextCash;
            s.cancelCountdown();
            sounds.play(p, SoundProfile.Cue.CLICK);
            s.renderBoth();
            return;
        }
        if (raw == 45) {
            if (isP1) s.ready1 = !s.ready1;
            else s.ready2 = !s.ready2;
            sounds.play(p, SoundProfile.Cue.CLICK);
            if (s.ready1 && s.ready2) {
                startCountdown(s);
            } else {
                if (s.countdownTask != null) { s.countdownTask.cancel(); s.countdownTask = null; }
                s.countdown = -1;
            }
            s.renderBoth();
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof TradeHolder) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (!(event.getInventory().getHolder() instanceof TradeHolder holder)) return;
        TradeSession s = holder.session;
        if (!s.closed) {
            abortSession(s, event.getPlayer().getName() + " closed the trade window.");
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTradeDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player p)) return;
        TradeSession s = activeSessions.get(p.getUniqueId());
        if (s != null && !s.closed) abortSession(s, p.getName() + " took damage during trade.");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTradeTeleport(PlayerTeleportEvent event) {
        TradeSession s = activeSessions.get(event.getPlayer().getUniqueId());
        if (s != null && !s.closed) abortSession(s, event.getPlayer().getName() + " teleported during trade.");
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        pending.remove(event.getPlayer().getUniqueId());
        TradeSession s = activeSessions.get(event.getPlayer().getUniqueId());
        if (s != null && !s.closed) {
            abortSession(s, event.getPlayer().getName() + " disconnected.");
        }
    }

    private void startCountdown(TradeSession s) {
        if (s.countdownTask != null) s.countdownTask.cancel();
        s.countdown = Math.clamp(plugin.getConfig().getInt("trade.countdown-seconds", 3), 2, 10);
        s.countdownTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (s.closed) return;
            Player p1 = Bukkit.getPlayer(s.p1Id);
            Player p2 = Bukkit.getPlayer(s.p2Id);
            if (p1 == null || p2 == null || !p1.isOnline() || !p2.isOnline()) {
                abortSession(s, "A player went offline during countdown.");
                return;
            }
            if (s.countdown <= 0) {
                completeTrade(s, p1, p2);
                return;
            }
            p1.playSound(p1.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 0.8f, 1.3f);
            p2.playSound(p2.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 0.8f, 1.3f);
            s.renderBoth();
            s.countdown--;
        }, 0L, 20L);
    }

    private void completeTrade(TradeSession s, Player p1, Player p2) {
        if (s.closed) return;
        s.closed = true;
        if (s.countdownTask != null) { s.countdownTask.cancel(); s.countdownTask = null; }
        activeSessions.remove(s.p1Id);
        activeSessions.remove(s.p2Id);

        // Verify and swap cash atomically first
        if (s.cash1 > 0 && economy.getBalance(s.p1Id) < s.cash1) {
            returnAll(s, p1, p2);
            notifyBoth(p1, p2, GuiTheme.DANGER + "Trade aborted: " + s.p1Name + " no longer had enough funds.");
            closeLater(p1, p2);
            return;
        }
        if (s.cash2 > 0 && economy.getBalance(s.p2Id) < s.cash2) {
            returnAll(s, p1, p2);
            notifyBoth(p1, p2, GuiTheme.DANGER + "Trade aborted: " + s.p2Name + " no longer had enough funds.");
            closeLater(p1, p2);
            return;
        }

        if (s.cash1 > 0) economy.transfer(s.p1Id, s.p2Id, s.cash1, "trade:" + s.p2Name);
        if (s.cash2 > 0) economy.transfer(s.p2Id, s.p1Id, s.cash2, "trade:" + s.p1Name);

        // Deliver items across!
        for (ItemStack it : s.items1) {
            if (it != null && !it.getType().isAir()) mailbox.deliverOrMail(p2, it.clone(), "Trade from " + s.p1Name);
        }
        for (ItemStack it : s.items2) {
            if (it != null && !it.getType().isAir()) mailbox.deliverOrMail(p1, it.clone(), "Trade from " + s.p2Name);
        }

        sounds.play(p1, SoundProfile.Cue.PURCHASE);
        sounds.play(p2, SoundProfile.Cue.PURCHASE);
        String sym = economy.symbol();
        p1.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "<bold>✔ TRADE COMPLETED</bold> " + GuiTheme.MUTED + "with <white>" + s.p2Name
                + (s.cash2 > 0 ? GuiTheme.MUTED + " (Received " + GuiTheme.GOLD + MoneyUtil.format(sym, s.cash2) + GuiTheme.MUTED + ")" : "") + "!"));
        p2.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "<bold>✔ TRADE COMPLETED</bold> " + GuiTheme.MUTED + "with <white>" + s.p1Name
                + (s.cash1 > 0 ? GuiTheme.MUTED + " (Received " + GuiTheme.GOLD + MoneyUtil.format(sym, s.cash1) + GuiTheme.MUTED + ")" : "") + "!"));
        closeLater(p1, p2);
    }

    private void abortSession(TradeSession s, String reason) {
        if (s.closed) return;
        s.closed = true;
        if (s.countdownTask != null) { s.countdownTask.cancel(); s.countdownTask = null; }
        activeSessions.remove(s.p1Id);
        activeSessions.remove(s.p2Id);

        Player p1 = Bukkit.getPlayer(s.p1Id);
        Player p2 = Bukkit.getPlayer(s.p2Id);
        returnAll(s, p1, p2);
        notifyBoth(p1, p2, GuiTheme.GOLD + "🤝 Trade cancelled: " + reason + " All items returned safely.");
        closeLater(p1, p2);
    }

    private void returnAll(TradeSession s, Player p1, Player p2) {
        for (int i = 0; i < 16; i++) {
            if (s.items1[i] != null && !s.items1[i].getType().isAir()) {
                if (p1 != null && p1.isOnline()) mailbox.deliverOrMail(p1, s.items1[i], "Trade Return");
                else mailbox.addMail(s.p1Id, s.items1[i], "Trade Return");
                s.items1[i] = null;
            }
            if (s.items2[i] != null && !s.items2[i].getType().isAir()) {
                if (p2 != null && p2.isOnline()) mailbox.deliverOrMail(p2, s.items2[i], "Trade Return");
                else mailbox.addMail(s.p2Id, s.items2[i], "Trade Return");
                s.items2[i] = null;
            }
        }
    }

    private void notifyBoth(Player p1, Player p2, String mm) {
        if (p1 != null && p1.isOnline()) p1.sendMessage(GuiTheme.mm(mm));
        if (p2 != null && p2.isOnline()) p2.sendMessage(GuiTheme.mm(mm));
    }

    private void closeLater(Player p1, Player p2) {
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (p1 != null && p1.isOnline() && p1.getOpenInventory().getTopInventory().getHolder() instanceof TradeHolder) p1.closeInventory();
            if (p2 != null && p2.isOnline() && p2.getOpenInventory().getTopInventory().getHolder() instanceof TradeHolder) p2.closeInventory();
        });
    }

    private static int indexOfLeftSlot(int raw) {
        for (int i = 0; i < LEFT_SLOTS.length; i++) if (LEFT_SLOTS[i] == raw) return i;
        return -1;
    }
}
