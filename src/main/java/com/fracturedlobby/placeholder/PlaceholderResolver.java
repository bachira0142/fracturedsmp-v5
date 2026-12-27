package com.fracturedlobby.placeholder;

import com.fracturedlobby.db.LeaderboardEntry;
import com.fracturedlobby.db.PlayerStats;

import java.util.Locale;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure, testable resolver for %flobby_*% PlaceholderAPI keys.
 */
public final class PlaceholderResolver {

    private static final Pattern TOP_PATTERN = Pattern.compile("^top_(.+)_(name|value)_(\\d+)$");

    private PlaceholderResolver() {
    }

    public static String resolve(
        String params,
        PlayerStats playerStats,
        BiFunction<String, Integer, LeaderboardEntry> topLookup,
        Function<String, Integer> onlineLookup
    ) {
        if (params == null || params.isBlank()) {
            return "";
        }
        String lower = params.toLowerCase(Locale.ROOT);

        Matcher topMatcher = TOP_PATTERN.matcher(lower);
        if (topMatcher.matches()) {
            String boardId = topMatcher.group(1);
            String field = topMatcher.group(2);
            int rank;
            try {
                rank = Integer.parseInt(topMatcher.group(3));
            } catch (NumberFormatException ex) {
                return "---";
            }
            LeaderboardEntry entry = topLookup.apply(boardId, rank);
            if (entry == null) {
                return "---";
            }
            return "name".equals(field) ? entry.name() : entry.formattedValue();
        }

        if (lower.startsWith("player_")) {
            if (playerStats == null) {
                return "0";
            }
            String stat = lower.substring("player_".length());
            return switch (stat) {
                case "name" -> playerStats.name();
                case "uuid" -> playerStats.uuid().toString();
                case "kills" -> String.valueOf(playerStats.kills());
                case "deaths" -> String.valueOf(playerStats.deaths());
                case "kdr" -> playerStats.formattedKdr();
                case "balance" -> playerStats.formattedBalance();
                case "balance_raw" -> String.valueOf(playerStats.balanceCents() / 100.0);
                case "shards" -> playerStats.formattedShards();
                case "playtime" -> playerStats.formattedPlaytime();
                case "playtime_seconds" -> String.valueOf(playerStats.playtimeSeconds());
                case "clan" -> playerStats.clanDisplay();
                default -> "";
            };
        }

        if (lower.startsWith("online_")) {
            String server = lower.substring("online_".length());
            Integer count = onlineLookup.apply(server);
            return String.valueOf(count == null ? 0 : Math.max(0, count));
        }

        return null;
    }
}
