package com.fracturedsmp.modules.kits;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.ui.PaginatedMenu;
import com.fracturedsmp.economy.EconomyMath;
import com.fracturedsmp.util.ItemBuilder;
import com.fracturedsmp.util.TimeUtil;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/** Kit browser; the status line reflects cooldown and one-time state. */
public final class KitsMenu extends PaginatedMenu<Kit> {
  private final KitService kits;
  private Map<String, KitService.Usage> usage = Map.of();
  private Player viewer;

  public KitsMenu(FracturedSMPPlugin plugin, KitService kits) {
    super(plugin, plugin.messages().get("kits.menu-title"));
    this.kits = kits;
  }

  @Override
  protected CompletableFuture<PageData<Kit>> loadPage(Player player, int page) {
    this.viewer = player;
    int pageSize = CONTENT_SLOTS.length;
    List<Kit> all = new ArrayList<>(kits.catalog().kits().values());
    return kits.usage(player.getUniqueId())
        .thenApply(
            loaded -> {
              usage = loaded;
              int from = Math.min(all.size(), (page - 1) * pageSize);
              int to = Math.min(all.size(), from + pageSize);
              return new PageData<>(
                  all.subList(from, to), EconomyMath.pageCount(all.size(), pageSize));
            });
  }

  @Override
  protected ItemStack renderEntry(Kit kit) {
    KitService.Usage used = usage.get(kit.id());
    Component status;
    if (viewer != null && !plugin.permissions().has(viewer, kit.permission())) {
      status = plugin.messages().get("kits.status-locked");
    } else if (kit.oneTime() && used != null && used.uses() > 0) {
      status = plugin.messages().get("kits.status-one-time");
    } else if (used != null && kit.cooldownMillis() > 0) {
      long remaining = used.lastUsed() + kit.cooldownMillis() - System.currentTimeMillis();
      if (remaining > 0) {
        status =
            plugin
                .messages()
                .get("kits.status-cooldown", "time", TimeUtil.formatDuration(remaining));
      } else {
        status = plugin.messages().get("kits.status-ready");
      }
    } else {
      status = plugin.messages().get("kits.status-ready");
    }
    List<Component> lore =
        plugin
            .messages()
            .getList(
                "kits.entry-lore",
                "cost",
                plugin.config().formatMoney(kit.costCents()),
                "cooldown",
                formatCooldown(kit.cooldownMillis()),
                "status",
                status);
    return new ItemBuilder(kit.icon())
        .name(com.fracturedsmp.util.Text.parse(kit.display()))
        .lore(lore)
        .hideAll()
        .build();
  }

  private String formatCooldown(long millis) {
    if (millis <= 0) {
      return "None";
    }
    return TimeUtil.formatDuration(millis);
  }

  @Override
  protected void onEntryClick(Player player, Kit entry) {
    kits.claim(player, entry.id())
        .whenComplete(
            (result, error) ->
                plugin
                    .scheduler()
                    .sync(
                        () -> {
                          if (error != null) {
                            plugin.messages().send(player, "general.error");
                            return;
                          }
                          switch (result.status()) {
                            case SUCCESS -> {
                              plugin.messages().send(player, "kits.claimed", "kit", entry.id());
                              plugin
                                  .feedback()
                                  .sound(
                                      player,
                                      com.fracturedsmp.core.config.SoundProfile.Event.SUCCESS);
                              kits.deliver(player, result);
                              refresh(player);
                            }
                            case NO_PERMISSION ->
                                plugin.messages().send(player, "kits.no-permission");
                            case ONE_TIME ->
                                plugin.messages().send(player, "kits.one-time", "kit", entry.id());
                            case COOLDOWN ->
                                plugin
                                    .messages()
                                    .send(
                                        player,
                                        "kits.cooldown",
                                        "kit",
                                        entry.id(),
                                        "time",
                                        TimeUtil.formatDuration(result.remainingMillis()));
                            case INSUFFICIENT_FUNDS ->
                                plugin
                                    .messages()
                                    .send(
                                        player,
                                        "general.not-enough-money",
                                        "amount",
                                        plugin.config().formatMoney(entry.costCents()),
                                        "balance",
                                        plugin
                                            .config()
                                            .formatMoney(
                                                plugin
                                                    .economy()
                                                    .cachedBalance(player.getUniqueId())));
                            default -> plugin.messages().send(player, "general.error");
                          }
                        }));
  }
}
