package com.fracturedsmp.modules.kits;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.command.CommandContext;
import com.fracturedsmp.core.command.CommandSpec;
import com.fracturedsmp.core.module.AbstractModule;
import com.fracturedsmp.core.module.ModuleInfo;
import com.fracturedsmp.core.permission.PermissionNodes;
import com.fracturedsmp.util.TimeUtil;
import java.util.List;
import org.bukkit.entity.Player;

/** /kit and the kit browser. */
public final class KitsModule extends AbstractModule {
  private final KitCatalog catalog;
  private final KitService kits;

  public KitsModule(FracturedSMPPlugin plugin) {
    super(plugin, new ModuleInfo("kits", "Kits", "Cooldown and cost gated kits", true));
    this.catalog = new KitCatalog(plugin);
    this.kits = new KitService(plugin, plugin.storage(), catalog);
  }

  @Override
  protected void onEnable() {
    command(
        CommandSpec.builder("kit")
            .permission(PermissionNodes.KITS_USE)
            .usage("kit [name]")
            .fallbackToRoot()
            .root(this::root)
            .completer((sender, args) -> List.copyOf(catalog.kits().keySet()))
            .build());
  }

  @Override
  protected void onReload() {
    catalog.reload();
  }

  public KitService service() {
    return kits;
  }

  private void root(CommandContext context) {
    Player player = context.playerOrFail();
    if (context.argCount() == 0) {
      new KitsMenu(plugin, kits).open(player);
      return;
    }
    String id = context.arg(0).toLowerCase(java.util.Locale.ROOT);
    Kit kit = catalog.find(id);
    if (kit == null) {
      plugin.feedback().error(player, "kits.not-found", "kit", id);
      return;
    }
    kits.claim(player, id)
        .whenComplete(
            (result, error) ->
                plugin
                    .scheduler()
                    .sync(
                        () -> {
                          if (!player.isOnline()) {
                            return;
                          }
                          if (error != null || result == null) {
                            plugin.feedback().error(player, "general.error");
                            return;
                          }
                          switch (result.status()) {
                            case SUCCESS -> {
                              plugin.feedback().success(player, "kits.claimed", "kit", id);
                              kits.deliver(player, result);
                            }
                            case NO_PERMISSION ->
                                plugin.feedback().error(player, "kits.no-permission");
                            case ONE_TIME ->
                                plugin.feedback().error(player, "kits.one-time", "kit", id);
                            case COOLDOWN ->
                                plugin
                                    .feedback()
                                    .error(
                                        player,
                                        "kits.cooldown",
                                        "kit",
                                        id,
                                        "time",
                                        TimeUtil.formatDuration(result.remainingMillis()));
                            case INSUFFICIENT_FUNDS ->
                                plugin
                                    .feedback()
                                    .error(
                                        player,
                                        "general.not-enough-money",
                                        "amount",
                                        plugin.config().formatMoney(kit.costCents()),
                                        "balance",
                                        plugin
                                            .config()
                                            .formatMoney(
                                                plugin
                                                    .economy()
                                                    .cachedBalance(player.getUniqueId())));
                            case PLAYTIME ->
                                plugin
                                    .feedback()
                                    .error(
                                        player,
                                        "general.playtime-required",
                                        "minutes",
                                        plugin
                                            .config()
                                            .getInt("economy.anti-alt.min-playtime-minutes", 10));
                            default -> plugin.feedback().error(player, "general.error");
                          }
                        }));
  }
}
