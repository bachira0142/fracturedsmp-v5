package com.fracturedsmp.modules.cosmetics;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.core.ui.MenuManager;
import com.fracturedsmp.core.ui.PaginatedReactiveMenu;
import com.fracturedsmp.economy.MoneyUtil;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;

public final class CosmeticsMenu extends PaginatedReactiveMenu<Object> {
    public enum Mode { TAGS, CHAT_COLORS }

    private final FracturedSMPPlugin plugin;
    private Mode mode;

    public CosmeticsMenu(MenuManager manager, FracturedSMPPlugin plugin, Mode initialMode) {
        super(manager, GuiTheme.mm(GuiTheme.PRIMARY + "<bold>Tags & Chat Colors</bold>"));
        this.plugin = plugin;
        this.mode = initialMode;
    }

    @Override
    protected List<Object> getEntries(Player viewer) {
        List<Object> list = new ArrayList<>();
        if (mode == Mode.TAGS) list.addAll(plugin.getCosmetics().getSpecialTags());
        else list.addAll(plugin.getCosmetics().getChatColors());
        return list;
    }

    @Override
    protected ItemStack renderEntry(Player viewer, Object raw) {
        CosmeticsService cs = plugin.getCosmetics();
        CosmeticsService.PlayerCosmetics pc = cs.get(viewer.getUniqueId());
        String sym = plugin.getEconomy().symbol();

        if (raw instanceof CosmeticsService.SpecialTag tag) {
            boolean unlocked = cs.hasUnlocked(viewer, tag);
            boolean active = tag.id().equalsIgnoreCase(pc.activeTagId());
            return GuiTheme.button(
                    tag.icon(),
                    tag.display(),
                    active,
                    GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━",
                    GuiTheme.MUTED + tag.description(),
                    GuiTheme.MUTED + "Status: " + (active ? GuiTheme.SUCCESS + "● EQUIPPED"
                            : (unlocked ? GuiTheme.ACCENT + "✔ Unlocked"
                            : (tag.priceCents() > 0 ? GuiTheme.GOLD + "Price: " + MoneyUtil.format(sym, tag.priceCents())
                            : GuiTheme.DANGER + "🔒 Special Permission"))),
                    GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━",
                    active ? GuiTheme.MUTED + "Currently active" : (unlocked ? GuiTheme.SUCCESS + "▸ Click to equip" : GuiTheme.GOLD + "▸ Click to unlock & equip")
            );
        }
        if (raw instanceof CosmeticsService.ChatColorDef cc) {
            boolean allowed = cs.canUseChatColor(viewer, cc);
            boolean active = cc.id().equalsIgnoreCase(pc.chatColorId());
            return GuiTheme.button(
                    cc.icon(),
                    cc.name(),
                    active,
                    GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━",
                    GuiTheme.MUTED + "Preview: " + (cc.miniMessageTag().isBlank() ? "<white>" : cc.miniMessageTag()) + "Hello FracturedSMP!",
                    GuiTheme.MUTED + "Status: " + (active ? GuiTheme.SUCCESS + "● EQUIPPED" : (allowed ? GuiTheme.ACCENT + "✔ Available" : GuiTheme.DANGER + "🔒 Apex+ Rank")),
                    GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━",
                    allowed ? GuiTheme.SUCCESS + "▸ Click to equip chat color" : GuiTheme.DANGER + "Unlock with Apex+ rank"
            );
        }
        return GuiTheme.borderDark();
    }

    @Override
    protected void onEntryClick(Player viewer, Object raw, InventoryClickEvent event) {
        CosmeticsService cs = plugin.getCosmetics();
        if (raw instanceof CosmeticsService.SpecialTag tag) {
            String err = cs.equipOrBuySpecialTag(viewer, tag.id());
            if (err == null) {
                plugin.getRoles().applyPlayer(viewer);
                playPurchase(viewer);
                viewer.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "Equipped tag " + tag.display() + GuiTheme.SUCCESS + "!"));
            } else {
                playError(viewer);
                viewer.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
            }
            refresh(viewer);
            return;
        }
        if (raw instanceof CosmeticsService.ChatColorDef cc) {
            String err = cs.setChatColor(viewer, cc.id());
            if (err == null) {
                playSuccess(viewer);
                viewer.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "Chat color updated to " + cc.name() + GuiTheme.SUCCESS + "!"));
            } else {
                playError(viewer);
                viewer.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
            }
            refresh(viewer);
        }
    }

    @Override
    protected void renderChrome(Player viewer, int currentPage, int totalPages) {
        setSlot(2, GuiTheme.button(Material.NAME_TAG, GuiTheme.GOLD + "<bold>Special Tags</bold>", mode == Mode.TAGS,
                GuiTheme.MUTED + "Browse prestige & buyable tags."), e -> {
            mode = Mode.TAGS; page = 0; playClick(viewer); refresh(viewer);
        });
        setSlot(3, GuiTheme.button(Material.CYAN_DYE, GuiTheme.ACCENT + "<bold>Chat Colors & Gradients</bold>", mode == Mode.CHAT_COLORS,
                GuiTheme.MUTED + "Customize your chat message color."), e -> {
            mode = Mode.CHAT_COLORS; page = 0; playClick(viewer); refresh(viewer);
        });
        setSlot(5, GuiTheme.button(Material.ANVIL, GuiTheme.PRIMARY + "<bold>Set Custom Tag</bold>", false,
                GuiTheme.MUTED + "Create your own MiniMessage/Hex tag!",
                GuiTheme.MUTED + "Free for Apex+ or " + GuiTheme.GOLD + MoneyUtil.format(plugin.getEconomy().symbol(), plugin.getCosmetics().getCustomTagCost())), e -> {
            playClick(viewer);
            manager.preserveStackForInput(viewer, "Type your custom tag (e.g. <#38bdf8>VoidKing):", input -> {
                String err = plugin.getCosmetics().setCustomTag(viewer, input, false);
                if (err == null) {
                    plugin.getRoles().applyPlayer(viewer);
                    viewer.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "Custom tag equipped!"));
                } else {
                    viewer.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
                }
                manager.reopenCurrent(viewer);
            });
        });
        setSlot(6, GuiTheme.button(Material.BARRIER, GuiTheme.DANGER + "Clear Active Tag", false,
                GuiTheme.MUTED + "Remove your equipped special/custom tag."), e -> {
            plugin.getCosmetics().clearActiveTag(viewer.getUniqueId());
            plugin.getRoles().applyPlayer(viewer);
            playClick(viewer);
            viewer.sendMessage(GuiTheme.mm(GuiTheme.GOLD + "Cleared your active tag."));
            refresh(viewer);
        });
    }
}
