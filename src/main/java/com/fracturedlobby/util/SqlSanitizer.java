package com.fracturedlobby.util;

import java.util.regex.Pattern;

/**
 * Validates and quotes SQL table and column identifiers to prevent SQL injection
 * when constructing dynamic leaderboard queries from config.yml.
 */
public final class SqlSanitizer {

    private static final Pattern VALID_IDENTIFIER = Pattern.compile("^[a-zA-Z_][a-zA-Z0-9_]{0,63}$");

    private SqlSanitizer() {
    }

    public static boolean isValidIdentifier(String identifier) {
        return identifier != null && VALID_IDENTIFIER.matcher(identifier).matches();
    }

    public static String requireValidIdentifier(String identifier, String label) {
        if (!isValidIdentifier(identifier)) {
            throw new IllegalArgumentException(
                "Invalid SQL identifier for " + label + ": '" + identifier
                    + "'. Must match ^[a-zA-Z_][a-zA-Z0-9_]{0,63}$."
            );
        }
        return identifier;
    }

    public static String quoteIdentifier(String identifier, boolean mysql) {
        String valid = requireValidIdentifier(identifier, "identifier");
        return mysql ? "`" + valid + "`" : "\"" + valid + "\"";
    }
}
