package com.fracturedsmp;

import com.fracturedsmp.core.combat.CombatService;
import com.fracturedsmp.core.command.CommandService;
import com.fracturedsmp.core.command.CoreCommands;
import com.fracturedsmp.core.config.ConfigManager;
import com.fracturedsmp.core.config.Messages;
import com.fracturedsmp.core.config.SoundProfile;
import com.fracturedsmp.core.event.EventBus;
import com.fracturedsmp.core.hook.LuckPermsHook;
import com.fracturedsmp.core.mailbox.MailboxService;
import com.fracturedsmp.core.moderation.LightBansMutes;
import com.fracturedsmp.core.module.ModuleManager;
import com.fracturedsmp.core.permission.PermissionRegistry;
import com.fracturedsmp.core.player.FeedbackService;
import com.fracturedsmp.core.player.PlayerConnectionListener;
import com.fracturedsmp.core.player.PlayerService;
import com.fracturedsmp.core.role.RoleService;
import com.fracturedsmp.core.security.AlertService;
import com.fracturedsmp.core.security.AuditService;
import com.fracturedsmp.core.security.FreezeService;
import com.fracturedsmp.core.security.PasswordLogFilter;
import com.fracturedsmp.core.security.SecurityMonitor;
import com.fracturedsmp.core.security.VanishService;
import com.fracturedsmp.core.teleport.TeleportService;
import com.fracturedsmp.core.ui.AnimationTicker;
import com.fracturedsmp.core.ui.ChatInputService;
import com.fracturedsmp.core.ui.ConfirmationService;
import com.fracturedsmp.core.ui.GuiConfigStore;
import com.fracturedsmp.core.ui.MenuManager;
import com.fracturedsmp.economy.EconomyService;
import com.fracturedsmp.modules.auction.AuctionHouseModule;
import com.fracturedsmp.modules.auth.AuthModule;
import com.fracturedsmp.modules.clans.ClanModule;
import com.fracturedsmp.modules.homes.HomesModule;
import com.fracturedsmp.modules.kits.KitsModule;
import com.fracturedsmp.modules.lobby.LobbyModule;
import com.fracturedsmp.modules.nametags.NametagModule;
import com.fracturedsmp.modules.orders.OrdersModule;
import com.fracturedsmp.modules.scoreboard.ScoreboardModule;
import com.fracturedsmp.modules.servercontrol.ServerControlModule;
import com.fracturedsmp.modules.settings.SettingsModule;
import com.fracturedsmp.modules.shards.ShardsModule;
import com.fracturedsmp.modules.warps.WarpsModule;
import com.fracturedsmp.storage.LedgerService;
import com.fracturedsmp.storage.StorageProvider;
import com.fracturedsmp.util.AsyncExecutor;
import com.fracturedsmp.util.PluginLog;
import com.fracturedsmp.util.RateLimiter;
import com.fracturedsmp.util.Scheduler;
import com.fracturedsmp.util.TimingRegistry;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Plugin entrypoint. Core services exist independently of modules; modules add commands, menus,
 * listeners and tasks and are switched on from config.yml. Runtime I/O goes through the storage
 * future API, except the one startup schema initialisation documented in docs/DECISIONS.md.
 */
public final class FracturedSMPPlugin extends JavaPlugin {
  private ConfigManager config;
  private StorageProvider storage;
  private LedgerService ledger;
  private AsyncExecutor async;
  private Scheduler scheduler;
  private TimingRegistry timings;
  private RateLimiter rateLimiter;
  private EventBus eventBus;
  private RoleService roles;
  private PlayerService playerService;
  private PermissionRegistry permissions;
  private CommandService commands;
  private ModuleManager moduleManager;
  private AuditService audit;
  private AlertService alerts;
  private FreezeService freeze;
  private VanishService vanish;
  private MailboxService mailbox;
  private CombatService combat;
  private TeleportService teleport;
  private FeedbackService feedback;
  private ConfirmationService confirmations;
  private ChatInputService chatInput;
  private GuiConfigStore guiConfig;
  private SecurityMonitor securityMonitor;
  private EconomyService economy;
  private LightBansMutes lightBansMutes;
  private AnimationTicker animations;
  private Runnable removeLogFilter;

  @Override
  public void onEnable() {
    PluginLog.banner(getLogger(), "FracturedSMP " + getDescription().getVersion() + " starting");
    timings = new TimingRegistry();
    scheduler = new Scheduler(this);
    animations = new AnimationTicker(this);
    rateLimiter = new RateLimiter();
    eventBus = new EventBus(this);
    async = new AsyncExecutor(this, 2);

    config = new ConfigManager(this);
    for (String issue : config.validate()) {
      PluginLog.warn(getLogger(), "Config: " + issue);
    }

    storage = config.createStorageProvider(getLogger());
    try {
      storage.initialize();
    } catch (RuntimeException exception) {
      PluginLog.error(
          getLogger(),
          "Storage initialisation failed. Check storage settings in config.yml",
          exception,
          config.debug());
      getServer().getPluginManager().disablePlugin(this);
      return;
    }

    removeLogFilter = PasswordLogFilter.install();
    lightBansMutes = new LightBansMutes(this);
    playerService = new PlayerService(this, storage);
    ledger = new LedgerService();
    roles = new RoleService(this, storage, config.roles(), playerService);
    playerService.setRoleService(roles);
    LuckPermsHook luckPerms = new LuckPermsHook();
    permissions = new PermissionRegistry(this, roles, config.roles(), luckPerms);
    roles.setPermissionRegistry(permissions);

    audit = new AuditService(this, storage);
    alerts = new AlertService(this, permissions);
    freeze = new FreezeService(this, playerService, audit, alerts);
    vanish = new VanishService(this, playerService, permissions, audit, alerts);
    mailbox = new MailboxService(this, storage);
    combat = new CombatService(this);
    teleport = new TeleportService(this);
    feedback = new FeedbackService(this, playerService);
    confirmations = new ConfirmationService(this);
    chatInput = new ChatInputService(this);
    guiConfig = new GuiConfigStore(this);
    new MenuManager(this);
    securityMonitor = new SecurityMonitor(this, permissions, audit, eventBus);

    economy = new EconomyService(this, storage, playerService, eventBus);
    commands = new CommandService(this, permissions, playerService, rateLimiter, timings);
    new CoreCommands(this, roles, permissions, audit).register();

    getServer().getPluginManager().registerEvents(new PlayerConnectionListener(this), this);

    moduleManager = new ModuleManager(this);
    moduleManager.register(new com.fracturedsmp.modules.economy.EconomyModule(this));
    moduleManager.register(new AuctionHouseModule(this));
    moduleManager.register(new OrdersModule(this));
    moduleManager.register(new com.fracturedsmp.modules.sell.SellModule(this));
    moduleManager.register(new WarpsModule(this));
    moduleManager.register(new HomesModule(this));
    moduleManager.register(new KitsModule(this));
    moduleManager.register(new ShardsModule(this));
    moduleManager.register(new ScoreboardModule(this));
    moduleManager.register(new SettingsModule(this));
    moduleManager.register(new AuthModule(this));
    moduleManager.register(new ServerControlModule(this));
    moduleManager.register(new ClanModule(this));
    moduleManager.register(new LobbyModule(this));
    moduleManager.register(new com.fracturedsmp.modules.lobby.LobbyDecorModule(this));
    moduleManager.register(new com.fracturedsmp.modules.menu.MenuHubModule(this));
    moduleManager.register(new com.fracturedsmp.modules.retention.RetentionModule(this));
    moduleManager.register(new NametagModule(this));
    moduleManager.startAll();
    // Register Paper command bridges after every module has registered its CommandSpec.
    commands.installDispatch();
    roles.syncFromConfig();

    playerService.flushPlaytimeAll();
    scheduler.timer(
        () -> {
          playerService.flushDirtySettings();
          playerService.flushPlaytimeAll();
          rateLimiter.cleanup();
        },
        20L * 60L,
        20L * 60L);

    long enabledModules =
        moduleManager.statuses().stream().filter(ModuleManager.ModuleStatus::enabled).count();
    long failedModules =
        moduleManager.statuses().stream().filter(status -> status.error() != null).count();
    PluginLog.info(
        getLogger(),
        "Storage: "
            + storage.type().id()
            + " (healthy="
            + storage.isHealthy()
            + "), modules enabled: "
            + enabledModules
            + "/"
            + moduleManager.modules().size()
            + (failedModules > 0 ? ", failed: " + failedModules : ""));
    moduleManager.statuses().stream()
        .filter(status -> status.error() != null)
        .forEach(
            status ->
                PluginLog.warn(
                    getLogger(),
                    "Module '" + status.info().id() + "' failed to start: " + status.error()));
    PluginLog.info(
        getLogger(),
        "Ready. Use /fs help in the console or in game for admin commands."
            + (failedModules > 0 ? " Fix the module errors above." : ""));
    PluginLog.banner(getLogger(), "Startup complete");
  }

  @Override
  public void onDisable() {
    if (getLogger() != null) {
      PluginLog.info(getLogger(), "Stopping modules and flushing player data...");
    }
    // Listeners no longer fire once disabling starts, so menus are closed by hand first.
    MenuManager.closeAll();
    if (moduleManager != null) {
      moduleManager.disableAll();
    }
    if (teleport != null) {
      teleport.cancelAll();
    }
    if (playerService != null) {
      try {
        playerService.flushAll().get(5, java.util.concurrent.TimeUnit.SECONDS);
      } catch (Exception exception) {
        getLogger()
            .warning("Could not flush player settings on shutdown: " + exception.getMessage());
      }
    }
    if (storage != null) {
      storage.close();
    }
    if (async != null) {
      async.close();
    }
    if (removeLogFilter != null) {
      removeLogFilter.run();
    }
    if (getLogger() != null) {
      PluginLog.info(getLogger(), "Shutdown complete");
    }
  }

  public ConfigManager config() {
    return config;
  }

  public Messages messages() {
    return config.messages();
  }

  public SoundProfile sounds() {
    return config.sounds();
  }

  public StorageProvider storage() {
    return storage;
  }

  public LedgerService ledger() {
    return ledger;
  }

  public AsyncExecutor async() {
    return async;
  }

  public Scheduler scheduler() {
    return scheduler;
  }

  public TimingRegistry timings() {
    return timings;
  }

  public RateLimiter rateLimiter() {
    return rateLimiter;
  }

  public EventBus eventBus() {
    return eventBus;
  }

  public RoleService roles() {
    return roles;
  }

  public PlayerService playerService() {
    return playerService;
  }

  public PermissionRegistry permissions() {
    return permissions;
  }

  public CommandService commands() {
    return commands;
  }

  public ModuleManager moduleManager() {
    return moduleManager;
  }

  public AuditService audit() {
    return audit;
  }

  public AlertService alerts() {
    return alerts;
  }

  public FreezeService freeze() {
    return freeze;
  }

  public VanishService vanish() {
    return vanish;
  }

  public MailboxService mailbox() {
    return mailbox;
  }

  public LightBansMutes lightBansMutes() {
    return lightBansMutes;
  }

  public CombatService combat() {
    return combat;
  }

  public TeleportService teleport() {
    return teleport;
  }

  public FeedbackService feedback() {
    return feedback;
  }

  public AnimationTicker animations() {
    return animations;
  }

  public ConfirmationService confirmations() {
    return confirmations;
  }

  public ChatInputService chatInput() {
    return chatInput;
  }

  public GuiConfigStore guiConfig() {
    return guiConfig;
  }

  public SecurityMonitor securityMonitor() {
    return securityMonitor;
  }

  public EconomyService economy() {
    return economy;
  }

  /** True when auth is disabled or the player is logged in. */
  public boolean isAuthenticated(Player player) {
    if (player == null || moduleManager == null || !moduleManager.isEnabled("auth")) {
      return true;
    }
    return moduleManager
        .module("auth")
        .filter(AuthModule.class::isInstance)
        .map(AuthModule.class::cast)
        .map(module -> module.isAuthenticated(player))
        .orElse(true);
  }

  /** Called after a player finishes login or registration so the clan UI can open. */
  public void notifyAuthenticated(Player player) {
    if (player == null || moduleManager == null || !moduleManager.isEnabled("clans")) {
      return;
    }
    moduleManager
        .module("clans")
        .filter(ClanModule.class::isInstance)
        .map(ClanModule.class::cast)
        .ifPresent(module -> module.onPlayerAuthenticated(player));
  }

  /** Rebuilds role nametags when a role or the module set changes. */
  public void refreshNametags() {
    if (moduleManager == null) {
      return;
    }
    moduleManager
        .module("nametags")
        .filter(NametagModule.class::isInstance)
        .map(NametagModule.class::cast)
        .ifPresent(NametagModule::applyAll);
  }

  /** Adds role nametag teams to a scoreboard created by another module. */
  public void applyNametagsTo(org.bukkit.scoreboard.Scoreboard scoreboard) {
    if (moduleManager == null || scoreboard == null) {
      return;
    }
    moduleManager
        .module("nametags")
        .filter(NametagModule.class::isInstance)
        .map(NametagModule.class::cast)
        .ifPresent(module -> module.applyToScoreboard(scoreboard));
  }
}
