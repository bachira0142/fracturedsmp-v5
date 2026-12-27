package com.fracturedsmp.modules.kits;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.command.CommandContext;
import com.fracturedsmp.core.command.CommandSpec;
import com.fracturedsmp.core.module.AbstractModule;
import com.fracturedsmp.core.module.ModuleInfo;
import com.fracturedsmp.core.permission.PermissionNodes;
import com.fracturedsmp.util.TimeUtil;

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
            .completer(
                (sender, args) -> {
                  String prefix =
                      args.isEmpty() ? "" : args.getFirst().toLowerCase(java.util.Locale.ROOT);
                  return catalog.kits().values().stream()
                      .filter(kit -> plugin.permissions().has(sender, kit.permission()))
                      .map(Kit::id)
                      .filter(id -> id.startsWith(prefix))
                      .toList();
                })
            .build());
  }

  @Override
  protected void onReload() {
    catalog.reload();
  }

  private void root(CommandContext context) {
    if (context.argCount() == 0) {
      new KitsMenu(plugin, kits).open(context.player());
      return;
    }
    String id = context.arg(0).toLowerCase(java.util.Locale.ROOT);
    Kit kit = catalog.find(id);
    if (kit == null) {
      context.send("kits.not-found", "kit", id);
      return;
    }
    kits.claim(context.player(), id)
        .whenComplete(
            (result, error) ->
                plugin
                    .scheduler()
                    .sync(
                        () -> {
                          if (error != null) {
                            plugin.messages().send(context.player(), "general.error");
                            return;
                          }
                          switch (result.status()) {
                            case SUCCESS -> {
                              context.send("kits.claimed", "kit", id);
                              plugin
                                  .feedback()
                                  .sound(
                                      context.player(),
                                      com.fracturedsmp.core.config.SoundProfile.Event.SUCCESS);
                              kits.deliver(context.player(), result);
                            }
                            case NO_PERMISSION -> context.send("kits.no-permission");
                            case ONE_TIME -> context.send("kits.one-time", "kit", id);
                            case COOLDOWN ->
                                context.send(
                                    "kits.cooldown",
                                    "kit",
                                    id,
                                    "time",
                                    TimeUtil.formatDuration(result.remainingMillis()));
                            case INSUFFICIENT_FUNDS ->
                                context.send(
                                    "general.not-enough-money",
                                    "amount",
                                    plugin.config().formatMoney(kit.costCents()),
                                    "balance",
                                    plugin
                                        .config()
                                        .formatMoney(
                                            plugin
                                                .economy()
                                                .cachedBalance(context.player().getUniqueId())));
                            default -> context.send("general.error");
                          }
                        }));
  }
}
