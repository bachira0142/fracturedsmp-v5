package com.fracturedsmp.lobby;

import java.util.List;
import java.util.Locale;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

public final class FracturedLobbyPlugin extends JavaPlugin implements CommandExecutor, TabCompleter {
    private LeaderboardService leaderboards;
    private ProxyBridge proxy;
    private ProfileStatsMenu profileMenu;
    private ServerSelectorMenu selector;
    private LobbyProtectionListener protection;
    private LobbyHotbarListener hotbar;
    private LobbyMobilityListener mobility;
    private LobbyScoreboardService scoreboard;
    private LobbyBossBarService bossBar;

    @Override
    public void onEnable() {
        saveDefaultConfig();

        leaderboards = new LeaderboardService(this);
        leaderboards.start();

        proxy = new ProxyBridge(this);
        proxy.start();

        profileMenu = new ProfileStatsMenu(this, leaderboards, proxy);
        selector = new ServerSelectorMenu(this, proxy, leaderboards, profileMenu);
        protection = new LobbyProtectionListener(this, proxy, leaderboards);
        hotbar = new LobbyHotbarListener(this, selector, profileMenu);
        mobility = new LobbyMobilityListener(this);
        scoreboard = new LobbyScoreboardService(this, leaderboards, proxy);
        bossBar = new LobbyBossBarService(this, leaderboards, proxy);

        var pm = getServer().getPluginManager();
        pm.registerEvents(profileMenu, this);
        pm.registerEvents(selector, this);
        pm.registerEvents(protection, this);
        pm.registerEvents(hotbar, this);
        pm.registerEvents(mobility, this);
        pm.registerEvents(scoreboard, this);
        pm.registerEvents(bossBar, this);

        protection.startTasks();
        scoreboard.start();
        bossBar.start();

        PlaceholderBridge.registerIfPresent(this, leaderboards, proxy);

        bindCommand("fracturedlobby");
        bindCommand("servers");
        bindCommand("smp");
        bindCommand("lobby");
        bindCommand("stats");
        bindCommand("fly");
        bindCommand("setlobbyspawn");

        getLogger().info("FracturedLobby v" + getPluginMeta().getVersion()
                + " enabled (DB refresh every "
                + getConfig().getLong("leaderboards.refresh-seconds", 30L) + "s).");
    }

    @Override
    public void onDisable() {
        PlaceholderBridge.unregister();
        if (bossBar != null) bossBar.stop();
        if (scoreboard != null) scoreboard.stop();
        if (protection != null) protection.stopTasks();
        if (proxy != null) proxy.stop();
        if (leaderboards != null) leaderboards.stop();
    }

    private void bindCommand(String name) {
        PluginCommand cmd = getCommand(name);
        if (cmd != null) {
            cmd.setExecutor(this);
            cmd.setTabCompleter(this);
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String name = command.getName().toLowerCase(Locale.ROOT);
        switch (name) {
            case "servers" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(TextUtil.parse("<red>Only players can open the server selector."));
                    return true;
                }
                selector.open(player);
                return true;
            }
            case "stats" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(TextUtil.parse("<red>Only players can view their SMP profile."));
                    return true;
                }
                profileMenu.open(player);
                return true;
            }
            case "smp" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(TextUtil.parse("<red>Only players can transfer servers."));
                    return true;
                }
                proxy.connect(player, getConfig().getString("proxy.default-smp-server", "smp"));
                return true;
            }
            case "lobby" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(TextUtil.parse("<red>Only players can teleport to the lobby spawn."));
                    return true;
                }
                if (protection.teleportToSpawn(player)) {
                    player.sendMessage(TextUtil.parse("<green>Teleported to the lobby spawn."));
                } else {
                    player.sendMessage(TextUtil.parse("<red>Lobby spawn is not configured yet."));
                }
                return true;
            }
            case "fly" -> {
                if (!sender.hasPermission("fracturedlobby.fly")) {
                    sender.sendMessage(TextUtil.parse("<red>You do not have permission."));
                    return true;
                }
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(TextUtil.parse("<red>Only players can toggle flight."));
                    return true;
                }
                boolean enabled = mobility.toggleFly(player);
                player.sendMessage(TextUtil.parse(enabled
                        ? "<green>✦ Lobby flight enabled.</green>"
                        : "<gray>✦ Lobby flight disabled.</gray>"));
                return true;
            }
            case "setlobbyspawn" -> {
                return handleSetSpawn(sender);
            }
            default -> {
                return handleAdminCommand(sender, args);
            }
        }
    }

    private boolean handleAdminCommand(CommandSender sender, String[] args) {
        if (!sender.hasPermission("fracturedlobby.admin")) {
            sender.sendMessage(TextUtil.parse("<red>You do not have permission."));
            return true;
        }
        String sub = args.length == 0 ? "status" : args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "reload" -> {
                reloadConfig();
                leaderboards.restart();
                proxy.pollAllCounts();
                protection.startTasks();
                scoreboard.start();
                bossBar.start();
                for (Player online : Bukkit.getOnlinePlayers()) {
                    hotbar.giveHotbar(online);
                    mobility.applyJoinEffects(online);
                }
                sender.sendMessage(TextUtil.parse(
                        "<green>FracturedLobby v" + getPluginMeta().getVersion()
                                + " reloaded (DB, proxy counts, scoreboard, bossbar & hotbar refreshed)."));
            }
            case "refresh" -> {
                leaderboards.triggerRefreshNow();
                proxy.pollAllCounts();
                sender.sendMessage(TextUtil.parse(
                        "<green>Triggered immediate async leaderboard & proxy player count refresh."));
            }
            case "setspawn" -> handleSetSpawn(sender);
            case "status" -> {
                String err = leaderboards.lastError();
                long age = leaderboards.secondsSinceUpdate();
                String status = err.isEmpty() ? "<green>OK" : "<red>ERROR - " + err;
                String ageStr = age >= 0 ? (age + "s ago") : "no successful update yet";
                String smpServer = getConfig().getString("proxy.default-smp-server", "smp");
                int smpRaw = proxy.onlineCount(smpServer);
                int smpVisible = LeaderboardService.visibleOnline(smpRaw, leaderboards.vanishedCount());
                sender.sendMessage(TextUtil.parse(
                        "<#3fe0d0>FracturedLobby v" + getPluginMeta().getVersion()
                                + " <gray>| DB: " + status
                                + " <gray>| Updated: <white>" + ageStr
                                + " <gray>| Cached: <white>" + leaderboards.cachedPlayerCount()
                                + " players, " + leaderboards.cachedClanCount() + " clans"
                                + " <gray>| SMP Online: <green>" + smpVisible
                                + " <dark_gray>(" + smpRaw + " total)"));
            }
            default -> sender.sendMessage(TextUtil.parse(
                    "<gray>Usage: <white>/fracturedlobby <status|reload|refresh|setspawn>"));
        }
        return true;
    }

    private boolean handleSetSpawn(CommandSender sender) {
        if (!sender.hasPermission("fracturedlobby.admin")) {
            sender.sendMessage(TextUtil.parse("<red>You do not have permission."));
            return true;
        }
        if (!(sender instanceof Player player)) {
            sender.sendMessage(TextUtil.parse("<red>Only players can set the lobby spawn."));
            return true;
        }
        protection.saveSpawn(player.getLocation());
        sender.sendMessage(TextUtil.parse("<green>Lobby spawn saved at your current location."));
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (command.getName().equalsIgnoreCase("fracturedlobby") && args.length == 1) {
            String prefix = args[0].toLowerCase(Locale.ROOT);
            return List.of("status", "reload", "refresh", "setspawn").stream()
                    .filter(s -> s.startsWith(prefix))
                    .toList();
        }
        return List.of();
    }
}
