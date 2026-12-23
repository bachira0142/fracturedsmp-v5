package com.fracturedsmp;

import com.fracturedsmp.commands.FracturedCommands;
import com.fracturedsmp.core.bossbar.BossBarAnnouncer;
import com.fracturedsmp.core.combat.CombatTagService;
import com.fracturedsmp.core.cache.CacheService;
import com.fracturedsmp.core.compat.OptionalPluginBridge;
import com.fracturedsmp.core.integrations.BedrockBridge;
import com.fracturedsmp.core.integrations.CoreProtectBridge;
import com.fracturedsmp.core.integrations.DiscordBridge;
import com.fracturedsmp.core.integrations.FracturedPlaceholderExpansion;
import com.fracturedsmp.core.integrations.LuckPermsIntegration;
import com.fracturedsmp.core.integrations.VaultEconomyProvider;
import com.fracturedsmp.core.integrations.PacketVisualBridge;
import com.fracturedsmp.core.integrations.WorldGuardBridge;
import com.fracturedsmp.modules.trade.TradeService;
import com.fracturedsmp.core.config.SoundProfile;
import com.fracturedsmp.core.module.ModuleManager;
import com.fracturedsmp.core.perf.PerformanceGuardrail;
import com.fracturedsmp.core.security.AuditService;
import com.fracturedsmp.core.security.FreezeService;
import com.fracturedsmp.core.security.RateLimiter;
import com.fracturedsmp.core.security.VanishService;
import com.fracturedsmp.core.teleport.TeleportService;
import com.fracturedsmp.core.backup.BackupService;
import com.fracturedsmp.core.perf.ChunkLimiterService;
import com.fracturedsmp.core.perf.RestartSchedulerService;
import com.fracturedsmp.core.bossbar.BossBarStackService;
import com.fracturedsmp.core.security.AltProtectionService;
import com.fracturedsmp.core.security.ExploitGuardService;
import com.fracturedsmp.core.security.ModerationService;
import com.fracturedsmp.modules.analytics.RetentionService;
import com.fracturedsmp.modules.boosters.BoosterService;
import com.fracturedsmp.modules.coinflip.CoinflipService;
import com.fracturedsmp.core.security.CombatWatchService;
import com.fracturedsmp.modules.combat.CombatMetaService;
import com.fracturedsmp.modules.combat.FracturePitService;
import com.fracturedsmp.modules.notifications.OfflineNotificationService;
import com.fracturedsmp.modules.polls.PollService;
import com.fracturedsmp.modules.teams.TeamVaultService;
import com.fracturedsmp.modules.enchants.QoLEnchantService;
import com.fracturedsmp.modules.events.LaunchCountdownService;
import com.fracturedsmp.modules.teleport.PlayerWarpService;
import com.fracturedsmp.modules.world.LootShrineService;
import com.fracturedsmp.modules.events.WorldBossService;
import com.fracturedsmp.modules.patchnotes.PatchNotesService;
import com.fracturedsmp.modules.reports.ReportService;
import com.fracturedsmp.modules.rules.RulesAgreementService;
import com.fracturedsmp.core.ui.AnvilInputService;
import com.fracturedsmp.core.ui.ChatInputService;
import com.fracturedsmp.core.ui.DialogMenuService;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.core.ui.MenuManager;
import com.fracturedsmp.economy.DynamicMarketEngine;
import com.fracturedsmp.economy.EconomyService;
import com.fracturedsmp.modules.bounty.BountyService;
import com.fracturedsmp.modules.cosmetics.CosmeticsService;
import com.fracturedsmp.modules.donations.DonationGoalService;
import com.fracturedsmp.modules.daily.DailyRewardService;
import com.fracturedsmp.modules.events.AirDropService;
import com.fracturedsmp.modules.duels.DuelService;
import com.fracturedsmp.modules.events.FractureDealerService;
import com.fracturedsmp.modules.events.FractureEventService;
import com.fracturedsmp.core.motd.ServerListService;
import com.fracturedsmp.modules.endgame.EndDimensionService;
import com.fracturedsmp.modules.events.CommunityMilestoneService;
import com.fracturedsmp.modules.hof.HallOfFameService;
import com.fracturedsmp.modules.votes.VotePartyService;
import com.fracturedsmp.modules.world.WorldBorderService;
import com.fracturedsmp.modules.referrals.ReferralService;
import com.fracturedsmp.modules.spawners.SpawnerService;
import com.fracturedsmp.modules.grace.GracePeriodService;
import com.fracturedsmp.modules.unstable.ArtifactService;
import com.fracturedsmp.modules.factions.FactionService;
import com.fracturedsmp.modules.factions.WarEventService;
import com.fracturedsmp.modules.hologram.HologramService;
import com.fracturedsmp.modules.kits.KitsModule;
import com.fracturedsmp.modules.mailbox.MailboxService;
import com.fracturedsmp.modules.market.AuctionService;
import com.fracturedsmp.modules.market.OrdersService;
import com.fracturedsmp.modules.market.ShopCatalog;
import com.fracturedsmp.modules.npc.NpcService;
import com.fracturedsmp.modules.roles.RoleService;
import com.fracturedsmp.modules.scoreboard.ScoreboardModule;
import com.fracturedsmp.modules.settings.SettingsService;
import com.fracturedsmp.modules.spawn.SpawnService;
import com.fracturedsmp.modules.teams.TeamService;
import com.fracturedsmp.modules.teleport.HomeWarpService;
import com.fracturedsmp.modules.unstable.UnstableModule;
import com.fracturedsmp.modules.zones.ZoneService;
import com.fracturedsmp.storage.DatabaseManager;
import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerLoginEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

public final class FracturedSMPPlugin extends JavaPlugin implements Listener {
    private DatabaseManager database;
    private ModuleManager modules;
    private CacheService cache;
    private OptionalPluginBridge optionalBridge;
    private LuckPermsIntegration luckPerms;
    private VaultEconomyProvider vaultProvider;
    private FracturedPlaceholderExpansion papiExpansion;
    private BedrockBridge bedrock;
    private WorldGuardBridge worldGuard;
    private CoreProtectBridge coreProtect;
    private DiscordBridge discord;
    private PacketVisualBridge packetVisuals;
    private TradeService trades;
    private SoundProfile sounds;
    private PerformanceGuardrail guardrail;
    private AuditService audit;
    private FreezeService freezeService;
    private VanishService vanishService;
    private RateLimiter commandRateLimiter;
    private BossBarAnnouncer announcer;
    private EconomyService economy;
    private ZoneService zones;
    private CombatTagService combatTag;
    private TeleportService teleports;
    private SpawnService spawn;
    private SettingsService settings;
    private ChatInputService chatInput;
    private AnvilInputService anvilInput;
    private ModerationService moderation;
    private ChunkLimiterService chunkLimiter;
    private BackupService backups;
    private RestartSchedulerService restarts;
    private ExploitGuardService exploitGuard;
    private AltProtectionService altProtection;
    private RulesAgreementService rules;
    private PatchNotesService patchNotes;
    private ReportService reports;
    private BoosterService boosters;
    private WorldBossService worldBoss;
    private BossBarStackService bossBarStack;
    private CoinflipService coinflip;
    private PollService polls;
    private RetentionService retention;
    private CombatMetaService combatMeta;
    private FracturePitService fracturePit;
    private LootShrineService lootShrines;
    private TeamVaultService teamVault;
    private OfflineNotificationService offlineNotify;
    private CombatWatchService combatWatch;
    private QoLEnchantService qolEnchants;
    private PlayerWarpService playerWarps;
    private LaunchCountdownService launch;
    private MenuManager menuManager;
    private DialogMenuService dialogMenus;
    private DynamicMarketEngine dynamicMarket;
    private MailboxService mailbox;
    private ShopCatalog shopCatalog;
    private AuctionService auctions;
    private OrdersService orders;
    private BountyService bounties;
    private CosmeticsService cosmetics;
    private TeamService teams;
    private FactionService factions;
    private WarEventService warEvents;
    private DonationGoalService donations;
    private HomeWarpService homeWarps;
    private RoleService roles;
    private KitsModule kits;
    private UnstableModule unstable;
    private AirDropService airDrops;
    private FractureEventService fractureEvents;
    private ArtifactService artifacts;
    private GracePeriodService grace;
    private DailyRewardService dailyRewards;
    private SpawnerService spawners;
    private FractureDealerService dealer;
    private ReferralService referrals;
    private DuelService duels;
    private HallOfFameService hallOfFame;
    private EndDimensionService endDimension;
    private WorldBorderService worldBorder;
    private CommunityMilestoneService milestones;
    private VotePartyService voteParty;
    private ServerListService serverList;
    private NpcService npcs;
    private HologramService holograms;
    private ScoreboardModule scoreboard;

    private volatile boolean maintenanceMode = false;

    @Override
    public void onEnable() {
        saveDefaultConfig();

        this.database = new DatabaseManager(this);
        this.database.init();

        this.modules = new ModuleManager(this);
        this.cache = new CacheService(
                getConfig().getLong("cache.max-entries", 2000L),
                getConfig().getLong("cache.expire-minutes", 15L)
        );
        this.optionalBridge = new OptionalPluginBridge(this);
        this.luckPerms = new LuckPermsIntegration(this);
        this.bedrock = new BedrockBridge(optionalBridge);
        this.worldGuard = new WorldGuardBridge(optionalBridge);
        this.coreProtect = new CoreProtectBridge(optionalBridge);
        this.discord = new DiscordBridge(this, optionalBridge);
        this.packetVisuals = new PacketVisualBridge(this, optionalBridge);
        this.sounds = new SoundProfile(this);
        this.guardrail = new PerformanceGuardrail(this);
        this.audit = new AuditService(this, database);
        this.freezeService = new FreezeService(this);
        this.vanishService = new VanishService(this);
        this.commandRateLimiter = new RateLimiter(
                getConfig().getInt("security.rate-limit.commands-per-window", 12),
                getConfig().getLong("security.rate-limit.window-seconds", 5) * 1000L
        );
        this.announcer = new BossBarAnnouncer(this, sounds);
        this.economy = new EconomyService(this, database, audit, cache);
        this.economy.setDiscord(discord);
        this.zones = new ZoneService(this, database, economy);
        this.combatTag = new CombatTagService(this, database, zones);
        this.restarts = new RestartSchedulerService(this, combatTag, sounds);
        this.zones.setCombatTagService(combatTag);

        this.teleports = new TeleportService(this, sounds, combatTag);
        this.spawn = new SpawnService(this, database, teleports, zones);
        this.settings = new SettingsService(this, database, teleports, vanishService);
        this.sounds.setSoundsEnabledPredicate(p -> settings.isEnabled(p.getUniqueId(), SettingsService.Toggle.SOUNDS));

        this.chatInput = new ChatInputService(this);
        this.anvilInput = new AnvilInputService(this, chatInput, sounds);
        this.menuManager = new MenuManager(this, guardrail, chatInput, sounds);
        this.menuManager.setAnvilInput(anvilInput);
        this.moderation = new ModerationService(this, database, audit, discord);
        this.chunkLimiter = new ChunkLimiterService(this, sounds);
        this.backups = new BackupService(this);
        this.exploitGuard = new ExploitGuardService(this, audit);
        this.altProtection = new AltProtectionService(this, database);
        this.rules = new RulesAgreementService(this, database, sounds, bedrock);
        this.reports = new ReportService(this, discord, guardrail, audit, sounds);
        this.guardrail.setDiscord(discord);
        this.menuManager.start();
        this.dialogMenus = new DialogMenuService(this);

        this.shopCatalog = new ShopCatalog(this);
        this.dynamicMarket = new DynamicMarketEngine(this, database);
        this.mailbox = new MailboxService(this, database);
        this.auctions = new AuctionService(this, database, economy, mailbox);
        this.orders = new OrdersService(this, database, economy, mailbox);
        this.bounties = new BountyService(this, database, economy);
        this.combatTag.setBountyService(bounties);
        this.cosmetics = new CosmeticsService(this, database, economy);
        this.teams = new TeamService(this, database, economy);
        this.factions = new FactionService(this, database);
        this.warEvents = new WarEventService(this, factions, economy, sounds);
        this.donations = new DonationGoalService(this, database, cosmetics, announcer);
        this.homeWarps = new HomeWarpService(this, database);
        this.roles = new RoleService(this, database, teams, factions, cosmetics, vanishService, guardrail);
        this.kits = new KitsModule(this, database, economy, mailbox);
        this.unstable = new UnstableModule(this, database, economy, mailbox, guardrail, optionalBridge, teams);
        this.airDrops = new AirDropService(this, zones, economy, announcer);
        this.fractureEvents = new FractureEventService(this, economy, dynamicMarket, shopCatalog, airDrops, discord);
        this.artifacts = new ArtifactService(this, database, bounties, mailbox, discord);
        this.grace = new GracePeriodService(this, database);
        this.dailyRewards = new DailyRewardService(this, database, economy, mailbox, cosmetics, optionalBridge);
        this.spawners = new SpawnerService(this, database, economy, mailbox);
        this.dealer = new FractureDealerService(this, menuManager, economy, mailbox, zones, unstable, announcer, discord);
        this.duels = new DuelService(this, database, economy, combatTag);
        this.trades = new TradeService(this, economy, mailbox, combatTag, sounds);
        this.hallOfFame = new HallOfFameService(this, database, economy, holograms, optionalBridge);
        this.endDimension = new EndDimensionService(this, database, announcer, discord);
        this.worldBorder = new WorldBorderService(this, announcer, discord);
        this.milestones = new CommunityMilestoneService(this, database, dynamicMarket, cosmetics, announcer, discord);
        this.voteParty = new VotePartyService(this, economy, mailbox, dealer, announcer, discord);
        this.serverList = new ServerListService(this);
        this.patchNotes = new PatchNotesService(this, database, economy, mailbox, sounds, rules);
        this.boosters = new BoosterService(this, database, economy, dynamicMarket, discord, sounds);
        this.worldBoss = new WorldBossService(this, economy, dealer, discord, sounds);
        this.bossBarStack = new BossBarStackService(this, fractureEvents, zones);
        this.coinflip = new CoinflipService(this, economy, sounds);
        this.polls = new PollService(this, discord, sounds);
        this.retention = new RetentionService(this, database);
        this.combatMeta = new CombatMetaService(this, bounties, settings);
        this.fracturePit = new FracturePitService(this, database, combatTag, sounds);
        this.lootShrines = new LootShrineService(this, database, dealer, discord);
        this.teamVault = new TeamVaultService(this, database, teams, sounds);
        this.offlineNotify = new OfflineNotificationService(this, database, sounds);
        this.combatWatch = new CombatWatchService(this);
        this.qolEnchants = new QoLEnchantService(this, economy, sounds);
        this.playerWarps = new PlayerWarpService(this, database, economy, combatTag);
        this.launch = new LaunchCountdownService(this);
        this.zones.setFracturePit(fracturePit);
        this.scoreboard.setBounties(bounties);
        this.teams.setOfflineNotify(offlineNotify);
        this.auctions.setOfflineNotify(offlineNotify);
        this.orders.setOfflineNotify(offlineNotify);
        this.bossBarStack.setSettings(settings);
        this.trades.setSettings(settings);
        this.bounties.setQolHelpers(settings, combatTag);
        this.cosmetics.setParticleHelpers(settings, vanishService);
        this.dailyRewards.setAltProtection(altProtection);
        this.referrals.setAltProtection(altProtection);
        this.npcs = new NpcService(this, database, optionalBridge);
        this.holograms = new HologramService(this, economy);
        this.scoreboard = new ScoreboardModule(this, database, economy, teams, factions, settings, combatTag, vanishService, zones);
        this.referrals = new ReferralService(this, database, economy, mailbox, scoreboard, dealer);

        this.roles.setLuckPerms(luckPerms);
        this.roles.setGrace(grace);
        this.roles.setChatHelpers(moderation, scoreboard, bounties);
        this.scoreboard.setGrace(grace);
        this.bounties.setDiscord(discord);
        this.bounties.setCosmetics(cosmetics);
        this.holograms.setBounties(bounties);
        this.holograms.setOrders(orders);
        this.unstable.setTrackerServices(vanishService, grace, zones);
        this.endDimension.setMilestones(milestones);
        this.bounties.setMilestones(milestones);
        this.bounties.setPacketVisuals(packetVisuals);
        this.economy.setMilestones(milestones);
        this.fractureEvents.setMilestones(milestones);
        this.holograms.setMilestones(milestones);
        this.unstable.setWorldBridges(worldGuard, coreProtect);
        this.airDrops.setIntegrations(worldGuard, coreProtect, discord);
        this.warEvents.setDiscord(discord);
        this.donations.setDiscord(discord);

        reloadAllConfigs();

        // Activate real compile-time ecosystem hooks cleanly if installed
        this.luckPerms.hook();
        this.vaultProvider = VaultEconomyProvider.registerIfPresent(this, economy);
        this.papiExpansion = FracturedPlaceholderExpansion.registerIfPresent(this);

        this.guardrail.start();
        this.vanishService.start();
        this.combatTag.start();
        this.roles.start();
        this.dynamicMarket.start(shopCatalog);
        this.teams.start();
        this.factions.start();
        this.airDrops.start();
        this.zones.start();
        this.fractureEvents.start();
        this.dealer.start();
        this.referrals.start();
        this.endDimension.start();
        this.milestones.start();
        this.backups.start();
        this.restarts.start();
        this.bossBarStack.start();
        this.cosmetics.startTrails();
        this.combatMeta.start();
        this.qolEnchants.start();
        this.lootShrines.start();
        this.combatWatch.hookGrimIfPresent();
        this.voteParty.hookVotifierIfPresent();
        this.holograms.start();
        this.scoreboard.start();

        var pm = Bukkit.getPluginManager();
        pm.registerEvents(this, this);
        pm.registerEvents(freezeService, this);
        pm.registerEvents(vanishService, this);
        pm.registerEvents(zones, this);
        pm.registerEvents(combatTag, this);
        pm.registerEvents(teleports, this);
        pm.registerEvents(spawn, this);
        pm.registerEvents(settings, this);
        pm.registerEvents(chatInput, this);
        pm.registerEvents(anvilInput, this);
        pm.registerEvents(chunkLimiter, this);
        pm.registerEvents(exploitGuard, this);
        pm.registerEvents(altProtection, this);
        pm.registerEvents(rules, this);
        pm.registerEvents(patchNotes, this);
        pm.registerEvents(boosters, this);
        pm.registerEvents(worldBoss, this);
        pm.registerEvents(bossBarStack, this);
        pm.registerEvents(coinflip, this);
        pm.registerEvents(polls, this);
        pm.registerEvents(retention, this);
        pm.registerEvents(combatMeta, this);
        pm.registerEvents(fracturePit, this);
        pm.registerEvents(teamVault, this);
        pm.registerEvents(offlineNotify, this);
        pm.registerEvents(combatWatch, this);
        pm.registerEvents(qolEnchants, this);
        pm.registerEvents(bounties, this);
        pm.registerEvents(cosmetics, this);
        pm.registerEvents(roles, this);
        pm.registerEvents(unstable, this);
        pm.registerEvents(airDrops, this);
        pm.registerEvents(fractureEvents, this);
        pm.registerEvents(artifacts, this);
        pm.registerEvents(grace, this);
        pm.registerEvents(spawners, this);
        pm.registerEvents(dealer, this);
        pm.registerEvents(duels, this);
        pm.registerEvents(teams, this);
        pm.registerEvents(trades, this);
        pm.registerEvents(endDimension, this);
        pm.registerEvents(milestones, this);
        pm.registerEvents(serverList, this);
        pm.registerEvents(factions, this);
        pm.registerEvents(warEvents, this);
        pm.registerEvents(npcs, this);
        pm.registerEvents(scoreboard, this);

        FracturedCommands cmdHandler = new FracturedCommands(this);
        for (String name : List.of("fs", "hub", "market", "sellgui", "ah", "orders", "blackmarket", "trade", "bounty",
                "tag", "chatcolor", "spawn", "setspawn", "zone", "rtp", "back", "fracture", "artifact", "grace", "daily", "discordreward", "spawner", "dealer", "refer", "duel", "killeffect", "media", "hof", "end", "border", "milestone", "vote", "voteparty", "voice", "rules", "patchnotes", "report", "bug", "booster", "thank", "boss", "nick", "hat", "stats", "trash", "craft", "anvil", "cashshop", "cf", "poll", "clip", "pit", "shrine", "disguise", "enchants", "pwarp", "airdrop", "combat",
                "faction", "fc", "war", "donate", "balance", "pay", "baltop", "eco", "audit", "team", "tc",
                "home", "sethome", "delhome", "warp", "setwarp", "delwarp",
                "tpa", "tpaccept", "tpdeny", "msg", "reply", "settings",
                "crate", "kits", "mailbox", "role", "staffmenu", "serverstatus",
                "freeze", "vanish", "gm", "broadcast", "lagreport", "maintenance",
                "npc", "holo", "modules", "tps", "mspt")) {
            PluginCommand pc = getCommand(name);
            if (pc != null) {
                pc.setExecutor(cmdHandler);
                pc.setTabCompleter(cmdHandler);
            }
        }

        getLogger().info("FracturedSMP v5.0.0 enabled on Paper 1.21.11 | Storage: " + database.storageLabel()
                + " | Hooks: " + optionalBridge.getSnapshot());
    }

    @Override
    public void onDisable() {
        if (papiExpansion != null) { try { papiExpansion.unregister(); } catch (Throwable ignored) {} }
        if (vaultProvider != null) vaultProvider.unregister();
        if (scoreboard != null) scoreboard.shutdown();
        if (holograms != null) holograms.shutdown();
        if (launch != null) launch.shutdown();
        if (qolEnchants != null) qolEnchants.shutdown();
        if (teamVault != null) teamVault.shutdown();
        if (lootShrines != null) lootShrines.shutdown();
        if (combatMeta != null) combatMeta.shutdown();
        if (retention != null) retention.shutdown();
        if (polls != null) polls.shutdown();
        if (coinflip != null) coinflip.shutdown();
        if (cosmetics != null) cosmetics.stopTrails();
        if (bossBarStack != null) bossBarStack.shutdown();
        if (worldBoss != null) worldBoss.shutdown();
        if (boosters != null) boosters.shutdown();
        if (restarts != null) restarts.shutdown();
        if (backups != null) backups.stop();
        if (milestones != null) milestones.shutdown();
        if (endDimension != null) endDimension.shutdown();
        if (trades != null) trades.shutdown();
        if (duels != null) duels.shutdown();
        if (referrals != null) referrals.shutdown();
        if (dealer != null) dealer.shutdown();
        if (zones != null) zones.shutdown();
        if (fractureEvents != null) fractureEvents.shutdown();
        if (airDrops != null) airDrops.shutdown();
        if (warEvents != null) warEvents.stopWar(false);
        if (factions != null) factions.shutdown();
        if (teams != null) teams.shutdown();
        if (roles != null) roles.shutdown();
        if (combatTag != null) combatTag.shutdown();
        if (vanishService != null) vanishService.shutdown();
        if (menuManager != null) menuManager.shutdown();
        if (dynamicMarket != null) dynamicMarket.shutdown();
        if (guardrail != null) guardrail.shutdown();
        if (database != null) database.close();
    }

    public void reloadAllConfigs() {
        reloadConfig();
        modules.reloadFromConfig();
        optionalBridge.detect();
        discord.reload();
        if (luckPerms != null) luckPerms.hook();
        sounds.reload();
        shopCatalog.reload();
        cosmetics.reload();
        factions.reload();
        donations.reload();
        roles.reload();
        zones.reload();
        spawn.reload();
        kits.reload();
        unstable.reload();
        artifacts.reload();
        spawners.reload();
        duels.reload();
        endDimension.reload();
        milestones.reload();
        voteParty.reload();
        moderation.reload();
        teams.reloadCache();
        backups.start();
        restarts.start();
        altProtection.reload();
        rules.reload();
        patchNotes.reload();
        fracturePit.reload();
        lootShrines.reload();
        playerWarps.reload();
        npcs.reload();
    }

    public boolean isMaintenanceMode() { return maintenanceMode; }
    public boolean toggleMaintenance() { this.maintenanceMode = !this.maintenanceMode; return this.maintenanceMode; }

    @EventHandler
    public void onLogin(PlayerLoginEvent event) {
        if (maintenanceMode && !event.getPlayer().hasPermission("fractured.staff.maintenance.bypass") && !event.getPlayer().hasPermission("fractured.staff.maintenance")) {
            event.disallow(PlayerLoginEvent.Result.KICK_OTHER,
                    GuiTheme.mm(GuiTheme.PRIMARY + "<bold>FracturedSMP Maintenance</bold>\n" + GuiTheme.MUTED + "The server is currently under maintenance. Check Discord for updates."));
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player p = event.getPlayer();
        economy.ensureAccount(p.getUniqueId(), p.getName());
    }

    public DatabaseManager getDatabase() { return database; }
    public ModuleManager getModules() { return modules; }
    public CacheService getCache() { return cache; }
    public OptionalPluginBridge getOptionalBridge() { return optionalBridge; }
    public LuckPermsIntegration getLuckPerms() { return luckPerms; }
    public BedrockBridge getBedrock() { return bedrock; }
    public WorldGuardBridge getWorldGuard() { return worldGuard; }
    public CoreProtectBridge getCoreProtect() { return coreProtect; }
    public DiscordBridge getDiscord() { return discord; }
    public PacketVisualBridge getPacketVisuals() { return packetVisuals; }
    public TradeService getTrades() { return trades; }
    public ModerationService getModeration() { return moderation; }
    public BackupService getBackups() { return backups; }

    /** Clean Season Transition: resets seasonal economy/teams/auctions/bounties while preserving Cosmetics, Titles, Nicknames & Hall of Fame! */
    public String executeCleanSeasonReset() {
        try (java.sql.Connection c = database.getConnection(); java.sql.Statement st = c.createStatement()) {
            st.executeUpdate("DELETE FROM balances");
            st.executeUpdate("DELETE FROM teams");
            st.executeUpdate("DELETE FROM team_members");
            st.executeUpdate("DELETE FROM team_relations");
            st.executeUpdate("DELETE FROM auctions");
            st.executeUpdate("DELETE FROM orders");
            st.executeUpdate("DELETE FROM bounties");
            st.executeUpdate("DELETE FROM server_artifacts");
            st.executeUpdate("DELETE FROM stacked_spawners");
            cache.invalidateAll();
            teams.reloadCache();
            artifacts.reload();
            spawners.reload();
            audit.log("CONSOLE/ADMIN", "SEASON_RESET", "Executed clean season transition (Cosmetics & Titles preserved)");
            return com.fracturedsmp.core.ui.GuiTheme.SUCCESS
                    + "<bold>✔ SEASON TRANSITION COMPLETE!</bold> Seasonal economy, teams, bounties & artifacts cleared — Cosmetic Ranks, Titles & Nicknames preserved!";
        } catch (Exception e) {
            return com.fracturedsmp.core.ui.GuiTheme.DANGER + "Season reset failed: " + e.getMessage();
        }
    }

    public RestartSchedulerService getRestarts() { return restarts; }
    public AltProtectionService getAltProtection() { return altProtection; }
    public RulesAgreementService getRules() { return rules; }
    public PatchNotesService getPatchNotes() { return patchNotes; }
    public ReportService getReports() { return reports; }
    public BoosterService getBoosters() { return boosters; }
    public WorldBossService getWorldBoss() { return worldBoss; }
    public CoinflipService getCoinflip() { return coinflip; }
    public PollService getPolls() { return polls; }
    public RetentionService getRetention() { return retention; }
    public FracturePitService getFracturePit() { return fracturePit; }
    public LootShrineService getLootShrines() { return lootShrines; }
    public TeamVaultService getTeamVault() { return teamVault; }
    public CombatWatchService getCombatWatch() { return combatWatch; }
    public QoLEnchantService getQoLEnchants() { return qolEnchants; }
    public PlayerWarpService getPlayerWarps() { return playerWarps; }
    public LaunchCountdownService getLaunch() { return launch; }
    public SoundProfile getSounds() { return sounds; }
    public PerformanceGuardrail getGuardrail() { return guardrail; }
    public AuditService getAudit() { return audit; }
    public FreezeService getFreezeService() { return freezeService; }
    public VanishService getVanishService() { return vanishService; }
    public ZoneService getZones() { return zones; }
    public CombatTagService getCombatTag() { return combatTag; }
    public RateLimiter getCommandRateLimiter() { return commandRateLimiter; }
    public BossBarAnnouncer getAnnouncer() { return announcer; }
    public TeleportService getTeleports() { return teleports; }
    public SpawnService getSpawn() { return spawn; }
    public SettingsService getSettings() { return settings; }
    public MenuManager getMenuManager() { return menuManager; }
    public DialogMenuService getDialogMenus() { return dialogMenus; }
    public EconomyService getEconomy() { return economy; }
    public DynamicMarketEngine getDynamicMarket() { return dynamicMarket; }
    public MailboxService getMailbox() { return mailbox; }
    public ScoreboardModule getScoreboard() { return scoreboard; }
    public ShopCatalog getShopCatalog() { return shopCatalog; }
    public AuctionService getAuctions() { return auctions; }
    public OrdersService getOrders() { return orders; }
    public BountyService getBounties() { return bounties; }
    public CosmeticsService getCosmetics() { return cosmetics; }
    public TeamService getTeams() { return teams; }
    public FactionService getFactions() { return factions; }
    public WarEventService getWarEvents() { return warEvents; }
    public DonationGoalService getDonations() { return donations; }
    public HomeWarpService getHomeWarps() { return homeWarps; }
    public RoleService getRoles() { return roles; }
    public KitsModule getKits() { return kits; }
    public UnstableModule getUnstable() { return unstable; }
    public AirDropService getAirDrops() { return airDrops; }
    public FractureEventService getFractureEvents() { return fractureEvents; }
    public ArtifactService getArtifacts() { return artifacts; }
    public GracePeriodService getGrace() { return grace; }
    public DailyRewardService getDailyRewards() { return dailyRewards; }
    public SpawnerService getSpawners() { return spawners; }
    public FractureDealerService getDealer() { return dealer; }
    public ReferralService getReferrals() { return referrals; }
    public DuelService getDuels() { return duels; }
    public HallOfFameService getHallOfFame() { return hallOfFame; }
    public EndDimensionService getEndDimension() { return endDimension; }
    public WorldBorderService getWorldBorder() { return worldBorder; }
    public CommunityMilestoneService getMilestones() { return milestones; }
    public VotePartyService getVoteParty() { return voteParty; }
    public NpcService getNpcs() { return npcs; }
    public HologramService getHolograms() { return holograms; }
}
