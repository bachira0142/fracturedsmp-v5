package com.fracturedsmp.core.ui;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Material;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;

import java.util.Arrays;
import java.util.List;

public final class GuiTheme {
    private static final MiniMessage MM = MiniMessage.miniMessage();

    public static final String PRIMARY = "<gradient:#3fe0d0:#7c5cff>";
    public static final String UNSTABLE = "<gradient:#ef4444:#a855f7>";
    public static final String ACCENT = "<#38bdf8>";
    public static final String GOLD = "<#fbbf24>";
    public static final String SUCCESS = "<#4ade80>";
    public static final String DANGER = "<#f87171>";
    public static final String MUTED = "<#94a3b8>";
    public static final String DARK = "<#475569>";

    private GuiTheme() {}

    public static Component mm(String miniMessage) {
        return MM.deserialize(miniMessage).decoration(TextDecoration.ITALIC, false);
    }

    public static ItemStack filler(Material glassPane) {
        ItemStack item = new ItemStack(glassPane);
        item.editMeta(meta -> {
            meta.displayName(Component.empty());
            meta.setHideTooltip(true);
        });
        return item;
    }

    public static ItemStack borderDark() {
        return filler(Material.BLACK_STAINED_GLASS_PANE);
    }

    public static ItemStack borderAccent(boolean pulseFrame) {
        return filler(pulseFrame ? Material.CYAN_STAINED_GLASS_PANE : Material.PURPLE_STAINED_GLASS_PANE);
    }

    public static ItemStack button(Material material, String name, boolean glow, String... loreLines) {
        return button(material, name, glow, Arrays.asList(loreLines));
    }

    public static ItemStack button(Material material, String name, boolean glow, List<String> loreLines) {
        ItemStack item = new ItemStack(material);
        item.editMeta(meta -> {
            meta.displayName(mm(name));
            if (loreLines != null && !loreLines.isEmpty()) {
                meta.lore(loreLines.stream().map(GuiTheme::mm).toList());
            }
            if (glow) {
                meta.setEnchantmentGlintOverride(true);
            }
            meta.addItemFlags(ItemFlag.values());
        });
        return item;
    }

    public static ItemStack backButton(boolean hasPrevious) {
        return button(
                hasPrevious ? Material.SPECTRAL_ARROW : Material.BARRIER,
                hasPrevious ? GOLD + "◂ Back" : DANGER + "✕ Close",
                false,
                MUTED + (hasPrevious ? "Return to the previous menu." : "Close this window.")
        );
    }

    public static ItemStack pageButton(String label, boolean enabled) {
        return button(
                enabled ? Material.ARROW : Material.GRAY_DYE,
                enabled ? ACCENT + label : DARK + label,
                enabled,
                enabled ? MUTED + "Click to switch pages." : DARK + "No more pages."
        );
    }
}
