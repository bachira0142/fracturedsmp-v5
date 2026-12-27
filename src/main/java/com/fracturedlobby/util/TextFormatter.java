package com.fracturedlobby.util;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;
import java.util.Map;

/**
 * Formatting helpers for Adventure MiniMessage components and numeric leaderboard values.
 */
public final class TextFormatter {

    private static final MiniMessage MINI_MESSAGE = MiniMessage.miniMessage();
    private static final PlainTextComponentSerializer PLAIN_SERIALIZER = PlainTextComponentSerializer.plainText();

    private TextFormatter() {
    }

    public static Component mini(String input) {
        if (input == null || input.isEmpty()) {
            return Component.empty();
        }
        return MINI_MESSAGE.deserialize(input);
    }

    public static Component mini(String input, Map<String, String> placeholders) {
        return mini(applyPlaceholders(input, placeholders));
    }

    public static String applyPlaceholders(String input, Map<String, String> placeholders) {
        if (input == null || input.isEmpty() || placeholders == null || placeholders.isEmpty()) {
            return input == null ? "" : input;
        }
        String result = input;
        for (Map.Entry<String, String> entry : placeholders.entrySet()) {
            String key = entry.getKey();
            String val = entry.getValue() == null ? "" : entry.getValue();
            result = result.replace(key, val);
        }
        return result;
    }

    public static String plain(String miniMessageInput) {
        if (miniMessageInput == null || miniMessageInput.isEmpty()) {
            return "";
        }
        return PLAIN_SERIALIZER.serialize(MINI_MESSAGE.deserialize(miniMessageInput));
    }

    public static String formatValue(double rawValue, double divisor, int decimals, String prefix, String suffix) {
        double safeDivisor = divisor == 0.0 ? 1.0 : divisor;
        double scaled = rawValue / safeDivisor;

        DecimalFormatSymbols symbols = DecimalFormatSymbols.getInstance(Locale.US);
        StringBuilder pattern = new StringBuilder("#,##0");
        if (decimals > 0) {
            pattern.append('.');
            for (int i = 0; i < decimals; i++) {
                pattern.append('0');
            }
        }
        DecimalFormat df = new DecimalFormat(pattern.toString(), symbols);
        String formattedNumber = df.format(scaled);
        return (prefix == null ? "" : prefix) + formattedNumber + (suffix == null ? "" : suffix);
    }
}
