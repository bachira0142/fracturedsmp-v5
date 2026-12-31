package com.fracturedsmp.modules.homes;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.command.CommandContext;
import com.fracturedsmp.core.command.CommandSpec;
import com.fracturedsmp.core.event.QuestProgressEvent;
import com.fracturedsmp.core.module.AbstractModule;
import com.fracturedsmp.core.module.ModuleInfo;
import com.fracturedsmp.core.permission.PermissionNodes;
import com.fracturedsmp.util.TeleportWarmup;
import com.fracturedsmp.util.Text;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/** /sethome, /home, /delhome and the homes menu. */
public final class HomesModule extends AbstractModule implements Listener {
  private final HomeService homes;
  private final Map<UUID, Set<String>> homeNames = new ConcurrentHashMap<>();

  public HomesModule(FracturedSMPPlugin plugin) {
    super(
        plugin, new ModuleInfo("homes", "Homes", "Per-player homes with limits and warmup", true));
    this.homes = new HomeService(plugin, plugin.storage());
  }

  @Override
  protected void onEnable() {
    listen(this);
    for (Player player : Bukkit.getOnlinePlayers()) {
      loadHomeNames(player.getUniqueId());
    }
    command(
        CommandSpec.builder("sethome")
            .permission(PermissionNodes.HOMES_SET)
            .usage("sethome [name]")
            .fallbackToRoot()
            .root(this::setHome)
            .completer(this::completeHomes)
            .build());
    command(
        CommandSpec.builder("home")
            .permission(PermissionNodes.HOMES_USE)
            .usage("home [name]")
            .fallbackToRoot()
            .root(this::goHome)
            .completer(this::completeHomes)
            .build());
    command(
        CommandSpec.builder("delhome")
            .permission(PermissionNodes.HOMES_USE)
            .usage("delhome [name]")
            .fallbackToRoot()
            .root(this::deleteHome)
            .completer(this::completeHomes)
            .build());
    command(
        CommandSpec.builder("homes")
            .permission(PermissionNodes.HOMES_USE)
            .usage("homes")
            .root(context -> new HomesMenu(plugin, homes, this).open(context.player()))
            .build());
  }

  @Override
  protected void onDisable() {
    homeNames.clear();
  }

  @EventHandler
  public void onJoin(PlayerJoinEvent event) {
    loadHomeNames(event.getPlayer().getUniqueId());
  }

  @EventHandler
  public void onQuit(PlayerQuitEvent event) {
    homeNames.remove(event.getPlayer().getUniqueId());
  }

  private void loadHomeNames(UUID uuid) {
    homes
        .list(uuid)
        .whenComplete(
            (list, error) ->
                plugin
                    .scheduler()
                    .sync(
                        () -> {
                          if (error != null) {
                            plugin
                                .getLogger()
                                .warning("Could not load home names for tab completion: " + error);
                            return;
                          }
                          if (Bukkit.getPlayer(uuid) == null) {
                            return;
                          }
                          Set<String> names = ConcurrentHashMap.newKeySet();
                          for (HomeService.Home home : list) {
                            names.add(home.name());
                          }
                          homeNames.put(uuid, names);
                        }));
  }

  public void rememberHome(UUID uuid, String name) {
    homeNames.computeIfAbsent(uuid, ignored -> ConcurrentHashMap.newKeySet()).add(name);
  }

  public void forgetHome(UUID uuid, String name) {
    Set<String> names = homeNames.get(uuid);
    if (names != null) {
      names.remove(name);
    }
  }

  private List<String> completeHomes(org.bukkit.command.CommandSender sender, List<String> args) {
    if (!(sender instanceof Player player) || args.size() > 1) {
      return List.of();
    }
    Set<String> names = homeNames.get(player.getUniqueId());
    if (names == null) {
      loadHomeNames(player.getUniqueId());
      return List.of();
    }
    return new ArrayList<>(names);
  }

  private String name(CommandContext context) {
    String raw = context.argCount() == 0 ? "home" : context.arg(0);
    if (!Text.isValidIdentifier(
        raw, plugin.config().getInt("security.sanitize.max-identifier-length", 24))) {
      context.fail(
          "homes.invalid-name",
          "max",
          plugin.config().getInt("security.sanitize.max-identifier-length", 24));
    }
    return raw.toLowerCase(java.util.Locale.ROOT);
  }

  private void setHome(CommandContext context) {
    String name = name(context);
    int limit = homes.limitFor(context.player());
    homes
        .save(context.player().getUniqueId(), name, context.player().getLocation(), limit)
        .whenComplete(
            (result, error) ->
                plugin
                    .scheduler()
                    .sync(
                        () -> {
                          if (error != null) {
                            context.send("general.error");
                            return;
                          }
                          if (result == HomeService.SaveResult.LIMIT_REACHED) {
                            context.send("homes.limit", "limit", limit);
                            return;
                          }
                          rememberHome(context.player().getUniqueId(), name);
                          context.send("homes.set", "name", name);
                          plugin
                              .feedback()
                              .sound(
                                  context.player(),
                                  com.fracturedsmp.core.config.SoundProfile.Event.SUCCESS);
                          plugin
                              .eventBus()
                              .publish(
                                  new QuestProgressEvent(context.player().getUniqueId(), "home"));
                        }));
  }

  private void goHome(CommandContext context) {
    if (context.argCount() == 0) {
      new HomesMenu(plugin, homes, this).open(context.player());
      return;
    }
    String name = name(context);
    homes
        .find(context.player().getUniqueId(), name)
        .whenComplete(
            (found, error) ->
                plugin
                    .scheduler()
                    .sync(
                        () -> {
                          if (error != null) {
                            context.send("general.error");
                            return;
                          }
                          if (found.isEmpty()) {
                            context.send("homes.not-found", "name", name);
                            return;
                          }
                          var location = homes.location(found.get());
                          if (location == null) {
                            context.send("teleport.invalid-world");
                            return;
                          }
                          context.send("homes.teleporting", "name", name);
                          plugin
                              .teleport()
                              .start(
                                  context.player(),
                                  location,
                                  TeleportWarmup.getDelay(plugin),
                                  null,
                                  null);
                        }));
  }

  private void deleteHome(CommandContext context) {
    String name = name(context);
    homes
        .find(context.player().getUniqueId(), name)
        .whenComplete(
            (found, error) ->
                plugin
                    .scheduler()
                    .sync(
                        () -> {
                          if (error != null) {
                            context.send("general.error");
                            return;
                          }
                          if (found.isEmpty()) {
                            context.send("homes.not-found", "name", name);
                            return;
                          }
                          confirmDelete(context, name, found.get());
                        }));
  }

  private void confirmDelete(CommandContext context, String name, HomeService.Home home) {
    var display =
        new com.fracturedsmp.util.ItemBuilder(org.bukkit.Material.RED_BED)
            .name(plugin.messages().get("homes.entry-name", "name", name))
            .hideAll()
            .build();
    plugin
        .confirmations()
        .confirm(
            context.player(),
            display,
            () ->
                homes
                    .delete(context.player().getUniqueId(), name)
                    .whenComplete(
                        (deleted, error) ->
                            plugin
                                .scheduler()
                                .sync(
                                    () -> {
                                      if (error != null) {
                                        context.send("general.error");
                                        return;
                                      }
                                      if (Boolean.TRUE.equals(deleted)) {
                                        forgetHome(context.player().getUniqueId(), name);
                                        context.send("homes.deleted", "name", name);
                                      } else {
                                        context.send("homes.not-found", "name", name);
                                      }
                                    })));
  }

  public HomeService service() {
    return homes;
  }
}
