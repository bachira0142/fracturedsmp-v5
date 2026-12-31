package com.fracturedsmp.modules.lobby;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.command.CommandContext;
import com.fracturedsmp.core.command.CommandSpec;
import com.fracturedsmp.core.module.AbstractModule;
import com.fracturedsmp.core.module.ModuleInfo;
import com.fracturedsmp.core.permission.PermissionNodes;
import com.fracturedsmp.util.PluginLog;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import org.bukkit.Bukkit;
import org.bukkit.Difficulty;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;

/**
 * Configurable lobby world, spawn, join flow and lobby protections. The lobby world may be any
 * Minecraft world folder inside the server folder.
 */
public final class LobbyModule extends AbstractModule implements Listener {
  private World lobbyWorld;
  private Location lobbySpawn;
  private volatile boolean spawnLoaded = false;
  private boolean teleportOnJoin = true;
  private boolean teleportOnRejoin;
  private boolean noPvp = true;
  private boolean noHunger = true;
  private boolean noDamage = true;
  private boolean noBlockBreak = true;
  private boolean noBlockPlace = true;
  private boolean noItemDrop = true;
  private boolean noMobSpawning = true;
  private boolean noInteract = true;

  public LobbyModule(FracturedSMPPlugin plugin) {
    super(plugin, new ModuleInfo("lobby", "Lobby", "Lobby world, spawn and protections", true));
  }

  @Override
  protected void onEnable() {
    loadSettings();
    loadWorld();
    loadSpawnFromDatabase();
    listen(this);
    command(
        CommandSpec.builder("setlobby")
            .permission(PermissionNodes.LOBBY_ADMIN)
            .usage("setlobby")
            .root(this::setLobby)
            .build());
    command(
        CommandSpec.builder("lobby")
            .permission(PermissionNodes.LOBBY_USE)
            .usage("lobby")
            .root(this::goLobby)
            .build());
  }

  @Override
  protected void onReload() {
    loadSettings();
    loadWorld();
    loadSpawnFromDatabase();
  }

  @Override
  protected void onDisable() {
    lobbyWorld = null;
    lobbySpawn = null;
  }

  private void loadSettings() {
    teleportOnJoin = plugin.config().getBoolean("lobby.teleport-on-join", true);
    teleportOnRejoin = plugin.config().getBoolean("lobby.teleport-on-rejoin", false);
    noPvp = plugin.config().getBoolean("lobby.no-pvp", true);
    noHunger = plugin.config().getBoolean("lobby.no-hunger", true);
    noDamage = plugin.config().getBoolean("lobby.no-damage", true);
    noBlockBreak = plugin.config().getBoolean("lobby.no-block-break", true);
    noBlockPlace = plugin.config().getBoolean("lobby.no-block-place", true);
    noItemDrop = plugin.config().getBoolean("lobby.no-item-drop", true);
    noMobSpawning = plugin.config().getBoolean("lobby.no-mob-spawning", true);
    noInteract = plugin.config().getBoolean("lobby.no-interact", true);
  }

  private void loadWorld() {
    lobbyWorld = null;
    String raw = plugin.config().getString("lobby.world-path", "lobby");
    if (raw == null || raw.isBlank()) {
      PluginLog.warn(plugin.getLogger(), "Lobby: lobby.world-path is empty; lobby is disabled.");
      return;
    }
    Path root = plugin.config().serverRoot();
    Path configured = Path.of(raw.trim());
    Path resolved = (configured.isAbsolute() ? configured : root.resolve(configured)).normalize();
    if (!resolved.startsWith(root)) {
      PluginLog.warn(
          plugin.getLogger(),
          "Lobby: lobby.world-path '"
              + raw
              + "' points outside the server folder "
              + root
              + "; lobby is disabled.");
      return;
    }
    if (!Files.isDirectory(resolved) || !Files.isRegularFile(resolved.resolve("level.dat"))) {
      PluginLog.warn(
          plugin.getLogger(),
          "Lobby: lobby.world-path '"
              + raw
              + "' is not a valid Minecraft world folder (expected "
              + resolved
              + " with level.dat); lobby is disabled.");
      return;
    }
    String worldName = resolved.getFileName().toString();
    World world = Bukkit.getWorld(worldName);
    if (world == null) {
      if (!Files.isDirectory(root.resolve(worldName))) {
        PluginLog.warn(
            plugin.getLogger(),
            "Lobby: world folder "
                + resolved
                + " must be directly inside the server folder to load as a world; lobby is"
                + " disabled.");
        return;
      }
      try {
        world = Bukkit.createWorld(new WorldCreator(worldName));
      } catch (RuntimeException exception) {
        PluginLog.warn(
            plugin.getLogger(),
            "Lobby: could not load world '" + worldName + "': " + exception.getMessage());
        return;
      }
    }
    if (world == null) {
      PluginLog.warn(plugin.getLogger(), "Lobby: world '" + worldName + "' is not loaded.");
      return;
    }
    lobbyWorld = world;
    applyWorldRules(world);
    if (lobbySpawn == null
        || lobbySpawn.getWorld() == null
        || !lobbySpawn.getWorld().getName().equals(world.getName())) {
      lobbySpawn = world.getSpawnLocation();
    }
    spawnLoaded = true;
    PluginLog.info(plugin.getLogger(), "Lobby world loaded: " + world.getName());
  }

  private void applyWorldRules(World world) {
    String difficultyRaw = plugin.config().getString("lobby.difficulty", "PEACEFUL");
    try {
      Difficulty difficulty = Difficulty.valueOf(difficultyRaw.trim().toUpperCase(Locale.ROOT));
      world.setDifficulty(difficulty);
    } catch (RuntimeException exception) {
      PluginLog.warn(
          plugin.getLogger(),
          "Lobby: lobby.difficulty '" + difficultyRaw + "' is invalid; using PEACEFUL.");
      world.setDifficulty(Difficulty.PEACEFUL);
    }
    world.setGameRule(org.bukkit.GameRule.DO_MOB_SPAWNING, !noMobSpawning);
  }

  private record StoredSpawn(String world, double x, double y, double z, float yaw, float pitch) {}

  /** Loads the saved lobby spawn from the database without blocking the main thread. */
  private void loadSpawnFromDatabase() {
    World target = lobbyWorld;
    if (target == null) {
      return;
    }
    spawnLoaded = false;
    plugin
        .storage()
        .query(
            connection -> {
              try (java.sql.PreparedStatement statement =
                      connection.prepareStatement(
                          "SELECT world, x, y, z, yaw, pitch FROM lobby_spawn WHERE id = 1");
                  java.sql.ResultSet result = statement.executeQuery()) {
                if (!result.next()) {
                  return null;
                }
                return new StoredSpawn(
                    result.getString("world"),
                    result.getDouble("x"),
                    result.getDouble("y"),
                    result.getDouble("z"),
                    result.getFloat("yaw"),
                    result.getFloat("pitch"));
              }
            })
        .whenComplete(
            (stored, error) ->
                plugin
                    .scheduler()
                    .sync(
                        () -> {
                          if (lobbyWorld == null
                              || !lobbyWorld.getName().equals(target.getName())) {
                            spawnLoaded = true;
                            return;
                          }
                          if (error != null) {
                            PluginLog.warn(
                                plugin.getLogger(),
                                "Lobby: could not load saved spawn: " + error.getMessage());
                            loadLegacySpawn(target);
                            spawnLoaded = true;
                            return;
                          }
                          if (stored == null) {
                            loadLegacySpawn(target);
                            spawnLoaded = true;
                            return;
                          }
                          World world = Bukkit.getWorld(stored.world());
                          if (world != null && world.getName().equals(target.getName())) {
                            applySpawn(
                                new Location(
                                    world,
                                    stored.x(),
                                    stored.y(),
                                    stored.z(),
                                    stored.yaw(),
                                    stored.pitch()));
                            return;
                          }
                          // Saved spawn belongs to another world (for example after a world-path
                          // change); ignore it and use the new world's fallback.
                          loadLegacySpawn(target);
                          spawnLoaded = true;
                        }));
  }

  private void applySpawn(Location location) {
    lobbySpawn = location.clone();
    World world = location.getWorld();
    if (world != null) {
      try {
        world.setSpawnLocation(location.clone());
      } catch (RuntimeException ignored) {
        world.setSpawnLocation(location.getBlockX(), location.getBlockY(), location.getBlockZ());
      }
    }
    spawnLoaded = true;
  }

  /** One-time migration of old config.yml -> lobby.spawn. */
  private void loadLegacySpawn(World target) {
    ConfigurationSection section = plugin.config().getSection("lobby.spawn");
    if (section == null) {
      return;
    }
    String worldName = section.getString("world");
    if (worldName == null || worldName.isBlank() || !worldName.equals(target.getName())) {
      return;
    }
    Location legacy =
        new Location(
            target,
            section.getDouble("x"),
            section.getDouble("y"),
            section.getDouble("z"),
            (float) section.getDouble("yaw"),
            (float) section.getDouble("pitch"));
    applySpawn(legacy);
    saveLobbySpawn(legacy);
  }

  private void saveLobbySpawn(Location location) {
    String world = location.getWorld() == null ? "" : location.getWorld().getName();
    double x = location.getX();
    double y = location.getY();
    double z = location.getZ();
    float yaw = location.getYaw();
    float pitch = location.getPitch();
    long savedAt = System.currentTimeMillis();
    plugin
        .storage()
        .execute(
            connection -> {
              int updated;
              try (java.sql.PreparedStatement statement =
                  connection.prepareStatement(
                      "UPDATE lobby_spawn SET world = ?, x = ?, y = ?, z = ?, yaw = ?, "
                          + "pitch = ?, updated_at = ? WHERE id = 1")) {
                statement.setString(1, world);
                statement.setDouble(2, x);
                statement.setDouble(3, y);
                statement.setDouble(4, z);
                statement.setFloat(5, yaw);
                statement.setFloat(6, pitch);
                statement.setLong(7, savedAt);
                updated = statement.executeUpdate();
              }
              if (updated > 0) {
                return;
              }
              try (java.sql.PreparedStatement statement =
                  connection.prepareStatement(
                      "INSERT INTO lobby_spawn (id, world, x, y, z, yaw, pitch, updated_at) "
                          + "VALUES (1, ?, ?, ?, ?, ?, ?, ?)")) {
                statement.setString(1, world);
                statement.setDouble(2, x);
                statement.setDouble(3, y);
                statement.setDouble(4, z);
                statement.setFloat(5, yaw);
                statement.setFloat(6, pitch);
                statement.setLong(7, savedAt);
                statement.executeUpdate();
              }
            })
        .exceptionally(
            error -> {
              PluginLog.warn(
                  plugin.getLogger(), "Lobby: could not save spawn: " + error.getMessage());
              return null;
            });
  }

  /** True when the player may do the given action in the lobby (staff bypass config). */
  private boolean bypasses(Player player, String action) {
    if (player == null) {
      return false;
    }
    String permission =
        plugin.config().getString("lobby.bypass.permission", "fractured.lobby.bypass");
    if (permission != null
        && !permission.isBlank()
        && plugin.permissions().has(player, permission.trim())) {
      return true;
    }
    return plugin.config().getBoolean("lobby.bypass.staff.enabled", true)
        && plugin.permissions().isStaff(player)
        && plugin.config().getBoolean("lobby.bypass.staff." + action, true);
  }

  private boolean protectedAction(Player player, String action) {
    return !bypasses(player, action);
  }

  /** True when the location is in the configured lobby world. */
  public boolean isLobby(Location location) {
    if (location == null || location.getWorld() == null || lobbyWorld == null) {
      return false;
    }
    return location.getWorld().getName().equals(lobbyWorld.getName());
  }

  /** True when the location is inside the lobby world and protected. */
  public boolean isProtectedLobby(Location location) {
    return isLobby(location);
  }

  public World lobbyWorld() {
    return lobbyWorld;
  }

  public Location lobbySpawn() {
    if (lobbySpawn != null) {
      return lobbySpawn.clone();
    }
    return lobbyWorld == null ? null : lobbyWorld.getSpawnLocation().clone();
  }

  // ---------------------------------------------------------------- commands

  private void setLobby(CommandContext context) {
    Player player = context.playerOrFail();
    if (lobbyWorld == null) {
      context.fail("lobby.unavailable");
      return;
    }
    if (!isLobby(player.getLocation())) {
      context.fail("lobby.set-not-in-lobby");
      return;
    }
    Location location = player.getLocation();
    lobbySpawn = location.clone();
    applySpawn(lobbySpawn);
    saveLobbySpawn(lobbySpawn);
    plugin.audit().record(player, "setlobby", lobbyWorld.getName(), location.toString());
    context.send(
        "lobby.set",
        "x",
        String.format(Locale.ROOT, "%.1f", location.getX()),
        "y",
        String.format(Locale.ROOT, "%.1f", location.getY()),
        "z",
        String.format(Locale.ROOT, "%.1f", location.getZ()),
        "world",
        lobbyWorld.getName());
  }

  private void goLobby(CommandContext context) {
    Player player = context.playerOrFail();
    Location spawn = lobbySpawn();
    if (spawn == null) {
      context.fail("lobby.unavailable");
      return;
    }
    plugin
        .teleport()
        .start(
            player,
            spawn,
            3,
            () -> {
              plugin
                  .feedback()
                  .sound(player, com.fracturedsmp.core.config.SoundProfile.Event.TELEPORT);
              context.send("lobby.teleported");
            },
            null);
  }

  // ---------------------------------------------------------------- listeners

  @EventHandler(priority = EventPriority.MONITOR)
  public void onJoin(PlayerJoinEvent event) {
    if (!teleportOnJoin && !(event.getPlayer().hasPlayedBefore() && teleportOnRejoin)) {
      return;
    }
    Player player = event.getPlayer();
    Runnable teleport =
        () -> {
          if (!player.isOnline()) {
            return;
          }
          Location spawn = lobbySpawn();
          if (spawn != null) {
            player.teleport(spawn);
          }
        };
    if (spawnLoaded) {
      plugin.scheduler().syncLater(teleport, 1L);
      return;
    }
    org.bukkit.scheduler.BukkitTask[] handle = new org.bukkit.scheduler.BukkitTask[1];
    handle[0] =
        Bukkit.getScheduler()
            .runTaskTimer(
                plugin,
                () -> {
                  if (!player.isOnline()) {
                    handle[0].cancel();
                    return;
                  }
                  if (spawnLoaded) {
                    handle[0].cancel();
                    plugin.scheduler().syncLater(teleport, 1L);
                  }
                },
                1L,
                1L);
    Bukkit.getScheduler()
        .runTaskLater(
            plugin,
            () -> {
              if (handle[0] != null) {
                handle[0].cancel();
              }
            },
            40L);
  }

  @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void onDamage(EntityDamageEvent event) {
    if (!(event.getEntity() instanceof Player player)) {
      return;
    }
    if (!isLobby(player.getLocation())) {
      return;
    }
    boolean byEntity = event instanceof EntityDamageByEntityEvent;
    String action = byEntity ? "pvp" : "damage";
    if (LobbyProtectionRules.shouldBlockDamage(
        noPvp, noDamage, byEntity, !protectedAction(player, action))) {
      event.setCancelled(true);
    }
  }

  @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void onHunger(FoodLevelChangeEvent event) {
    if (event.getEntity() instanceof Player player
        && noHunger
        && isLobby(player.getLocation())
        && protectedAction(player, "hunger")) {
      event.setCancelled(true);
    }
  }

  @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void onBreak(BlockBreakEvent event) {
    if (noBlockBreak
        && isLobby(event.getBlock().getLocation())
        && protectedAction(event.getPlayer(), "block-break")) {
      event.setCancelled(true);
      if (event.getPlayer() != null) {
        plugin.messages().sendActionBar(event.getPlayer(), "lobby.protected");
      }
    }
  }

  @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void onPlace(BlockPlaceEvent event) {
    if (noBlockPlace
        && isLobby(event.getBlock().getLocation())
        && protectedAction(event.getPlayer(), "block-place")) {
      event.setCancelled(true);
      plugin.messages().sendActionBar(event.getPlayer(), "lobby.protected");
    }
  }

  @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void onDrop(PlayerDropItemEvent event) {
    if (noItemDrop
        && isLobby(event.getPlayer().getLocation())
        && protectedAction(event.getPlayer(), "item-drop")) {
      event.setCancelled(true);
      plugin.messages().sendActionBar(event.getPlayer(), "lobby.protected");
    }
  }

  @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void onSpawn(CreatureSpawnEvent event) {
    if (noMobSpawning && isLobby(event.getLocation())) {
      if (event.getSpawnReason() == CreatureSpawnEvent.SpawnReason.CUSTOM) {
        return;
      }
      event.setCancelled(true);
    }
  }

  @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
  public void onInteract(PlayerInteractEvent event) {
    if (!noInteract || event.getAction() != Action.RIGHT_CLICK_BLOCK) {
      return;
    }
    if (event.getClickedBlock() == null) {
      return;
    }
    if (!LobbyProtectionRules.isProtectedInteractionBlock(
        event.getClickedBlock().getType().name())) {
      return;
    }
    if (!isLobby(event.getClickedBlock().getLocation())) {
      return;
    }
    if (!protectedAction(event.getPlayer(), "interact")) {
      return;
    }
    event.setCancelled(true);
    plugin.messages().sendActionBar(event.getPlayer(), "lobby.protected");
  }
}
