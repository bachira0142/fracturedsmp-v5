package com.fracturedsmp.modules.homes;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.config.SoundProfile;
import com.fracturedsmp.core.permission.PermissionNodes;
import com.fracturedsmp.core.ui.GuiLayout;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.core.ui.PaginatedMenu;
import com.fracturedsmp.util.ItemBuilder;
import com.fracturedsmp.util.TeleportWarmup;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.ItemStack;

public final class HomesMenu extends PaginatedMenu<HomeService.Home> {
  private final HomeService homes;
  private final HomesModule module;
  private final GuiLayout layout;
  private final int createSlot;

  public HomesMenu(FracturedSMPPlugin plugin, HomeService homes, HomesModule module) {
    super(plugin, new GuiLayout(plugin, "homes").title(plugin.messages().raw("homes.menu-title")));
    this.homes = homes;
    this.module = module;
    this.layout = new GuiLayout(plugin, "homes");
    this.createSlot = layout.slot("create", 46);
  }

  @Override
  protected CompletableFuture<PageData<HomeService.Home>> loadPage(Player player, int page) {
    int pageSize = CONTENT_SLOTS.length;
    return homes
        .list(player.getUniqueId())
        .thenApply(
            entries -> {
              int from = Math.min(entries.size(), (page - 1) * pageSize);
              int to = Math.min(entries.size(), from + pageSize);
              List<HomeService.Home> slice = entries.subList(from, to);
              int pages = com.fracturedsmp.economy.EconomyMath.pageCount(entries.size(), pageSize);
              return new PageData<>(slice, pages);
            });
  }

  @Override
  protected ItemStack renderEntry(HomeService.Home home) {
    return new ItemBuilder(Material.RED_BED)
        .name(plugin.messages().get("homes.entry-name", "name", home.name()))
        .lore(
            plugin
                .messages()
                .getList(
                    "homes.entry-lore",
                    "world",
                    home.world(),
                    "x",
                    Math.round(home.x()),
                    "y",
                    Math.round(home.y()),
                    "z",
                    Math.round(home.z())))
        .hideAll()
        .build();
  }

  @Override
  protected void onEntryClick(Player player, HomeService.Home home) {
    plugin.feedback().sound(player, com.fracturedsmp.core.config.SoundProfile.Event.CLICK);
    teleport(player, home);
  }

  @Override
  protected void onEntryClick(Player player, HomeService.Home home, ClickType clickType) {
    if (clickType == ClickType.SHIFT_RIGHT) {
      confirmDelete(player, home);
      return;
    }
    teleport(player, home);
  }

  @Override
  protected void decoratePage(Player player) {
    if (plugin.permissions().has(player, PermissionNodes.HOMES_SET)) {
      set(
          createSlot,
          new ItemBuilder(layout.buttonMaterial("create", Material.LIME_WOOL))
              .name(plugin.messages().get("homes.create-name"))
              .lore(plugin.messages().getList("homes.create-lore"))
              .hideAll()
              .build());
    } else {
      set(createSlot, GuiTheme.border().clone());
    }
  }

  @Override
  protected void onCustomClick(Player player, int slot, ClickType clickType) {
    if (slot != createSlot) {
      return;
    }
    if (!plugin.permissions().has(player, PermissionNodes.HOMES_SET)) {
      return;
    }
    plugin.feedback().sound(player, SoundProfile.Event.CLICK);
    plugin
        .chatInput()
        .prompt(
            player,
            "homes.create-prompt",
            plugin.config().getInt("security.sanitize.max-identifier-length", 24),
            query -> createHome(player, query));
  }

  private void createHome(Player player, String raw) {
    int maxLength = plugin.config().getInt("security.sanitize.max-identifier-length", 24);
    if (!com.fracturedsmp.util.Text.isValidIdentifier(raw, maxLength)) {
      plugin.messages().send(player, "homes.invalid-name", "max", maxLength);
      plugin.feedback().sound(player, SoundProfile.Event.ERROR);
      return;
    }
    String name = raw.toLowerCase(java.util.Locale.ROOT);
    int limit = homes.limitFor(player);
    homes
        .save(player.getUniqueId(), name, player.getLocation(), limit)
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
                          if (result == HomeService.SaveResult.LIMIT_REACHED) {
                            plugin.messages().send(player, "homes.limit", "limit", limit);
                            return;
                          }
                          module.rememberHome(player.getUniqueId(), name);
                          plugin.messages().send(player, "homes.set", "name", name);
                          plugin.feedback().sound(player, SoundProfile.Event.SUCCESS);
                          refresh(player);
                        }));
  }

  private void teleport(Player player, HomeService.Home home) {
    Location location = homes.location(home);
    if (location == null) {
      plugin.messages().send(player, "teleport.invalid-world");
      return;
    }
    plugin.messages().send(player, "homes.teleporting", "name", home.name());
    plugin.teleport().start(player, location, TeleportWarmup.getDelay(plugin), null, null);
  }

  private void confirmDelete(Player player, HomeService.Home home) {
    ItemStack display =
        new ItemBuilder(Material.RED_BED)
            .name(plugin.messages().get("homes.entry-name", "name", home.name()))
            .hideAll()
            .build();
    plugin
        .confirmations()
        .confirm(
            player,
            display,
            () ->
                homes
                    .delete(player.getUniqueId(), home.name())
                    .whenComplete(
                        (deleted, error) ->
                            plugin
                                .scheduler()
                                .sync(
                                    () -> {
                                      if (error != null) {
                                        plugin.messages().send(player, "general.error");
                                        return;
                                      }
                                      if (Boolean.TRUE.equals(deleted)) {
                                        module.forgetHome(player.getUniqueId(), home.name());
                                        plugin
                                            .messages()
                                            .send(player, "homes.deleted", "name", home.name());
                                        plugin
                                            .feedback()
                                            .sound(
                                                player,
                                                com.fracturedsmp.core.config.SoundProfile.Event
                                                    .SUCCESS);
                                      }
                                      refresh(player);
                                    })));
  }
}
