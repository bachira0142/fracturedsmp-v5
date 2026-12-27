package com.fracturedlobby.npc;

/**
 * Parsed NPC click action supporting server:<name>, player:<cmd>, and console:<cmd>.
 */
public record NpcAction(Type type, String value, String raw) {

    public enum Type {
        SERVER,
        PLAYER,
        CONSOLE
    }

    public static NpcAction parse(String rawAction) {
        if (rawAction == null) {
            return null;
        }
        String trimmed = rawAction.trim();
        int colonIdx = trimmed.indexOf(':');
        if (colonIdx <= 0 || colonIdx >= trimmed.length() - 1) {
            return null;
        }
        String prefix = trimmed.substring(0, colonIdx).trim().toLowerCase();
        String target = trimmed.substring(colonIdx + 1).trim();
        if (target.isEmpty()) {
            return null;
        }
        return switch (prefix) {
            case "server" -> new NpcAction(Type.SERVER, target, "server:" + target);
            case "player" -> new NpcAction(Type.PLAYER, stripLeadingSlash(target), "player:" + stripLeadingSlash(target));
            case "console" -> new NpcAction(Type.CONSOLE, stripLeadingSlash(target), "console:" + stripLeadingSlash(target));
            default -> null;
        };
    }

    private static String stripLeadingSlash(String cmd) {
        return cmd.startsWith("/") ? cmd.substring(1) : cmd;
    }
}
