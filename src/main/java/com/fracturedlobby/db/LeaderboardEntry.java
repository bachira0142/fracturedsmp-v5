package com.fracturedlobby.db;

/**
 * Immutable cached row for a leaderboard rank.
 */
public record LeaderboardEntry(
    int rank,
    String name,
    double rawValue,
    String formattedValue,
    String prefix,
    String color
) {
    public LeaderboardEntry(int rank, String name, double rawValue, String formattedValue) {
        this(rank, name, rawValue, formattedValue, "", "");
    }
}
