package com.fracturedsmp.commands;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.config.SoundProfile;
import com.fracturedsmp.core.security.AuditService;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.core.ui.ServerHubMenu;
import com.fracturedsmp.economy.EconomyService;
import com.fracturedsmp.economy.MoneyUtil;
import com.fracturedsmp.modules.bounty.BountyMenu;
import com.fracturedsmp.modules.cosmetics.CosmeticsMenu;
import com.fracturedsmp.modules.kits.KitsMenu;
import com.fracturedsmp.modules.mailbox.MailboxMenu;
import com.fracturedsmp.modules.market.MarketHubMenu;
import com.fracturedsmp.modules.roles.RoleService;
import com.fracturedsmp.modules.settings.SettingsMenu;
import com.fracturedsmp.modules.settings.SettingsService;
import com.fracturedsmp.modules.staff.FreezeMenu;
import com.fracturedsmp.modules.staff.ServerStatusMenu;
import com.fracturedsmp.modules.staff.StaffMenu;
import com.fracturedsmp.core.perf.TimingRegistry;
import com.fracturedsmp.modules.teams.ClanWarsMenu;
import com.fracturedsmp.modules.teams.TeamMenu;
import com.fracturedsmp.modules.teams.TeamService;
import com.fracturedsmp.modules.teleport.HomeWarpService;
import com.fracturedsmp.modules.teleport.HomesMenu;
import com.fracturedsmp.modules.teleport.WarpsMenu;
import com.fracturedsmp.modules.crates.CrateLootPreviewMenu;
import com.fracturedsmp.modules.crates.CratesHubMenu;
import com.fracturedsmp.modules.crates.CratesService;
import com.fracturedsmp.modules.votes.VoteMenu;
import com.fracturedsmp.modules.votes.VotePartyService;
import com.fracturedsmp.modules.events.FractureEventService;
import com.fracturedsmp.modules.cosmetics.CosmeticsService;
import com.fracturedsmp.economy.EconomyService;
import com.fracturedsmp.modules.analytics.RetentionService;
import com.fracturedsmp.modules.boosters.BoosterService;
import com.fracturedsmp.modules.coinflip.CoinflipMenu;
import com.fracturedsmp.modules.cosmetics.CashCosmeticsMenu;
import com.fracturedsmp.modules.combat.FracturePitService;
import com.fracturedsmp.modules.stats.StatsMenu;
import com.fracturedsmp.modules.enchants.EnchantsMenu;
import com.fracturedsmp.modules.teleport.PlayerWarpService;
import com.fracturedsmp.modules.teleport.PlayerWarpsMenu;
import com.fracturedsmp.modules.world.LootShrineService;
import com.fracturedsmp.modules.world.WorldsMenu;
import org.bukkit.inventory.MenuType;
import com.fracturedsmp.modules.spawners.SpawnerService;
import org.bukkit.inventory.ItemStack;
import com.fracturedsmp.modules.unstable.ArtifactService;
import org.bukkit.entity.EntityType;
import com.fracturedsmp.modules.unstable.BlackMarketMenu;
import com.fracturedsmp.modules.factions.FactionService;
import com.fracturedsmp.modules.factions.WarEventService;
import com.fracturedsmp.modules.areas.Area;
import com.fracturedsmp.modules.shards.ShardsService;
import com.fracturedsmp.modules.zones.ZoneService;
import net.kyori.adventure.bossbar.BossBar;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class FracturedCommands implements CommandExecutor, TabCompleter {
    private final FracturedSMPPlugin plugin;

    public FracturedCommands(FracturedSMPPlugin plugin) {
        this.plugin = plugin;
    }

    private boolean wantsDialog(Player p, String[] args) {
        // Bedrock players (via Floodgate/Geyser) always use Inventory UI so they never get stuck on Java 1.21.11 Dialogs!
        if (plugin.getBedrock().isBedrockPlayer(p)) return false;
        if (args.length >= 1) {
            if (args[0].equalsIgnoreCase("dialog")) return true;
            if (args[0].equalsIgnoreCase("inv") || args[0].equalsIgnoreCase("chest")) return false;
        }
        return plugin.getSettings().getUiMode(p.getUniqueId()) == SettingsService.UiMode.DIALOG;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (sender instanceof Player p && !p.hasPermission("fractured.staff.menu")) {
            if (!plugin.getCommandRateLimiter().allow(p.getUniqueId())) {
                p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Slow down! You are running commands too fast."));
                return true;
            }
        }

        String name = cmd.getName().toLowerCase(Locale.ROOT);
        long startNs = System.nanoTime();
        try {
        switch (name) {
            case "hub" -> {
                if (!(sender instanceof Player p)) return onlyPlayers(sender);
                if (args.length == 0 && plugin.getExternalGui().tryOpenDeluxeMenu(p, "hub")) return true;
                if (wantsDialog(p, args)) plugin.getDialogMenus().openHub(p);
                else plugin.getMenuManager().openRoot(p, new ServerHubMenu(plugin.getMenuManager(), plugin));
                return true;
            }
            case "market" -> {
                if (!(sender instanceof Player p)) return onlyPlayers(sender);
                if (args.length == 0 && plugin.getExternalGui().tryOpenDeluxeMenu(p, "market")) return true;
                if (wantsDialog(p, args)) {
                    plugin.getDialogMenus().openMarketHome(p);
                } else {
                    plugin.getMenuManager().openRoot(p, new MarketHubMenu(plugin.getMenuManager(),
                            plugin.getDynamicMarket(), plugin.getEconomy(), plugin.getAuctions(), plugin.getOrders(),
                            plugin.getMailbox(), plugin.getUnstable(), MarketHubMenu.Tab.ORDERS));
                }
                return true;
            }
            case "ah" -> {
                if (!(sender instanceof Player p)) return onlyPlayers(sender);
                if (args.length >= 2 && args[0].equalsIgnoreCase("sell")) {
                    long buyout = MoneyUtil.parseCents(args[1]);
                    long startBid = args.length >= 3 ? MoneyUtil.parseCents(args[2]) : 0L;
                    String err = plugin.getAuctions().createListing(p, p.getInventory().getItemInMainHand(), buyout, startBid);
                    p.sendMessage(GuiTheme.mm(err == null
                            ? GuiTheme.SUCCESS + "Listed item on Auction House (Buy-Now: " + GuiTheme.GOLD + MoneyUtil.format(plugin.getEconomy().symbol(), buyout) + GuiTheme.SUCCESS + ")"
                            : GuiTheme.DANGER + err));
                    return true;
                }
                plugin.getMenuManager().openRoot(p, new MarketHubMenu(plugin.getMenuManager(),
                        plugin.getDynamicMarket(), plugin.getEconomy(), plugin.getAuctions(), plugin.getOrders(),
                        plugin.getMailbox(), plugin.getUnstable(), MarketHubMenu.Tab.AUCTIONS));
                return true;
            }
            case "orders" -> {
                if (!(sender instanceof Player p)) return onlyPlayers(sender);
                if (args.length >= 1 && args[0].equalsIgnoreCase("quick")) {
                    plugin.getDialogMenus().openQuickOrderPickerDialog(p);
                    return true;
                }
                if (args.length >= 4 && args[0].equalsIgnoreCase("create")) {
                    Material mat = Material.matchMaterial(args[1]);
                    int amount;
                    try { amount = Integer.parseInt(args[2]); } catch (NumberFormatException ex) { amount = -1; }
                    long unit = MoneyUtil.parseCents(args[3]);
                    String err = plugin.getOrders().createOrder(p, mat, amount, unit);
                    p.sendMessage(GuiTheme.mm(err == null
                            ? GuiTheme.SUCCESS + "Created buy order for " + amount + "x " + mat.name() + " @ " + GuiTheme.GOLD + MoneyUtil.format(plugin.getEconomy().symbol(), unit)
                            : GuiTheme.DANGER + err));
                    return true;
                }
                plugin.getMenuManager().openRoot(p, new MarketHubMenu(plugin.getMenuManager(),
                        plugin.getDynamicMarket(), plugin.getEconomy(), plugin.getAuctions(), plugin.getOrders(),
                        plugin.getMailbox(), plugin.getUnstable(), MarketHubMenu.Tab.ORDERS));
                return true;
            }
            case "blackmarket" -> {
                if (args.length >= 1 && args[0].equalsIgnoreCase("restock")) {
                    if (!sender.hasPermission("fractured.unstable.admin")) return noPerm(sender);
                    plugin.getUnstable().restockBlackMarket(true);
                    return true;
                }
                if (!(sender instanceof Player p)) return onlyPlayers(sender);
                if (args.length == 0 && plugin.getExternalGui().tryOpenDeluxeMenu(p, "blackmarket")) return true;
                if (wantsDialog(p, args)) plugin.getDialogMenus().openBlackMarket(p);
                else plugin.getMenuManager().openRoot(p, new BlackMarketMenu(plugin.getMenuManager(), plugin.getUnstable(), plugin.getEconomy()));
                return true;
            }
            case "trade" -> {
                if (!(sender instanceof Player p)) return onlyPlayers(sender);
                if (args.length == 0) { p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Usage: /trade <player | accept | deny>")); return true; }
                if (args[0].equalsIgnoreCase("accept")) {
                    String err = plugin.getTrades().respond(p, true);
                    if (err != null) p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
                    return true;
                }
                if (args[0].equalsIgnoreCase("deny")) {
                    String err = plugin.getTrades().respond(p, false);
                    if (err != null) p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
                    return true;
                }
                Player target = Bukkit.getPlayerExact(args[0]);
                if (target == null || !plugin.getVanishService().canSee(p, target)) {
                    p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Player not online."));
                    return true;
                }
                String err = plugin.getTrades().sendRequest(p, target);
                if (err != null) p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
                return true;
            }
            case "bounty" -> {
                if (!(sender instanceof Player p)) return onlyPlayers(sender);
                if (args.length >= 3 && args[0].equalsIgnoreCase("set")) {
                    OfflinePlayer target = Bukkit.getOfflinePlayer(args[1]);
                    long cents = MoneyUtil.parseCents(args[2]);
                    String err = plugin.getBounties().addBounty(p, target, cents);
                    if (err != null) p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
                    return true;
                }
                plugin.getMenuManager().openRoot(p, new BountyMenu(plugin.getMenuManager(), plugin.getBounties(), plugin.getEconomy()));
                return true;
            }
            case "tag" -> {
                return handleTag(sender, args);
            }
            case "chatcolor" -> {
                if (!(sender instanceof Player p)) return onlyPlayers(sender);
                if (args.length >= 1 && !args[0].equalsIgnoreCase("dialog") && !args[0].equalsIgnoreCase("inv")) {
                    String err = plugin.getCosmetics().setChatColor(p, args[0]);
                    p.sendMessage(GuiTheme.mm(err == null ? GuiTheme.SUCCESS + "Chat color updated!" : GuiTheme.DANGER + err));
                    return true;
                }
                if (wantsDialog(p, args)) plugin.getDialogMenus().openChatColorsDialog(p);
                else plugin.getMenuManager().openRoot(p, new CosmeticsMenu(plugin.getMenuManager(), plugin, CosmeticsMenu.Mode.CHAT_COLORS));
                return true;
            }
            case "spawn" -> {
                if (!(sender instanceof Player p)) return onlyPlayers(sender);
                if (args.length >= 1 && args[0].equalsIgnoreCase("build")) {
                    if (!p.hasPermission("fractured.spawn.manage")) return noPerm(sender);
                    plugin.getSpawn().buildCustomSpawnPlatform(p);
                    plugin.getAudit().log(p.getName(), "SPAWN", "Built custom spawn platform & SafeZone/WarZone");
                    return true;
                }
                plugin.getSpawn().teleportToSpawn(p);
                return true;
            }
            case "setspawn" -> {
                if (!(sender instanceof Player p)) return onlyPlayers(sender);
                if (!p.hasPermission("fractured.spawn.manage")) return noPerm(sender);
                boolean ok = plugin.getSpawn().setSpawn(p.getLocation());
                p.sendMessage(GuiTheme.mm(ok ? GuiTheme.SUCCESS + "Custom server spawn saved at your location!" : GuiTheme.DANGER + "Failed to save spawn."));
                return true;
            }
            case "zone" -> {
                return handleZone(sender, args);
            }
            case "world" -> {
                if (!(sender instanceof Player p)) return onlyPlayers(sender);
                if (!p.hasPermission("fractured.world.tp")) return noPerm(sender);
                if (args.length == 0) {
                    // /world with no arguments teleports directly to the main survival Overworld!
                    String err = plugin.getWorldTeleports().teleportToWorld(p, plugin.getWorldTeleports().getDefaultWorldName(), false);
                    if (err != null) p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
                    return true;
                }
                String sub = args[0].toLowerCase(Locale.ROOT);
                if (sub.equals("list") || sub.equals("gui") || sub.equals("menu")) {
                    plugin.getMenuManager().openRoot(p, new WorldsMenu(plugin.getMenuManager(), plugin));
                    return true;
                }
                if (sub.equals("setspawn")) {
                    if (!p.hasPermission("fractured.world.manage")) return noPerm(sender);
                    boolean ok = plugin.getWorldTeleports().saveWorldSpawn(p.getLocation());
                    p.sendMessage(GuiTheme.mm(ok
                            ? GuiTheme.SUCCESS + "✔ Saved world arrival spawn for <white>" + p.getWorld().getName() + "</white>!"
                            : GuiTheme.DANGER + "Failed to save world spawn."));
                    return true;
                }
                if (sub.equals("create") || sub.equals("load")) {
                    if (!p.hasPermission("fractured.world.manage")) return noPerm(sender);
                    if (args.length < 2) {
                        p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Usage: /world create <name> [NORMAL|NETHER|THE_END|FLAT|VOID]"));
                        return true;
                    }
                    String env = args.length >= 3 ? args[2] : "NORMAL";
                    p.sendMessage(GuiTheme.mm(GuiTheme.GOLD + "⏳ Loading/creating world '" + args[1] + "' (" + env + ")..."));
                    String err = plugin.getWorldTeleports().createOrLoadWorld(args[1], env);
                    p.sendMessage(GuiTheme.mm(err == null
                            ? GuiTheme.SUCCESS + "✔ World '<white>" + args[1] + "</white>' is loaded! Teleport with /world " + args[1]
                            : GuiTheme.DANGER + err));
                    return true;
                }
                // /world <worldName> [targetPlayer]
                if (args.length >= 2 && p.hasPermission("fractured.world.tp.others")) {
                    Player target = Bukkit.getPlayerExact(args[1]);
                    if (target == null) { p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Player '" + args[1] + "' is not online.")); return true; }
                    String err = plugin.getWorldTeleports().teleportToWorld(target, args[0], true);
                    p.sendMessage(GuiTheme.mm(err == null ? GuiTheme.SUCCESS + "Teleported " + target.getName() + " to " + args[0] + "." : GuiTheme.DANGER + err));
                    return true;
                }
                String err = plugin.getWorldTeleports().teleportToWorld(p, args[0], false);
                if (err != null) p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
                return true;
            }
            case "worlds" -> {
                if (!(sender instanceof Player p)) return onlyPlayers(sender);
                if (!p.hasPermission("fractured.world.tp")) return noPerm(sender);
                plugin.getMenuManager().openRoot(p, new WorldsMenu(plugin.getMenuManager(), plugin));
                return true;
            }
            case "mvtp" -> {
                if (args.length == 0) {
                    if (sender instanceof Player p) {
                        if (!p.hasPermission("fractured.world.tp")) return noPerm(sender);
                        plugin.getMenuManager().openRoot(p, new WorldsMenu(plugin.getMenuManager(), plugin));
                    } else {
                        sender.sendMessage("Usage: /mvtp <player> <world>");
                    }
                    return true;
                }
                if (args.length == 1) {
                    if (!(sender instanceof Player p)) return onlyPlayers(sender);
                    if (!p.hasPermission("fractured.world.tp")) return noPerm(sender);
                    String err = plugin.getWorldTeleports().teleportToWorld(p, args[0], false);
                    if (err != null) p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
                    return true;
                }
                // Supports BOTH /mvtp <player> <world> (Multiverse order) AND /mvtp <world> <player>!
                if (!sender.hasPermission("fractured.world.tp.others")) return noPerm(sender);
                Player pFirst = Bukkit.getPlayerExact(args[0]);
                Player pSecond = Bukkit.getPlayerExact(args[1]);
                Player target = pFirst != null ? pFirst : pSecond;
                String worldArg = pFirst != null ? args[1] : args[0];
                if (target == null) {
                    sender.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Target player is not online. Usage: /mvtp <player> <world>"));
                    return true;
                }
                String err = plugin.getWorldTeleports().teleportToWorld(target, worldArg, true);
                sender.sendMessage(GuiTheme.mm(err == null ? GuiTheme.SUCCESS + "Teleported <white>" + target.getName() + GuiTheme.SUCCESS + " to <white>" + worldArg + GuiTheme.SUCCESS + "." : GuiTheme.DANGER + err));
                return true;
            }
            case "rtp" -> {
                if (!(sender instanceof Player p)) return onlyPlayers(sender);
                if (!p.hasPermission("fractured.rtp")) return noPerm(sender);
                plugin.getSpawn().randomTeleport(p, args.length >= 1 ? args[0] : null);
                return true;
            }
            case "back" -> {
                if (!(sender instanceof Player p)) return onlyPlayers(sender);
                plugin.getSpawn().teleportBack(p);
                return true;
            }
            case "fracture" -> {
                return handleFracture(sender, args);
            }
            case "artifact" -> {
                return handleArtifact(sender, args);
            }
            case "grace" -> {
                if (!(sender instanceof Player p)) return onlyPlayers(sender);
                if (args.length >= 1 && args[0].equalsIgnoreCase("disable")) {
                    boolean disabled = plugin.getGrace().disableEarly(p);
                    p.sendMessage(GuiTheme.mm(disabled ? GuiTheme.GOLD + "Disabled your Newbie Grace Period — PvP is now ON!" : GuiTheme.MUTED + "Your Grace Period is already over."));
                    return true;
                }
                if (plugin.getGrace().isProtected(p.getUniqueId())) {
                    p.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "🛡 Grace Period active: <white>" + plugin.getGrace().formattedRemaining(p.getUniqueId())
                            + GuiTheme.MUTED + " left. Run <white>/grace disable" + GuiTheme.MUTED + " to opt into PvP early."));
                } else {
                    p.sendMessage(GuiTheme.mm(GuiTheme.MUTED + "Your Newbie Grace Period has ended. PvP is enabled."));
                }
                return true;
            }
            case "daily" -> {
                if (!(sender instanceof Player p)) return onlyPlayers(sender);
                String err = plugin.getDailyRewards().claimDaily(p);
                if (err != null) p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
                return true;
            }
            case "discordreward" -> {
                if (!(sender instanceof Player p)) return onlyPlayers(sender);
                String err = plugin.getDailyRewards().claimDiscordReward(p);
                if (err != null) p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
                else plugin.getRoles().applyPlayer(p);
                return true;
            }
            case "spawner" -> {
                if (!(sender instanceof Player p)) return onlyPlayers(sender);
                if (args.length >= 2 && args[0].equalsIgnoreCase("buy")) {
                    EntityType et;
                    try { et = EntityType.valueOf(args[1].toUpperCase(Locale.ROOT)); } catch (Exception ex) { et = null; }
                    if (et == null) { p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Unknown mob type.")); return true; }
                    String err = plugin.getSpawners().buySpawner(p, et);
                    if (err != null) p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
                    return true;
                }
                if (wantsDialog(p, args)) {
                    plugin.getDialogMenus().openSpawnerShopDialog(p);
                } else {
                    p.sendMessage(GuiTheme.mm(GuiTheme.GOLD + "<bold>Stackable Spawners (/spawner buy <type>):</bold>"));
                    for (SpawnerService.SpawnerOffer o : plugin.getSpawners().getOffers()) {
                        p.sendMessage(GuiTheme.mm(" - <white>" + o.type().name() + " " + GuiTheme.DARK + "» " + GuiTheme.SUCCESS + MoneyUtil.format(plugin.getEconomy().symbol(), o.priceCents())));
                    }
                }
                return true;
            }
            case "dealer" -> {
                if (args.length >= 1 && args[0].equalsIgnoreCase("spawn")) {
                    if (!sender.hasPermission("fractured.dealer.admin")) return noPerm(sender);
                    Location forced = (args.length >= 2 && args[1].equalsIgnoreCase("here") && sender instanceof Player p) ? p.getLocation() : null;
                    Location spawned = plugin.getDealer().spawnDealer(forced);
                    sender.sendMessage(GuiTheme.mm(spawned != null ? GuiTheme.SUCCESS + "Spawned the Wandering Fracture Dealer!" : GuiTheme.DANGER + "Could not find a valid spawn spot."));
                    return true;
                }
                if (args.length >= 1 && args[0].equalsIgnoreCase("despawn")) {
                    if (!sender.hasPermission("fractured.dealer.admin")) return noPerm(sender);
                    plugin.getDealer().despawnDealer(true);
                    return true;
                }
                Location active = plugin.getDealer().getActiveLocation();
                if (active == null) {
                    sender.sendMessage(GuiTheme.mm(GuiTheme.MUTED + "The Fracture Dealer is currently hidden in the Void (spawns every 6 hours)."));
                } else {
                    long s = plugin.getDealer().remainingSeconds();
                    sender.sendMessage(GuiTheme.mm(GuiTheme.UNSTABLE + "☠ Fracture Dealer is at <white>"
                            + active.getBlockX() + ", " + active.getBlockY() + ", " + active.getBlockZ()
                            + GuiTheme.MUTED + " (" + (s / 60) + "m " + (s % 60) + "s left)!"));
                }
                return true;
            }
            case "refer" -> {
                if (!(sender instanceof Player p)) return onlyPlayers(sender);
                if (args.length == 0 || args[0].equalsIgnoreCase("status")) {
                    p.sendMessage(GuiTheme.mm(plugin.getReferrals().getStatus(p)));
                    p.sendMessage(GuiTheme.mm(GuiTheme.MUTED + "Usage: <white>/refer <friendName></white> — both get $25k + Crate Key at 1h playtime!"));
                    return true;
                }
                String err = plugin.getReferrals().submitReferral(p, args[0]);
                if (err != null) p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
                return true;
            }
            case "duel" -> {
                return handleDuel(sender, args);
            }
            case "killeffect" -> {
                if (!(sender instanceof Player p)) return onlyPlayers(sender);
                if (args.length >= 1) {
                    try {
                        CosmeticsService.KillEffect ke = CosmeticsService.KillEffect.valueOf(args[0].toUpperCase(Locale.ROOT));
                        plugin.getCosmetics().setKillEffect(p.getUniqueId(), ke);
                        p.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "Equipped Kill Effect: <white>" + ke.name()));
                        return true;
                    } catch (IllegalArgumentException ignored) {}
                    try {
                        CosmeticsService.KillMessageTheme km = CosmeticsService.KillMessageTheme.valueOf(args[0].toUpperCase(Locale.ROOT));
                        plugin.getCosmetics().setKillMessageTheme(p.getUniqueId(), km);
                        p.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "Equipped Kill Message Theme: <white>" + km.name()));
                        return true;
                    } catch (IllegalArgumentException ignored) {}
                }
                if (wantsDialog(p, args)) {
                    plugin.getDialogMenus().openKillCosmeticsDialog(p);
                } else {
                    p.sendMessage(GuiTheme.mm(GuiTheme.GOLD + "Kill Effects: <white>NONE, LIGHTNING, FIREWORK, SOUL_VORTEX, HEART_POP, FLAME_BURST"));
                    p.sendMessage(GuiTheme.mm(GuiTheme.ACCENT + "Kill Msg Themes: <white>DEFAULT, UNSTABLE, ROYAL, SHADOW, COMIC"));
                }
                return true;
            }
            case "media" -> {
                if (args.length >= 2 && args[0].equalsIgnoreCase("grant")) {
                    if (!sender.hasPermission("fractured.role.manage")) return noPerm(sender);
                    OfflinePlayer target = Bukkit.getOfflinePlayer(args[1]);
                    boolean ok = plugin.getRoles().setRole(target.getUniqueId(), "media");
                    if (ok) {
                        Bukkit.broadcast(GuiTheme.mm("<gradient:#f43f5e:#ec4899><bold>🎬 NEW CREATOR!</bold></gradient> <white>"
                                + args[1] + GuiTheme.MUTED + " unlocked the free <gradient:#f43f5e:#ec4899>[Media]</gradient> rank!"));
                    }
                    sender.sendMessage(GuiTheme.mm(ok ? GuiTheme.SUCCESS + "Granted [Media] rank to " + args[1] : GuiTheme.DANGER + "Failed to assign Media role."));
                    return true;
                }
                if (!(sender instanceof Player p)) return onlyPlayers(sender);
                if (wantsDialog(p, args)) {
                    plugin.getDialogMenus().openMediaRankDialog(p);
                } else {
                    p.sendMessage(GuiTheme.mm("<gradient:#f43f5e:#ec4899><bold>🎬 Free [Media] Rank:</bold></gradient> "
                            + GuiTheme.MUTED + "Post a 500+ view Short/TikTok/Reel with <white>fracturedsmp.mcsh.gg</white> in bio & open a Discord ticket!"));
                }
                return true;
            }
            case "hof" -> {
                if (!(sender instanceof Player p)) return onlyPlayers(sender);
                if (!p.hasPermission("fractured.hof.manage")) return noPerm(sender);
                plugin.getHallOfFame().buildHallOfFame(p);
                return true;
            }
            case "end" -> {
                return handleEnd(sender, args);
            }
            case "border" -> {
                return handleBorder(sender, args);
            }
            case "milestone" -> {
                if (args.length >= 1 && args[0].equalsIgnoreCase("complete")) {
                    if (!sender.hasPermission("fractured.milestone.admin")) return noPerm(sender);
                    plugin.getMilestones().completeCurrentMilestone();
                    return true;
                }
                sender.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "<bold>★ SERVER-WIDE COMMUNITY MILESTONE ★</bold>"));
                sender.sendMessage(GuiTheme.mm(" " + plugin.getMilestones().getStatusSummary()));
                sender.sendMessage(GuiTheme.mm(GuiTheme.GOLD + " Reward: <white>2.0x Server-Wide Shop Sell Multiplier for 2 Hours!"));
                sender.sendMessage(GuiTheme.mm(GuiTheme.MUTED + " Unlockable Personal Titles: <white>[🎯 Bounty Hunter]</white> (10 Bounties), <white>[💰 Tycoon]</white> ($1M), <white>[⚡ Survivor]</white> (5 Events), <white>[🐉 Dragon Tamer]</white> (Dragon Egg)"));
                return true;
            }
            case "vote" -> {
                if (args.length >= 1 && args[0].equalsIgnoreCase("top")) {
                    List<VotePartyService.VoterTopEntry> top = plugin.getVoteParty().getTopVoters(10);
                    sender.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "<bold>🗳 TOP VOTERS LEADERBOARD</bold>"));
                    if (top.isEmpty()) {
                        sender.sendMessage(GuiTheme.mm(GuiTheme.MUTED + "No votes recorded yet — be the first with /vote!"));
                    } else {
                        int rank = 1;
                        for (VotePartyService.VoterTopEntry e : top) {
                            sender.sendMessage(GuiTheme.mm(" " + GuiTheme.GOLD + "#" + (rank++) + " <white>" + e.name()
                                    + GuiTheme.DARK + " » " + GuiTheme.SUCCESS + e.totalVotes() + " votes "
                                    + GuiTheme.MUTED + "(Streak: " + e.streak() + "x)"));
                        }
                    }
                    return true;
                }
                if (args.length >= 1 && args[0].equalsIgnoreCase("addlink")) {
                    if (!sender.hasPermission("fractured.voteparty.admin")) return noPerm(sender);
                    if (args.length < 3) {
                        sender.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Usage: /vote addlink <id> <https://url> [Display Name]"));
                        return true;
                    }
                    String disp = args.length >= 4 ? String.join(" ", Arrays.copyOfRange(args, 3, args.length)) : args[1];
                    String err = plugin.getVoteParty().addOrUpdateSite(args[1], args[2], disp);
                    sender.sendMessage(GuiTheme.mm(err == null
                            ? GuiTheme.SUCCESS + "✔ Saved live vote site '<white>" + disp + "</white>' (<aqua>" + args[2] + "</aqua>)! Players see it immediately in /vote."
                            : GuiTheme.DANGER + err));
                    return true;
                }
                if (args.length >= 2 && args[0].equalsIgnoreCase("removelink")) {
                    if (!sender.hasPermission("fractured.voteparty.admin")) return noPerm(sender);
                    boolean ok = plugin.getVoteParty().removeSite(args[1]);
                    sender.sendMessage(GuiTheme.mm(ok
                            ? GuiTheme.GOLD + "Removed vote site '" + args[1] + "'."
                            : GuiTheme.DANGER + "Vote site ID not found."));
                    return true;
                }
                if (args.length >= 2 && args[0].equalsIgnoreCase("test")) {
                    if (!sender.hasPermission("fractured.voteparty.admin")) return noPerm(sender);
                    plugin.getVoteParty().recordVote(args[1], "TestVote");
                    return true;
                }
                if (!(sender instanceof Player p)) return onlyPlayers(sender);
                if (args.length >= 1 && args[0].equalsIgnoreCase("chat")) {
                    plugin.getVoteParty().sendVoteLinks(p);
                    return true;
                }
                plugin.getVoteParty().sendVoteLinks(p);
                plugin.getMenuManager().openRoot(p, new VoteMenu(plugin.getMenuManager(), plugin.getVoteParty()));
                return true;
            }
            case "voteparty" -> {
                if (args.length >= 2 && args[0].equalsIgnoreCase("add")) {
                    if (!sender.hasPermission("fractured.voteparty.admin")) return noPerm(sender);
                    plugin.getVoteParty().recordVote(args[1], "Manual");
                    return true;
                }
                if (args.length >= 1 && args[0].equalsIgnoreCase("trigger")) {
                    if (!sender.hasPermission("fractured.voteparty.admin")) return noPerm(sender);
                    plugin.getVoteParty().triggerVoteParty();
                    return true;
                }
                sender.sendMessage(GuiTheme.mm(GuiTheme.GOLD + "🎉 VoteParty Progress: <white>"
                        + plugin.getVoteParty().getCurrentVotes() + " / " + plugin.getVoteParty().getVotesRequired()
                        + GuiTheme.MUTED + " (" + plugin.getVoteParty().getVotesRemaining() + " votes left — run /vote!)"));
                return true;
            }
            case "voice" -> {
                boolean active = plugin.getOptionalBridge().isHooked("voicechat");
                String url = plugin.getConfig().getString("voice-chat.mod-url", "https://modrinth.com/plugin/simple-voice-chat");
                sender.sendMessage(GuiTheme.mm(GuiTheme.PRIMARY + "<bold>🎙 Proximity Voice Chat (Simple Voice Chat):</bold> "
                        + (active ? GuiTheme.SUCCESS + "● ONLINE" : GuiTheme.GOLD + "○ Not Installed Yet (Admin: drop SimpleVoiceChat JAR into /plugins)")));
                sender.sendMessage(GuiTheme.mm(GuiTheme.MUTED + "Install the optional client mod for proximity alliances & betrayals: "
                        + "<#38bdf8><click:open_url:'" + url + "'><underlined>" + url + "</underlined></click></#38bdf8>"));
                return true;
            }
            case "rules" -> {
                if (!(sender instanceof Player p)) return onlyPlayers(sender);
                if (args.length >= 1 && args[0].equalsIgnoreCase("agree")) {
                    plugin.getRules().accept(p);
                    return true;
                }
                plugin.getRules().openRulesUi(p, false);
                return true;
            }
            case "patchnotes" -> {
                if (!(sender instanceof Player p)) return onlyPlayers(sender);
                if (args.length >= 1 && args[0].equalsIgnoreCase("claim")) {
                    String err = plugin.getPatchNotes().claimUpdateGift(p);
                    if (err != null) p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
                    return true;
                }
                plugin.getPatchNotes().openBook(p);
                return true;
            }
            case "report" -> {
                if (!(sender instanceof Player p)) return onlyPlayers(sender);
                if (args.length < 2) { p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Usage: /report <player> <reason>")); return true; }
                String reason = String.join(" ", Arrays.copyOfRange(args, 1, args.length));
                String err = plugin.getReports().submitPlayerReport(p, args[0], reason);
                if (err != null) p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
                return true;
            }
            case "bug" -> {
                if (!(sender instanceof Player p)) return onlyPlayers(sender);
                if (args.length < 1) { p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Usage: /bug <details>")); return true; }
                String details = String.join(" ", args);
                String err = plugin.getReports().submitBugReport(p, details);
                if (err != null) p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
                return true;
            }
            case "booster" -> {
                return handleBooster(sender, args);
            }
            case "thank" -> {
                if (!(sender instanceof Player p)) return onlyPlayers(sender);
                String err = plugin.getBoosters().thankSupporter(p);
                if (err != null) p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
                return true;
            }
            case "boss" -> {
                return handleBoss(sender, args);
            }
            case "nick" -> {
                if (!(sender instanceof Player p)) return onlyPlayers(sender);
                if (!p.hasPermission("fractured.cosmetic.nick")) return noPerm(sender);
                if (args.length == 0) { p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Usage: /nick <name | reset>")); return true; }
                String err = plugin.getRoles().setNickname(p, args[0]);
                if (err != null) p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
                else p.sendMessage(GuiTheme.mm(args[0].equalsIgnoreCase("reset")
                        ? GuiTheme.GOLD + "Reset your nickname back to <white>" + p.getName()
                        : GuiTheme.SUCCESS + "Cosmetic nickname set to <white>" + args[0] + GuiTheme.SUCCESS + "!"));
                return true;
            }
            case "hat" -> {
                if (!(sender instanceof Player p)) return onlyPlayers(sender);
                if (!p.hasPermission("fractured.cosmetic.hat")) return noPerm(sender);
                ItemStack hand = p.getInventory().getItemInMainHand();
                if (hand.getType().isAir() || hand.getType().name().endsWith("SHULKER_BOX") || hand.getType() == Material.BUNDLE) {
                    p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Hold a valid cosmetic item/block in your hand to wear as a /hat!"));
                    return true;
                }
                ItemStack oldHelm = p.getInventory().getHelmet();
                p.getInventory().setHelmet(hand.clone());
                p.getInventory().setItemInMainHand(oldHelm);
                plugin.getSounds().play(p, SoundProfile.Cue.SUCCESS);
                p.sendActionBar(GuiTheme.mm(GuiTheme.SUCCESS + "🎩 Equipped your new cosmetic hat!"));
                return true;
            }
            case "stats" -> {
                if (!(sender instanceof Player p)) return onlyPlayers(sender);
                OfflinePlayer target = args.length >= 1 ? Bukkit.getOfflinePlayer(args[0]) : p;
                String tName = target.getName() != null ? target.getName() : (args.length >= 1 ? args[0] : p.getName());
                plugin.getMenuManager().openRoot(p, new StatsMenu(plugin.getMenuManager(), plugin, target.getUniqueId(), tName));
                return true;
            }
            case "trash" -> {
                if (!(sender instanceof Player p)) return onlyPlayers(sender);
                int reqHrs = plugin.getConfig().getInt("playtime-perks.trash-hours", 5);
                if (!checkPlaytimeUtility(p, "fractured.utility.trash", reqHrs, "/trash")) return true;
                p.openInventory(Bukkit.createInventory(null, 36, GuiTheme.mm(GuiTheme.DANGER + "<bold>🗑 Disposal Trash Bin</bold>")));
                return true;
            }
            case "craft" -> {
                if (!(sender instanceof Player p)) return onlyPlayers(sender);
                int reqHrs = plugin.getConfig().getInt("playtime-perks.craft-hours", 15);
                if (!checkPlaytimeUtility(p, "fractured.utility.craft", reqHrs, "/craft")) return true;
                p.openWorkbench(null, true);
                return true;
            }
            case "anvil" -> {
                if (!(sender instanceof Player p)) return onlyPlayers(sender);
                int reqHrs = plugin.getConfig().getInt("playtime-perks.anvil-hours", 30);
                if (!checkPlaytimeUtility(p, "fractured.utility.anvil", reqHrs, "/anvil")) return true;
                try { p.openInventory(MenuType.ANVIL.create(p, GuiTheme.mm(GuiTheme.GOLD + "<bold>Portable Anvil</bold>"))); } catch (Throwable ex) { p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Portable Anvil unavailable on this client.")); }
                return true;
            }
            case "cashshop" -> {
                if (!(sender instanceof Player p)) return onlyPlayers(sender);
                plugin.getMenuManager().openRoot(p, new CashCosmeticsMenu(plugin.getMenuManager(), plugin));
                return true;
            }
            case "cf" -> {
                if (!(sender instanceof Player p)) return onlyPlayers(sender);
                if (args.length == 0) {
                    plugin.getMenuManager().openRoot(p, new CoinflipMenu(plugin.getMenuManager(), plugin.getCoinflip(), plugin.getEconomy()));
                    return true;
                }
                if (args[0].equalsIgnoreCase("cancel")) {
                    String err = plugin.getCoinflip().cancelWager(p);
                    if (err != null) p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
                    return true;
                }
                long cents = MoneyUtil.parseCents(args[0]);
                String err = plugin.getCoinflip().createWager(p, cents);
                if (err != null) p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
                return true;
            }
            case "poll" -> {
                return handlePoll(sender, args);
            }
            case "clip" -> {
                if (!(sender instanceof Player p)) return onlyPlayers(sender);
                if (args.length < 1) { p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Usage: /clip <url> [caption]")); return true; }
                String cap = args.length >= 2 ? String.join(" ", Arrays.copyOfRange(args, 1, args.length)) : "";
                String err = plugin.getReports().submitClip(p, args[0], cap);
                if (err != null) p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
                return true;
            }
            case "pit" -> {
                return handlePit(sender, args);
            }
            case "shrine" -> {
                return handleShrine(sender, args);
            }
            case "disguise" -> {
                if (!(sender instanceof Player p)) return onlyPlayers(sender);
                if (!p.hasPermission("fractured.media.disguise") && !p.hasPermission("fractured.cosmetic.nick")) return noPerm(sender);
                if (args.length == 0) {
                    p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Usage: /disguise <name | off>"));
                    return true;
                }
                String err = plugin.getRoles().setCreatorDisguise(p, args[0]);
                if (err != null) p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
                else p.sendMessage(GuiTheme.mm(args[0].equalsIgnoreCase("off") || args[0].equalsIgnoreCase("reset")
                        ? GuiTheme.GOLD + "🎭 Creator Disguise OFF — real username & skin restored!"
                        : GuiTheme.SUCCESS + "🎭 Creator Disguise ACTIVE as <white>" + args[0] + GuiTheme.MUTED + " (username & skin hidden while recording)!"));
                return true;
            }
            case "enchants" -> {
                if (!(sender instanceof Player p)) return onlyPlayers(sender);
                plugin.getMenuManager().openRoot(p, new EnchantsMenu(plugin.getMenuManager(), plugin.getQoLEnchants(), plugin.getEconomy()));
                return true;
            }
            case "pwarp" -> {
                return handlePlayerWarp(sender, args);
            }
            case "airdrop" -> {
                if (args.length >= 1 && args[0].equalsIgnoreCase("drop")) {
                    if (!sender.hasPermission("fractured.airdrop.manage")) return noPerm(sender);
                    Location forced = (args.length >= 2 && args[1].equalsIgnoreCase("here") && sender instanceof Player p) ? p.getLocation() : null;
                    Location drop = plugin.getAirDrops().spawnAirDrop(forced);
                    sender.sendMessage(GuiTheme.mm(drop != null ? GuiTheme.SUCCESS + "Spawned Supply AirDrop!" : GuiTheme.DANGER + "Could not find a valid drop location."));
                    return true;
                }
                Location active = plugin.getAirDrops().getActiveDrop();
                if (active == null) {
                    sender.sendMessage(GuiTheme.mm(GuiTheme.MUTED + "No Supply AirDrop is currently active on the ground."));
                } else {
                    sender.sendMessage(GuiTheme.mm(GuiTheme.UNSTABLE + "📦 Active AirDrop at <white>"
                            + active.getBlockX() + ", " + active.getBlockY() + ", " + active.getBlockZ()
                            + GuiTheme.MUTED + " (" + active.getWorld().getName() + ")"));
                }
                return true;
            }
            case "combat" -> {
                if (!(sender instanceof Player p)) return onlyPlayers(sender);
                long rem = plugin.getCombatTag().remainingSeconds(p.getUniqueId());
                if (rem > 0) p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "⚔ You are in combat for <white>" + rem + "s" + GuiTheme.DANGER + " — do not log out!"));
                else p.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "✔ You are currently out of combat."));
                return true;
            }
            case "settings" -> {
                if (!(sender instanceof Player p)) return onlyPlayers(sender);
                plugin.getMenuManager().openRoot(p, new SettingsMenu(plugin.getMenuManager(), plugin.getSettings()));
                return true;
            }
            case "tpa" -> {
                if (!(sender instanceof Player p)) return onlyPlayers(sender);
                if (args.length < 1) { p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Usage: /tpa <player>")); return true; }
                Player target = Bukkit.getPlayerExact(args[0]);
                if (target == null) { p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Player not online.")); return true; }
                plugin.getSettings().sendTpa(p, target);
                return true;
            }
            case "tpaccept" -> {
                if (!(sender instanceof Player p)) return onlyPlayers(sender);
                plugin.getSettings().respondTpa(p, true);
                return true;
            }
            case "tpdeny" -> {
                if (!(sender instanceof Player p)) return onlyPlayers(sender);
                plugin.getSettings().respondTpa(p, false);
                return true;
            }
            case "msg" -> {
                if (!(sender instanceof Player p)) return onlyPlayers(sender);
                if (args.length < 2) { p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Usage: /msg <player> <message>")); return true; }
                Player target = Bukkit.getPlayerExact(args[0]);
                if (target == null) { p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Player not online.")); return true; }
                plugin.getSettings().sendPrivateMessage(p, target, String.join(" ", Arrays.copyOfRange(args, 1, args.length)));
                return true;
            }
            case "reply" -> {
                if (!(sender instanceof Player p)) return onlyPlayers(sender);
                if (args.length < 1) { p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Usage: /reply <message>")); return true; }
                plugin.getSettings().reply(p, String.join(" ", args));
                return true;
            }
            case "crate" -> {
                if (args.length >= 1 && args[0].equalsIgnoreCase("list")) {
                    sender.sendMessage(GuiTheme.mm(GuiTheme.UNSTABLE + "<bold>🗝 Custom Crates:</bold>"));
                    for (CratesService.CrateDef c : plugin.getCrates().getCrates()) {
                        sender.sendMessage(GuiTheme.mm(" - <white>" + c.id() + "</white> " + GuiTheme.DARK + "» " + c.display()
                                + GuiTheme.MUTED + " (" + c.rewards().size() + " drops)"));
                    }
                    return true;
                }
                if (args.length >= 3 && args[0].equalsIgnoreCase("give")) {
                    if (!sender.hasPermission("fractured.crate.admin")) return noPerm(sender);
                    Player target = Bukkit.getPlayerExact(args[1]);
                    if (target == null) { sender.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Player must be online.")); return true; }
                    CratesService.CrateDef def = plugin.getCrates().getCrate(args[2]);
                    if (def == null) { sender.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Unknown crate ID. Use: vote, relic, unstable, cosmetic")); return true; }
                    int amt = 1;
                    if (args.length >= 4) { try { amt = Math.max(1, Integer.parseInt(args[3])); } catch (NumberFormatException ignored) {} }
                    plugin.getCrates().giveKey(target, def.id(), amt);
                    sender.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "Gave <white>" + amt + "x</white> " + def.display() + " <white>Key</white> to " + target.getName() + "."));
                    target.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "🗝 You received <white>" + amt + "x</white> " + def.display() + " <white>Key</white>! Right-click to unbox!"));
                    return true;
                }
                if (args.length >= 2 && args[0].equalsIgnoreCase("keyall")) {
                    if (!sender.hasPermission("fractured.crate.admin")) return noPerm(sender);
                    CratesService.CrateDef def = plugin.getCrates().getCrate(args[1]);
                    if (def == null) { sender.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Unknown crate ID. Use: vote, relic, unstable, cosmetic")); return true; }
                    int amt = 1;
                    if (args.length >= 3) { try { amt = Math.max(1, Integer.parseInt(args[2])); } catch (NumberFormatException ignored) {} }
                    plugin.getCrates().keyAll(def.id(), amt);
                    return true;
                }
                if (!(sender instanceof Player p)) return onlyPlayers(sender);
                if (args.length >= 2 && args[0].equalsIgnoreCase("setblock")) {
                    if (!p.hasPermission("fractured.crate.admin")) return noPerm(sender);
                    var targetBlock = p.getTargetBlockExact(8);
                    if (targetBlock == null || targetBlock.getType().isAir()) {
                        p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Look directly at a Chest, Ender Chest, or Beacon within 8 blocks!"));
                        return true;
                    }
                    boolean ok = plugin.getCrates().bindCrateBlock(targetBlock.getLocation(), args[1]);
                    p.sendMessage(GuiTheme.mm(ok
                            ? GuiTheme.SUCCESS + "✔ Bound physical crate block (<white>" + args[1] + "</white>) with live 3D Hoverboard!"
                            : GuiTheme.DANGER + "Unknown crate ID. Use: vote, relic, unstable, cosmetic"));
                    return true;
                }
                if (args.length >= 1 && args[0].equalsIgnoreCase("removeblock")) {
                    if (!p.hasPermission("fractured.crate.admin")) return noPerm(sender);
                    var targetBlock = p.getTargetBlockExact(8);
                    boolean ok = targetBlock != null && plugin.getCrates().unbindCrateBlock(targetBlock.getLocation());
                    p.sendMessage(GuiTheme.mm(ok ? GuiTheme.GOLD + "Unbound physical crate block & hoverboard." : GuiTheme.DANGER + "Not looking at a bound crate block."));
                    return true;
                }
                if (args.length >= 2 && args[0].equalsIgnoreCase("preview")) {
                    CratesService.CrateDef def = plugin.getCrates().getCrate(args[1]);
                    if (def == null) { p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Unknown crate ID. Use: vote, relic, unstable, cosmetic")); return true; }
                    plugin.getMenuManager().openRoot(p, new CrateLootPreviewMenu(plugin.getMenuManager(), plugin.getCrates(), def));
                    return true;
                }
                plugin.getMenuManager().openRoot(p, new CratesHubMenu(plugin.getMenuManager(), plugin.getCrates()));
                return true;
            }
            case "kits" -> {
                if (!(sender instanceof Player p)) return onlyPlayers(sender);
                plugin.getMenuManager().openRoot(p, new KitsMenu(plugin.getMenuManager(), plugin.getKits(), plugin.getEconomy()));
                return true;
            }
            case "mailbox" -> {
                if (!(sender instanceof Player p)) return onlyPlayers(sender);
                plugin.getMenuManager().openRoot(p, new MailboxMenu(plugin.getMenuManager(), plugin.getMailbox()));
                return true;
            }
            case "staffmenu" -> {
                if (!(sender instanceof Player p)) return onlyPlayers(sender);
                if (!p.hasPermission("fractured.staff.menu")) return noPerm(sender);
                if (wantsDialog(p, args)) plugin.getDialogMenus().openStaffPanel(p);
                else plugin.getMenuManager().openRoot(p, new StaffMenu(plugin.getMenuManager(), plugin, plugin.getGuardrail()));
                return true;
            }
            case "serverstatus" -> {
                if (!(sender instanceof Player p)) return onlyPlayers(sender);
                if (!p.hasPermission("fractured.staff.status")) return noPerm(sender);
                plugin.getMenuManager().openRoot(p, new ServerStatusMenu(plugin.getMenuManager(), plugin, plugin.getGuardrail()));
                return true;
            }
            case "freeze" -> {
                if (!sender.hasPermission("fractured.staff.freeze")) return noPerm(sender);
                if (args.length == 0 && sender instanceof Player p) {
                    if (wantsDialog(p, args)) plugin.getDialogMenus().openFreezeDialog(p);
                    else plugin.getMenuManager().openRoot(p, new FreezeMenu(plugin.getMenuManager(), plugin));
                    return true;
                }
                if (args.length < 1) { sender.sendMessage("Usage: /freeze <player>"); return true; }
                Player target = Bukkit.getPlayerExact(args[0]);
                if (target == null) { sender.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Player not online.")); return true; }
                boolean now = plugin.getFreezeService().toggle(target);
                plugin.getAudit().log(sender.getName(), "FREEZE", (now ? "Froze " : "Unfroze ") + target.getName());
                sender.sendMessage(GuiTheme.mm(GuiTheme.GOLD + target.getName() + " is now " + (now ? GuiTheme.DANGER + "FROZEN" : GuiTheme.SUCCESS + "UNFROZEN")));
                return true;
            }
            case "vanish" -> {
                if (!(sender instanceof Player p)) return onlyPlayers(sender);
                if (!p.hasPermission("fractured.staff.vanish")) return noPerm(sender);
                boolean now;
                if (args.length >= 1 && args[0].equalsIgnoreCase("on")) now = plugin.getVanishService().setVanished(p, true);
                else if (args.length >= 1 && args[0].equalsIgnoreCase("off")) now = plugin.getVanishService().setVanished(p, false);
                else now = plugin.getVanishService().toggle(p);
                plugin.getAudit().log(p.getName(), "VANISH", "Vanish -> " + now);
                p.sendMessage(GuiTheme.mm(GuiTheme.GOLD + "Vanish is now " + (now ? GuiTheme.SUCCESS + "ENABLED" : GuiTheme.DANGER + "DISABLED")));
                return true;
            }
            case "gm" -> {
                if (!sender.hasPermission("fractured.staff.gamemode")) return noPerm(sender);
                if (args.length < 1) { sender.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Usage: /gm <s|c|a|sp> [player]")); return true; }
                Player target = args.length >= 2 ? Bukkit.getPlayerExact(args[1]) : (sender instanceof Player p ? p : null);
                if (target == null) { sender.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Target player not found.")); return true; }
                GameMode gm = switch (args[0].toLowerCase(Locale.ROOT)) {
                    case "0", "s", "survival" -> GameMode.SURVIVAL;
                    case "1", "c", "creative" -> GameMode.CREATIVE;
                    case "2", "a", "adventure" -> GameMode.ADVENTURE;
                    case "3", "sp", "spectator" -> GameMode.SPECTATOR;
                    default -> null;
                };
                if (gm == null) { sender.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Unknown gamemode.")); return true; }
                target.setGameMode(gm);
                sender.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "Set <white>" + target.getName() + GuiTheme.SUCCESS + "'s gamemode to <white>" + gm.name()));
                return true;
            }
            case "broadcast" -> {
                if (!sender.hasPermission("fractured.staff.broadcast")) return noPerm(sender);
                if (args.length == 0) { sender.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Usage: /broadcast [-s] <message>")); return true; }
                if (args[0].equalsIgnoreCase("-s") && args.length >= 2) {
                    String msg = String.join(" ", Arrays.copyOfRange(args, 1, args.length));
                    String formatted = GuiTheme.DARK + "[Staff] <white>" + sender.getName() + GuiTheme.DARK + " » " + GuiTheme.ACCENT + msg;
                    for (Player online : Bukkit.getOnlinePlayers()) {
                        if (online.hasPermission("fractured.staff")) online.sendMessage(GuiTheme.mm(formatted));
                    }
                    return true;
                }
                String msg = String.join(" ", args);
                Bukkit.broadcast(GuiTheme.mm(GuiTheme.PRIMARY + "<bold>Broadcast</bold> <#475569>» <white>" + msg));
                plugin.getAnnouncer().broadcastTimed(GuiTheme.PRIMARY + "<bold>FRACTURED SMP: </bold><white>" + msg, BossBar.Color.PURPLE, 12);
                plugin.getAudit().log(sender.getName(), "BROADCAST", msg);
                return true;
            }
            case "lagreport" -> {
                if (!sender.hasPermission("fractured.staff.lagreport")) return noPerm(sender);
                String path = plugin.getGuardrail().writeLagReportToDisk(plugin.getDatabase(), plugin.getModules().countEnabled(), plugin.getModules().getAll().size());
                sender.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "Lag report written to <white>" + path));
                return true;
            }
            case "maintenance" -> {
                if (!sender.hasPermission("fractured.staff.maintenance")) return noPerm(sender);
                if (args.length == 0 || args[0].equalsIgnoreCase("status")) {
                    sender.sendMessage(GuiTheme.mm(GuiTheme.GOLD + "Maintenance mode: " + (plugin.isMaintenanceMode() ? GuiTheme.DANGER + "ON" : GuiTheme.SUCCESS + "OFF")));
                    return true;
                }
                boolean targetState = args[0].equalsIgnoreCase("on");
                if (plugin.isMaintenanceMode() != targetState) plugin.toggleMaintenance();
                sender.sendMessage(GuiTheme.mm(GuiTheme.GOLD + "Maintenance mode is now " + (plugin.isMaintenanceMode() ? GuiTheme.DANGER + "ON" : GuiTheme.SUCCESS + "OFF")));
                return true;
            }
            case "home" -> {
                if (!(sender instanceof Player p)) return onlyPlayers(sender);
                if (args.length == 0) {
                    plugin.getMenuManager().openRoot(p, new HomesMenu(plugin.getMenuManager(), plugin.getHomeWarps(), plugin.getTeleports(), plugin.getRoles().getHomeLimit(p.getUniqueId())));
                    return true;
                }
                Map<String, Location> homes = plugin.getHomeWarps().getHomes(p.getUniqueId());
                Location dest = homes.get(args[0].toLowerCase(Locale.ROOT));
                if (dest == null) { p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Home '" + args[0] + "' not found.")); return true; }
                plugin.getTeleports().teleport(p, dest, "Home: " + args[0]);
                return true;
            }
            case "sethome" -> {
                if (!(sender instanceof Player p)) return onlyPlayers(sender);
                String hName = args.length >= 1 ? args[0] : "home";
                int limit = plugin.getRoles().getHomeLimit(p.getUniqueId());
                String err = plugin.getHomeWarps().setHome(p.getUniqueId(), hName, p.getLocation(), limit);
                p.sendMessage(GuiTheme.mm(err == null ? GuiTheme.SUCCESS + "Saved home '" + hName + "'!" : GuiTheme.DANGER + err));
                return true;
            }
            case "delhome" -> {
                if (!(sender instanceof Player p)) return onlyPlayers(sender);
                if (args.length < 1) { p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Usage: /delhome <name>")); return true; }
                boolean ok = plugin.getHomeWarps().deleteHome(p.getUniqueId(), args[0]);
                p.sendMessage(GuiTheme.mm(ok ? GuiTheme.GOLD + "Deleted home '" + args[0] + "'." : GuiTheme.DANGER + "Home not found."));
                return true;
            }
            case "warp" -> {
                if (!(sender instanceof Player p)) return onlyPlayers(sender);
                if (args.length == 0) {
                    plugin.getMenuManager().openRoot(p, new WarpsMenu(plugin.getMenuManager(), plugin.getHomeWarps(), plugin.getTeleports(), plugin.getEconomy()));
                    return true;
                }
                if (args[0].equalsIgnoreCase("create") && args.length >= 2 && p.hasPermission("fractured.warps.manage")) {
                    long cost = args.length >= 3 ? Math.max(0L, MoneyUtil.parseCents(args[2])) : 0L;
                    String err = plugin.getHomeWarps().setWarp(args[1], p.getLocation(), cost);
                    p.sendMessage(GuiTheme.mm(err == null ? GuiTheme.SUCCESS + "Created warp '" + args[1] + "'!" : GuiTheme.DANGER + err));
                    return true;
                }
                if (args[0].equalsIgnoreCase("delete") && args.length >= 2 && p.hasPermission("fractured.warps.manage")) {
                    boolean ok = plugin.getHomeWarps().deleteWarp(args[1]);
                    p.sendMessage(GuiTheme.mm(ok ? GuiTheme.GOLD + "Deleted warp '" + args[1] + "'." : GuiTheme.DANGER + "Warp not found."));
                    return true;
                }
                HomeWarpService.WarpEntry w = plugin.getHomeWarps().getWarp(args[0]);
                if (w == null) { p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Warp '" + args[0] + "' not found.")); return true; }
                if (w.costCents() > 0 && !plugin.getEconomy().withdraw(p.getUniqueId(), w.costCents(), "warp:" + w.name())) {
                    p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Insufficient funds for warp."));
                    return true;
                }
                plugin.getTeleports().teleport(p, w.location(), "Warp: " + w.name());
                return true;
            }
            case "setwarp" -> {
                if (!(sender instanceof Player p)) return onlyPlayers(sender);
                if (!p.hasPermission("fractured.warps.manage")) return noPerm(sender);
                if (args.length < 1) { p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Usage: /setwarp <name> [cost]")); return true; }
                long cost = args.length >= 2 ? Math.max(0L, MoneyUtil.parseCents(args[1])) : 0L;
                String err = plugin.getHomeWarps().setWarp(args[0], p.getLocation(), cost);
                p.sendMessage(GuiTheme.mm(err == null ? GuiTheme.SUCCESS + "Created warp '" + args[0] + "'!" : GuiTheme.DANGER + err));
                return true;
            }
            case "delwarp" -> {
                if (!sender.hasPermission("fractured.warps.manage")) return noPerm(sender);
                if (args.length < 1) { sender.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Usage: /delwarp <name>")); return true; }
                boolean ok = plugin.getHomeWarps().deleteWarp(args[0]);
                sender.sendMessage(GuiTheme.mm(ok ? GuiTheme.GOLD + "Deleted warp '" + args[0] + "'." : GuiTheme.DANGER + "Warp not found."));
                return true;
            }
            case "npc" -> {
                if (!sender.hasPermission("fractured.npc.manage")) return noPerm(sender);
                if (args.length == 0 || args[0].equalsIgnoreCase("list")) {
                    sender.sendMessage(GuiTheme.mm(GuiTheme.ACCENT + "NPC Command Bindings: <white>" + plugin.getNpcs().getBindings()));
                    return true;
                }
                if (args[0].equalsIgnoreCase("bind") && args.length >= 3) {
                    int id;
                    try { id = Integer.parseInt(args[1]); } catch (NumberFormatException ex) { sender.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Invalid NPC ID.")); return true; }
                    String boundCmd = String.join(" ", Arrays.copyOfRange(args, 2, args.length));
                    plugin.getNpcs().bind(id, boundCmd);
                    sender.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "Bound NPC #" + id + " -> <white>/" + boundCmd));
                    return true;
                }
                if (args[0].equalsIgnoreCase("tutorial")) {
                    if (!(sender instanceof Player p)) return onlyPlayers(sender);
                    plugin.getNpcs().spawnTutorialLineup(p, plugin.getHolograms());
                    return true;
                }
                if (args[0].equalsIgnoreCase("unbind") && args.length >= 2) {
                    int id;
                    try { id = Integer.parseInt(args[1]); } catch (NumberFormatException ex) { sender.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Invalid NPC ID.")); return true; }
                    plugin.getNpcs().unbind(id);
                    sender.sendMessage(GuiTheme.mm(GuiTheme.GOLD + "Unbound NPC #" + id + "."));
                    return true;
                }
                sender.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Usage: /npc <list | bind <id> <command> | unbind <id>>"));
                return true;
            }
            case "holo" -> {
                if (!(sender instanceof Player p)) return onlyPlayers(sender);
                if (!p.hasPermission("fractured.holo.manage")) return noPerm(sender);
                if (args.length == 0 || args[0].equalsIgnoreCase("list")) {
                    p.sendMessage(GuiTheme.mm(GuiTheme.ACCENT + "Active Holograms: <white>" + plugin.getHolograms().listAll()));
                    return true;
                }
                if (args[0].equalsIgnoreCase("create") && args.length >= 2) {
                    plugin.getHolograms().spawnText(p.getLocation().add(0, 1.5, 0), String.join(" ", Arrays.copyOfRange(args, 1, args.length)));
                    p.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "Spawned native 1.21.11 TextDisplay hologram!"));
                    return true;
                }
                if (args[0].equalsIgnoreCase("leaderboard")) {
                    plugin.getHolograms().spawnBaltopLeaderboard(p.getLocation().add(0, 1.8, 0));
                    p.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "Spawned live Baltop Leaderboard hologram!"));
                    return true;
                }
                if (args[0].equalsIgnoreCase("bounties")) {
                    plugin.getHolograms().spawnBountyLeaderboard(p.getLocation().add(0, 1.8, 0));
                    p.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "Spawned live Top PvP Bounties hologram!"));
                    return true;
                }
                if (args[0].equalsIgnoreCase("hub")) {
                    plugin.getHolograms().spawnHubTrio(p.getLocation());
                    p.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "✔ Spawned 3-Panel Spawn Hoverboard Trio (Top Orders | Top Clans | Top Bounties)! "
                            + GuiTheme.MUTED + "Backend: " + plugin.getHolograms().backendLabel()));
                    return true;
                }
                if (args[0].equalsIgnoreCase("clans")) {
                    plugin.getHolograms().spawnClansLeaderboard(p.getLocation().add(0, 1.8, 0));
                    p.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "Spawned live Top Clans Hoverboard!"));
                    return true;
                }
                if (args[0].equalsIgnoreCase("voters")) {
                    plugin.getHolograms().spawnVotersLeaderboard(p.getLocation().add(0, 1.8, 0));
                    p.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "Spawned live Top Voters Hoverboard!"));
                    return true;
                }
                if (args[0].equalsIgnoreCase("bm") || args[0].equalsIgnoreCase("blackmarket")) {
                    plugin.getHolograms().spawnBlackMarketBoard(p.getLocation().add(0, 1.8, 0));
                    p.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "Spawned live Rotating Black Market Hoverboard!"));
                    return true;
                }
                if (args[0].equalsIgnoreCase("orders")) {
                    plugin.getHolograms().spawnOrdersLeaderboard(p.getLocation().add(0, 1.8, 0));
                    p.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "Spawned live Top Buy Orders Hoverboard!"));
                    return true;
                }
                if (args[0].equalsIgnoreCase("milestone")) {
                    plugin.getHolograms().spawnMilestoneBoard(p.getLocation().add(0, 1.8, 0));
                    p.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "Spawned live Community Milestone hologram!"));
                    return true;
                }
                if (args[0].equalsIgnoreCase("showcase") && args.length >= 2) {
                    boolean ok = plugin.getHolograms().spawnArtifactShowcase(p.getLocation(), plugin.getArtifacts(), args[1]);
                    p.sendMessage(GuiTheme.mm(ok ? GuiTheme.SUCCESS + "Spawned 3D Rotating ItemDisplay Showcase for '" + args[1] + "'!"
                            : GuiTheme.DANGER + "Unknown artifact. Use: fractured_mace, void_scythe, chrono_blade, solar_bow"));
                    return true;
                }
                if (args[0].equalsIgnoreCase("remove")) {
                    int rem = plugin.getHolograms().removeNearby(p.getLocation(), 5.0);
                    p.sendMessage(GuiTheme.mm(GuiTheme.GOLD + "Removed " + rem + " hologram(s) within 5 blocks."));
                    return true;
                }
                p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Usage: /holo <create <text> | leaderboard | remove | list>"));
                return true;
            }
            case "audit" -> {
                if (!sender.hasPermission("fractured.audit.view")) return noPerm(sender);
                String filter = (args.length >= 2 && args[0].equalsIgnoreCase("player")) ? args[1] : null;
                List<AuditService.AuditEntry> entries = plugin.getAudit().getRecent(10, 0, filter);
                sender.sendMessage(GuiTheme.mm(GuiTheme.PRIMARY + "<bold>Audit Log</bold>" + (filter != null ? " (" + filter + ")" : "")));
                for (AuditService.AuditEntry e : entries) {
                    sender.sendMessage(GuiTheme.mm(GuiTheme.MUTED + "#" + e.id() + " [" + e.category() + "] <white>" + e.actor() + ": " + GuiTheme.ACCENT + e.details()));
                }
                return true;
            }
            case "balance" -> {
                OfflinePlayer target = args.length >= 1 ? Bukkit.getOfflinePlayer(args[0]) : (sender instanceof Player p ? p : null);
                if (target == null) { sender.sendMessage("Usage: /balance <player>"); return true; }
                long bal = plugin.getEconomy().getBalance(target.getUniqueId());
                sender.sendMessage(GuiTheme.mm(GuiTheme.ACCENT + (target.getName() == null ? args[0] : target.getName())
                        + GuiTheme.MUTED + "'s balance: " + GuiTheme.GOLD + MoneyUtil.format(plugin.getEconomy().symbol(), bal)));
                return true;
            }
            case "pay" -> {
                if (!(sender instanceof Player p)) return onlyPlayers(sender);
                if (args.length < 2) { p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Usage: /pay <player> <amount>")); return true; }
                Player target = Bukkit.getPlayerExact(args[0]);
                if (target == null || !plugin.getVanishService().canSee(p, target)) { p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Player must be online.")); return true; }
                long cents = MoneyUtil.parseCents(args[1]);
                if (cents <= 0) { p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Enter a valid positive amount.")); return true; }
                if (plugin.getEconomy().transfer(p.getUniqueId(), target.getUniqueId(), cents, "pay")) {
                    String fmt = MoneyUtil.format(plugin.getEconomy().symbol(), cents);
                    p.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "Sent " + GuiTheme.GOLD + fmt + GuiTheme.SUCCESS + " to <white>" + target.getName()));
                    target.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "Received " + GuiTheme.GOLD + fmt + GuiTheme.SUCCESS + " from <white>" + p.getName()));
                } else {
                    p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Transfer failed (insufficient funds or self-transfer)."));
                }
                return true;
            }
            case "baltop" -> {
                int page = 1;
                if (args.length >= 1) { try { page = Math.max(1, Integer.parseInt(args[0])); } catch (NumberFormatException ignored) {} }
                List<EconomyService.BaltopEntry> top = plugin.getEconomy().getTop(10, (page - 1) * 10);
                sender.sendMessage(GuiTheme.mm(GuiTheme.PRIMARY + "<bold>Balance Top — Page " + page + "</bold>"));
                int rank = (page - 1) * 10 + 1;
                for (EconomyService.BaltopEntry e : top) {
                    sender.sendMessage(GuiTheme.mm(GuiTheme.GOLD + "#" + (rank++) + " <white>" + e.name() + " " + GuiTheme.DARK + "— " + GuiTheme.SUCCESS + MoneyUtil.format(plugin.getEconomy().symbol(), e.balanceCents())));
                }
                return true;
            }
            case "eco" -> {
                if (!sender.hasPermission("fractured.economy.admin")) return noPerm(sender);
                if (args.length < 3) { sender.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Usage: /eco <give|take|set> <player> <amount>")); return true; }
                OfflinePlayer target = Bukkit.getOfflinePlayer(args[1]);
                long cents = MoneyUtil.parseCents(args[2]);
                if (cents < 0) { sender.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Invalid amount.")); return true; }
                boolean ok = switch (args[0].toLowerCase(Locale.ROOT)) {
                    case "give" -> plugin.getEconomy().deposit(target.getUniqueId(), cents, "eco:give:" + sender.getName());
                    case "take" -> plugin.getEconomy().withdraw(target.getUniqueId(), cents, "eco:take:" + sender.getName());
                    case "set" -> plugin.getEconomy().setBalance(target.getUniqueId(), cents, "eco:set:" + sender.getName());
                    default -> false;
                };
                if (ok) plugin.getAudit().log(sender.getName(), "ECO_ADMIN", args[0] + " " + args[1] + " " + args[2]);
                sender.sendMessage(GuiTheme.mm(ok ? GuiTheme.SUCCESS + "Updated balance for " + args[1] : GuiTheme.DANGER + "Operation failed."));
                return true;
            }
            case "tc" -> {
                if (!(sender instanceof Player p)) return onlyPlayers(sender);
                if (args.length == 0) { p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Usage: /tc <message>")); return true; }
                plugin.getTeams().sendTeamChat(p, String.join(" ", args));
                return true;
            }
            case "clan" -> {
                return handleFaction(sender, args);
            }
            case "cc" -> {
                if (!(sender instanceof Player p)) return onlyPlayers(sender);
                if (args.length == 0) { p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Usage: /cc <message>")); return true; }
                plugin.getFactions().sendFactionChat(p, String.join(" ", args));
                return true;
            }
            case "war" -> {
                return handleWar(sender, args);
            }
            case "donate" -> {
                return handleDonate(sender, args);
            }
            case "team" -> {
                if (!(sender instanceof Player p)) return onlyPlayers(sender);
                return handleTeam(p, args);
            }
            case "teamwars" -> {
                if (!(sender instanceof Player p)) return onlyPlayers(sender);
                plugin.getMenuManager().openRoot(p, new ClanWarsMenu(plugin.getMenuManager(), plugin.getClanWars(), plugin.getTeams(), plugin.getEconomy()));
                return true;
            }
            case "role" -> {
                if (!sender.hasPermission("fractured.role.manage")) return noPerm(sender);
                if (args.length == 0 || args[0].equalsIgnoreCase("list")) {
                    sender.sendMessage(GuiTheme.mm(GuiTheme.PRIMARY + "<bold>Roles Hierarchy:</bold>"));
                    for (String id : plugin.getRoles().getRoleIds()) {
                        RoleService.RoleDef def = plugin.getRoles().getRoleDef(id);
                        if (def != null) {
                            sender.sendMessage(GuiTheme.mm(GuiTheme.DARK + " - " + def.prefix() + " <white>" + def.id()
                                    + GuiTheme.MUTED + " (Priority " + def.priority() + ", Homes " + def.homeLimit() + ")"));
                        }
                    }
                    return true;
                }
                if (args.length >= 2 && args[0].equalsIgnoreCase("info")) {
                    OfflinePlayer target = Bukkit.getOfflinePlayer(args[1]);
                    String rId = plugin.getRoles().getRoleId(target.getUniqueId());
                    RoleService.RoleDef def = plugin.getRoles().getRoleDef(rId);
                    sender.sendMessage(GuiTheme.mm(GuiTheme.ACCENT + args[1] + GuiTheme.MUTED + " -> Role: "
                            + (def != null ? def.prefix() + " <white>(" + rId + ")" : "<white>" + rId)
                            + GuiTheme.MUTED + " | Active Tag: " + plugin.getCosmetics().getFormattedActiveTag(target.getUniqueId())));
                    return true;
                }
                if (args.length >= 2 && args[0].equalsIgnoreCase("reset")) {
                    OfflinePlayer target = Bukkit.getOfflinePlayer(args[1]);
                    plugin.getRoles().setRole(target.getUniqueId(), "member");
                    plugin.getAudit().log(sender.getName(), "ROLE", "Reset " + args[1] + " -> member");
                    sender.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "Reset " + args[1] + " to Member role."));
                    return true;
                }
                if (args.length >= 3 && args[0].equalsIgnoreCase("set")) {
                    OfflinePlayer target = Bukkit.getOfflinePlayer(args[1]);
                    boolean ok = plugin.getRoles().setRole(target.getUniqueId(), args[2]);
                    if (ok) plugin.getAudit().log(sender.getName(), "ROLE", "Set " + args[1] + " -> " + args[2]);
                    sender.sendMessage(GuiTheme.mm(ok ? GuiTheme.SUCCESS + "Assigned role <white>" + args[2] + GuiTheme.SUCCESS + " to <white>" + args[1] : GuiTheme.DANGER + "Unknown role. Run /role list."));
                    return true;
                }
                sender.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Usage: /role <list | info <player> | set <player> <role> | reset <player>>"));
                return true;
            }
            case "tps" -> {
                sender.sendMessage(GuiTheme.mm(GuiTheme.ACCENT + "TPS: " + GuiTheme.SUCCESS + String.format("%.2f", plugin.getGuardrail().getTps())));
                return true;
            }
            case "mspt" -> {
                sender.sendMessage(GuiTheme.mm(GuiTheme.ACCENT + "MSPT: " + GuiTheme.GOLD + String.format("%.2fms", plugin.getGuardrail().getMspt()) + GuiTheme.MUTED + " (" + plugin.getGuardrail().getState() + ")"));
                return true;
            }
            case "modules" -> {
                sender.sendMessage(GuiTheme.mm(GuiTheme.PRIMARY + "<bold>FracturedSMP v6.2 Modules:</bold> " + GuiTheme.MUTED + plugin.getModules().getAll()));
                return true;
            }
            case "register" -> {
                if (!(sender instanceof Player p)) return onlyPlayers(sender);
                plugin.getAuthModule().handleRegister(p, args);
                return true;
            }
            case "login" -> {
                if (!(sender instanceof Player p)) return onlyPlayers(sender);
                plugin.getAuthModule().handleLogin(p, args);
                return true;
            }
            case "authadmin" -> {
                if (!sender.hasPermission("fractured.auth.admin")) return noPerm(sender);
                if (args.length >= 2 && args[0].equalsIgnoreCase("reset")) {
                    OfflinePlayer target = Bukkit.getOfflinePlayer(args[1]);
                    boolean ok = plugin.getAuthModule().resetPlayer(target.getUniqueId(), sender.getName());
                    sender.sendMessage(GuiTheme.mm(ok
                            ? GuiTheme.SUCCESS + "Reset authentication account for <white>" + args[1] + "</white>."
                            : GuiTheme.DANGER + "No authentication record found for " + args[1] + "."));
                    return true;
                }
                if (args.length >= 2 && args[0].equalsIgnoreCase("status")) {
                    Player online = Bukkit.getPlayerExact(args[1]);
                    if (online == null) {
                        sender.sendMessage(GuiTheme.mm(GuiTheme.MUTED + args[1] + " is offline."));
                    } else {
                        boolean authed = plugin.getAuthModule().isAuthenticated(online);
                        sender.sendMessage(GuiTheme.mm(GuiTheme.ACCENT + online.getName() + " Auth: "
                                + (authed ? GuiTheme.SUCCESS + "AUTHENTICATED" : GuiTheme.DANGER + "LOCKED")));
                    }
                    return true;
                }
                if (args.length >= 1 && args[0].equalsIgnoreCase("reload")) {
                    plugin.getAuthModule().reload();
                    sender.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "Reloaded auth.yml cleanly."));
                    return true;
                }
                sender.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Usage: /authadmin <reset <player> | status <player> | reload>"));
                return true;
            }
            case "area" -> {
                if (!(sender instanceof Player p)) return onlyPlayers(sender);
                if (args.length == 0 || args[0].equalsIgnoreCase("info")) {
                    p.sendMessage(GuiTheme.mm(GuiTheme.PRIMARY + "<bold>CUBOID AREA</bold> <#475569>» <white>" + plugin.getAreasModule().getAreaLabel(p.getLocation())));
                    return true;
                }
                if (args[0].equalsIgnoreCase("list")) {
                    var all = plugin.getAreasModule().service().all();
                    if (all.isEmpty()) {
                        p.sendMessage(GuiTheme.mm(GuiTheme.MUTED + "No cuboid areas defined yet. Use /area wand."));
                    } else {
                        p.sendMessage(GuiTheme.mm(GuiTheme.PRIMARY + "<bold>Cuboid Areas (" + all.size() + "):</bold>"));
                        for (Area a : all) {
                            p.sendMessage(GuiTheme.mm(" - <white>" + a.name() + "</white> " + GuiTheme.ACCENT + "[" + a.type().name() + "] "
                                    + GuiTheme.MUTED + a.world() + " (" + a.sizeX() + "x" + a.sizeY() + "x" + a.sizeZ() + ")"));
                        }
                    }
                    return true;
                }
                if (!p.hasPermission("fractured.areas.manage")) return noPerm(sender);
                if (args[0].equalsIgnoreCase("wand")) {
                    plugin.getAreasModule().giveWand(p);
                    return true;
                }
                if (args[0].equalsIgnoreCase("create") && args.length >= 3) {
                    String err = plugin.getAreasModule().createFromSelection(p, args[1], args[2]);
                    p.sendMessage(GuiTheme.mm(err == null
                            ? GuiTheme.SUCCESS + "✔ Created cuboid area '<white>" + args[1] + "</white>' (" + args[2].toUpperCase(Locale.ROOT) + ")!"
                            : GuiTheme.DANGER + err));
                    return true;
                }
                if (args[0].equalsIgnoreCase("delete") && args.length >= 2) {
                    boolean ok = plugin.getAreasModule().service().delete(args[1]);
                    p.sendMessage(GuiTheme.mm(ok
                            ? GuiTheme.GOLD + "Deleted cuboid area '<white>" + args[1] + "</white>'."
                            : GuiTheme.DANGER + "Area not found."));
                    return true;
                }
                p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Usage: /area <wand | create <name> <lobby|world> | delete <name> | list | info>"));
                return true;
            }
            case "shards" -> {
                if (!plugin.getModules().isEnabled("shards")) {
                    sender.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "The Shards module is currently disabled."));
                    return true;
                }
                if (args.length == 0) {
                    if (!(sender instanceof Player p)) return onlyPlayers(sender);
                    long bal = plugin.getShards().getShards(p.getUniqueId());
                    p.sendMessage(GuiTheme.mm(GuiTheme.PRIMARY + "<bold>SHARDS</bold> <#475569>» " + GuiTheme.ACCENT + bal + " Shards"));
                    return true;
                }
                String sub = args[0].toLowerCase(Locale.ROOT);
                if (sub.equals("top")) {
                    List<ShardsService.TopEntry> top = plugin.getShards().getTop(10);
                    sender.sendMessage(GuiTheme.mm(GuiTheme.PRIMARY + "<bold>✦ TOP SHARDS</bold>"));
                    if (top.isEmpty()) {
                        sender.sendMessage(GuiTheme.mm(GuiTheme.MUTED + "No shard balances recorded yet."));
                    } else {
                        int rank = 1;
                        for (ShardsService.TopEntry e : top) {
                            sender.sendMessage(GuiTheme.mm(" " + GuiTheme.GOLD + "#" + (rank++) + " <white>" + e.name() + " " + GuiTheme.DARK + "» " + GuiTheme.ACCENT + e.shards() + " Shards"));
                        }
                    }
                    return true;
                }
                if (sub.equals("pay") && args.length >= 3) {
                    if (!(sender instanceof Player p)) return onlyPlayers(sender);
                    Player target = Bukkit.getPlayerExact(args[1]);
                    if (target == null) {
                        p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Player must be online to receive shards."));
                        return true;
                    }
                    long amt;
                    try { amt = Long.parseLong(args[2]); } catch (NumberFormatException ex) { amt = -1; }
                    String err = plugin.getShards().payShards(p.getUniqueId(), p.getName(), target.getUniqueId(), target.getName(), amt);
                    if (err != null) {
                        p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
                    } else {
                        p.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "Sent " + GuiTheme.ACCENT + amt + " Shards" + GuiTheme.SUCCESS + " to <white>" + target.getName() + "</white>."));
                        target.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "Received " + GuiTheme.ACCENT + amt + " Shards" + GuiTheme.SUCCESS + " from <white>" + p.getName() + "</white>."));
                    }
                    return true;
                }
                if ((sub.equals("give") || sub.equals("take") || sub.equals("set")) && args.length >= 3) {
                    if (!sender.hasPermission("fractured.shards.admin")) return noPerm(sender);
                    OfflinePlayer target = Bukkit.getOfflinePlayer(args[1]);
                    long amt;
                    try { amt = Long.parseLong(args[2]); } catch (NumberFormatException ex) { amt = -1; }
                    String targetName = target.getName() != null ? target.getName() : args[1];
                    boolean ok = switch (sub) {
                        case "give" -> plugin.getShards().addShards(target.getUniqueId(), sender.getName(), amt, "admin:give");
                        case "take" -> plugin.getShards().takeShards(target.getUniqueId(), sender.getName(), amt, "admin:take");
                        case "set" -> plugin.getShards().setShards(target.getUniqueId(), targetName, amt, sender.getName());
                        default -> false;
                    };
                    sender.sendMessage(GuiTheme.mm(ok
                            ? GuiTheme.SUCCESS + "Updated <white>" + targetName + "</white> shards (" + sub + " " + amt + "). New balance: " + GuiTheme.ACCENT + plugin.getShards().getShards(target.getUniqueId())
                            : GuiTheme.DANGER + "Invalid amount or insufficient shards."));
                    return true;
                }
                sender.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Usage: /shards [top | pay <player> <amount> | give|take|set <player> <amount>]"));
                return true;
            }
            case "fs" -> {
                return handleFs(sender, args);
            }
            default -> {
                return false;
            }
        }
        } finally {
            plugin.getTimings().record("cmd:" + name, System.nanoTime() - startNs);
        }
    }







    private boolean checkPlaytimeUtility(Player p, String bypassPerm, int reqHours, String cmdName) {
        if (!plugin.getConfig().getBoolean("playtime-perks.enabled", true)) {
            p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Playtime utility shortcuts are currently disabled."));
            return false;
        }
        if (p.hasPermission(bypassPerm)) return true;
        long playedSec = plugin.getScoreboard().getPlaytimeSeconds(p.getUniqueId());
        long reqSec = reqHours * 3600L;
        if (playedSec >= reqSec) return true;
        long leftMins = (reqSec - playedSec + 59L) / 60L;
        p.sendMessage(GuiTheme.mm(GuiTheme.GOLD + "⏳ <white>" + cmdName + GuiTheme.MUTED + " unlocks at <white>" + reqHours + " hours</white> of active playtime (100% Non-P2W)! "
                + GuiTheme.ACCENT + "Remaining: " + (leftMins / 60) + "h " + (leftMins % 60) + "m."));
        return false;
    }



    private boolean handlePlayerWarp(CommandSender sender, String[] args) {
        if (!(sender instanceof Player p)) return onlyPlayers(sender);
        if (args.length == 0 || args[0].equalsIgnoreCase("list")) {
            plugin.getMenuManager().openRoot(p, new PlayerWarpsMenu(plugin.getMenuManager(), plugin.getPlayerWarps(), plugin.getTeleports()));
            return true;
        }
        if (args[0].equalsIgnoreCase("set") || args[0].equalsIgnoreCase("create")) {
            if (args.length < 2) {
                p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Usage: /pwarp set <name> [description]"));
                return true;
            }
            String desc = args.length >= 3 ? String.join(" ", Arrays.copyOfRange(args, 2, args.length)) : "Community Shop & Hangout";
            String err = plugin.getPlayerWarps().createWarp(p, args[1], desc);
            if (err != null) p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
            return true;
        }
        if (args[0].equalsIgnoreCase("delete") || args[0].equalsIgnoreCase("remove")) {
            if (args.length < 2) {
                p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Usage: /pwarp delete <name>"));
                return true;
            }
            String err = plugin.getPlayerWarps().deleteWarp(p, args[1]);
            if (err != null) p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
            return true;
        }
        PlayerWarpService.PlayerWarp pw = plugin.getPlayerWarps().get(args[0]);
        if (pw == null) {
            p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Player warp '" + args[0] + "' not found. Browse all warps with /pwarp!"));
            return true;
        }
        Location dest = pw.toLocation();
        if (dest == null) {
            p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "That warp's world is not loaded."));
            return true;
        }
        plugin.getPlayerWarps().recordVisit(pw);
        plugin.getTeleports().teleport(p, dest, "Player Warp: " + pw.name);
        return true;
    }

    private boolean handlePit(CommandSender sender, String[] args) {
        if (args.length == 0 || args[0].equalsIgnoreCase("info")) {
            FracturePitService.PitBounds b = plugin.getFracturePit().getPit();
            if (b == null) {
                sender.sendMessage(GuiTheme.mm(GuiTheme.MUTED + "Spawn Fracture Pit is not set yet. Stand in the pit and run <white>/pit set 20</white>."));
            } else {
                sender.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "<bold>⚔ Spawn Fracture Pit:</bold> <white>"
                        + b.world() + " (" + (int) b.cx() + ", " + (int) b.cy() + ", " + (int) b.cz() + ") r=" + (int) b.radius()
                        + GuiTheme.MUTED + " | Jump Pads: <white>" + plugin.getFracturePit().padCount()));
            }
            return true;
        }
        if (!sender.hasPermission("fractured.pit.admin")) return noPerm(sender);
        if (!(sender instanceof Player p)) return onlyPlayers(sender);
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "set" -> {
                double r = args.length >= 2 ? parseRadius(args[1]) : 20.0;
                boolean ok = plugin.getFracturePit().setPit(p.getLocation(), r);
                p.sendMessage(GuiTheme.mm(ok ? GuiTheme.SUCCESS + "⚔ Set Spawn Fracture Pit (radius " + (int) r + ")! PvP is now live inside the pit."
                        : GuiTheme.DANGER + "Invalid radius (min 4)."));
            }
            case "addpad" -> {
                boolean ok = plugin.getFracturePit().addJumpPad(p.getLocation());
                p.sendMessage(GuiTheme.mm(ok ? GuiTheme.SUCCESS + "▲ Placed Fracture Pit Jump Pad! (Auto-locks when Combat-Tagged)" : GuiTheme.DANGER + "Failed to place jump pad."));
            }
            case "clearpads" -> {
                int n = plugin.getFracturePit().clearJumpPads();
                p.sendMessage(GuiTheme.mm(GuiTheme.GOLD + "Cleared " + n + " Jump Pad registration(s)."));
            }
            case "clear" -> {
                plugin.getFracturePit().clearPit();
                p.sendMessage(GuiTheme.mm(GuiTheme.GOLD + "Cleared Spawn Fracture Pit bounds."));
            }
            default -> p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Usage: /pit <info | set <radius> | addpad | clearpads | clear>"));
        }
        return true;
    }

    private boolean handleShrine(CommandSender sender, String[] args) {
        if (args.length == 0 || args[0].equalsIgnoreCase("list")) {
            List<LootShrineService.Shrine> list = plugin.getLootShrines().listShrines();
            sender.sendMessage(GuiTheme.mm(GuiTheme.UNSTABLE + "<bold>🏛 Refilling Loot Shrines (" + list.size() + "):</bold>"));
            if (list.isEmpty()) {
                sender.sendMessage(GuiTheme.mm(GuiTheme.MUTED + "No Loot Shrines placed yet. Admins: run /shrine build <name>"));
            } else {
                long now = System.currentTimeMillis();
                for (LootShrineService.Shrine s : list) {
                    long mins = Math.max(0L, (s.nextRefill - now) / 60_000L);
                    sender.sendMessage(GuiTheme.mm(" " + GuiTheme.GOLD + "• <white>" + s.name + GuiTheme.MUTED + " @ <white>"
                            + s.x + ", " + s.y + ", " + s.z + " (" + s.world + ")" + GuiTheme.DARK + " — Refill in " + mins + "m"));
                }
            }
            return true;
        }
        if (!sender.hasPermission("fractured.shrine.admin")) return noPerm(sender);
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "build" -> {
                if (!(sender instanceof Player p)) return onlyPlayers(sender);
                if (args.length < 2) { p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Usage: /shrine build <name>")); return true; }
                String err = plugin.getLootShrines().buildAndCreateShrine(args[1], p.getLocation());
                p.sendMessage(GuiTheme.mm(err == null ? GuiTheme.SUCCESS + "🏛 Built & stocked Loot Shrine '" + args[1] + "' (auto-refills every 2h)!" : GuiTheme.DANGER + err));
            }
            case "create" -> {
                if (!(sender instanceof Player p)) return onlyPlayers(sender);
                if (args.length < 2) { p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Usage: /shrine create <name>")); return true; }
                String err = plugin.getLootShrines().registerShrine(args[1], p.getLocation());
                p.sendMessage(GuiTheme.mm(err == null ? GuiTheme.SUCCESS + "🏛 Registered Loot Shrine '" + args[1] + "' at your location!" : GuiTheme.DANGER + err));
            }
            case "refill" -> {
                int n = plugin.getLootShrines().refillAllNow(true);
                sender.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "Refilled " + n + " Loot Shrine(s)!"));
            }
            case "delete" -> {
                if (args.length < 2) { sender.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Usage: /shrine delete <name>")); return true; }
                boolean ok = plugin.getLootShrines().deleteShrine(args[1]);
                sender.sendMessage(GuiTheme.mm(ok ? GuiTheme.GOLD + "Deleted Loot Shrine '" + args[1] + "'." : GuiTheme.DANGER + "Shrine not found."));
            }
            default -> sender.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Usage: /shrine <list | build <name> | create <name> | refill | delete <name>>"));
        }
        return true;
    }

    private boolean handlePoll(CommandSender sender, String[] args) {
        if (args.length == 0 || args[0].equalsIgnoreCase("status")) {
            if (sender instanceof Player p) plugin.getPolls().sendStatus(p);
            else sender.sendMessage(GuiTheme.mm(plugin.getPolls().isPollActive() ? GuiTheme.SUCCESS + "A poll is currently active." : GuiTheme.MUTED + "No active poll."));
            return true;
        }
        if (args[0].equalsIgnoreCase("vote") && args.length >= 2) {
            if (!(sender instanceof Player p)) return onlyPlayers(sender);
            int choice = -1;
            try { choice = Integer.parseInt(args[1]); } catch (NumberFormatException ignored) {}
            String err = plugin.getPolls().castVote(p, choice);
            if (err != null) p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
            return true;
        }
        if (!sender.hasPermission("fractured.poll.admin")) return noPerm(sender);
        if (args[0].equalsIgnoreCase("end")) {
            String err = plugin.getPolls().endPoll(true);
            if (err != null) sender.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
            return true;
        }
        if (args[0].equalsIgnoreCase("start") && args.length >= 2) {
            int startIdx = 1;
            int durationSec = plugin.getConfig().getInt("polls.default-duration-seconds", 120);
            try {
                durationSec = Integer.parseInt(args[1]);
                startIdx = 2;
            } catch (NumberFormatException ignored) {}
            String joined = String.join(" ", Arrays.copyOfRange(args, startIdx, args.length));
            String[] parts = joined.split("\\|");
            if (parts.length < 3) {
                sender.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Usage: /poll start [120] Next Fracture Event? | Blood Moon | Fracture Rift"));
                return true;
            }
            List<String> opts = new ArrayList<>();
            for (int i = 1; i < parts.length; i++) {
                String opt = parts[i].trim();
                if (!opt.isEmpty()) opts.add(opt);
            }
            String err = plugin.getPolls().startPoll(durationSec, parts[0].trim(), opts);
            if (err != null) sender.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
            return true;
        }
        sender.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Usage: /poll <start [sec] <Question | Opt1 | Opt2> | vote <num> | status | end>"));
        return true;
    }

    private boolean handleBooster(CommandSender sender, String[] args) {
        if (args.length == 0 || args[0].equalsIgnoreCase("status")) {
            sender.sendMessage(GuiTheme.mm(GuiTheme.GOLD + "<bold>★ Active Global Booster:</bold> <white>" + plugin.getBoosters().getStatusLine()));
            if (sender instanceof Player p) {
                int xp = plugin.getBoosters().countOwned(p.getUniqueId(), BoosterService.BoosterType.XP);
                int sell = plugin.getBoosters().countOwned(p.getUniqueId(), BoosterService.BoosterType.SELL);
                p.sendMessage(GuiTheme.mm(GuiTheme.MUTED + "Your Boosters: " + GuiTheme.SUCCESS + xp + "x XP"
                        + GuiTheme.DARK + " | " + GuiTheme.GOLD + sell + "x Sell "
                        + GuiTheme.ACCENT + "(/booster activate <xp|sell>)"));
            }
            return true;
        }
        if (args[0].equalsIgnoreCase("activate") && args.length >= 2) {
            if (!(sender instanceof Player p)) return onlyPlayers(sender);
            BoosterService.BoosterType type;
            try { type = BoosterService.BoosterType.valueOf(args[1].toUpperCase(Locale.ROOT)); } catch (Exception ex) {
                p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Use: /booster activate <xp|sell>"));
                return true;
            }
            String err = plugin.getBoosters().activateFromInventory(p, type);
            if (err != null) p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
            return true;
        }
        if (args[0].equalsIgnoreCase("give") && args.length >= 3) {
            if (!sender.hasPermission("fractured.booster.admin")) return noPerm(sender);
            OfflinePlayer target = Bukkit.getOfflinePlayer(args[1]);
            BoosterService.BoosterType type;
            try { type = BoosterService.BoosterType.valueOf(args[2].toUpperCase(Locale.ROOT)); } catch (Exception ex) {
                sender.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Type must be XP or SELL."));
                return true;
            }
            int mins = 60;
            if (args.length >= 4) { try { mins = Integer.parseInt(args[3]); } catch (NumberFormatException ignored) {} }
            boolean ok = plugin.getBoosters().giveBooster(target.getUniqueId(), type, mins);
            sender.sendMessage(GuiTheme.mm(ok ? GuiTheme.SUCCESS + "Gave " + args[1] + " a " + mins + "m " + type.display + " Booster!" : GuiTheme.DANGER + "Failed to give booster."));
            return true;
        }
        sender.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Usage: /booster <status | activate <xp|sell> | give <player> <xp|sell> [mins]>"));
        return true;
    }

    private boolean handleBoss(CommandSender sender, String[] args) {
        if (args.length == 0 || args[0].equalsIgnoreCase("status")) {
            sender.sendMessage(GuiTheme.mm(GuiTheme.UNSTABLE + "<bold>☠ World Boss (Fractured Warden):</bold> <white>" + plugin.getWorldBoss().getStatusLine()));
            return true;
        }
        if (!sender.hasPermission("fractured.boss.admin")) return noPerm(sender);
        if (args[0].equalsIgnoreCase("spawn")) {
            if (!(sender instanceof Player p)) return onlyPlayers(sender);
            String err = plugin.getWorldBoss().spawnWorldBoss(p.getLocation());
            if (err != null) sender.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
            return true;
        }
        if (args[0].equalsIgnoreCase("kill") || args[0].equalsIgnoreCase("despawn")) {
            boolean ok = plugin.getWorldBoss().despawnBoss(true);
            if (!ok) sender.sendMessage(GuiTheme.mm(GuiTheme.MUTED + "No World Boss is currently active."));
            return true;
        }
        sender.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Usage: /boss <status | spawn | kill>"));
        return true;
    }

    private boolean handleEnd(CommandSender sender, String[] args) {
        if (args.length == 0 || args[0].equalsIgnoreCase("status")) {
            if (plugin.getEndDimension().isEndLocked()) {
                sender.sendMessage(GuiTheme.mm(GuiTheme.UNSTABLE + "<bold>🐉 THE END IS LOCKED!</bold> "
                        + GuiTheme.MUTED + "End Opening in <white>" + plugin.getEndDimension().formattedCountdown()));
            } else {
                sender.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "<bold>🐉 THE END IS OPEN!</bold> "
                        + GuiTheme.MUTED + "Dragon Egg gives +2 Hearts & Speed I while carried!"));
            }
            sender.sendMessage(GuiTheme.mm(plugin.getEndDimension().getEggApproxLocationString()));
            return true;
        }
        if (args[0].equalsIgnoreCase("egg")) {
            sender.sendMessage(GuiTheme.mm(plugin.getEndDimension().getEggApproxLocationString()));
            return true;
        }
        if (!sender.hasPermission("fractured.end.admin")) return noPerm(sender);
        if (args[0].equalsIgnoreCase("unlock")) {
            plugin.getEndDimension().unlockEnd(true);
            return true;
        }
        if (args[0].equalsIgnoreCase("lock") && args.length >= 2) {
            String raw = args[1].toLowerCase(Locale.ROOT);
            long ms = -1L;
            try {
                if (raw.endsWith("d")) ms = Long.parseLong(raw.substring(0, raw.length() - 1)) * 86_400_000L;
                else if (raw.endsWith("h")) ms = Long.parseLong(raw.substring(0, raw.length() - 1)) * 3_600_000L;
                else if (raw.endsWith("m")) ms = Long.parseLong(raw.substring(0, raw.length() - 1)) * 60_000L;
                else ms = Long.parseLong(raw) * 86_400_000L;
            } catch (NumberFormatException ignored) {}
            if (ms <= 0L) {
                sender.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Usage: /end lock <7d | 12h | 30m>"));
                return true;
            }
            plugin.getEndDimension().lockForMillis(ms);
            return true;
        }
        sender.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Usage: /end <status | egg | lock <7d|12h> | unlock>"));
        return true;
    }

    private boolean handleBorder(CommandSender sender, String[] args) {
        if (args.length == 0 || args[0].equalsIgnoreCase("status")) {
            int sz = (int) plugin.getWorldBorder().getCurrentSize();
            sender.sendMessage(GuiTheme.mm(GuiTheme.PRIMARY + "<bold>🌍 Smart World Border:</bold> <white>" + sz + " × " + sz + " blocks"
                    + GuiTheme.MUTED + " (Weekly Fracture Expansion: +2,000 blocks)"));
            return true;
        }
        if (!sender.hasPermission("fractured.border.admin")) return noPerm(sender);
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "init" -> {
                double size = 0;
                if (args.length >= 2) { try { size = Double.parseDouble(args[1]); } catch (NumberFormatException ignored) {} }
                String err = plugin.getWorldBorder().initTightBorder(size);
                if (err != null) sender.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
            }
            case "expand" -> {
                double add = 0;
                long secs = 0;
                if (args.length >= 2) { try { add = Double.parseDouble(args[1]); } catch (NumberFormatException ignored) {} }
                if (args.length >= 3) { try { secs = Long.parseLong(args[2]); } catch (NumberFormatException ignored) {} }
                String err = plugin.getWorldBorder().triggerBorderFracture(add, secs);
                if (err != null) sender.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
            }
            case "set" -> {
                if (args.length < 2) { sender.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Usage: /border set <size> [seconds]")); return true; }
                double sz = -1;
                long secs = 0;
                try { sz = Double.parseDouble(args[1]); } catch (NumberFormatException ignored) {}
                if (args.length >= 3) { try { secs = Long.parseLong(args[2]); } catch (NumberFormatException ignored) {} }
                String err = plugin.getWorldBorder().setSize(sz, secs);
                sender.sendMessage(GuiTheme.mm(err == null ? GuiTheme.SUCCESS + "Set World Border to " + (int) sz + " × " + (int) sz + "!" : GuiTheme.DANGER + err));
            }
            default -> sender.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Usage: /border <status | init [5000] | expand [2000] [60] | set <size>>"));
        }
        return true;
    }

    private boolean handleDuel(CommandSender sender, String[] args) {
        if (!(sender instanceof Player p)) return onlyPlayers(sender);
        if (args.length == 0) {
            p.sendMessage(GuiTheme.mm(GuiTheme.GOLD + "Usage: <white>/duel <player> [wager] | accept | deny | spectate | leave"));
            return true;
        }
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "accept" -> {
                String err = plugin.getDuels().respond(p, true);
                if (err != null) p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
            }
            case "deny" -> {
                String err = plugin.getDuels().respond(p, false);
                if (err != null) p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
            }
            case "spectate", "watch" -> {
                String err = plugin.getDuels().spectate(p);
                if (err != null) p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
            }
            case "leave" -> {
                if (!plugin.getDuels().leaveSpectate(p)) {
                    p.sendMessage(GuiTheme.mm(GuiTheme.MUTED + "You are not currently spectating a duel."));
                }
            }
            case "setarena" -> {
                if (!p.hasPermission("fractured.duel.admin")) return noPerm(sender);
                if (args.length < 2) { p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Usage: /duel setarena <1|2|spec>")); return true; }
                boolean ok = plugin.getDuels().setArenaSpot(args[1], p.getLocation());
                p.sendMessage(GuiTheme.mm(ok ? GuiTheme.SUCCESS + "Saved Duel Arena point '" + args[1] + "'!" : GuiTheme.DANGER + "Use slot: 1, 2, or spec."));
            }
            default -> {
                Player target = Bukkit.getPlayerExact(args[0]);
                if (target == null || !plugin.getVanishService().canSee(p, target)) {
                    p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Player not online."));
                    return true;
                }
                long wager = args.length >= 2 ? MoneyUtil.parseCents(args[1]) : 0L;
                if (wager < 0) { p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Invalid wager amount.")); return true; }
                String err = plugin.getDuels().challenge(p, target, wager);
                if (err != null) p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
            }
        }
        return true;
    }

    private boolean handleFracture(CommandSender sender, String[] args) {
        if (args.length == 0 || args[0].equalsIgnoreCase("status")) {
            sender.sendMessage(GuiTheme.mm(GuiTheme.UNSTABLE + "<bold>⚡ Fracture Event:</bold> <white>" + plugin.getFractureEvents().getStatusLine()));
            return true;
        }
        if (!sender.hasPermission("fractured.fracture.admin")) return noPerm(sender);
        if (args[0].equalsIgnoreCase("stop")) {
            String err = plugin.getFractureEvents().stopEvent(true);
            if (err != null) sender.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
            return true;
        }
        if (args[0].equalsIgnoreCase("start") && args.length >= 2) {
            FractureEventService.EventType type;
            try {
                type = FractureEventService.EventType.valueOf(args[1].toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ex) {
                sender.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Unknown event. Choose: blood_moon, gravity_shift, fracture_rift, economic_fracture"));
                return true;
            }
            int mins = 30;
            if (args.length >= 3) {
                try { mins = Integer.parseInt(args[2]); } catch (NumberFormatException ignored) {}
            }
            String err = plugin.getFractureEvents().startEvent(type, mins);
            if (err != null) sender.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
            return true;
        }
        sender.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Usage: /fracture <status | start <blood_moon|gravity_shift|fracture_rift|economic_fracture> [mins] | stop>"));
        return true;
    }

    private boolean handleArtifact(CommandSender sender, String[] args) {
        if (args.length == 0 || args[0].equalsIgnoreCase("list")) {
            sender.sendMessage(GuiTheme.mm(GuiTheme.UNSTABLE + "<bold>⚡ 1-of-1 Server Artifacts:</bold>"));
            for (ArtifactService.ArtifactDef def : plugin.getArtifacts().getDefinitions()) {
                ArtifactService.ArtifactState st = plugin.getArtifacts().getState(def.id());
                String holder = (st == null || !st.active()) ? GuiTheme.DARK + "Unclaimed / Not Spawned"
                        : GuiTheme.GOLD + (st.holderName() == null || st.holderName().isBlank() ? "Dropped on Ground" : st.holderName());
                sender.sendMessage(GuiTheme.mm(" - " + def.display() + " " + GuiTheme.DARK + "» " + holder));
            }
            return true;
        }
        if (!sender.hasPermission("fractured.artifact.admin")) return noPerm(sender);
        if (args[0].equalsIgnoreCase("spawn") && args.length >= 2) {
            Player target = args.length >= 3 ? Bukkit.getPlayerExact(args[2]) : (sender instanceof Player p ? p : null);
            if (target == null) { sender.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Target player must be online.")); return true; }
            String err = plugin.getArtifacts().spawnUniqueArtifact(args[1], target);
            if (err != null) sender.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
            return true;
        }
        if (args[0].equalsIgnoreCase("reset") && args.length >= 2) {
            boolean ok = plugin.getArtifacts().resetArtifact(args[1]);
            sender.sendMessage(GuiTheme.mm(ok ? GuiTheme.GOLD + "Reset 1-of-1 lock for artifact '" + args[1] + "'." : GuiTheme.DANGER + "Unknown artifact ID."));
            return true;
        }
        sender.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Usage: /artifact <list | spawn <id> [player] | reset <id>>"));
        return true;
    }

    private boolean handleFaction(CommandSender sender, String[] args) {
        FactionService fs = plugin.getFactions();
        if (args.length >= 2 && args[0].equalsIgnoreCase("reset")) {
            if (!sender.hasPermission("fractured.war.admin")) return noPerm(sender);
            OfflinePlayer target = Bukkit.getOfflinePlayer(args[1]);
            boolean ok = fs.forceResetClan(target.getUniqueId());
            if (ok && target.isOnline() && target.getPlayer() != null) {
                plugin.getRoles().applyPlayer(target.getPlayer());
                fs.promptClanSelection(target.getPlayer(), false);
            }
            sender.sendMessage(GuiTheme.mm(ok
                    ? GuiTheme.SUCCESS + "✔ Reset Dimension Clan for <white>" + args[1] + "</white> — they can now choose a new Clan!"
                    : GuiTheme.DANGER + "Failed to reset clan."));
            return true;
        }
        if (!(sender instanceof Player p)) return onlyPlayers(sender);
        if (args.length == 0) {
            if (!fs.hasClan(p.getUniqueId())) fs.promptClanSelection(p, false);
            else if (wantsDialog(p, args)) plugin.getDialogMenus().openFactionsDialog(p);
            else plugin.getMenuManager().openRoot(p, new com.fracturedsmp.modules.factions.ClanSelectMenu(plugin.getMenuManager(), fs));
            return true;
        }
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "choose", "select" -> {
                if (wantsDialog(p, new String[]{})) plugin.getDialogMenus().openClanSelectionDialog(p, false);
                else plugin.getMenuManager().openRoot(p, new com.fracturedsmp.modules.factions.ClanSelectMenu(plugin.getMenuManager(), fs));
            }
            case "list" -> {
                p.sendMessage(GuiTheme.mm(GuiTheme.UNSTABLE + "<bold>Dimension Clans (Max: 1 role only):</bold>"));
                for (FactionService.FactionDef d : fs.getFactions()) {
                    FactionService.FactionStats st = fs.getStats(d.id());
                    p.sendMessage(GuiTheme.mm(" - " + d.tag() + " <white>(" + d.dimensionName() + ") " + GuiTheme.MUTED
                            + "Leader: <white>" + d.leaderIgn() + GuiTheme.MUTED + " | Members: <white>" + fs.countMembers(d.id())
                            + GuiTheme.MUTED + " | Role: " + GuiTheme.ACCENT + d.discordRoleName()
                            + GuiTheme.MUTED + " | Wins: " + GuiTheme.GOLD + st.warWins()));
                }
            }
            case "join" -> {
                if (args.length < 2) { p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Usage: /clan join <voidborn|vsaders|arcs>")); return true; }
                String err = fs.joinFaction(p, args[1]);
                if (err != null) p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
                else plugin.getRoles().applyPlayer(p);
            }
            case "spawn" -> {
                FactionService.FactionDef myClan = fs.getPlayerFaction(p.getUniqueId());
                if (myClan == null) {
                    p.sendMessage(GuiTheme.mm(GuiTheme.GOLD + "Choose your Clan first with /clan choose!"));
                    return true;
                }
                Location dimSpawn = fs.resolveClanDimensionSpawn(myClan);
                if (dimSpawn == null) { p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Dimension world is not loaded.")); return true; }
                plugin.getTeleports().teleport(p, dimSpawn, myClan.display() + " (" + myClan.dimensionName() + ")");
            }
            case "setspawn" -> {
                if (!p.hasPermission("fractured.war.admin") && !p.hasPermission("fractured.spawn.manage")) return noPerm(sender);
                if (args.length < 2) { p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Usage: /clan setspawn <voidborn|vsaders|arcs>")); return true; }
                String err = fs.setDimensionSpawn(args[1], p.getLocation());
                p.sendMessage(GuiTheme.mm(err == null
                        ? GuiTheme.SUCCESS + "✔ Saved custom Dimension Spawn for <white>" + args[1] + "</white> at your location!"
                        : GuiTheme.DANGER + err));
            }
            case "leave" -> {
                String err = fs.leaveFaction(p);
                p.sendMessage(GuiTheme.mm(err == null ? GuiTheme.GOLD + "You left your Dimension Clan." : GuiTheme.DANGER + err));
                plugin.getRoles().applyPlayer(p);
            }
            case "recruit" -> {
                if (args.length < 2) { p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Usage: /clan recruit <player>")); return true; }
                Player target = Bukkit.getPlayerExact(args[1]);
                if (target == null) { p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Player not online.")); return true; }
                String err = fs.recruitPlayer(p, target);
                p.sendMessage(GuiTheme.mm(err == null ? GuiTheme.SUCCESS + "Sent Clan recruitment invite to " + target.getName() + "!" : GuiTheme.DANGER + err));
            }
            case "accept" -> {
                String err = fs.acceptRecruit(p);
                if (err != null) p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
                else plugin.getRoles().applyPlayer(p);
            }
            case "ally" -> {
                if (args.length < 2) { p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Usage: /clan ally <voidborn|vsaders|arcs>")); return true; }
                String res = fs.toggleAlly(p, args[1]);
                if (!"ALLIED".equals(res) && !"UNALLIED".equals(res)) p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + res));
            }
            case "setrally" -> {
                String err = fs.setRally(p);
                if (err != null) p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
            }
            case "rally" -> {
                String fId = fs.getPlayerFactionId(p.getUniqueId());
                if (fId == null) { p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Join a Dimension Clan first (/clan choose).")); return true; }
                Location rally = fs.getRally(fId);
                if (rally == null) { p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "No rally point set yet.")); return true; }
                plugin.getTeleports().teleport(p, rally, fs.getFaction(fId).display() + " Rally");
            }
            default -> plugin.getDialogMenus().openFactionsDialog(p);
        }
        return true;
    }

    private boolean handleWar(CommandSender sender, String[] args) {
        WarEventService ws = plugin.getWarEvents();
        if (args.length == 0 || args[0].equalsIgnoreCase("status")) {
            WarEventService.ActiveWar war = ws.getActiveWar();
            if (war == null) {
                sender.sendMessage(GuiTheme.mm(GuiTheme.MUTED + "No Dimension War is currently active."));
            } else {
                long secs = Math.max(0L, (war.endsAt - System.currentTimeMillis()) / 1000L);
                sender.sendMessage(GuiTheme.mm(GuiTheme.UNSTABLE + "<bold>⚔ ACTIVE WAR: " + war.title + "</bold>"));
                sender.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Attackers (" + war.attackerScore + "): " + ws.formatSideTags(war.attackerFactions)));
                sender.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "Defenders (" + war.defenderScore + "): " + ws.formatSideTags(war.defenderFactions)));
                sender.sendMessage(GuiTheme.mm(GuiTheme.MUTED + "Time Left: <white>" + (secs / 60) + "m " + (secs % 60) + "s"));
            }
            return true;
        }
        if (!sender.hasPermission("fractured.war.admin") && !sender.hasPermission("fractured.faction.lead")) return noPerm(sender);

        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "start" -> {
                if (args.length < 3) {
                    sender.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Usage: /war start <attacker> <defender> [minutes] [Event Title...]"));
                    return true;
                }
                int mins = 30;
                int titleStart = 3;
                if (args.length >= 4) {
                    try { mins = Integer.parseInt(args[3]); titleStart = 4; } catch (NumberFormatException ignored) {}
                }
                String title = args.length > titleStart ? String.join(" ", Arrays.copyOfRange(args, titleStart, args.length)) : "";
                String err = ws.startWar(args[1], args[2], mins, title);
                if (err != null) sender.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
                else plugin.getAudit().log(sender.getName(), "WAR_START", args[1] + " vs " + args[2] + " (" + title + ")");
            }
            case "ally" -> {
                if (args.length < 3) {
                    sender.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Usage: /war ally <joiningArmy> <sideArmy>"));
                    return true;
                }
                String err = ws.joinWarAsAlly(args[1], args[2]);
                if (err != null) sender.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
            }
            case "stop" -> {
                String err = ws.stopWar(true);
                if (err != null) sender.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
            }
            default -> sender.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Usage: /war <start <atk> <def> [mins] [title] | ally <army> <side> | status | stop>"));
        }
        return true;
    }

    private boolean handleDonate(CommandSender sender, String[] args) {
        if (args.length >= 3 && args[0].equalsIgnoreCase("add")) {
            if (!sender.hasPermission("fractured.donate.admin")) return noPerm(sender);
            double amt;
            try { amt = Double.parseDouble(args[2]); } catch (NumberFormatException ex) { amt = -1; }
            if (amt <= 0) { sender.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Invalid donation amount.")); return true; }
            plugin.getDonations().recordDonation(args[1], amt);
            plugin.getAudit().log(sender.getName(), "DONATE", "Recorded " + amt + " from " + args[1]);
            return true;
        }
        if (args.length >= 2 && args[0].equalsIgnoreCase("setgoal")) {
            if (!sender.hasPermission("fractured.donate.admin")) return noPerm(sender);
            double target;
            try { target = Double.parseDouble(args[1]); } catch (NumberFormatException ex) { target = -1; }
            if (target <= 0) { sender.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Invalid target amount.")); return true; }
            String title = args.length >= 3 ? String.join(" ", Arrays.copyOfRange(args, 2, args.length)) : null;
            plugin.getDonations().setGoal(target, title);
            sender.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "Updated server upgrade goal!"));
            return true;
        }
        if (args.length >= 1 && args[0].equalsIgnoreCase("reset")) {
            if (!sender.hasPermission("fractured.donate.admin")) return noPerm(sender);
            plugin.getDonations().resetProgress();
            sender.sendMessage(GuiTheme.mm(GuiTheme.GOLD + "Reset donation goal progress to 0."));
            return true;
        }
        if (!(sender instanceof Player p)) return onlyPlayers(sender);
        plugin.getDialogMenus().openDonateDialog(p);
        return true;
    }

    private boolean handleTag(CommandSender sender, String[] args) {
        if (args.length >= 3 && args[0].equalsIgnoreCase("give")) {
            if (!sender.hasPermission("fractured.tag.admin")) return noPerm(sender);
            OfflinePlayer target = Bukkit.getOfflinePlayer(args[1]);
            boolean ok = plugin.getCosmetics().grantSpecialTag(target.getUniqueId(), args[2]);
            if (ok && target.isOnline() && target.getPlayer() != null) plugin.getRoles().applyPlayer(target.getPlayer());
            sender.sendMessage(GuiTheme.mm(ok ? GuiTheme.SUCCESS + "Granted special tag '" + args[2] + "' to " + args[1] : GuiTheme.DANGER + "Unknown special tag."));
            return true;
        }
        if (args.length >= 3 && args[0].equalsIgnoreCase("setcustom")) {
            if (!sender.hasPermission("fractured.tag.admin")) return noPerm(sender);
            OfflinePlayer target = Bukkit.getOfflinePlayer(args[1]);
            String raw = String.join(" ", Arrays.copyOfRange(args, 2, args.length));
            plugin.getCosmetics().setCustomTagAdmin(target.getUniqueId(), raw);
            if (target.isOnline() && target.getPlayer() != null) plugin.getRoles().applyPlayer(target.getPlayer());
            sender.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "Set custom tag for " + args[1] + " -> " + plugin.getCosmetics().getFormattedActiveTag(target.getUniqueId())));
            return true;
        }
        if (!(sender instanceof Player p)) return onlyPlayers(sender);
        if (args.length >= 1 && args[0].equalsIgnoreCase("clear")) {
            plugin.getCosmetics().clearActiveTag(p.getUniqueId());
            plugin.getRoles().applyPlayer(p);
            p.sendMessage(GuiTheme.mm(GuiTheme.GOLD + "Cleared your active tag."));
            return true;
        }
        if (args.length >= 2 && args[0].equalsIgnoreCase("custom")) {
            String raw = String.join(" ", Arrays.copyOfRange(args, 1, args.length));
            String err = plugin.getCosmetics().setCustomTag(p, raw, false);
            if (err == null) {
                plugin.getRoles().applyPlayer(p);
                p.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "Equipped custom tag: " + plugin.getCosmetics().getFormattedActiveTag(p.getUniqueId())));
            } else {
                p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
            }
            return true;
        }
        if (wantsDialog(p, args)) plugin.getDialogMenus().openTagsDialog(p);
        else plugin.getMenuManager().openRoot(p, new CosmeticsMenu(plugin.getMenuManager(), plugin, CosmeticsMenu.Mode.TAGS));
        return true;
    }

    private boolean handleZone(CommandSender sender, String[] args) {
        if (args.length == 0 || args[0].equalsIgnoreCase("info")) {
            if (!(sender instanceof Player p)) return onlyPlayers(sender);
            p.sendMessage(GuiTheme.mm(GuiTheme.ACCENT + "Current Zone: " + plugin.getZones().getFormattedZoneLabel(p.getLocation())));
            return true;
        }
        if (args[0].equalsIgnoreCase("list")) {
            sender.sendMessage(GuiTheme.mm(GuiTheme.PRIMARY + "<bold>Server Zones:</bold>"));
            for (ZoneService.Zone z : plugin.getZones().getZones()) {
                sender.sendMessage(GuiTheme.mm(GuiTheme.DARK + " - <white>" + z.name() + " " + GuiTheme.MUTED + "[" + z.type() + "] @ "
                        + z.world() + String.format(" (%.0f, %.0f) r=%.0f", z.centerX(), z.centerZ(), z.radius())));
            }
            return true;
        }
        if (!sender.hasPermission("fractured.zones.manage")) return noPerm(sender);
        if (!(sender instanceof Player p)) return onlyPlayers(sender);

        if (args[0].equalsIgnoreCase("setspawn") && args.length >= 2) {
            double r = parseRadius(args[1]);
            boolean ok = plugin.getZones().saveZone("spawn", ZoneService.ZoneType.SAFEZONE, p.getLocation(), r);
            p.sendMessage(GuiTheme.mm(ok ? GuiTheme.SUCCESS + "Set Spawn SafeZone (radius " + (int) r + ") at your position!" : GuiTheme.DANGER + "Invalid radius (min 4)."));
            return true;
        }
        if (args[0].equalsIgnoreCase("setwarzone") && args.length >= 2) {
            double r = parseRadius(args[1]);
            boolean ok = plugin.getZones().saveZone("warzone", ZoneService.ZoneType.WARZONE, p.getLocation(), r);
            p.sendMessage(GuiTheme.mm(ok ? GuiTheme.DANGER + "Set WarZone (radius " + (int) r + ") at your position!" : GuiTheme.DANGER + "Invalid radius (min 4)."));
            return true;
        }
        if (args[0].equalsIgnoreCase("setfracture") && args.length >= 2) {
            double r = parseRadius(args[1]);
            boolean ok = plugin.getZones().saveZone("fracturezone", ZoneService.ZoneType.FRACTUREZONE, p.getLocation(), r);
            p.sendMessage(GuiTheme.mm(ok ? GuiTheme.UNSTABLE + "Set High-Risk FractureZone (radius " + (int) r + ") at your position!" : GuiTheme.DANGER + "Invalid radius (min 4)."));
            return true;
        }
        if (args[0].equalsIgnoreCase("create") && args.length >= 4) {
            ZoneService.ZoneType t;
            try { t = ZoneService.ZoneType.valueOf(args[2].toUpperCase(Locale.ROOT)); } catch (Exception ex) { t = null; }
            double r = parseRadius(args[3]);
            boolean ok = t != null && plugin.getZones().saveZone(args[1], t, p.getLocation(), r);
            p.sendMessage(GuiTheme.mm(ok ? GuiTheme.SUCCESS + "Created zone '" + args[1] + "' (" + t + ", r=" + (int) r + ")." : GuiTheme.DANGER + "Usage: /zone create <name> <SAFEZONE|WARZONE> <radius>"));
            return true;
        }
        if (args[0].equalsIgnoreCase("delete") && args.length >= 2) {
            boolean ok = plugin.getZones().deleteZone(args[1]);
            p.sendMessage(GuiTheme.mm(ok ? GuiTheme.GOLD + "Deleted zone '" + args[1] + "'." : GuiTheme.DANGER + "Zone not found."));
            return true;
        }
        p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Usage: /zone <setspawn <r> | setwarzone <r> | create <name> <SAFEZONE|WARZONE> <r> | delete <name> | list | info>"));
        return true;
    }

    private double parseRadius(String s) {
        try { return Double.parseDouble(s); } catch (NumberFormatException e) { return -1; }
    }

    private boolean handleTeam(Player p, String[] args) {
        if (args.length == 0) {
            plugin.getMenuManager().openRoot(p, new TeamMenu(plugin.getMenuManager(), plugin.getTeams(), plugin.getEconomy(), plugin.getUnstable(), plugin.getTeleports()));
            return true;
        }
        TeamService ts = plugin.getTeams();
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "create" -> {
                if (args.length < 2) { p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Usage: /team create <name>")); return true; }
                String err = ts.createTeam(p, args[1]);
                p.sendMessage(GuiTheme.mm(err == null ? GuiTheme.SUCCESS + "Created team [" + args[1] + "]!" : GuiTheme.DANGER + err));
                if (err == null) plugin.getRoles().applyPlayer(p);
            }
            case "chat" -> {
                if (args.length < 2) { p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Usage: /team chat <message>")); return true; }
                ts.sendTeamChat(p, String.join(" ", Arrays.copyOfRange(args, 1, args.length)));
            }
            case "invite" -> {
                if (args.length < 2) { p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Usage: /team invite <player> [team]")); return true; }
                Player target = Bukkit.getPlayerExact(args[1]);
                if (target == null) { p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Player not online.")); return true; }
                String err = ts.invite(p, target, args.length >= 3 ? args[2] : null);
                if (err == null) {
                    p.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "Invited " + target.getName() + " to your team."));
                    target.sendMessage(GuiTheme.mm(GuiTheme.ACCENT + p.getName() + " invited you to their team! Run <white>/team accept"));
                } else p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
            }
            case "accept" -> {
                String err = ts.acceptInvite(p);
                p.sendMessage(GuiTheme.mm(err == null ? GuiTheme.SUCCESS + "Joined the team!" : GuiTheme.DANGER + err));
                if (err == null) plugin.getRoles().applyPlayer(p);
            }
            case "leave" -> {
                String err = ts.leaveTeam(p);
                if ("DISBANDED".equals(err)) p.sendMessage(GuiTheme.mm(GuiTheme.GOLD + "Team disbanded and bank refunded."));
                else p.sendMessage(GuiTheme.mm(err == null ? GuiTheme.GOLD + "You left the team." : GuiTheme.DANGER + err));
                plugin.getRoles().applyPlayer(p);
            }
            case "kick" -> {
                if (args.length < 2) { p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Usage: /team kick <player>")); return true; }
                OfflinePlayer target = Bukkit.getOfflinePlayer(args[1]);
                String err = ts.kickMember(p, target.getUniqueId());
                p.sendMessage(GuiTheme.mm(err == null ? GuiTheme.GOLD + "Kicked " + args[1] + " from your team." : GuiTheme.DANGER + err));
            }
            case "promote" -> {
                if (args.length < 2) { p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Usage: /clan promote <player>")); return true; }
                OfflinePlayer target = Bukkit.getOfflinePlayer(args[1]);
                String err = ts.promoteLeader(p, target.getUniqueId());
                p.sendMessage(GuiTheme.mm(err == null ? GuiTheme.SUCCESS + "Transferred clan leadership to " + args[1] + "!" : GuiTheme.DANGER + err));
            }
            case "officer" -> {
                if (args.length < 2) { p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Usage: /clan officer <player>")); return true; }
                OfflinePlayer target = Bukkit.getOfflinePlayer(args[1]);
                String res = ts.toggleOfficer(p, target.getUniqueId());
                if (res.startsWith("ROLE:")) {
                    p.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + args[1] + " is now <white>" + res.substring(5) + GuiTheme.SUCCESS + "!"));
                } else {
                    p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + res));
                }
            }
            case "tag" -> {
                if (args.length < 2) { p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Usage: /clan tag <2-5 chars>")); return true; }
                String err = ts.setClanTag(p, args[1]);
                if (err == null) {
                    plugin.getRoles().applyPlayer(p);
                    p.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "Updated Clan Tag to <white>[" + args[1].trim().toUpperCase(Locale.ROOT) + "]" + GuiTheme.SUCCESS + "!"));
                } else {
                    p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
                }
            }
            case "desc", "motd" -> {
                if (args.length < 2) { p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Usage: /clan desc <description>")); return true; }
                String err = ts.setClanDescription(p, String.join(" ", Arrays.copyOfRange(args, 1, args.length)));
                p.sendMessage(GuiTheme.mm(err == null ? GuiTheme.SUCCESS + "Updated Clan MOTD!" : GuiTheme.DANGER + err));
            }
            case "color" -> {
                if (args.length < 2) { p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Usage: /clan color <AQUA|GOLD|RED|GREEN|BLUE|LIGHT_PURPLE|YELLOW|CYAN|DARK_RED|GRAY|WHITE>")); return true; }
                String err = ts.setClanColor(p, args[1]);
                if (err == null) {
                    plugin.getRoles().applyPlayer(p);
                    p.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "Updated Clan Tag color to <white>" + args[1].toUpperCase(Locale.ROOT) + GuiTheme.SUCCESS + "!"));
                } else p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
            }
            case "war" -> {
                if (args.length < 2 || args[1].equalsIgnoreCase("status") || args[1].equalsIgnoreCase("list")) {
                    plugin.getMenuManager().openRoot(p, new ClanWarsMenu(plugin.getMenuManager(), plugin.getClanWars(), ts, plugin.getEconomy()));
                    return true;
                }
                String wsub = args[1].toLowerCase(Locale.ROOT);
                if (wsub.equals("declare") && args.length >= 3) {
                    int mins = 15;
                    long wager = 0L;
                    if (args.length >= 4) { try { mins = Integer.parseInt(args[3]); } catch (NumberFormatException ignored) {} }
                    if (args.length >= 5) { wager = Math.max(0L, MoneyUtil.parseCents(args[4])); }
                    String err = plugin.getClanWars().declareWar(p, args[2], mins, wager);
                    if (err != null) p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
                } else if (wsub.equals("accept")) {
                    String err = plugin.getClanWars().acceptWar(p);
                    if (err != null) p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
                } else if (wsub.equals("decline")) {
                    String err = plugin.getClanWars().declineWar(p);
                    if (err != null) p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
                } else if (wsub.equals("surrender")) {
                    String err = plugin.getClanWars().surrenderWar(p);
                    if (err != null) p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
                } else {
                    p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Usage: /clan war <declare <clan> [mins] [wager] | accept | decline | surrender | status>"));
                }
            }
            case "top" -> {
                List<TeamService.TeamInfo> top = ts.getTopClans(10);
                p.sendMessage(GuiTheme.mm(GuiTheme.PRIMARY + "<bold>🏆 TOP CLANS LEADERBOARD</bold>"));
                if (top.isEmpty()) {
                    p.sendMessage(GuiTheme.mm(GuiTheme.MUTED + "No clans founded yet. Run /clan create <name>!"));
                } else {
                    int rank = 1;
                    String sym = plugin.getEconomy().symbol();
                    for (TeamService.TeamInfo t : top) {
                        p.sendMessage(GuiTheme.mm(" " + GuiTheme.GOLD + "#" + (rank++) + " " + GuiTheme.ACCENT + "[" + t.displayTag() + "] <white>" + t.name()
                                + GuiTheme.DARK + " » " + GuiTheme.SUCCESS + "Lv." + t.level()
                                + GuiTheme.MUTED + " (" + t.members().size() + " members, Bank " + MoneyUtil.formatCompact(sym, t.bankCents()) + ")"));
                    }
                }
            }
            case "ally", "enemy", "neutral" -> {
                if (args.length < 2) { p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Usage: /team " + args[0].toLowerCase(Locale.ROOT) + " <teamName>")); return true; }
                TeamService.Relation rel = TeamService.Relation.valueOf(args[0].toUpperCase(Locale.ROOT));
                String err = ts.setRelation(p, args[1], rel);
                if (err != null) p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
            }
            case "vault" -> {
                String err = plugin.getTeamVault().openVault(p);
                if (err != null) p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
            }
            case "vaultlog", "vlog" -> {
                plugin.getTeamVault().sendVaultLogs(p);
            }
            case "bank" -> {
                if (args.length < 2 || args[1].equalsIgnoreCase("balance")) {
                    TeamService.TeamInfo info = ts.getTeam(ts.getPlayerTeam(p.getUniqueId()));
                    p.sendMessage(GuiTheme.mm(info == null ? GuiTheme.DANGER + "You are not in a team."
                            : GuiTheme.ACCENT + "[" + info.name() + "] Bank: " + GuiTheme.GOLD + MoneyUtil.format(plugin.getEconomy().symbol(), info.bankCents())));
                    return true;
                }
                if (args.length >= 3 && args[1].equalsIgnoreCase("deposit")) {
                    long cents = MoneyUtil.parseCents(args[2]);
                    String err = ts.depositBank(p, cents);
                    p.sendMessage(GuiTheme.mm(err == null ? GuiTheme.SUCCESS + "Deposited " + MoneyUtil.format(plugin.getEconomy().symbol(), cents) : GuiTheme.DANGER + err));
                    return true;
                }
                if (args.length >= 3 && args[1].equalsIgnoreCase("withdraw")) {
                    long cents = MoneyUtil.parseCents(args[2]);
                    String err = ts.withdrawBank(p, cents);
                    p.sendMessage(GuiTheme.mm(err == null ? GuiTheme.SUCCESS + "Withdrew " + MoneyUtil.format(plugin.getEconomy().symbol(), cents) : GuiTheme.DANGER + err));
                    return true;
                }
                p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Usage: /team bank <balance|deposit <amt>|withdraw <amt>>"));
            }
            case "home", "warp" -> {
                String type = args[0].toUpperCase(Locale.ROOT);
                if (args.length < 2) { p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Usage: /team " + args[0] + " <name | set <name>>")); return true; }
                if ((args[1].equalsIgnoreCase("sethome") || args[1].equalsIgnoreCase("create") || args[1].equalsIgnoreCase("set")) && args.length >= 3) {
                    String err = ts.setLocation(p, type, args[2]);
                    p.sendMessage(GuiTheme.mm(err == null ? GuiTheme.SUCCESS + "Saved team " + args[0] + " '" + args[2] + "'." : GuiTheme.DANGER + err));
                    return true;
                }
                String t = ts.getPlayerTeam(p.getUniqueId());
                if (t == null) { p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "You are not in a team.")); return true; }
                Location loc = ts.getLocation(t, type, args[1]);
                if (loc == null) { p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Team " + args[0] + " not found.")); return true; }
                plugin.getTeleports().teleport(p, loc, "Team " + args[0] + ": " + args[1]);
            }
            default -> p.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Usage: /team [create|invite|accept|leave|chat|bank|home|warp]"));
        }
        return true;
    }

    private boolean handleFs(CommandSender sender, String[] args) {
        if (args.length == 0 || args[0].equalsIgnoreCase("version")) {
            sender.sendMessage(GuiTheme.mm(GuiTheme.PRIMARY + "<bold>FracturedSMP v6.2.0</bold> " + GuiTheme.MUTED
                    + "(Paper 1.21.11 | Storage: " + plugin.getDatabase().storageLabel()
                    + " | Hooks: " + plugin.getOptionalBridge().getSnapshot() + ")"));
            return true;
        }
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "hooks" -> {
                sender.sendMessage(GuiTheme.mm(GuiTheme.PRIMARY + "<bold>FracturedSMP v6.2 Ecosystem Hooks (" + plugin.getOptionalBridge().countHooked() + "/" + plugin.getOptionalBridge().getSnapshot().size() + "):</bold>"));
                for (Map.Entry<String, Boolean> e : plugin.getOptionalBridge().getSnapshot().entrySet()) {
                    sender.sendMessage(GuiTheme.mm(" - <white>" + e.getKey() + " " + GuiTheme.DARK + "» " + (e.getValue() ? GuiTheme.SUCCESS + "● HOOKED" : GuiTheme.MUTED + "○ Standalone")));
                }
            }
            case "ecoaudit" -> {
                if (!sender.hasPermission("fractured.staff.menu")) return noPerm(sender);
                String filter = args.length >= 2 ? args[1] : null;
                List<EconomyService.EcoLogEntry> logs = plugin.getEconomy().getRecentEcoLogs(filter, 10);
                sender.sendMessage(GuiTheme.mm(GuiTheme.PRIMARY + "<bold>📊 Economy Audit Trail (>= $50k)" + (filter != null ? " [" + filter + "]" : "") + ":</bold>"));
                if (logs.isEmpty()) {
                    sender.sendMessage(GuiTheme.mm(GuiTheme.MUTED + "No large transactions recorded yet."));
                } else {
                    String sym = plugin.getEconomy().symbol();
                    for (EconomyService.EcoLogEntry e : logs) {
                        sender.sendMessage(GuiTheme.mm(" " + GuiTheme.DARK + "#" + e.id() + " <white>" + e.actorName()
                                + (e.targetName().isEmpty() ? "" : GuiTheme.DARK + " → <white>" + e.targetName())
                                + " " + GuiTheme.GOLD + MoneyUtil.format(sym, e.amountCents())
                                + GuiTheme.MUTED + " (" + e.details() + ")"));
                    }
                }
            }
            case "retention" -> {
                if (!sender.hasPermission("fractured.staff.status")) return noPerm(sender);
                RetentionService.RetentionReport r = plugin.getRetention().computeReport();
                double d3Pct = r.d3Eligible() == 0 ? 0.0 : (r.d3Returned() * 100.0) / r.d3Eligible();
                double d7Pct = r.d7Eligible() == 0 ? 0.0 : (r.d7Returned() * 100.0) / r.d7Eligible();
                long avgMins = r.avgPlaytimeSec() / 60L;
                sender.sendMessage(GuiTheme.mm(GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"));
                sender.sendMessage(GuiTheme.mm(GuiTheme.PRIMARY + "<bold>📈 FRACTURED SMP RETENTION ANALYTICS</bold>"));
                sender.sendMessage(GuiTheme.mm(" " + GuiTheme.MUTED + "Total Unique Players: <white>" + r.totalUnique()));
                sender.sendMessage(GuiTheme.mm(" " + GuiTheme.MUTED + "Active (24h / 7d): <white>" + r.active24h() + " / " + r.active7d()));
                sender.sendMessage(GuiTheme.mm(" " + GuiTheme.MUTED + "Day-3 Retention: " + GuiTheme.SUCCESS + String.format(Locale.US, "%.1f%% (%d/%d)", d3Pct, r.d3Returned(), r.d3Eligible())));
                sender.sendMessage(GuiTheme.mm(" " + GuiTheme.MUTED + "Day-7 Retention: " + GuiTheme.GOLD + String.format(Locale.US, "%.1f%% (%d/%d)", d7Pct, r.d7Returned(), r.d7Eligible())));
                sender.sendMessage(GuiTheme.mm(" " + GuiTheme.MUTED + "Avg Playtime / Player: <white>" + (avgMins / 60) + "h " + (avgMins % 60) + "m"));
                sender.sendMessage(GuiTheme.mm(GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"));
            }
            case "flags" -> {
                if (!sender.hasPermission("fractured.staff.alerts")) return noPerm(sender);
                if (args.length < 2) { sender.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Usage: /fs flags <player>")); return true; }
                Player target = Bukkit.getPlayerExact(args[1]);
                if (target == null) { sender.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Player must be online to inspect live combat flags.")); return true; }
                List<String> lines = plugin.getCombatWatch().getFormattedReplay(target.getUniqueId());
                sender.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "<bold>🛡 Combat-Flag Replay: </bold><white>" + target.getName() + GuiTheme.MUTED + " (" + lines.size() + " flags)"));
                if (lines.isEmpty()) sender.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + " ✔ No suspicious combat flags recorded."));
                else for (String l : lines) sender.sendMessage(GuiTheme.mm(" " + l));
            }
            case "ipwhitelist" -> {
                if (!sender.hasPermission("fractured.staff.menu")) return noPerm(sender);
                if (args.length >= 3 && args[1].equalsIgnoreCase("add")) {
                    boolean ok = plugin.getAltProtection().addWhitelist(args[2], sender.getName());
                    sender.sendMessage(GuiTheme.mm(ok ? GuiTheme.SUCCESS + "Whitelisted IP/Player: <white>" + args[2] : GuiTheme.DANGER + "Failed to whitelist."));
                } else if (args.length >= 3 && args[1].equalsIgnoreCase("remove")) {
                    boolean ok = plugin.getAltProtection().removeWhitelist(args[2]);
                    sender.sendMessage(GuiTheme.mm(ok ? GuiTheme.GOLD + "Removed from IP whitelist: <white>" + args[2] : GuiTheme.DANGER + "Entry not found."));
                } else {
                    sender.sendMessage(GuiTheme.mm(GuiTheme.ACCENT + "IP Whitelist: <white>" + String.join(", ", plugin.getAltProtection().listWhitelist())));
                    sender.sendMessage(GuiTheme.mm(GuiTheme.MUTED + "Usage: /fs ipwhitelist <add|remove> <playerOrIp>"));
                }
            }
            case "newseason" -> {
                if (!sender.hasPermission("fractured.staff.maintenance")) return noPerm(sender);
                if (args.length < 2 || !args[1].equalsIgnoreCase("confirm")) {
                    sender.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "<bold>⚠ SEASON TRANSITION WARNING:</bold> "
                            + GuiTheme.MUTED + "Resets seasonal balances, teams, auctions, bounties & artifact locks while "
                            + GuiTheme.SUCCESS + "KEEPING all Cosmetic Ranks, Unlocked Titles, Nicknames & Hall of Fame!"
                            + "\n" + GuiTheme.GOLD + "Run <white>/fs newseason confirm</white> to execute."));
                } else {
                    String res = plugin.executeCleanSeasonReset();
                    sender.sendMessage(GuiTheme.mm(res));
                }
            }
            case "launch" -> {
                if (!sender.hasPermission("fractured.staff.maintenance")) return noPerm(sender);
                if (args.length >= 2 && args[1].equalsIgnoreCase("cancel")) {
                    boolean ok = plugin.getLaunch().cancel(true);
                    if (!ok) sender.sendMessage(GuiTheme.mm(GuiTheme.MUTED + "No launch countdown is running."));
                } else if (args.length >= 2 && args[1].equalsIgnoreCase("status")) {
                    sender.sendMessage(GuiTheme.mm(plugin.getLaunch().isRunning()
                            ? GuiTheme.PRIMARY + "🚀 Launch countdown active: <white>" + plugin.getLaunch().getRemainingSeconds() + "s left"
                            : GuiTheme.MUTED + "No launch countdown active. Start with /fs launch <seconds>."));
                } else {
                    int secs = 60;
                    if (args.length >= 2) { try { secs = Integer.parseInt(args[1]); } catch (NumberFormatException ignored) {} }
                    plugin.getLaunch().startCountdown(secs);
                }
            }
            case "backup" -> {
                if (!sender.hasPermission("fractured.staff.menu")) return noPerm(sender);
                sender.sendMessage(GuiTheme.mm(GuiTheme.GOLD + "⏳ Running async snapshot backup..."));
                plugin.getBackups().runSnapshotAsync(msg -> sender.sendMessage(GuiTheme.mm(msg)));
            }
            case "restart" -> {
                if (!sender.hasPermission("fractured.staff.maintenance")) return noPerm(sender);
                if (args.length >= 2 && args[1].equalsIgnoreCase("cancel")) {
                    boolean ok = plugin.getRestarts().cancelRestart(true);
                    if (!ok) sender.sendMessage(GuiTheme.mm(GuiTheme.MUTED + "No scheduled restart is active."));
                } else if (args.length >= 2 && args[1].equalsIgnoreCase("status")) {
                    sender.sendMessage(GuiTheme.mm(plugin.getRestarts().isRestarting()
                            ? GuiTheme.DANGER + "Restarting in " + plugin.getRestarts().getRemainingSeconds() + "s!"
                            : GuiTheme.SUCCESS + "Daily safe restart scheduled for " + plugin.getConfig().getString("scheduled-restart.daily-time", "04:00")));
                } else {
                    int secs = 300;
                    if (args.length >= 2) { try { secs = Integer.parseInt(args[1]); } catch (NumberFormatException ignored) {} }
                    plugin.getRestarts().scheduleRestart(secs, "Admin Triggered Safe Reboot");
                }
            }
            case "cache" -> {
                if (args.length >= 2 && args[1].equalsIgnoreCase("clear") && sender.hasPermission("fractured.staff.menu")) {
                    plugin.getCache().invalidateAll();
                    sender.sendMessage(GuiTheme.mm(GuiTheme.GOLD + "Cleared Caffeine L1 caches."));
                } else {
                    sender.sendMessage(GuiTheme.mm(GuiTheme.ACCENT + plugin.getCache().summary()));
                }
            }
            case "timings" -> {
                if (!sender.hasPermission("fractured.staff.status")) return noPerm(sender);
                if (args.length >= 2 && args[1].equalsIgnoreCase("reset")) {
                    plugin.getTimings().reset();
                    sender.sendMessage(GuiTheme.mm(GuiTheme.GOLD + "Reset plugin hot-path timing counters."));
                    return true;
                }
                sender.sendMessage(GuiTheme.mm(GuiTheme.PRIMARY + "<bold>⏱ FracturedSMP v6.2 Hot-Path Timings:</bold> " + GuiTheme.MUTED + "(SecurityMonitor: " + plugin.getSecurityMonitor().getFlaggedStacks() + " stacks, " + plugin.getSecurityMonitor().getFlaggedSpikes() + " spikes)"));
                var snaps = plugin.getTimings().snapshots();
                if (snaps.isEmpty()) sender.sendMessage(GuiTheme.mm(GuiTheme.MUTED + "No profiled calls recorded yet."));
                else for (TimingRegistry.Snapshot s : snaps.stream().limit(10).toList()) {
                    sender.sendMessage(GuiTheme.mm(" - <white>" + s.name() + GuiTheme.DARK + " » " + GuiTheme.ACCENT + s.count() + " calls" + GuiTheme.MUTED + String.format(Locale.US, " (avg %.2fms, max %.2fms)", s.averageMillis(), s.maxMillis())));
                }
            }
            case "tps" -> sender.sendMessage(GuiTheme.mm(GuiTheme.ACCENT + "TPS: " + GuiTheme.SUCCESS + String.format("%.2f", plugin.getGuardrail().getTps())));
            case "mspt" -> sender.sendMessage(GuiTheme.mm(GuiTheme.ACCENT + "MSPT: " + GuiTheme.GOLD + String.format("%.2fms", plugin.getGuardrail().getMspt())));
            case "memory" -> sender.sendMessage(GuiTheme.mm(GuiTheme.ACCENT + "RAM: <white>" + plugin.getGuardrail().usedMemoryMb() + "MB / " + plugin.getGuardrail().maxMemoryMb() + "MB"));
            case "lagreport" -> {
                if (!sender.hasPermission("fractured.staff.lagreport")) return noPerm(sender);
                String path = plugin.getGuardrail().writeLagReportToDisk(plugin.getDatabase(), plugin.getModules().countEnabled(), plugin.getModules().getAll().size());
                sender.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "Lag report written to <white>" + path));
            }
            case "reload" -> {
                if (!sender.hasPermission("fractured.staff.menu")) return noPerm(sender);
                plugin.reloadAllConfigs();
                sender.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "Reloaded FracturedSMP v6.2 configs cleanly."));
            }
            case "module" -> {
                if (!sender.hasPermission("fractured.staff.menu")) return noPerm(sender);
                if (args.length >= 3 && (args[1].equalsIgnoreCase("enable") || args[1].equalsIgnoreCase("disable"))) {
                    boolean en = args[1].equalsIgnoreCase("enable");
                    boolean ok = plugin.getModules().setEnabled(args[2], en);
                    sender.sendMessage(GuiTheme.mm(ok ? GuiTheme.SUCCESS + "Module " + args[2] + " -> " + en : GuiTheme.DANGER + "Unknown module."));
                } else sender.sendMessage(GuiTheme.mm(GuiTheme.ACCENT + "Modules: <white>" + plugin.getModules().getAll()));
            }
            case "broadcast" -> {
                if (!sender.hasPermission("fractured.staff.broadcast")) return noPerm(sender);
                if (args.length < 2) { sender.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Usage: /fs broadcast <message>")); return true; }
                String msg = String.join(" ", Arrays.copyOfRange(args, 1, args.length));
                Bukkit.broadcast(GuiTheme.mm(GuiTheme.PRIMARY + "<bold>Broadcast</bold> <#475569>» <white>" + msg));
                plugin.getAnnouncer().broadcastTimed(GuiTheme.PRIMARY + "<bold>FRACTURED SMP: </bold><white>" + msg, BossBar.Color.PURPLE, 12);
                plugin.getAudit().log(sender.getName(), "BROADCAST", msg);
            }
            case "maintenance" -> {
                if (!sender.hasPermission("fractured.staff.maintenance")) return noPerm(sender);
                boolean now = plugin.toggleMaintenance();
                sender.sendMessage(GuiTheme.mm(GuiTheme.GOLD + "Maintenance mode: " + (now ? GuiTheme.DANGER + "ON" : GuiTheme.SUCCESS + "OFF")));
            }
            case "immortal" -> {
                if (!sender.hasPermission("fractured.unstable.admin")) return noPerm(sender);
                if (args.length < 2) { sender.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Usage: /fs immortal <player>")); return true; }
                Player target = Bukkit.getPlayerExact(args[1]);
                if (target == null) { sender.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Player not online.")); return true; }
                boolean on = plugin.getUnstable().toggleImmortal(target.getUniqueId());
                sender.sendMessage(GuiTheme.mm(GuiTheme.GOLD + target.getName() + " Smart-Totem Immortality: " + (on ? GuiTheme.SUCCESS + "ON" : GuiTheme.DANGER + "OFF")));
            }
            case "deathban" -> {
                if (!sender.hasPermission("fractured.unstable.admin")) return noPerm(sender);
                if (args.length >= 3 && args[1].equalsIgnoreCase("pardon")) {
                    plugin.getUnstable().pardonDeathban(Bukkit.getOfflinePlayer(args[2]).getUniqueId());
                    sender.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "Pardoned deathban for " + args[2] + "."));
                } else sender.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Usage: /fs deathban pardon <player>"));
            }
            default -> sender.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Usage: /fs <version|reload|module|tps|mspt|memory|lagreport|maintenance|broadcast|immortal|deathban>"));
        }
        return true;
    }

    private boolean onlyPlayers(CommandSender s) { s.sendMessage("This command can only be used in-game."); return true; }
    private boolean noPerm(CommandSender s) { s.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "You do not have permission to do that.")); return true; }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String alias, String[] args) {
        String c = cmd.getName().toLowerCase(Locale.ROOT);
        if (c.equals("market") && args.length == 1) return List.of("dialog", "inv");
        if (c.equals("blackmarket") && args.length == 1) return sender.hasPermission("fractured.unstable.admin") ? List.of("dialog", "inv", "restock") : List.of("dialog", "inv");
        if ((c.equals("hub") || c.equals("staffmenu")) && args.length == 1) return List.of("dialog", "inv");
        if (c.equals("tag") && args.length == 1) return List.of("custom", "clear", "give", "setcustom", "dialog", "inv");
        if (c.equals("chatcolor") && args.length == 1) {
            List<String> out = new ArrayList<>();
            plugin.getCosmetics().getChatColors().forEach(cc -> out.add(cc.id()));
            out.add("dialog"); out.add("inv");
            return out;
        }
        if (c.equals("spawn") && args.length == 1 && sender.hasPermission("fractured.spawn.manage")) return List.of("build");
        if (c.equals("world") && args.length == 1) {
            List<String> out = new ArrayList<>(plugin.getWorldTeleports().getTabSuggestions(sender instanceof Player p ? p : null));
            out.add("list");
            if (sender.hasPermission("fractured.world.manage")) { out.add("setspawn"); out.add("create"); out.add("load"); }
            return out;
        }
        if (c.equals("world") && args.length == 3 && args[0].equalsIgnoreCase("create")) return List.of("NORMAL", "NETHER", "THE_END", "FLAT", "VOID");
        if ((c.equals("mvtp") || c.equals("rtp")) && args.length == 1) return plugin.getWorldTeleports().getTabSuggestions(sender instanceof Player p ? p : null);
        if (c.equals("mvtp") && args.length == 2) return plugin.getWorldTeleports().getTabSuggestions(sender instanceof Player p ? p : null);
        if (c.equals("zone") && args.length == 1) return List.of("info", "list", "setspawn", "setwarzone", "setfracture", "create", "delete");
        if (c.equals("zone") && args.length == 3 && args[0].equalsIgnoreCase("create")) return List.of("SAFEZONE", "WARZONE", "FRACTUREZONE");
        if (c.equals("airdrop") && args.length == 1) return List.of("status", "drop");
        if (c.equals("vanish") && args.length == 1) return List.of("on", "off");
        if (c.equals("fs") && args.length == 1) return List.of("version", "timings", "hooks", "cache", "reload", "launch", "backup", "restart", "ecoaudit", "retention", "flags", "ipwhitelist", "newseason", "module", "tps", "mspt", "memory", "lagreport", "maintenance", "broadcast", "immortal", "deathban");
        if (c.equals("pwarp") && args.length == 1) return List.of("list", "set", "delete");
        if (c.equals("cf") && args.length == 1) return List.of("10000", "50000", "cancel");
        if (c.equals("poll") && args.length == 1) return List.of("status", "vote", "start", "end");
        if (c.equals("booster") && args.length == 1) return List.of("status", "activate", "give");
        if (c.equals("booster") && args.length == 2 && args[0].equalsIgnoreCase("activate")) return List.of("xp", "sell");
        if (c.equals("boss") && args.length == 1) return List.of("status", "spawn", "kill");
        if (c.equals("rules") && args.length == 1) return List.of("agree");
        if (c.equals("patchnotes") && args.length == 1) return List.of("claim");
        if (c.equals("clan") && args.length == 1) return List.of("choose", "join", "spawn", "list", "recruit", "accept", "ally", "rally", "setrally", "leave", "setspawn", "reset");
        if (c.equals("clan") && args.length == 2 && (args[0].equalsIgnoreCase("join") || args[0].equalsIgnoreCase("ally") || args[0].equalsIgnoreCase("setspawn"))) return List.of("voidborn", "vsaders", "arcs");
        if (c.equals("war") && args.length == 1) return List.of("start", "ally", "status", "stop");
        if (c.equals("war") && (args.length == 2 || args.length == 3) && (args[0].equalsIgnoreCase("start") || args[0].equalsIgnoreCase("ally"))) return List.of("voidborn", "vsaders", "arcs");
        if (c.equals("donate") && args.length == 1 && sender.hasPermission("fractured.donate.admin")) return List.of("add", "setgoal", "reset");
        if (c.equals("team") && args.length == 1) return List.of("create", "tag", "color", "war", "desc", "top", "invite", "accept", "leave", "kick", "officer", "promote", "ally", "enemy", "neutral", "vault", "vaultlog", "chat", "bank", "home", "warp");
        if (c.equals("pit") && args.length == 1) return List.of("info", "set", "addpad", "clearpads", "clear");
        if (c.equals("shrine") && args.length == 1) return List.of("list", "build", "create", "refill", "delete");
        if (c.equals("disguise") && args.length == 1) return List.of("off");
        if (c.equals("trade") && args.length == 1) return List.of("accept", "deny");
        if (c.equals("team") && args.length == 2 && args[0].equalsIgnoreCase("bank")) return List.of("balance", "deposit", "withdraw");
        if (c.equals("team") && args.length == 2 && args[0].equalsIgnoreCase("war")) return List.of("declare", "accept", "decline", "surrender", "status");
        if (c.equals("team") && args.length == 2 && args[0].equalsIgnoreCase("color")) return List.of("AQUA", "GOLD", "RED", "GREEN", "BLUE", "LIGHT_PURPLE", "YELLOW", "CYAN", "DARK_RED", "GRAY", "WHITE");
        if (c.equals("bounty") && args.length == 1) return List.of("set");
        if (c.equals("eco") && args.length == 1) return List.of("give", "take", "set");
        if (c.equals("ah") && args.length == 1) return List.of("sell");
        if (c.equals("orders") && args.length == 1) return List.of("quick", "create");
        if (c.equals("role") && args.length == 1) return List.of("list", "info", "set", "reset");
        if (c.equals("role") && args.length == 3 && args[0].equalsIgnoreCase("set")) return new ArrayList<>(plugin.getRoles().getRoleIds());
        if (c.equals("gm") && args.length == 1) return List.of("survival", "creative", "adventure", "spectator");
        if (c.equals("maintenance") && args.length == 1) return List.of("on", "off", "status");
        if (c.equals("holo") && args.length == 1) return List.of("hub", "clans", "bm", "voters", "orders", "bounties", "leaderboard", "milestone", "showcase", "create", "remove", "list");
        if (c.equals("vote") && args.length == 1) return sender.hasPermission("fractured.voteparty.admin") ? List.of("top", "chat", "addlink", "removelink", "test") : List.of("top", "chat");
        if (c.equals("crate") && args.length == 1) return sender.hasPermission("fractured.crate.admin") ? List.of("list", "preview", "give", "keyall", "setblock", "removeblock") : List.of("list", "preview");
        if (c.equals("crate") && ((args.length == 2 && (args[0].equalsIgnoreCase("preview") || args[0].equalsIgnoreCase("setblock") || args[0].equalsIgnoreCase("keyall"))) || (args.length == 3 && args[0].equalsIgnoreCase("give")))) return List.of("vote", "relic", "unstable", "cosmetic");
        if (c.equals("holo") && args.length == 2 && args[0].equalsIgnoreCase("showcase")) return List.of("fractured_mace", "void_scythe", "chrono_blade", "solar_bow");
        if (c.equals("end") && args.length == 1) return List.of("status", "egg", "lock", "unlock");
        if (c.equals("border") && args.length == 1) return List.of("status", "init", "expand", "set");
        if (c.equals("milestone") && args.length == 1 && sender.hasPermission("fractured.milestone.admin")) return List.of("status", "complete");
        if (c.equals("voteparty") && args.length == 1) return List.of("status", "add", "trigger");
        if (c.equals("spawner") && args.length == 1) return List.of("buy");
        if (c.equals("spawner") && args.length == 2 && args[0].equalsIgnoreCase("buy")) return List.of("ZOMBIE", "SKELETON", "SPIDER", "COW", "PIG", "CREEPER", "BLAZE", "IRON_GOLEM");
        if (c.equals("dealer") && args.length == 1) return List.of("status", "spawn", "despawn");
        if (c.equals("duel") && args.length == 1) return List.of("accept", "deny", "spectate", "leave", "setarena");
        if (c.equals("duel") && args.length == 2 && args[0].equalsIgnoreCase("setarena")) return List.of("1", "2", "spec");
        if (c.equals("killeffect") && args.length == 1) return List.of("NONE", "LIGHTNING", "FIREWORK", "SOUL_VORTEX", "HEART_POP", "FLAME_BURST", "DEFAULT", "UNSTABLE", "ROYAL", "SHADOW", "COMIC");
        if (c.equals("media") && args.length == 1 && sender.hasPermission("fractured.role.manage")) return List.of("grant");
        if (c.equals("hof") && args.length == 1) return List.of("build", "refresh");
        if (c.equals("npc") && args.length == 1) return List.of("list", "bind", "unbind", "tutorial");
        if (c.equals("fracture") && args.length == 1) return List.of("status", "start", "stop");
        if (c.equals("fracture") && args.length == 2 && args[0].equalsIgnoreCase("start")) return List.of("blood_moon", "gravity_shift", "fracture_rift", "economic_fracture");
        if (c.equals("artifact") && args.length == 1) return List.of("list", "spawn", "reset");
        if (c.equals("artifact") && args.length == 2 && (args[0].equalsIgnoreCase("spawn") || args[0].equalsIgnoreCase("reset"))) return List.of("fractured_mace", "void_scythe", "chrono_blade", "solar_bow");
        if (c.equals("authadmin") && args.length == 1) return List.of("reset", "status", "reload");
        if (c.equals("area") && args.length == 1) return List.of("info", "list", "wand", "create", "delete");
        if (c.equals("area") && args.length == 3 && args[0].equalsIgnoreCase("create")) return List.of("lobby", "world");
        if (c.equals("shards") && args.length == 1) return sender.hasPermission("fractured.shards.admin")
                ? List.of("top", "pay", "give", "take", "set")
                : List.of("top", "pay");
        if (c.equals("grace") && args.length == 1) return List.of("disable");
        return null;
    }
}
