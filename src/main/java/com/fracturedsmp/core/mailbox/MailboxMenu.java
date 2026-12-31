package com.fracturedsmp.core.mailbox;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.ui.GuiItems;
import com.fracturedsmp.core.ui.GuiLayout;
import com.fracturedsmp.core.ui.PaginatedMenu;
import com.fracturedsmp.util.ItemBuilder;
import com.fracturedsmp.util.TimeUtil;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

public final class MailboxMenu extends PaginatedMenu<MailboxService.StoredItem> {
  public MailboxMenu(FracturedSMPPlugin plugin) {
    super(plugin, new GuiLayout(plugin, "mailbox"), plugin.messages().get("gui.mailbox.title"));
  }

  @Override
  protected CompletableFuture<PageData<MailboxService.StoredItem>> loadPage(
      Player player, int page) {
    int pageSize = CONTENT_SLOTS.length;
    return plugin
        .mailbox()
        .count(player.getUniqueId(), null)
        .thenCombine(
            plugin.mailbox().list(player.getUniqueId(), null, page, pageSize),
            (count, items) ->
                new PageData<>(
                    items.stream()
                        .sorted(
                            Comparator.comparingLong(MailboxService.StoredItem::createdAt)
                                .reversed())
                        .toList(),
                    Math.max(1, (int) Math.ceil(count / (double) pageSize))));
  }

  @Override
  protected ItemStack renderEntry(MailboxService.StoredItem entry) {
    ItemStack item = entry.item();
    if (item == null) {
      return GuiItems.item(plugin, Material.BARRIER, "mailbox.corrupt-item");
    }
    return new ItemBuilder(item)
        .lore(
            List.of(
                plugin.messages().get("gui.mailbox.entry-source", "source", entry.source()),
                plugin
                    .messages()
                    .get(
                        "gui.mailbox.entry-received",
                        "time",
                        TimeUtil.formatTimestamp(entry.createdAt())),
                plugin.messages().get("gui.mailbox.entry-click")))
        .build();
  }

  @Override
  protected void onEntryClick(Player player, MailboxService.StoredItem entry) {
    plugin
        .mailbox()
        .claimAndDeliver(player, entry.id())
        .thenAccept(
            result ->
                plugin
                    .scheduler()
                    .sync(
                        () -> {
                          if (!player.isOnline()) {
                            return;
                          }
                          MailboxService.ClaimResult outcome =
                              result == null ? MailboxService.ClaimResult.ERROR : result;
                          switch (outcome) {
                            case SUCCESS -> {
                              plugin.feedback().success(player, "mailbox.claimed");
                              if (isViewing(player)) {
                                refresh(player);
                              }
                            }
                            case NO_SPACE ->
                                plugin.feedback().error(player, "mailbox.inventory-full");
                            case MISSING -> {
                              plugin.feedback().error(player, "mailbox.missing");
                              if (isViewing(player)) {
                                refresh(player);
                              }
                            }
                            case ERROR -> plugin.feedback().error(player, "general.error");
                            default -> plugin.feedback().error(player, "general.error");
                          }
                        }));
  }
}
