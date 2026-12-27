package com.fracturedsmp.lobby;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;

/** Shared MiniMessage helper that disables default italic formatting on GUI items. */
public final class TextUtil {
    private static final MiniMessage MM = MiniMessage.miniMessage();

    private TextUtil() {}

    public static Component parse(String raw) {
        if (raw == null || raw.isEmpty()) {
            return Component.empty();
        }
        return MM.deserialize(raw);
    }

    public static Component itemText(String raw) {
        return Component.empty().decoration(TextDecoration.ITALIC, false).append(parse(raw));
    }
}
