package com.fracturedsmp.lobby;

import com.fracturedsmp.lobby.LeaderboardService.Board;
import com.fracturedsmp.lobby.LeaderboardService.Entry;
import com.fracturedsmp.lobby.LeaderboardService.PlayerSnapshot;
import java.util.Locale;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;

/**
 * PlaceholderAPI expansion (identifier "fracturedlobby"):
 *   %fracturedlobby_top_<board>_<rank>_name%   (boards: balance, kills, deaths, playtime, shards, clans)
 *   %fracturedlobby_top_<board>_<rank>_value%
 *   %fracturedlobby_top_<board>_<rank>_raw%
 *   %fracturedlobby_top_<board>_<rank>%
 *   %fracturedlobby_player_<balance|kills|deaths|kdr|playtime|shards|clan|role|vanished>%
 *   %fracturedlobby_online_<server|all>%
 *   %fracturedlobby_online_smp_visible%
 *   %fracturedlobby_status%
 *   %fracturedlobby_updated%
 */
public final class LobbyExpansion extends PlaceholderExpansion {
    private final FracturedLobbyPlugin plugin;
    private final LeaderboardService service;
    private final ProxyBridge proxy;

    public LobbyExpansion(FracturedLobbyPlugin plugin, LeaderboardService service, ProxyBridge proxy) {
        this.plugin = plugin;
        this.service = service;
        this.proxy = proxy;
    }

    @Override public String getIdentifier() { return "fracturedlobby"; }
    @Override public String getAuthor() { return "FracturedSMP"; }
    @Override public String getVersion() { return plugin.getPluginMeta().getVersion(); }
    @Override public boolean persist() { return true; }

    @Override
    public String onRequest(OfflinePlayer player, String params) {
        if (params == null || params.isEmpty()) {
            return null;
        }
        String p = params.toLowerCase(Locale.ROOT);
        if (p.equals("status")) {
            return service.lastError().isEmpty() ? "ok" : service.lastError();
        }
        if (p.equals("updated")) {
            return String.valueOf(service.secondsSinceUpdate());
        }
        if (p.equals("online_smp_visible")) {
            String smpServer = plugin.getConfig().getString("proxy.default-smp-server", "smp");
            int raw = proxy.onlineCount(smpServer);
            return String.valueOf(LeaderboardService.visibleOnline(raw, service.vanishedCount()));
        }
        if (p.startsWith("online_")) {
            String target = p.substring("online_".length());
            return String.valueOf(proxy.onlineCount(target));
        }
        if (p.startsWith("player_")) {
            return resolvePlayerPlaceholder(player, p.substring("player_".length()));
        }
        if (!p.startsWith("top_")) {
            return null;
        }

        String[] parts = p.split("_");
        if (parts.length < 3) {
            return null;
        }
        Board board = Board.byId(parts[1]);
        if (board == null) {
            return null;
        }
        int rank;
        try {
            rank = Integer.parseInt(parts[2]);
        } catch (NumberFormatException e) {
            return null;
        }
        String field = parts.length >= 4 ? parts[3] : "";

        Entry entry = service.entry(board, rank);
        String emptyName = plugin.getConfig().getString("leaderboards.empty-name", "-");
        String emptyValue = plugin.getConfig().getString("leaderboards.empty-value", "");
        String name = entry == null ? emptyName : entry.name();
        String value = entry == null ? emptyValue : service.format(board, entry.value());

        return switch (field) {
            case "name" -> name;
            case "value" -> value;
            case "raw" -> entry == null ? "0" : String.valueOf(entry.value());
            case "" -> plugin.getConfig().getString("leaderboards.format", "{name} - {value}")
                    .replace("{name}", name)
                    .replace("{value}", value)
                    .replace("{rank}", String.valueOf(rank));
            default -> null;
        };
    }

    private String resolvePlayerPlaceholder(OfflinePlayer player, String stat) {
        if (player == null) {
            return "";
        }
        PlayerSnapshot snap = service.playerStats(player.getUniqueId());
        if (snap == null) {
            return switch (stat) {
                case "balance" -> service.formatMoney(0L);
                case "kdr" -> "0.00";
                case "playtime" -> "0m";
                case "clan" -> "None";
                case "role" -> "Member";
                case "vanished" -> "false";
                case "kills", "deaths", "shards" -> "0";
                default -> null;
            };
        }
        return switch (stat) {
            case "balance" -> service.formatMoney(snap.balanceCents());
            case "kills" -> String.format(Locale.US, "%,d", snap.kills());
            case "deaths" -> String.format(Locale.US, "%,d", snap.deaths());
            case "kdr" -> LeaderboardService.formatKdr(snap.kills(), snap.deaths());
            case "playtime" -> LeaderboardService.duration(snap.playtimeSeconds());
            case "shards" -> String.format(Locale.US, "%,d", snap.shards());
            case "clan" -> snap.clan();
            case "role" -> snap.role();
            case "vanished" -> String.valueOf(snap.vanished());
            default -> null;
        };
    }
}
