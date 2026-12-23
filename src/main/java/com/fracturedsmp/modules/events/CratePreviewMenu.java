package com.fracturedsmp.modules.events;

import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.core.ui.MenuManager;
import com.fracturedsmp.core.ui.ReactiveMenu;
import org.bukkit.Material;
import org.bukkit.entity.Player;

public final class CratePreviewMenu extends ReactiveMenu {
    public CratePreviewMenu(MenuManager manager) {
        super(manager, 3, GuiTheme.mm(GuiTheme.UNSTABLE + "<bold>🗝 Fracture Relic Crate Loot</bold>"));
    }

    @Override
    public void render(Player viewer) {
        fillBorder(GuiTheme.borderDark());
        fillAnimatedCornerAccents();

        setSlot(11, GuiTheme.button(Material.TOTEM_OF_UNDYING, GuiTheme.GOLD + "<bold>2x Totem of Undying</bold>", true,
                GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━",
                GuiTheme.MUTED + "Drop Chance: " + GuiTheme.SUCCESS + "<bold>20.0%</bold>",
                GuiTheme.MUTED + "High-stakes PvP survival loot."));

        setSlot(12, GuiTheme.button(Material.NETHERITE_INGOT, "<#c084fc><bold>2x Netherite Ingot</bold>", true,
                GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━",
                GuiTheme.MUTED + "Drop Chance: " + GuiTheme.SUCCESS + "<bold>20.0%</bold>",
                GuiTheme.MUTED + "Upgrade your armor & weapons."));

        setSlot(13, GuiTheme.button(Material.END_CRYSTAL, GuiTheme.DANGER + "<bold>16x End Crystals</bold>", true,
                GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━",
                GuiTheme.MUTED + "Drop Chance: " + GuiTheme.SUCCESS + "<bold>20.0%</bold>",
                GuiTheme.MUTED + "Explosive Crystal PvP pack."));

        setSlot(14, GuiTheme.button(Material.ENCHANTED_GOLDEN_APPLE, GuiTheme.GOLD + "<bold>2x Enchanted Golden Apples</bold>", true,
                GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━",
                GuiTheme.MUTED + "Drop Chance: " + GuiTheme.SUCCESS + "<bold>20.0%</bold>",
                GuiTheme.MUTED + "Ultra-rare Dimension War consumables."));

        setSlot(15, GuiTheme.button(Material.SUNFLOWER, GuiTheme.SUCCESS + "<bold>$75,000 Cash Jackpot</bold>", true,
                GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━",
                GuiTheme.MUTED + "Drop Chance: " + GuiTheme.SUCCESS + "<bold>20.0%</bold>",
                GuiTheme.MUTED + "Direct deposit into your balance."));

        setSlot(22, GuiTheme.button(Material.TRIPWIRE_HOOK, GuiTheme.ACCENT + "<bold>How to Earn Crate Keys</bold>", false,
                GuiTheme.MUTED + "• VoteParty (/vote — every 50 server votes)",
                GuiTheme.MUTED + "• Refer a friend (/refer <name>)",
                GuiTheme.MUTED + "• Wandering Fracture Dealer (/dealer)",
                GuiTheme.GOLD + "Right-click a key to unbox | Sneak+Right-click to preview!"));

        setSlot(18, GuiTheme.backButton(manager.hasPrevious(viewer)), e -> {
            playClick(viewer);
            manager.back(viewer);
        });
    }
}
