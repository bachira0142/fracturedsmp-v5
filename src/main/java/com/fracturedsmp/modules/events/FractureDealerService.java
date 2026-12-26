package com.fracturedsmp.modules.events;

import com.fracturedsmp.core.bossbar.BossBarAnnouncer;
import com.fracturedsmp.core.integrations.DiscordBridge;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.core.ui.MenuManager;
import com.fracturedsmp.core.ui.ReactiveMenu;
import com.fracturedsmp.economy.EconomyService;
import com.fracturedsmp.economy.MoneyUtil;
import com.fracturedsmp.modules.crates.CratesHubMenu;
import com.fracturedsmp.modules.crates.CratesService;
import com.fracturedsmp.modules.mailbox.MailboxService;
import com.fracturedsmp.modules.unstable.UnstableModule;
import com.fracturedsmp.modules.zones.ZoneService;
import net.kyori.adventure.bossbar.BossBar;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.WanderingTrader;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

public final class FractureDealerService implements Listener {
    public static final class DealerItem {
        public final String id;
        public final String display;
        public final Material icon;
        public final long priceCents;
        public int stock;
        public final String description;

        public DealerItem(String id, String display, Material icon, long priceCents, int stock, String description) {
            this.id = id;
            this.display = display;
            this.icon = icon;
            this.priceCents = priceCents;
            this.stock = stock;
            this.description = description;
        }
    }

    private final Plugin plugin;
    private final MenuManager menuManager;
    private final EconomyService economy;
    private final MailboxService mailbox;
    private final ZoneService zones;
    private final UnstableModule unstable;
    private final BossBarAnnouncer announcer;
    private final DiscordBridge discord;
    private CratesService crates;
    private final NamespacedKey dealerKey;
    private final NamespacedKey crateKeyPdc;
    private final Random random = new Random();

    private volatile UUID activeDealerUuid;
    private volatile Location activeDealerLoc;
    private volatile long despawnAt;
    private final List<DealerItem> currentStock = new ArrayList<>();
    private BukkitTask autoSpawnTask;
    private BukkitTask despawnTask;

    public FractureDealerService(
            Plugin plugin, MenuManager menuManager, EconomyService economy, MailboxService mailbox,
            ZoneService zones, UnstableModule unstable, BossBarAnnouncer announcer, DiscordBridge discord
    ) {
        this.plugin = plugin;
        this.menuManager = menuManager;
        this.economy = economy;
        this.mailbox = mailbox;
        this.zones = zones;
        this.unstable = unstable;
        this.announcer = announcer;
        this.discord = discord;
        this.dealerKey = new NamespacedKey(plugin, "fracture_dealer_npc");
        this.crateKeyPdc = new NamespacedKey(plugin, "fracture_crate_key");
    }

    public void start() {
        long hours = Math.max(1L, plugin.getConfig().getLong("fracture-dealer.spawn-interval-hours", 6L));
        long ticks = hours * 72_000L;
        autoSpawnTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (!plugin.getConfig().getBoolean("fracture-dealer.enabled", true)) return;
            if (Bukkit.getOnlinePlayers().size() >= plugin.getConfig().getInt("fracture-dealer.min-players-online", 1)) {
                spawnDealer(null);
            }
        }, ticks, ticks);
    }

    public void shutdown() {
        if (autoSpawnTask != null) { autoSpawnTask.cancel(); autoSpawnTask = null; }
        despawnDealer(false);
    }

    public void setCrates(CratesService crates) { this.crates = crates; }

    public Location getActiveLocation() { return activeDealerLoc; }
    public long remainingSeconds() {
        return activeDealerUuid == null ? 0L : Math.max(0L, (despawnAt - System.currentTimeMillis()) / 1000L);
    }

    public ItemStack createCrateKey(int amount) {
        if (crates != null) return crates.createKey("relic", amount);
        ItemStack key = new ItemStack(Material.TRIPWIRE_HOOK, Math.max(1, amount));
        key.editMeta(meta -> {
            meta.displayName(GuiTheme.mm(GuiTheme.UNSTABLE + "<bold>🗝 Fracture Relic Crate Key</bold>"));
            meta.lore(List.of(
                    GuiTheme.mm(GuiTheme.MUTED + "Right-click anywhere to unbox high-tier SMP loot!"),
                    GuiTheme.mm(GuiTheme.GOLD + "Contains Totems, Netherite, Crystals, or Cash!")
            ));
            meta.setEnchantmentGlintOverride(true);
            meta.getPersistentDataContainer().set(crateKeyPdc, PersistentDataType.BYTE, (byte) 1);
        });
        return key;
    }

    public Location spawnDealer(Location forcedLoc) {
        despawnDealer(false);
        Location loc = forcedLoc;
        if (loc == null) {
            World w = Bukkit.getWorlds().isEmpty() ? null : Bukkit.getWorlds().getFirst();
            if (w == null) return null;
            Location origin = w.getSpawnLocation();
            for (int tries = 0; tries < 25; tries++) {
                double angle = random.nextDouble() * Math.PI * 2.0;
                double dist = 150.0 + random.nextDouble() * 850.0;
                int x = (int) Math.round(origin.getX() + Math.cos(angle) * dist);
                int z = (int) Math.round(origin.getZ() + Math.sin(angle) * dist);
                int y = w.getHighestBlockYAt(x, z);
                Location cand = new Location(w, x + 0.5, y + 1.0, z + 0.5);
                if (zones.getZoneTypeAt(cand) == ZoneService.ZoneType.SAFEZONE) continue;
                loc = cand;
                break;
            }
        }
        if (loc == null || loc.getWorld() == null) return null;

        long stayMins = Math.max(3L, plugin.getConfig().getLong("fracture-dealer.stay-minutes", 15L));
        this.despawnAt = System.currentTimeMillis() + (stayMins * 60_000L);
        this.activeDealerLoc = loc.clone();

        currentStock.clear();
        currentStock.add(new DealerItem("sharp6", "<#ef4444><bold>Illegal Sharpness VI Book</bold>", Material.ENCHANTED_BOOK, 300_000_00L, 2, "Exceeds vanilla enchantment cap!"));
        currentStock.add(new DealerItem("eff6", "<#38bdf8><bold>Illegal Efficiency VI Book</bold>", Material.ENCHANTED_BOOK, 250_000_00L, 2, "Ultra-fast obsidian & raid mining!"));
        currentStock.add(new DealerItem("invis_elixir", "<#c084fc><bold>Phantom Invisibility Elixir</bold>", Material.POTION, 85_000_00L, 4, "8 minutes of Stealth + Speed II."));
        currentStock.add(new DealerItem("tracker", "<gradient:#38bdf8:#ef4444><bold>Player Tracker Compass</bold></gradient>", Material.RECOVERY_COMPASS, 100_000_00L, 3, "Locks onto nearest player within 500m."));
        currentStock.add(new DealerItem("crate_key", "<gradient:#fbbf24:#f43f5e><bold>Fracture Relic Crate Key</bold></gradient>", Material.TRIPWIRE_HOOK, 150_000_00L, 3, "Right-click to unbox rare loot!"));

        WanderingTrader trader = loc.getWorld().spawn(loc, WanderingTrader.class, wt -> {
            wt.customName(GuiTheme.mm(GuiTheme.UNSTABLE + "<bold>☠ FRACTURE DEALER</bold> " + GuiTheme.GOLD + "(Limited Stock)"));
            wt.setCustomNameVisible(true);
            wt.setInvulnerable(true);
            wt.setAI(false);
            wt.setGlowing(true);
            wt.setPersistent(true);
            wt.getPersistentDataContainer().set(dealerKey, PersistentDataType.BYTE, (byte) 1);
        });
        this.activeDealerUuid = trader.getUniqueId();
        loc.getWorld().strikeLightningEffect(loc);

        String coords = loc.getBlockX() + ", " + loc.getBlockY() + ", " + loc.getBlockZ();
        Bukkit.broadcast(GuiTheme.mm(
                GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━\n"
                + GuiTheme.UNSTABLE + "<bold>☠ THE FRACTURE DEALER HAS APPEARED!</bold>\n"
                + GuiTheme.MUTED + "Coordinates: <white>" + coords + GuiTheme.MUTED + " (" + loc.getWorld().getName() + ")\n"
                + GuiTheme.GOLD + "Limited illegal stock vanishes in " + stayMins + " minutes!\n"
                + GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"
        ));
        announcer.broadcastTimed(GuiTheme.UNSTABLE + "<bold>☠ FRACTURE DEALER AT " + coords + " (" + stayMins + "m)</bold>", BossBar.Color.PURPLE, 15);
        if (discord != null) {
            discord.sendEmbed(DiscordBridge.Channel.EVENTS,
                    "☠ Wandering Fracture Dealer Spawned!",
                    "Limited-stock illegal enchants, Tracker Compasses & Crate Keys at **" + coords + "** (" + loc.getWorld().getName() + ") for **" + stayMins + " minutes**!",
                    10181046);
        }

        despawnTask = Bukkit.getScheduler().runTaskLater(plugin, () -> despawnDealer(true), stayMins * 1200L);
        return loc;
    }

    public void despawnDealer(boolean announce) {
        if (despawnTask != null) { despawnTask.cancel(); despawnTask = null; }
        UUID id = activeDealerUuid;
        activeDealerUuid = null;
        activeDealerLoc = null;
        if (id != null) {
            Entity e = Bukkit.getEntity(id);
            if (e != null) e.remove();
            if (announce) {
                Bukkit.broadcast(GuiTheme.mm(GuiTheme.MUTED + "☠ The Fracture Dealer vanished back into the Void..."));
            }
        }
    }

    @EventHandler
    public void onDealerInteract(PlayerInteractEntityEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        if (!event.getRightClicked().getPersistentDataContainer().has(dealerKey, PersistentDataType.BYTE)) return;
        event.setCancelled(true);
        menuManager.openRoot(event.getPlayer(), new DealerShopMenu(menuManager));
    }

    @EventHandler
    public void onCrateKeyUse(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        if (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        ItemStack item = event.getItem();
        if (item == null || !item.hasItemMeta() || !item.getItemMeta().getPersistentDataContainer().has(crateKeyPdc, PersistentDataType.BYTE)) return;

        event.setCancelled(true);
        Player p = event.getPlayer();
        if (p.isSneaking()) {
            if (crates != null) menuManager.openRoot(p, new CratesHubMenu(menuManager, crates));
            return;
        }
        if (item.getAmount() > 1) item.setAmount(item.getAmount() - 1);
        else p.getInventory().setItemInMainHand(null);

        int roll = random.nextInt(100);
        String rewardLabel;
        if (roll < 20) {
            mailbox.deliverOrMail(p, new ItemStack(Material.TOTEM_OF_UNDYING, 2), "Fracture Crate");
            rewardLabel = "2x Totem of Undying";
        } else if (roll < 40) {
            mailbox.deliverOrMail(p, new ItemStack(Material.NETHERITE_INGOT, 2), "Fracture Crate");
            rewardLabel = "2x Netherite Ingot";
        } else if (roll < 60) {
            mailbox.deliverOrMail(p, new ItemStack(Material.END_CRYSTAL, 16), "Fracture Crate");
            rewardLabel = "16x End Crystals";
        } else if (roll < 80) {
            mailbox.deliverOrMail(p, new ItemStack(Material.ENCHANTED_GOLDEN_APPLE, 2), "Fracture Crate");
            rewardLabel = "2x Enchanted Golden Apples";
        } else {
            long cash = 75_000_00L;
            economy.deposit(p.getUniqueId(), cash, "crate:jackpot");
            rewardLabel = MoneyUtil.format(economy.symbol(), cash) + " Cash Jackpot";
        }

        p.getWorld().spawnParticle(Particle.FIREWORK, p.getLocation().add(0, 1.2, 0), 25, 0.5, 0.5, 0.5, 0.1);
        p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 1.1f);
        p.sendMessage(GuiTheme.mm(GuiTheme.UNSTABLE + "<bold>🗝 FRACTURE CRATE!</bold> " + GuiTheme.MUTED + "You won <white>" + rewardLabel + GuiTheme.MUTED + "!"));
    }

    private ItemStack buildContrabandReward(String id) {
        return switch (id) {
            case "sharp6" -> {
                ItemStack b = new ItemStack(Material.ENCHANTED_BOOK);
                b.editMeta(EnchantmentStorageMeta.class, m -> {
                    m.addStoredEnchant(Enchantment.SHARPNESS, 6, true);
                    m.displayName(GuiTheme.mm("<#ef4444><bold>Illegal Sharpness VI Book</bold>"));
                });
                yield b;
            }
            case "eff6" -> {
                ItemStack b = new ItemStack(Material.ENCHANTED_BOOK);
                b.editMeta(EnchantmentStorageMeta.class, m -> {
                    m.addStoredEnchant(Enchantment.EFFICIENCY, 6, true);
                    m.displayName(GuiTheme.mm("<#38bdf8><bold>Illegal Efficiency VI Book</bold>"));
                });
                yield b;
            }
            case "invis_elixir" -> {
                ItemStack pot = new ItemStack(Material.POTION);
                pot.editMeta(PotionMeta.class, m -> {
                    m.displayName(GuiTheme.mm("<#c084fc><bold>Phantom Invisibility Elixir</bold>"));
                    m.addCustomEffect(new PotionEffect(PotionEffectType.INVISIBILITY, 9600, 0), true);
                    m.addCustomEffect(new PotionEffect(PotionEffectType.SPEED, 9600, 1), true);
                });
                yield pot;
            }
            case "tracker" -> unstable.createTrackerCompassItem();
            default -> createCrateKey(1);
        };
    }

    private final class DealerShopMenu extends ReactiveMenu {
        DealerShopMenu(MenuManager manager) {
            super(manager, 3, GuiTheme.mm(GuiTheme.UNSTABLE + "<bold>☠ Fracture Dealer (Limited)</bold>"));
        }

        @Override
        public void render(Player viewer) {
            fillBorder(GuiTheme.borderDark());
            int[] slots = {11, 12, 13, 14, 15};
            String sym = economy.symbol();
            for (int i = 0; i < Math.min(slots.length, currentStock.size()); i++) {
                DealerItem item = currentStock.get(i);
                boolean inStock = item.stock > 0;
                setSlot(slots[i], GuiTheme.button(
                        inStock ? item.icon : Material.BARRIER,
                        item.display,
                        inStock,
                        GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━",
                        GuiTheme.MUTED + item.description,
                        GuiTheme.MUTED + "Price: " + GuiTheme.GOLD + MoneyUtil.format(sym, item.priceCents),
                        GuiTheme.MUTED + "Stock Left: " + (inStock ? GuiTheme.SUCCESS + item.stock + " remaining" : GuiTheme.DANGER + "SOLD OUT"),
                        GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━",
                        inStock ? GuiTheme.ACCENT + "▸ Click to buy contraband" : GuiTheme.DANGER + "Out of stock!"
                ), e -> {
                    if (item.stock <= 0) {
                        playError(viewer);
                        return;
                    }
                    if (!economy.withdraw(viewer.getUniqueId(), item.priceCents, "dealer:" + item.id)) {
                        playError(viewer);
                        viewer.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Insufficient balance!"));
                        return;
                    }
                    item.stock--;
                    mailbox.deliverOrMail(viewer, buildContrabandReward(item.id), "Fracture Dealer");
                    playPurchase(viewer);
                    viewer.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "Purchased " + item.display + GuiTheme.SUCCESS + " from the Fracture Dealer!"));
                    refresh(viewer);
                });
            }
            setSlot(18, GuiTheme.backButton(false), e -> Bukkit.getScheduler().runTask(plugin, () -> viewer.closeInventory()));
        }
    }
}
