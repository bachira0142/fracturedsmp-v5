package com.fracturedsmp.lobby;

import java.util.List;
import java.util.Locale;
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
    private ServerSelectorMenu selector;
    private LobbyProtectionListener protection;
    private JoinCompassListener compass;

    @Override
    public void onEnable() {
        saveDefaultConfig();

        leaderboards = new LeaderboardService(this);
        leaderboards.start();

        proxy = new ProxyBridge(this);
        proxy.start();

        selector = new ServerSelectorMenu(this, proxy, leaderboards);
        protection = new LobbyProtectionListener(this, proxy);
        compass = new JoinCompassListener(this, selector);

        getServer().getPluginManager().registerEvents(selector, this);
        getServer().getPluginManager().registerEvents(protection, this);
        getServer().getPluginManager().registerEvents(compass, this);

        PlaceholderBridge.registerIfPresent(this, leaderboards, proxy);

        bindCommand("fracturedlobby");
        bindCommand("servers");
        bindCommand("smp");
        bindCommand("lobby");
        bindCommand("setlobbyspawn");

        getLogger().info("FracturedLobby v" + getPluginMeta().getVersion()
                + " enabled (DB refresh every "
                + getConfig().getLong("leaderboards.refresh-seconds", 30L) + "s).");
    }

    @Override
    public void onDisable() {
        PlaceholderBridge.unregister();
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
        if (name.equals("servers")) {
            if (!(sender instanceof Player player)) {
                sender.sendMessage(TextUtil.parse("<red>Only players can open the server selector."));
                return true;
            }
            selector.open(player);
            return true;
        }
        if (name.equals("smp")) {
            if (!(sender instanceof Player player)) {
                sender.sendMessage(TextUtil.parse("<red>Only players can transfer servers."));
                return true;
            }
            String smpServer = getConfig().getString("proxy.default-smp-server", "smp");
            proxy.connect(player, smpServer);
            return true;
        }
        if (name.equals("lobby")) {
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
        if (name.equals("setlobbyspawn")) {
            return handleSetSpawn(sender);
        }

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
                sender.sendMessage(TextUtil.parse(
                        "<green>FracturedLobby reloaded. Leaderboards and proxy counts are refreshing."));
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
