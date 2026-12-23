package com.fracturedsmp.modules.mailbox;

import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.core.ui.MenuManager;
import com.fracturedsmp.core.ui.PaginatedReactiveMenu;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;

public final class MailboxMenu extends PaginatedReactiveMenu<MailboxService.MailItem> {
    private final MailboxService mailbox;

    public MailboxMenu(MenuManager manager, MailboxService mailbox) {
        super(manager, GuiTheme.mm(GuiTheme.ACCENT + "<bold>Mailbox & Deliveries</bold>"));
        this.mailbox = mailbox;
    }

    @Override
    protected List<MailboxService.MailItem> getEntries(Player viewer) {
        return mailbox.getItems(viewer.getUniqueId());
    }

    @Override
    protected ItemStack renderEntry(Player viewer, MailboxService.MailItem entry) {
        ItemStack icon = entry.item().clone();
        icon.editMeta(meta -> {
            List<Component> lore = meta.hasLore() && meta.lore() != null ? new ArrayList<>(meta.lore()) : new ArrayList<>();
            lore.add(GuiTheme.mm(GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━"));
            lore.add(GuiTheme.mm(GuiTheme.MUTED + "Source: <white>" + entry.reason()));
            lore.add(GuiTheme.mm(GuiTheme.SUCCESS + "▸ Click to claim into inventory"));
            meta.lore(lore);
        });
        return icon;
    }

    @Override
    protected void onEntryClick(Player viewer, MailboxService.MailItem entry, InventoryClickEvent event) {
        if (mailbox.claim(viewer, entry.id())) {
            playSuccess(viewer);
            viewer.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "Claimed item from your mailbox."));
        } else {
            playError(viewer);
            viewer.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Make sure you have at least 1 free inventory slot!"));
        }
        refresh(viewer);
    }
}
