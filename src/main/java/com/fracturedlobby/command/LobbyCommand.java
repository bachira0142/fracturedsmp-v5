package com.fracturedlobby.command;

import com.fracturedlobby.FracturedLobbyPlugin;
import com.fracturedlobby.config.LobbyConfig;
import com.fracturedlobby.db.PlayerStats;
import com.fracturedlobby.hologram.HologramEntry;
import com.fracturedlobby.npc.NpcAction;
import com.fracturedlobby.util.TextFormatter;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * /lobby admin command with complete subcommands and full tab-completion.
 */
public final class LobbyCommand implements CommandExecutor, TabCompleter {

    private final FracturedLobbyPlugin plugin;

    public LobbyCommand(FracturedLobbyPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(
        @NotNull CommandSender sender,
        @NotNull Command command,
        @NotNull String label,
        @NotNull String[] args
    ) {
        LobbyConfig cfg = plugin.getLobbyConfig();
        if (args.length == 0) {
            sendHelp(sender, cfg);
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "reload" -> {
                if (!sender.hasPermission("fracturedlobby.reload")) {
                    sender.sendMessage(TextFormatter.mini(cfg.message("no-permission")));
                    return true;
                }
                plugin.reloadAll();
                sender.sendMessage(TextFormatter.mini(plugin.getLobbyConfig().message("reloaded")));
                return true;
            }
            case "setspawn" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(TextFormatter.mini(cfg.message("player-only")));
                    return true;
                }
                if (!player.hasPermission("fracturedlobby.setspawn")) {
                    player.sendMessage(TextFormatter.mini(cfg.message("no-permission")));
                    return true;
                }
                plugin.updateSpawnLocation(player.getLocation());
                player.sendMessage(TextFormatter.mini(cfg.message("spawn-set")));
                return true;
            }
            case "stats" -> {
                if (!sender.hasPermission("fracturedlobby.admin")) {
                    sender.sendMessage(TextFormatter.mini(cfg.message("no-permission")));
                    return true;
                }
                Player target = args.length >= 2 ? Bukkit.getPlayer(args[1]) : (sender instanceof Player p ? p : null);
                if (target == null) {
                    sender.sendMessage(TextFormatter.mini(cfg.message("prefix") + "<red>Specify an online player.</red>"));
                    return true;
                }
                PlayerStats stats = plugin.getDatabaseService().getCachedPlayerStats(target.getUniqueId(), target.getName());
                sender.sendMessage(TextFormatter.mini(
                    cfg.message("prefix") + "<white>" + stats.name() + "</white> <gray>| Bal: <green>"
                        + stats.formattedBalance() + "</green> | Shards: <light_purple>" + stats.formattedShards()
                        + "</light_purple> | K/D: <red>" + stats.kills() + "</red>/<gray>" + stats.deaths()
                        + "</gray> | Playtime: <aqua>" + stats.formattedPlaytime()
                        + "</aqua> | Clan: <gold>" + stats.clanDisplay() + "</gold>"
                ));
                return true;
            }
            case "holo" -> {
                if (!sender.hasPermission("fracturedlobby.holo")) {
                    sender.sendMessage(TextFormatter.mini(cfg.message("no-permission")));
                    return true;
                }
                handleHolo(sender, cfg, args);
                return true;
            }
            case "npc" -> {
                if (!sender.hasPermission("fracturedlobby.npc")) {
                    sender.sendMessage(TextFormatter.mini(cfg.message("no-permission")));
                    return true;
                }
                handleNpc(sender, cfg, args);
                return true;
            }
            default -> {
                sendHelp(sender, cfg);
                return true;
            }
        }
    }

    private void handleHolo(CommandSender sender, LobbyConfig cfg, String[] args) {
        if (args.length < 2) {
            sendHoloHelp(sender, cfg);
            return;
        }
        String action = args[1].toLowerCase(Locale.ROOT);
        switch (action) {
            case "create" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(TextFormatter.mini(cfg.message("player-only")));
                    return;
                }
                if (args.length < 3) {
                    sender.sendMessage(TextFormatter.mini(cfg.message("prefix") + "<red>Usage: /lobby holo create <boardId></red>"));
                    return;
                }
                String boardId = args[2].toLowerCase(Locale.ROOT);
                HologramEntry created = plugin.getHologramManager().createHologram(player.getLocation().add(0, 1.5, 0), boardId);
                if (created == null) {
                    String boards = String.join(", ", cfg.getLeaderboards().keySet());
                    sender.sendMessage(TextFormatter.mini(
                        cfg.message("holo-unknown-board"),
                        Map.of("{board}", boardId, "{boards}", boards)
                    ));
                    return;
                }
                sender.sendMessage(TextFormatter.mini(
                    cfg.message("holo-created"),
                    Map.of("{id}", created.getId(), "{board}", created.getBoardId())
                ));
            }
            case "remove" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(TextFormatter.mini(cfg.message("player-only")));
                    return;
                }
                double radius = 5.0;
                if (args.length >= 3) {
                    try {
                        radius = Math.max(0.5, Math.min(100.0, Double.parseDouble(args[2])));
                    } catch (NumberFormatException ex) {
                        sender.sendMessage(TextFormatter.mini(cfg.message("prefix") + "<red>Invalid radius: " + args[2] + "</red>"));
                        return;
                    }
                }
                int count = plugin.getHologramManager().removeNearby(player.getLocation(), radius);
                sender.sendMessage(TextFormatter.mini(
                    cfg.message("holo-removed"),
                    Map.of("{count}", String.valueOf(count), "{radius}", String.valueOf(radius))
                ));
            }
            case "list" -> {
                Collection<HologramEntry> entries = plugin.getHologramManager().listHolograms();
                if (entries.isEmpty()) {
                    sender.sendMessage(TextFormatter.mini(cfg.message("prefix") + "<gray>No holograms configured.</gray>"));
                    return;
                }
                sender.sendMessage(TextFormatter.mini(cfg.message("prefix") + "<aqua>Holograms (" + entries.size() + "):</aqua>"));
                for (HologramEntry entry : entries) {
                    sender.sendMessage(TextFormatter.mini(
                        "<gray> - <white>#" + entry.getId() + "</white> [<aqua>" + entry.getBoardId()
                            + "</aqua>] @ " + entry.getWorldName() + " "
                            + String.format(Locale.US, "%.1f, %.1f, %.1f", entry.getX(), entry.getY(), entry.getZ())
                    ));
                }
            }
            case "refresh" -> {
                plugin.getDatabaseService().refreshNowAsync().thenRun(() ->
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        plugin.getHologramManager().refreshAll();
                        sender.sendMessage(TextFormatter.mini(cfg.message("holo-refreshed")));
                    })
                );
            }
            default -> sendHoloHelp(sender, cfg);
        }
    }

    private void handleNpc(CommandSender sender, LobbyConfig cfg, String[] args) {
        if (args.length < 2) {
            sendNpcHelp(sender, cfg);
            return;
        }
        String sub = args[1].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "bind" -> {
                if (args.length < 4) {
                    sender.sendMessage(TextFormatter.mini(cfg.message("prefix") + "<red>Usage: /lobby npc bind <id> <server:name|player:cmd|console:cmd></red>"));
                    return;
                }
                int npcId;
                try {
                    npcId = Integer.parseInt(args[2]);
                } catch (NumberFormatException ex) {
                    sender.sendMessage(TextFormatter.mini(cfg.message("prefix") + "<red>NPC ID must be an integer.</red>"));
                    return;
                }
                String rawAction = String.join(" ", Arrays.copyOfRange(args, 3, args.length));
                NpcAction parsed = NpcAction.parse(rawAction);
                if (parsed == null) {
                    sender.sendMessage(TextFormatter.mini(cfg.message("npc-invalid-action")));
                    return;
                }
                plugin.getNpcHookManager().bind(npcId, parsed);
                sender.sendMessage(TextFormatter.mini(
                    cfg.message("npc-bound"),
                    Map.of("{id}", String.valueOf(npcId), "{action}", parsed.raw())
                ));
            }
            case "unbind" -> {
                if (args.length < 3) {
                    sender.sendMessage(TextFormatter.mini(cfg.message("prefix") + "<red>Usage: /lobby npc unbind <id></red>"));
                    return;
                }
                int npcId;
                try {
                    npcId = Integer.parseInt(args[2]);
                } catch (NumberFormatException ex) {
                    sender.sendMessage(TextFormatter.mini(cfg.message("prefix") + "<red>NPC ID must be an integer.</red>"));
                    return;
                }
                boolean removed = plugin.getNpcHookManager().unbind(npcId);
                String msgKey = removed ? "npc-unbound" : "npc-not-bound";
                sender.sendMessage(TextFormatter.mini(cfg.message(msgKey), Map.of("{id}", String.valueOf(npcId))));
            }
            case "list" -> {
                Map<Integer, NpcAction> bindings = plugin.getNpcHookManager().listBindings();
                if (bindings.isEmpty()) {
                    sender.sendMessage(TextFormatter.mini(cfg.message("prefix") + "<gray>No Citizens NPC bindings configured.</gray>"));
                    return;
                }
                String hookStatus = plugin.getNpcHookManager().isCitizensHooked() ? "<green>Hooked</green>" : "<yellow>Citizens Not Detected</yellow>";
                sender.sendMessage(TextFormatter.mini(cfg.message("prefix") + "<aqua>NPC Bindings (" + bindings.size() + ")</aqua> <gray>[</gray>" + hookStatus + "<gray>]</gray>:"));
                for (Map.Entry<Integer, NpcAction> entry : bindings.entrySet()) {
                    String resolvedName = plugin.getNpcHookManager().tryResolveNpcName(entry.getKey());
                    String nameTag = resolvedName != null ? " <gray>(" + resolvedName + ")</gray>" : "";
                    sender.sendMessage(TextFormatter.mini(
                        "<gray> - NPC <white>#" + entry.getKey() + "</white>" + nameTag
                            + " -> <aqua>" + entry.getValue().raw() + "</aqua>"
                    ));
                }
            }
            default -> sendNpcHelp(sender, cfg);
        }
    }

    private void sendHelp(CommandSender sender, LobbyConfig cfg) {
        sender.sendMessage(TextFormatter.mini(cfg.message("prefix") + "<aqua><bold>FracturedLobby v" + plugin.getPluginMeta().getVersion() + "</bold></aqua>"));
        sender.sendMessage(TextFormatter.mini("<gray> - <white>/lobby reload</white> <dark_gray>|</dark_gray> Reload config & leaderboards"));
        sender.sendMessage(TextFormatter.mini("<gray> - <white>/lobby setspawn</white> <dark_gray>|</dark_gray> Set lobby spawn"));
        sender.sendMessage(TextFormatter.mini("<gray> - <white>/lobby stats [player]</white> <dark_gray>|</dark_gray> View cached SMP stats"));
        sender.sendMessage(TextFormatter.mini("<gray> - <white>/lobby holo <create|remove|list|refresh></white>"));
        sender.sendMessage(TextFormatter.mini("<gray> - <white>/lobby npc <bind|unbind|list></white>"));
    }

    private void sendHoloHelp(CommandSender sender, LobbyConfig cfg) {
        sender.sendMessage(TextFormatter.mini(cfg.message("prefix") + "<gray>Usage: <white>/lobby holo <create <boardId> | remove [radius] | list | refresh></white>"));
    }

    private void sendNpcHelp(CommandSender sender, LobbyConfig cfg) {
        sender.sendMessage(TextFormatter.mini(cfg.message("prefix") + "<gray>Usage: <white>/lobby npc <bind <id> <action> | unbind <id> | list></white>"));
    }

    @Override
    public @Nullable List<String> onTabComplete(
        @NotNull CommandSender sender,
        @NotNull Command command,
        @NotNull String alias,
        @NotNull String[] args
    ) {
        LobbyConfig cfg = plugin.getLobbyConfig();
        if (args.length == 1) {
            List<String> opts = new ArrayList<>();
            if (sender.hasPermission("fracturedlobby.reload")) opts.add("reload");
            if (sender.hasPermission("fracturedlobby.setspawn")) opts.add("setspawn");
            if (sender.hasPermission("fracturedlobby.admin")) opts.add("stats");
            if (sender.hasPermission("fracturedlobby.holo")) opts.add("holo");
            if (sender.hasPermission("fracturedlobby.npc")) opts.add("npc");
            return filterPrefix(opts, args[0]);
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        if (args.length == 2) {
            return switch (sub) {
                case "holo" -> sender.hasPermission("fracturedlobby.holo")
                    ? filterPrefix(List.of("create", "remove", "list", "refresh"), args[1])
                    : Collections.emptyList();
                case "npc" -> sender.hasPermission("fracturedlobby.npc")
                    ? filterPrefix(List.of("bind", "unbind", "list"), args[1])
                    : Collections.emptyList();
                case "stats" -> sender.hasPermission("fracturedlobby.admin")
                    ? filterPrefix(Bukkit.getOnlinePlayers().stream().map(Player::getName).toList(), args[1])
                    : Collections.emptyList();
                default -> Collections.emptyList();
            };
        }

        if (args.length == 3) {
            if ("holo".equals(sub) && sender.hasPermission("fracturedlobby.holo")) {
                if ("create".equalsIgnoreCase(args[1])) {
                    return filterPrefix(new ArrayList<>(cfg.getLeaderboards().keySet()), args[2]);
                }
                if ("remove".equalsIgnoreCase(args[1])) {
                    return filterPrefix(List.of("3", "5", "10", "25"), args[2]);
                }
            }
            if ("npc".equals(sub) && sender.hasPermission("fracturedlobby.npc")) {
                if ("unbind".equalsIgnoreCase(args[1])) {
                    List<String> boundIds = plugin.getNpcHookManager().listBindings().keySet().stream()
                        .map(String::valueOf)
                        .toList();
                    return filterPrefix(boundIds, args[2]);
                }
                if ("bind".equalsIgnoreCase(args[1])) {
                    return filterPrefix(List.of("0", "1", "2", "3", "4", "5"), args[2]);
                }
            }
        }

        if (args.length == 4 && "npc".equals(sub) && "bind".equalsIgnoreCase(args[1]) && sender.hasPermission("fracturedlobby.npc")) {
            List<String> suggestions = new ArrayList<>();
            for (LobbyConfig.ServerItemConfig srv : cfg.getServers().values()) {
                suggestions.add("server:" + srv.proxyName());
            }
            suggestions.add("player:servers");
            suggestions.add("console:say Hello {player}");
            return filterPrefix(suggestions, args[3]);
        }

        return Collections.emptyList();
    }

    private static List<String> filterPrefix(List<String> options, String current) {
        String lower = current == null ? "" : current.toLowerCase(Locale.ROOT);
        List<String> result = new ArrayList<>();
        for (String opt : options) {
            if (opt.toLowerCase(Locale.ROOT).startsWith(lower)) {
                result.add(opt);
            }
        }
        return result;
    }
}
