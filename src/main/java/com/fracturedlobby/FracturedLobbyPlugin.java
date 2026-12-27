package com.fracturedlobby;

import com.fracturedlobby.command.LobbyCommand;
import com.fracturedlobby.command.ServersCommand;
import com.fracturedlobby.command.SetLobbySpawnCommand;
import com.fracturedlobby.config.LobbyConfig;
import com.fracturedlobby.db.SmpDatabaseService;
import com.fracturedlobby.display.ScoreboardManager;
import com.fracturedlobby.display.TablistManager;
import com.fracturedlobby.gui.BedrockFormBridge;
import com.fracturedlobby.gui.ServerSelectorMenu;
import com.fracturedlobby.hologram.HologramManager;
import com.fracturedlobby.hotbar.HotbarManager;
import com.fracturedlobby.listener.LobbyProtectionListener;
import com.fracturedlobby.npc.NpcHookManager;
import com.fracturedlobby.placeholder.PlaceholderHook;
import com.fracturedlobby.proxy.ProxyService;
import org.bukkit.Bukkit;
import org.bukkit.GameRules;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

/**
 * FracturedLobby v1.2.0 — Velocity/BungeeCord Lobby plugin integrated with FracturedSMP v3.5.0.
 */
public final class FracturedLobbyPlugin extends JavaPlugin {

    private volatile LobbyConfig lobbyConfig;
    private SmpDatabaseService databaseService;
    private ProxyService proxyService;
    private HologramManager hologramManager;
    private NpcHookManager npcHookManager;
    private BedrockFormBridge bedrockFormBridge;
    private ServerSelectorMenu serverSelectorMenu;
    private HotbarManager hotbarManager;
    private ScoreboardManager scoreboardManager;
    private TablistManager tablistManager;
    private LobbyProtectionListener protectionListener;
    private BukkitTask worldEnvironmentTask;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        reloadConfig();
        this.lobbyConfig = LobbyConfig.load(getConfig(), getLogger());

        this.databaseService = new SmpDatabaseService(this, lobbyConfig);
        this.proxyService = new ProxyService(this, lobbyConfig);
        this.hologramManager = new HologramManager(this, lobbyConfig, databaseService);
        this.npcHookManager = new NpcHookManager(this, lobbyConfig, proxyService);
        this.bedrockFormBridge = new BedrockFormBridge(this, proxyService);
        this.serverSelectorMenu = new ServerSelectorMenu(this, lobbyConfig, proxyService, bedrockFormBridge);
        this.hotbarManager = new HotbarManager(this, lobbyConfig, serverSelectorMenu);
        this.scoreboardManager = new ScoreboardManager(this, lobbyConfig, databaseService, proxyService);
        this.tablistManager = new TablistManager(this, lobbyConfig, databaseService, proxyService);
        this.protectionListener = new LobbyProtectionListener(
            this,
            lobbyConfig,
            databaseService,
            proxyService,
            hologramManager,
            npcHookManager,
            hotbarManager,
            scoreboardManager,
            tablistManager
        );

        databaseService.setOnRefreshCallback(() -> {
            hologramManager.refreshAll();
            scoreboardManager.updateAll();
            tablistManager.updateAll();
        });

        databaseService.start();
        proxyService.start();
        hologramManager.load();
        npcHookManager.start();
        scoreboardManager.start();
        tablistManager.start();

        Bukkit.getPluginManager().registerEvents(serverSelectorMenu, this);
        Bukkit.getPluginManager().registerEvents(hotbarManager, this);
        Bukkit.getPluginManager().registerEvents(protectionListener, this);

        PlaceholderHook.registerIfPresent(this, databaseService, proxyService);

        registerCommands();
        applyWorldEnvironmentRules();
        scheduleWorldEnvironmentTask();

        getLogger().info("FracturedLobby v" + getPluginMeta().getVersion() + " enabled successfully.");
    }

    @Override
    public void onDisable() {
        if (worldEnvironmentTask != null) {
            worldEnvironmentTask.cancel();
            worldEnvironmentTask = null;
        }
        PlaceholderHook.unregister();
        if (scoreboardManager != null) {
            scoreboardManager.shutdown();
        }
        if (tablistManager != null) {
            tablistManager.shutdown();
        }
        if (proxyService != null) {
            proxyService.shutdown();
        }
        if (databaseService != null) {
            databaseService.shutdown();
        }
        if (hologramManager != null) {
            hologramManager.save();
        }
        if (npcHookManager != null) {
            npcHookManager.save();
        }
    }

    public void reloadAll() {
        reloadConfig();
        LobbyConfig updated = LobbyConfig.load(getConfig(), getLogger());
        this.lobbyConfig = updated;

        databaseService.reload(updated);
        proxyService.reload(updated);
        hologramManager.reload(updated);
        npcHookManager.reload(updated);
        serverSelectorMenu.reload(updated);
        hotbarManager.reload(updated);
        scoreboardManager.reload(updated);
        tablistManager.reload(updated);
        protectionListener.reload(updated);

        applyWorldEnvironmentRules();
    }

    public void updateSpawnLocation(Location location) {
        if (location == null || location.getWorld() == null) {
            return;
        }
        getConfig().set("spawn.world", location.getWorld().getName());
        getConfig().set("spawn.x", location.getX());
        getConfig().set("spawn.y", location.getY());
        getConfig().set("spawn.z", location.getZ());
        getConfig().set("spawn.yaw", (double) location.getYaw());
        getConfig().set("spawn.pitch", (double) location.getPitch());
        saveConfig();
        this.lobbyConfig = LobbyConfig.load(getConfig(), getLogger());
        protectionListener.reload(this.lobbyConfig);
    }

    private void registerCommands() {
        LobbyCommand lobbyCmd = new LobbyCommand(this);
        PluginCommand lobby = getCommand("lobby");
        if (lobby != null) {
            lobby.setExecutor(lobbyCmd);
            lobby.setTabCompleter(lobbyCmd);
        }

        ServersCommand serversCmd = new ServersCommand(this::getLobbyConfig, serverSelectorMenu);
        PluginCommand servers = getCommand("servers");
        if (servers != null) {
            servers.setExecutor(serversCmd);
            servers.setTabCompleter(serversCmd);
        }

        SetLobbySpawnCommand spawnCmd = new SetLobbySpawnCommand(this);
        PluginCommand setSpawn = getCommand("setlobbyspawn");
        if (setSpawn != null) {
            setSpawn.setExecutor(spawnCmd);
            setSpawn.setTabCompleter(spawnCmd);
        }
    }

    private void applyWorldEnvironmentRules() {
        LobbyConfig cfg = this.lobbyConfig;
        Location spawn = cfg.resolveSpawnLocation();
        World world = spawn != null ? spawn.getWorld() : null;
        if (world == null) {
            return;
        }
        if (cfg.isDisableWeather()) {
            world.setStorm(false);
            world.setThundering(false);
            world.setGameRule(GameRules.ADVANCE_WEATHER, false);
        }
        if (cfg.isTimeLockEnabled()) {
            world.setTime(cfg.getLockedTime());
            world.setGameRule(GameRules.ADVANCE_TIME, false);
        }
    }

    private void scheduleWorldEnvironmentTask() {
        worldEnvironmentTask = Bukkit.getScheduler().runTaskTimer(this, () -> {
            LobbyConfig cfg = this.lobbyConfig;
            if (!cfg.isTimeLockEnabled()) {
                return;
            }
            Location spawn = cfg.resolveSpawnLocation();
            if (spawn != null && spawn.getWorld() != null) {
                spawn.getWorld().setTime(cfg.getLockedTime());
            }
        }, 100L, 100L);
    }

    public LobbyConfig getLobbyConfig() { return lobbyConfig; }
    public SmpDatabaseService getDatabaseService() { return databaseService; }
    public ProxyService getProxyService() { return proxyService; }
    public HologramManager getHologramManager() { return hologramManager; }
    public NpcHookManager getNpcHookManager() { return npcHookManager; }
}
