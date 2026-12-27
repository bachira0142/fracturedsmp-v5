package com.fracturedlobby.db;

import com.fracturedlobby.util.TextFormatter;

import java.util.UUID;

/**
 * Cached player statistics from FracturedSMP v3.5.0's `players` & `clans` tables.
 */
public record PlayerStats(
    UUID uuid,
    String name,
    long balanceCents,
    long shards,
    int kills,
    int deaths,
    long playtimeSeconds,
    String clanDisplay
) {
    public static PlayerStats empty(UUID uuid, String name) {
        return new PlayerStats(uuid, name == null ? "Unknown" : name, 0L, 0L, 0, 0, 0L, "None");
    }

    public String formattedBalance() {
        return TextFormatter.formatValue(balanceCents, 100.0, 2, "$", "");
    }

    public String formattedShards() {
        return TextFormatter.formatValue(shards, 1.0, 0, "", "");
    }

    public String formattedPlaytime() {
        return TextFormatter.formatValue(playtimeSeconds, 3600.0, 1, "", "h");
    }

    public String formattedKdr() {
        double kdr = deaths <= 0 ? kills : (double) kills / deaths;
        return TextFormatter.formatValue(kdr, 1.0, 2, "", "");
    }
}
