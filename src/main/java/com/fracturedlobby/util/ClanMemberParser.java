package com.fracturedlobby.util;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses serialized clan member lists from FracturedSMP's `clans.members` column.
 * Supports JSON arrays (strings or objects), CSV, semicolon, pipe, or whitespace-delimited formats.
 */
public final class ClanMemberParser {

    private static final Pattern UUID_PATTERN = Pattern.compile(
        "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}"
    );

    private ClanMemberParser() {
    }

    public static int countMembers(String serialized) {
        return parseMembers(serialized).size();
    }

    public static Set<String> parseMembers(String serialized) {
        Set<String> members = new LinkedHashSet<>();
        if (serialized == null) {
            return members;
        }
        String trimmed = serialized.trim();
        if (trimmed.isEmpty() || trimmed.equals("[]") || trimmed.equals("{}") || trimmed.equalsIgnoreCase("null")) {
            return members;
        }

        // Fast path: if UUIDs are present anywhere (JSON objects, JSON array of UUIDs, CSV UUIDs, etc.),
        // extracting distinct UUIDs handles nested JSON formats accurately without a heavy JSON library.
        Matcher uuidMatcher = UUID_PATTERN.matcher(trimmed);
        while (uuidMatcher.find()) {
            members.add(uuidMatcher.group().toLowerCase());
        }
        if (!members.isEmpty()) {
            return members;
        }

        // Fallback for player-name lists or custom IDs in JSON array or delimited text:
        String unwrapped = trimmed;
        if (unwrapped.startsWith("[") && unwrapped.endsWith("]")) {
            unwrapped = unwrapped.substring(1, unwrapped.length() - 1);
        }
        String[] tokens = unwrapped.split("[,;|\\s]+");
        for (String token : tokens) {
            String clean = stripQuotes(token.trim());
            if (!clean.isEmpty() && !clean.equalsIgnoreCase("null")) {
                members.add(clean);
            }
        }
        return members;
    }

    private static String stripQuotes(String value) {
        if (value.length() >= 2) {
            char first = value.charAt(0);
            char last = value.charAt(value.length() - 1);
            if ((first == '"' && last == '"') || (first == '\'' && last == '\'')) {
                return value.substring(1, value.length() - 1).trim();
            }
        }
        return value;
    }
}
