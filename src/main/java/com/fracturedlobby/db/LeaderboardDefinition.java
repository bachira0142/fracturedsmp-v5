package com.fracturedlobby.db;

import com.fracturedlobby.util.SqlSanitizer;
import com.fracturedlobby.util.TextFormatter;
import org.bukkit.Material;

/**
 * Configurable leaderboard definition loaded from config.yml.
 */
public record LeaderboardDefinition(
    String id,
    BoardType type,
    String table,
    String nameColumn,
    String fallbackNameColumn,
    String valueColumn,
    String prefixColumn,
    String colorColumn,
    String membersColumn,
    double divisor,
    int decimals,
    String prefix,
    String suffix,
    int limit,
    String title,
    String entryFormat,
    String emptyFormat,
    Material itemMaterial
) {
    public enum BoardType {
        PLAYER_STAT,
        CLAN_MEMBERS;

        public static BoardType fromString(String raw) {
            if (raw == null) {
                return PLAYER_STAT;
            }
            return switch (raw.trim().toUpperCase()) {
                case "CLAN_MEMBERS", "CLANS" -> CLAN_MEMBERS;
                default -> PLAYER_STAT;
            };
        }
    }

    public LeaderboardDefinition {
        SqlSanitizer.requireValidIdentifier(table, "leaderboard." + id + ".table");
        SqlSanitizer.requireValidIdentifier(nameColumn, "leaderboard." + id + ".name-column");
        if (type == BoardType.PLAYER_STAT) {
            SqlSanitizer.requireValidIdentifier(valueColumn, "leaderboard." + id + ".value-column");
        } else {
            SqlSanitizer.requireValidIdentifier(membersColumn, "leaderboard." + id + ".members-column");
            if (fallbackNameColumn != null && !fallbackNameColumn.isBlank()) {
                SqlSanitizer.requireValidIdentifier(fallbackNameColumn, "leaderboard." + id + ".fallback-name-column");
            }
            if (prefixColumn != null && !prefixColumn.isBlank()) {
                SqlSanitizer.requireValidIdentifier(prefixColumn, "leaderboard." + id + ".prefix-column");
            }
            if (colorColumn != null && !colorColumn.isBlank()) {
                SqlSanitizer.requireValidIdentifier(colorColumn, "leaderboard." + id + ".color-column");
            }
        }
        if (limit <= 0) {
            limit = 10;
        }
    }

    public String format(double rawValue) {
        return TextFormatter.formatValue(rawValue, divisor, decimals, prefix, suffix);
    }
}
