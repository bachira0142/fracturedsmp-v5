package com.fracturedsmp.lobby;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

/** Shared MiniMessage helper that disables default italic formatting on GUI items. */
public final class TextUtil {
    private static final MiniMessage MM = MiniMessage.miniMessage();
    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();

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

    public static String escape(String plain) {
        if (plain == null || plain.isEmpty()) {
            return "";
        }
        return MM.escapeTags(plain);
    }

    public static String plain(Component component) {
        if (component == null) {
            return "";
        }
        return PLAIN.serialize(component);
    }
}
