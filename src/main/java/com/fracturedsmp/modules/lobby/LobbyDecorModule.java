package com.fracturedsmp.modules.lobby;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.command.CommandContext;
import com.fracturedsmp.core.command.CommandSpec;
import com.fracturedsmp.core.module.AbstractModule;
import com.fracturedsmp.core.module.ModuleInfo;
import com.fracturedsmp.core.permission.PermissionNodes;
import com.fracturedsmp.util.Text;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.persistence.PersistentDataType;

/** Spawns small, preset lobby decorations (NPCs and holograms) with one command. */
public final class LobbyDecorModule extends AbstractModule implements Listener {
  private final NamespacedKey decorKey;
  private final NamespacedKey commandKey;
  private final NamespacedKey presetKey;
  private final Map<String, Preset> presets = new java.util.LinkedHashMap<>();

  public LobbyDecorModule(FracturedSMPPlugin plugin) {
    super(
        plugin,
        new ModuleInfo("lobbydecor", "Lobby Decor", "Lobby NPC and hologram presets", true));
    this.decorKey = new NamespacedKey(plugin, "lobby_decor");
    this.commandKey = new NamespacedKey(plugin, "lobby_decor_command");
    this.presetKey = new NamespacedKey(plugin, "lobby_decor_preset");
    presets.put(
        "hub",
        new Preset(
            "hub",
            List.of(
                new DecorEntry(DecorType.HOLOGRAM, 0, 2.2, 0, "Welcome to FracturedSMP", null),
                new DecorEntry(DecorType.NPC, 0, 0, 0, "Menu", "menu"))));
    presets.put(
        "shop",
        new Preset(
            "shop",
            List.of(
                new DecorEntry(DecorType.HOLOGRAM, 0, 2.2, 0, "Shop", null),
                new DecorEntry(DecorType.NPC, 0, 0, 0, "Shop", "menu"))));
  }

  @Override
  protected void onEnable() {
    listen(this);
    command(
        CommandSpec.builder("lobbydecor")
            .permission(PermissionNodes.LOBBY_ADMIN)
            .consoleAllowed()
            .usage("lobbydecor <list|spawn <preset>|clear>")
            .fallbackToRoot()
            .root(this::handle)
            .completer(
                (sender, args) -> {
                  if (args.size() == 1) {
                    return List.of("list", "spawn", "clear");
                  }
                  if (args.size() == 2 && args.get(0).equalsIgnoreCase("spawn")) {
                    return new ArrayList<>(presets.keySet());
                  }
                  return List.of();
                })
            .build());
  }

  private void handle(CommandContext context) {
    if (context.argCount() == 0 || context.arg(0).equalsIgnoreCase("list")) {
      context.sender().sendMessage("Lobby decor presets: " + String.join(", ", presets.keySet()));
      return;
    }
    String sub = context.arg(0).toLowerCase(Locale.ROOT);
    if (sub.equals("spawn")) {
      if (context.argCount() < 2) {
        context.sender().sendMessage("Usage: /lobbydecor spawn <preset>");
        return;
      }
      String name = context.arg(1).toLowerCase(Locale.ROOT);
      Preset preset = presets.get(name);
      if (preset == null) {
        context.sender().sendMessage("Unknown preset: " + name);
        return;
      }
      Player player = context.player();
      Location base;
      if (player != null) {
        base = player.getLocation();
      } else {
        LobbyModule lobby = lobbyModule();
        base = lobby == null ? null : lobby.lobbySpawn();
      }
      if (base == null || base.getWorld() == null) {
        context.sender().sendMessage("No lobby spawn available.");
        return;
      }
      spawnPreset(preset, base);
      context.sender().sendMessage("Spawned preset '" + name + "'.");
      return;
    }
    if (sub.equals("clear")) {
      clearAll();
      context.sender().sendMessage("Cleared lobby decor.");
      return;
    }
    context.sender().sendMessage("Usage: /lobbydecor <list|spawn <preset>|clear>");
  }

  private void spawnPreset(Preset preset, Location base) {
    World world = base.getWorld();
    for (DecorEntry entry : preset.entries()) {
      Location loc = base.clone().add(entry.dx(), entry.dy(), entry.dz());
      loc.setYaw(base.getYaw() + (float) entry.dyaw());
      loc.setPitch(base.getPitch());
      if (entry.type() == DecorType.NPC) {
        Villager villager =
            (Villager)
                world.spawnEntity(
                    loc,
                    EntityType.VILLAGER,
                    org.bukkit.event.entity.CreatureSpawnEvent.SpawnReason.CUSTOM);
        villager.setAI(false);
        villager.setInvulnerable(true);
        villager.setPersistent(true);
        villager.setSilent(true);
        villager.setCustomNameVisible(true);
        villager.customName(Text.parse("<yellow>" + entry.name() + "</yellow>"));
        villager.getPersistentDataContainer().set(decorKey, PersistentDataType.BYTE, (byte) 1);
        villager
            .getPersistentDataContainer()
            .set(presetKey, PersistentDataType.STRING, preset.name());
        if (entry.command() != null && !entry.command().isBlank()) {
          villager
              .getPersistentDataContainer()
              .set(commandKey, PersistentDataType.STRING, entry.command());
        }
      } else {
        org.bukkit.entity.ArmorStand stand =
            (org.bukkit.entity.ArmorStand)
                world.spawnEntity(
                    loc,
                    EntityType.ARMOR_STAND,
                    org.bukkit.event.entity.CreatureSpawnEvent.SpawnReason.CUSTOM);
        stand.setVisible(false);
        stand.setGravity(false);
        stand.setMarker(true);
        stand.setInvulnerable(true);
        stand.setCustomNameVisible(true);
        stand.customName(Text.parse(entry.name()));
        stand.getPersistentDataContainer().set(decorKey, PersistentDataType.BYTE, (byte) 1);
        stand.getPersistentDataContainer().set(presetKey, PersistentDataType.STRING, preset.name());
      }
    }
  }

  private void clearAll() {
    LobbyModule lobby = lobbyModule();
    World world = lobby == null ? null : lobby.lobbyWorld();
    if (world == null) {
      world = Bukkit.getWorlds().isEmpty() ? null : Bukkit.getWorlds().get(0);
    }
    if (world == null) {
      return;
    }
    for (Entity entity : new ArrayList<>(world.getEntities())) {
      if (entity.getPersistentDataContainer().has(decorKey, PersistentDataType.BYTE)) {
        entity.remove();
      }
    }
  }

  @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void onInteract(PlayerInteractEntityEvent event) {
    Entity entity = event.getRightClicked();
    if (!entity.getPersistentDataContainer().has(decorKey, PersistentDataType.BYTE)) {
      return;
    }
    String command = entity.getPersistentDataContainer().get(commandKey, PersistentDataType.STRING);
    if (command == null || command.isBlank()) {
      return;
    }
    event.setCancelled(true);
    Player player = event.getPlayer();
    plugin.scheduler().sync(() -> Bukkit.dispatchCommand(player, command));
  }

  private LobbyModule lobbyModule() {
    if (plugin.moduleManager() == null) {
      return null;
    }
    return plugin
        .moduleManager()
        .module("lobby")
        .filter(LobbyModule.class::isInstance)
        .map(LobbyModule.class::cast)
        .orElse(null);
  }

  private enum DecorType {
    NPC,
    HOLOGRAM
  }

  private record DecorEntry(
      DecorType type, double dx, double dy, double dz, String name, String command) {
    double dyaw() {
      return 0;
    }
  }

  private record Preset(String name, List<DecorEntry> entries) {}
}
