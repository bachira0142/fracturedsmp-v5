package com.fracturedsmp.modules.crates;

import com.fracturedsmp.core.config.SoundProfile;
import com.fracturedsmp.core.integrations.CustomItemBridge;
import com.fracturedsmp.core.integrations.DiscordBridge;
import com.fracturedsmp.core.integrations.ExternalCratesBridge;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.core.ui.MenuManager;
import com.fracturedsmp.economy.EconomyService;
import com.fracturedsmp.economy.MoneyUtil;
import com.fracturedsmp.modules.boosters.BoosterService;
import com.fracturedsmp.modules.mailbox.MailboxService;
import com.fracturedsmp.modules.shards.ShardsService;
import com.fracturedsmp.modules.teams.TeamService;
import com.fracturedsmp.modules.unstable.UnstableModule;
import com.fracturedsmp.storage.DatabaseManager;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.FireworkEffect;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Firework;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.FireworkMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Full Custom Crates Engine (crates.yml):
 *  - Vote Crate, Fracture Relic Crate, Unstable Orbital Crate (Stab/Wither/Nuke!), Cosmetic & Clan Crate
 *  - CS:GO Animated Roulette Unboxing GUI + Instant Shift-Open + Exact % Drop Preview
 *  - Physical Placed Spawn Crate Blocks with 3D TextDisplay Hoverboards (/crate setblock)
 *  - KeyAll events (/crate keyall), ItemsAdder/Nexo/Oraxen custom items, and Discord Mythic Alerts
 */
public final class CratesService implements Listener {
    public enum Rarity {
        COMMON("<#94a3b8>", "COMMON", Color.SILVER),
        RARE("<#38bdf8>", "RARE", Color.AQUA),
        EPIC("<#c084fc>", "EPIC", Color.PURPLE),
        MYTHIC("<gradient:#ff2222:#fbbf24><bold>", "★ MYTHIC ★", Color.ORANGE);

        public final String colorTag;
        public final String label;
        public final Color fireworkColor;

        Rarity(String colorTag, String label, Color fireworkColor) {
            this.colorTag = colorTag;
            this.label = label;
            this.fireworkColor = fireworkColor;
        }
    }

    public enum RewardType { ITEM, UNSTABLE, CASH, SHARDS, CRATE_KEY, CLAN_XP, BOOSTER, COMMAND }

    public record CrateReward(
            String id,
            String display,
            Rarity rarity,
            double weight,
            RewardType type,
            Material icon,
            Material material,
            int amount,
            long cashCents,
            long shards,
            long clanXp,
            String unstableId,
            String crateKeyId,
            String boosterType,
            int durationMins,
            String customItemId,
            String command,
            boolean broadcast
    ) {}

    public record CrateDef(
            String id,
            String display,
            Material icon,
            String description,
            List<CrateReward> rewards,
            double totalWeight
    ) {
        public double chancePercent(CrateReward reward) {
            return totalWeight <= 0.0 ? 0.0 : (reward.weight() * 100.0) / totalWeight;
        }
    }

    private final Plugin plugin;
    private final DatabaseManager db;
    private final MenuManager menuManager;
    private final EconomyService economy;
    private final ShardsService shards;
    private final MailboxService mailbox;
    private final UnstableModule unstable;
    private final TeamService clans;
    private final BoosterService boosters;
    private final CustomItemBridge customItems;
    private final ExternalCratesBridge externalCrates;
    private final DiscordBridge discord;
    private final SoundProfile sounds;

    private final NamespacedKey keyCrateId;
    private final NamespacedKey holoCrateKey;
    private final SecureRandom rng = new SecureRandom();

    private final Map<String, CrateDef> crates = new LinkedHashMap<>();
    private final Map<String, String> placedCrates = new ConcurrentHashMap<>(); // locKey -> crateId
    private final Map<UUID, Integer> openedCountCache = new ConcurrentHashMap<>();

    public CratesService(
            Plugin plugin, DatabaseManager db, MenuManager menuManager,
            EconomyService economy, ShardsService shards, MailboxService mailbox,
            UnstableModule unstable, TeamService clans, BoosterService boosters,
            CustomItemBridge customItems, ExternalCratesBridge externalCrates,
            DiscordBridge discord, SoundProfile sounds
    ) {
        this.plugin = plugin;
        this.db = db;
        this.menuManager = menuManager;
        this.economy = economy;
        this.shards = shards;
        this.mailbox = mailbox;
        this.unstable = unstable;
        this.clans = clans;
        this.boosters = boosters;
        this.customItems = customItems;
        this.externalCrates = externalCrates;
        this.discord = discord;
        this.sounds = sounds;
        this.keyCrateId = new NamespacedKey(plugin, "fractured_crate_key_id");
        this.holoCrateKey = new NamespacedKey(plugin, "fractured_crate_holo");
    }

    public void reload() {
        crates.clear();
        File f = new File(plugin.getDataFolder(), "crates.yml");
        if (!f.exists()) plugin.saveResource("crates.yml", false);
        YamlConfiguration yml = YamlConfiguration.loadConfiguration(f);

        ConfigurationSection root = yml.getConfigurationSection("crates");
        if (root != null) {
            for (String crateId : root.getKeys(false)) {
                ConfigurationSection cs = root.getConfigurationSection(crateId);
                if (cs == null) continue;
                String id = crateId.toLowerCase(Locale.ROOT);
                String display = cs.getString("display", crateId);
                Material icon = Material.matchMaterial(cs.getString("icon", "CHEST"));
                if (icon == null) icon = Material.CHEST;
                String desc = cs.getString("description", "");

                List<CrateReward> rewards = new ArrayList<>();
                double totalW = 0.0;
                ConfigurationSection rSec = cs.getConfigurationSection("rewards");
                if (rSec != null) {
                    for (String rId : rSec.getKeys(false)) {
                        ConfigurationSection rs = rSec.getConfigurationSection(rId);
                        if (rs == null) continue;
                        Rarity rarity;
                        try { rarity = Rarity.valueOf(rs.getString("rarity", "COMMON").toUpperCase(Locale.ROOT)); }
                        catch (IllegalArgumentException ex) { rarity = Rarity.COMMON; }
                        RewardType type;
                        try { type = RewardType.valueOf(rs.getString("type", "ITEM").toUpperCase(Locale.ROOT)); }
                        catch (IllegalArgumentException ex) { type = RewardType.ITEM; }

                        double weight = Math.max(0.1, rs.getDouble("weight", 10.0));
                        Material mat = Material.matchMaterial(rs.getString("material", "DIAMOND"));
                        if (mat == null) mat = Material.DIAMOND;
                        Material rIcon = Material.matchMaterial(rs.getString("icon", mat.name()));
                        if (rIcon == null) rIcon = mat;
                        int amt = Math.max(1, rs.getInt("amount", 1));
                        long cash = Math.max(0L, MoneyUtil.parseCents(rs.getString("cash", "0")));
                        long sh = Math.max(0L, rs.getLong("shards", 0L));
                        long cxp = Math.max(0L, rs.getLong("clan-xp", 0L));

                        rewards.add(new CrateReward(
                                rId,
                                rs.getString("display", rId),
                                rarity,
                                weight,
                                type,
                                rIcon,
                                mat,
                                amt,
                                cash,
                                sh,
                                cxp,
                                rs.getString("unstable-id", ""),
                                rs.getString("crate-key", ""),
                                rs.getString("booster-type", "XP"),
                                Math.max(10, rs.getInt("duration-mins", 60)),
                                rs.getString("custom-item-id", ""),
                                rs.getString("command", ""),
                                rs.getBoolean("broadcast", rarity == Rarity.MYTHIC)
                        ));
                        totalW += weight;
                    }
                }
                crates.put(id, new CrateDef(id, display, icon, desc, rewards, totalW));
            }
        }
        loadPlacedCrates();
    }

    private void loadPlacedCrates() {
        placedCrates.clear();
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("SELECT loc_key, crate_id FROM crate_locations");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                placedCrates.put(rs.getString(1), rs.getString(2).toLowerCase(Locale.ROOT));
            }
        } catch (SQLException ignored) {}
    }

    public Collection<CrateDef> getCrates() { return new ArrayList<>(crates.values()); }
    public CrateDef getCrate(String id) { return id == null ? null : crates.get(id.toLowerCase(Locale.ROOT)); }
    public String backendLabel() { return externalCrates != null ? externalCrates.activeCrateBackend() : "FracturedCrates"; }

    public ItemStack createKey(String crateId, int amount) {
        CrateDef def = getCrate(crateId);
        if (def == null) def = getCrate("relic");
        if (def == null) return new ItemStack(Material.TRIPWIRE_HOOK, Math.max(1, amount));

        String cid = def.id();
        ItemStack key = new ItemStack(Material.TRIPWIRE_HOOK, Math.clamp(amount, 1, 64));
        CrateDef finalDef = def;
        key.editMeta(meta -> {
            meta.displayName(GuiTheme.mm(finalDef.display() + " <white>Key"));
            meta.lore(List.of(
                    GuiTheme.mm(GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━━━━"),
                    GuiTheme.mm(GuiTheme.MUTED + finalDef.description()),
                    GuiTheme.mm(GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━━━━"),
                    GuiTheme.mm(GuiTheme.SUCCESS + "▸ Right-Click: Animated Roulette Unbox!"),
                    GuiTheme.mm(GuiTheme.GOLD + "▸ Shift + Right-Click: Instant Unbox"),
                    GuiTheme.mm(GuiTheme.ACCENT + "▸ Left-Click / /crate: Preview Exact Drops")
            ));
            meta.setEnchantmentGlintOverride(true);
            meta.getPersistentDataContainer().set(keyCrateId, PersistentDataType.STRING, cid);
        });
        return key;
    }

    public String getKeyCrateId(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return null;
        return item.getItemMeta().getPersistentDataContainer().get(keyCrateId, PersistentDataType.STRING);
    }

    public int countKeysInInventory(Player player, String crateId) {
        int total = 0;
        for (ItemStack it : player.getInventory().getStorageContents()) {
            if (crateId.equalsIgnoreCase(getKeyCrateId(it))) {
                total += it.getAmount();
            }
        }
        return total;
    }

    public boolean consumeOneKey(Player player, String crateId) {
        ItemStack[] contents = player.getInventory().getStorageContents();
        for (int i = 0; i < contents.length; i++) {
            ItemStack it = contents[i];
            if (crateId.equalsIgnoreCase(getKeyCrateId(it))) {
                if (it.getAmount() > 1) it.setAmount(it.getAmount() - 1);
                else contents[i] = null;
                player.getInventory().setStorageContents(contents);
                return true;
            }
        }
        return false;
    }

    public void giveKey(Player player, String crateId, int amount) {
        int rem = Math.max(1, amount);
        while (rem > 0) {
            int stack = Math.min(64, rem);
            mailbox.deliverOrMail(player, createKey(crateId, stack), "Crate Key: " + crateId);
            rem -= stack;
        }
    }

    public int keyAll(String crateId, int amount) {
        CrateDef def = getCrate(crateId);
        if (def == null) return 0;
        int count = 0;
        for (Player p : Bukkit.getOnlinePlayers()) {
            giveKey(p, def.id(), amount);
            sounds.play(p, SoundProfile.Cue.PURCHASE);
            count++;
        }
        Bukkit.broadcast(GuiTheme.mm(
                GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━\n"
                + GuiTheme.GOLD + "<bold>🗝 SERVER-WIDE KEYALL!</bold>\n"
                + GuiTheme.MUTED + "All <white>" + count + "</white> online players received <white>" + amount + "x</white> " + def.display() + " <white>Key(s)</white>!\n"
                + GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"
        ));
        return count;
    }

    public static CrateReward rollWeighted(CrateDef crate, double randomUnit) {
        if (crate == null || crate.rewards().isEmpty()) return null;
        double cursor = Math.clamp(randomUnit, 0.0, 0.9999999) * crate.totalWeight();
        for (CrateReward r : crate.rewards()) {
            cursor -= r.weight();
            if (cursor <= 0.0) return r;
        }
        return crate.rewards().getLast();
    }

    public CrateReward rollReward(CrateDef crate) {
        return rollWeighted(crate, rng.nextDouble());
    }

    public void startUnbox(Player player, CrateDef crate, boolean instant) {
        if (crate == null || crate.rewards().isEmpty()) {
            player.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "This crate has no configured rewards."));
            return;
        }
        if (!consumeOneKey(player, crate.id())) {
            sounds.play(player, SoundProfile.Cue.ERROR);
            player.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "You need a " + crate.display() + " <white>Key</white> to open this crate!"));
            return;
        }
        CrateReward winner = rollReward(crate);
        if (winner == null) return;
        if (instant) {
            deliverReward(player, crate, winner);
        } else {
            menuManager.openRoot(player, new CrateRouletteMenu(menuManager, plugin, this, crate, winner));
        }
    }

    public void deliverReward(Player player, CrateDef crate, CrateReward reward) {
        if (player == null || reward == null) return;
        incrementOpenedCount(player.getUniqueId());

        switch (reward.type()) {
            case UNSTABLE -> {
                ItemStack item = unstable.createContrabandItemById(reward.unstableId());
                if (item != null) mailbox.deliverOrMail(player, item, "Crate: " + crate.id());
            }
            case ITEM -> {
                ItemStack item = (customItems != null && reward.customItemId() != null && !reward.customItemId().isBlank())
                        ? customItems.resolve(reward.customItemId()) : null;
                if (item == null) {
                    item = new ItemStack(reward.material(), Math.clamp(reward.amount(), 1, Math.max(1, reward.material().getMaxStackSize())));
                } else {
                    item.setAmount(Math.clamp(reward.amount(), 1, Math.max(1, item.getMaxStackSize())));
                }
                mailbox.deliverOrMail(player, item, "Crate: " + crate.id());
            }
            case CASH -> {
                if (reward.cashCents() > 0) {
                    economy.deposit(player.getUniqueId(), reward.cashCents(), "crate:" + crate.id());
                }
            }
            case SHARDS -> {
                if (reward.shards() > 0) {
                    shards.addShards(player.getUniqueId(), player.getName(), reward.shards(), "crate:" + crate.id());
                }
            }
            case CRATE_KEY -> {
                giveKey(player, reward.crateKeyId(), reward.amount());
            }
            case CLAN_XP -> {
                String clanName = clans.getPlayerTeam(player.getUniqueId());
                if (clanName != null) {
                    clans.addClanXp(clanName, reward.clanXp(), "Crate: " + crate.id());
                } else {
                    // Fallback cash if solo player
                    economy.deposit(player.getUniqueId(), 25_000_00L, "crate:clanxp-fallback");
                    player.sendMessage(GuiTheme.mm(GuiTheme.GOLD + "You aren't in a Clan yet — converted Clan XP into $25,000 Cash!"));
                }
            }
            case BOOSTER -> {
                BoosterService.BoosterType bt = "SELL".equalsIgnoreCase(reward.boosterType())
                        ? BoosterService.BoosterType.SELL : BoosterService.BoosterType.XP;
                boosters.giveBooster(player.getUniqueId(), bt, reward.durationMins());
                player.sendMessage(GuiTheme.mm(GuiTheme.ACCENT + "Activate your booster anytime with <white>/booster activate " + bt.name().toLowerCase(Locale.ROOT)));
            }
            case COMMAND -> {
                if (reward.command() != null && !reward.command().isBlank()) {
                    Bukkit.dispatchCommand(Bukkit.getConsoleSender(), reward.command().replace("{player}", player.getName()));
                }
            }
        }

        if (player.isOnline()) {
            player.playSound(player.getLocation(),
                    reward.rarity() == Rarity.MYTHIC ? Sound.UI_TOAST_CHALLENGE_COMPLETE : Sound.ENTITY_PLAYER_LEVELUP,
                    1.0f, reward.rarity() == Rarity.MYTHIC ? 1.0f : 1.3f);
            player.getWorld().spawnParticle(Particle.FIREWORK, player.getLocation().add(0, 1.3, 0),
                    reward.rarity() == Rarity.MYTHIC ? 40 : 18, 0.5, 0.5, 0.5, 0.12);
            player.sendMessage(GuiTheme.mm(
                    crate.display() + " <#475569>» " + reward.rarity().colorTag + "[" + reward.rarity().label + "] "
                    + reward.display() + GuiTheme.MUTED + "!"
            ));
            if (reward.rarity() == Rarity.MYTHIC) {
                spawnWinFirework(player.getLocation(), reward.rarity().fireworkColor);
            }
        }

        if (reward.broadcast()) {
            Bukkit.broadcast(GuiTheme.mm(
                    GuiTheme.UNSTABLE + "<bold>🗝 CRATE JACKPOT!</bold> <white>" + player.getName()
                    + GuiTheme.MUTED + " unboxed " + reward.display() + GuiTheme.MUTED + " from a " + crate.display() + GuiTheme.MUTED + "!"
            ));
            if (discord != null && reward.rarity() == Rarity.MYTHIC) {
                discord.sendEmbed(DiscordBridge.Channel.EVENTS,
                        "☢ MYTHIC CRATE JACKPOT!",
                        "**" + player.getName() + "** just unboxed **" + stripTags(reward.display())
                                + "** from a **" + stripTags(crate.display()) + "** on `fracturedsmp.mcsh.gg`!",
                        16744256);
            }
        }
    }

    public boolean bindCrateBlock(Location blockLoc, String crateId) {
        CrateDef def = getCrate(crateId);
        if (def == null || blockLoc == null || blockLoc.getWorld() == null) return false;
        String key = locKey(blockLoc);
        placedCrates.put(key, def.id());
        String sql = db.isMysql()
                ? "INSERT INTO crate_locations (loc_key, crate_id) VALUES (?, ?) ON DUPLICATE KEY UPDATE crate_id = VALUES(crate_id)"
                : "INSERT INTO crate_locations (loc_key, crate_id) VALUES (?, ?) ON CONFLICT(loc_key) DO UPDATE SET crate_id = excluded.crate_id";
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, key);
            ps.setString(2, def.id());
            ps.executeUpdate();
        } catch (SQLException ignored) {}
        spawnCrateHoverboard(blockLoc, def);
        return true;
    }

    public boolean unbindCrateBlock(Location blockLoc) {
        if (blockLoc == null || blockLoc.getWorld() == null) return false;
        String key = locKey(blockLoc);
        if (placedCrates.remove(key) == null) return false;
        removeCrateHoverboard(blockLoc, key);
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("DELETE FROM crate_locations WHERE loc_key = ?")) {
            ps.setString(1, key);
            ps.executeUpdate();
        } catch (SQLException ignored) {}
        return true;
    }

    private void spawnCrateHoverboard(Location blockLoc, CrateDef def) {
        String key = locKey(blockLoc);
        removeCrateHoverboard(blockLoc, key);
        Location holo = blockLoc.clone().add(0.5, 1.85, 0.5);
        blockLoc.getWorld().spawn(holo, TextDisplay.class, td -> {
            td.text(GuiTheme.mm(
                    def.display() + "\n"
                    + GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━\n"
                    + GuiTheme.SUCCESS + "Right-Click: <white>Unbox Key\n"
                    + GuiTheme.ACCENT + "Left-Click: <white>Preview Drops %"
            ));
            td.setBillboard(Display.Billboard.CENTER);
            td.setShadowed(true);
            td.setBackgroundColor(Color.fromARGB(165, 15, 23, 42));
            td.getPersistentDataContainer().set(holoCrateKey, PersistentDataType.STRING, key);
        });
    }

    private void removeCrateHoverboard(Location blockLoc, String key) {
        if (blockLoc.getWorld() == null) return;
        for (Entity e : blockLoc.getWorld().getNearbyEntities(blockLoc.clone().add(0.5, 1.8, 0.5), 1.6, 2.2, 1.6)) {
            if (e instanceof TextDisplay td && key.equals(td.getPersistentDataContainer().get(holoCrateKey, PersistentDataType.STRING))) {
                td.remove();
            }
        }
    }

    public int getOpenedCount(UUID uuid) {
        Integer cached = openedCountCache.get(uuid);
        if (cached != null) return cached;
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("SELECT opened_count FROM player_crate_stats WHERE uuid = ?")) {
            ps.setString(1, uuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                int val = rs.next() ? rs.getInt(1) : 0;
                openedCountCache.put(uuid, val);
                return val;
            }
        } catch (SQLException ignored) {
            return 0;
        }
    }

    private void incrementOpenedCount(UUID uuid) {
        openedCountCache.merge(uuid, 1, Integer::sum);
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            String sql = db.isMysql()
                    ? "INSERT INTO player_crate_stats (uuid, opened_count) VALUES (?, 1) ON DUPLICATE KEY UPDATE opened_count = opened_count + 1"
                    : "INSERT INTO player_crate_stats (uuid, opened_count) VALUES (?, 1) ON CONFLICT(uuid) DO UPDATE SET opened_count = opened_count + 1";
            try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
                ps.setString(1, uuid.toString());
                ps.executeUpdate();
            } catch (SQLException ignored) {}
        });
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onCrateInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Player p = event.getPlayer();

        // 1. Interacting with a placed Physical Crate block at Spawn
        Block clicked = event.getClickedBlock();
        if (clicked != null) {
            String boundId = placedCrates.get(locKey(clicked.getLocation()));
            if (boundId != null) {
                CrateDef def = getCrate(boundId);
                if (def != null) {
                    event.setCancelled(true);
                    if (event.getAction() == Action.LEFT_CLICK_BLOCK) {
                        menuManager.openRoot(p, new CrateLootPreviewMenu(menuManager, this, def));
                    } else if (event.getAction() == Action.RIGHT_CLICK_BLOCK) {
                        if (countKeysInInventory(p, def.id()) > 0) {
                            startUnbox(p, def, p.isSneaking());
                        } else {
                            sounds.play(p, SoundProfile.Cue.ERROR);
                            p.sendActionBar(GuiTheme.mm(GuiTheme.DANGER + "Need a " + def.display() + " <white>Key</white>! Left-Click to preview loot."));
                        }
                    }
                    return;
                }
            }
        }

        // 2. Holding a FracturedSMP Crate Key anywhere (Right-Click = Roulette, Shift+Right-Click = Instant, Left-Click = Preview)
        ItemStack hand = event.getItem();
        String keyId = getKeyCrateId(hand);
        if (keyId == null) return;
        CrateDef def = getCrate(keyId);
        if (def == null) return;

        event.setCancelled(true);
        if (event.getAction() == Action.LEFT_CLICK_AIR || event.getAction() == Action.LEFT_CLICK_BLOCK) {
            menuManager.openRoot(p, new CrateLootPreviewMenu(menuManager, this, def));
        } else if (event.getAction() == Action.RIGHT_CLICK_AIR || event.getAction() == Action.RIGHT_CLICK_BLOCK) {
            startUnbox(p, def, p.isSneaking());
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCrateBlockBreak(BlockBreakEvent event) {
        String key = locKey(event.getBlock().getLocation());
        if (!placedCrates.containsKey(key)) return;
        if (!event.getPlayer().hasPermission("fractured.crate.admin")) {
            event.setCancelled(true);
            event.getPlayer().sendActionBar(GuiTheme.mm(GuiTheme.DANGER + "Protected Spawn Crate block!"));
            return;
        }
        unbindCrateBlock(event.getBlock().getLocation());
        event.getPlayer().sendMessage(GuiTheme.mm(GuiTheme.GOLD + "Unbound physical crate block."));
    }

    private void spawnWinFirework(Location loc, Color color) {
        if (loc.getWorld() == null) return;
        loc.getWorld().spawn(loc.clone().add(0, 1.5, 0), Firework.class, fw -> {
            FireworkMeta fm = fw.getFireworkMeta();
            fm.setPower(1);
            fm.addEffect(FireworkEffect.builder().with(FireworkEffect.Type.BALL_LARGE).withColor(color, Color.YELLOW).trail(true).build());
            fw.setFireworkMeta(fm);
        });
    }

    private static String locKey(Location l) {
        return (l.getWorld() == null ? "world" : l.getWorld().getName()) + ":" + l.getBlockX() + ":" + l.getBlockY() + ":" + l.getBlockZ();
    }

    private static String stripTags(String mm) {
        return mm == null ? "" : mm.replaceAll("<[^>]+>", "");
    }
}
