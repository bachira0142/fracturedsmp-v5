package com.fracturedsmp.modules.clans;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.ui.GuiLayout;
import com.fracturedsmp.core.ui.PaginatedMenu;
import com.fracturedsmp.util.ItemBuilder;
import com.fracturedsmp.util.TimeUtil;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/** /clanwars menu: lists active clan wars and pending declarations between clan leaders. */
public final class ClanWarsMenu extends PaginatedMenu<WarEntry> {
  private final ClanModule clans;

  public ClanWarsMenu(FracturedSMPPlugin plugin, ClanModule clans) {
    super(plugin, new GuiLayout(plugin, "clanwars"), plugin.messages().get("clan.wars-menu.title"));
    this.clans = clans;
  }

  @Override
  protected CompletableFuture<PageData<WarEntry>> loadPage(Player player, int page) {
    List<WarEntry> entries = clans.warEntries();
    int pageSize = CONTENT_SLOTS.length;
    int from = Math.min(entries.size(), (page - 1) * pageSize);
    int to = Math.min(entries.size(), from + pageSize);
    int pages = com.fracturedsmp.economy.EconomyMath.pageCount(entries.size(), pageSize);
    return CompletableFuture.completedFuture(new PageData<>(entries.subList(from, to), pages));
  }

  @Override
  protected ItemStack renderEntry(WarEntry entry) {
    String time =
        TimeUtil.formatDuration(Math.max(0L, entry.endsAt() - System.currentTimeMillis()));
    if (entry.pending()) {
      return new ItemBuilder(Material.WRITABLE_BOOK)
          .name(
              plugin
                  .messages()
                  .get(
                      "clan.wars-menu.pending-name",
                      "clanA",
                      entry.clanA(),
                      "clanB",
                      entry.clanB()))
          .lore(
              plugin
                  .messages()
                  .getList(
                      "clan.wars-menu.pending-lore",
                      "clanA",
                      entry.clanA(),
                      "clanB",
                      entry.clanB(),
                      "leaderA",
                      entry.leaderA(),
                      "leaderB",
                      entry.leaderB(),
                      "time",
                      time))
          .hideAll()
          .build();
    }
    return new ItemBuilder(Material.NETHERITE_SWORD)
        .name(
            plugin
                .messages()
                .get("clan.wars-menu.active-name", "clanA", entry.clanA(), "clanB", entry.clanB()))
        .lore(
            plugin
                .messages()
                .getList(
                    "clan.wars-menu.active-lore",
                    "clanA",
                    entry.clanA(),
                    "clanB",
                    entry.clanB(),
                    "leaderA",
                    entry.leaderA(),
                    "leaderB",
                    entry.leaderB(),
                    "scoreA",
                    entry.scoreA(),
                    "scoreB",
                    entry.scoreB(),
                    "time",
                    time))
        .hideAll()
        .build();
  }

  @Override
  protected void onEntryClick(Player player, WarEntry entry) {
    if (!entry.pending()) {
      return;
    }
    var own = clans.getPlayerClan(player.getUniqueId()).orElse(null);
    if (own == null) {
      plugin.messages().send(player, "clan.not-member");
      return;
    }
    String ownKey = own.name.toLowerCase(java.util.Locale.ROOT);
    if (ownKey.equals(entry.attackerKey())) {
      plugin.messages().send(player, "clan.wars-menu.pending-waiting", "leader", entry.leaderB());
      return;
    }
    if (!ownKey.equals(entry.defenderKey()) || !own.isLeader(player.getUniqueId())) {
      plugin.messages().send(player, "clan.wars-menu.pending-hint", "clan", entry.clanB());
      return;
    }
    if (clans.acceptWarRequest(player, entry.attackerKey())) {
      refresh(player);
    }
  }

  @Override
  protected void onEntryClick(
      Player player, WarEntry entry, org.bukkit.event.inventory.ClickType clickType) {
    onEntryClick(player, entry);
  }
}
