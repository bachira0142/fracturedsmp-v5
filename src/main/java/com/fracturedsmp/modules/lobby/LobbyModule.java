package com.fracturedsmp.modules.lobby;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.command.CommandContext;
import com.fracturedsmp.core.command.CommandSpec;
import com.fracturedsmp.core.module.AbstractModule;
import com.fracturedsmp.core.module.ModuleInfo;
import com.fracturedsmp.core.permission.PermissionNodes;
import com.fracturedsmp.util.PluginLog;
import java.nio.file.Files;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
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
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerJoinEvent;

/**
 * Configurable lobby world, spawn, join flow and lobby protections. The lobby world may be any
 * Minecraft world folder inside the server folder.
 */
public final class LobbyModule extends AbstractModule implements Listener {
  private static final String PROXY_CHANNEL = "BungeeCord";

  private World lobbyWorld;
  private Location lobbySpawn;
  private boolean proxyEnabled;
  private String proxyServerName = "lobby";
  private boolean proxyChannelRegistered;
  private boolean teleportOnJoin = true;
  private boolean noPvp = true;
  private boolean noHunger = true;
  private boolean noDamage = true;
  private boolean noBlockBreak = true;
  private boolean noBlockPlace = true;
  private boolean noItemDrop = true;
  private boolean noMobSpawning = true;

  public LobbyModule(FracturedSMPPlugin plugin) {
    super(plugin, new ModuleInfo("lobby", "Lobby", "Lobby world, spawn and protections", true));
  }

  @Override
  protected void onEnable() {
    loadSettings();
    syncProxyChannel();
    if (!proxyEnabled) {
      loadWorld();
      loadSpawnFromDatabase();
    }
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
    syncProxyChannel();
    if (proxyEnabled) {
      lobbyWorld = null;
      lobbySpawn = null;
    } else {
      loadWorld();
      loadSpawnFromDatabase();
    }
  }

  @Override
  protected void onDisable() {
    unregisterProxyChannel();
    lobbyWorld = null;
    lobbySpawn = null;
  }

  private void syncProxyChannel() {
    if (proxyEnabled && !proxyChannelRegistered) {
      plugin.getServer().getMessenger().registerOutgoingPluginChannel(plugin, PROXY_CHANNEL);
      proxyChannelRegistered = true;
      PluginLog.info(
          plugin.getLogger(),
          "Lobby proxy mode active: /lobby and /hub will transfer players to '"
              + proxyServerName
              + "'.");
    } else if (!proxyEnabled && proxyChannelRegistered) {
      unregisterProxyChannel();
    }
  }

  private void unregisterProxyChannel() {
    if (!proxyChannelRegistered) {
      return;
    }
    plugin.getServer().getMessenger().unregisterOutgoingPluginChannel(plugin, PROXY_CHANNEL);
    proxyChannelRegistered = false;
  }

  private void loadSettings() {
    proxyEnabled = plugin.config().getBoolean("lobby.proxy.enabled", false);
    String configuredServer = plugin.config().getString("lobby.proxy.server-name", "lobby");
    proxyServerName =
        configuredServer == null || configuredServer.isBlank() ? "lobby" : configuredServer.trim();
    teleportOnJoin = plugin.config().getBoolean("lobby.teleport-on-join", true);
    noPvp = plugin.config().getBoolean("lobby.no-pvp", true);
    noHunger = plugin.config().getBoolean("lobby.no-hunger", true);
    noDamage = plugin.config().getBoolean("lobby.no-damage", true);
    noBlockBreak = plugin.config().getBoolean("lobby.no-block-break", true);
    noBlockPlace = plugin.config().getBoolean("lobby.no-block-place", true);
    noItemDrop = plugin.config().getBoolean("lobby.no-item-drop", true);
    noMobSpawning = plugin.config().getBoolean("lobby.no-mob-spawning", true);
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
    if (lobbySpawn == null) {
      lobbySpawn = world.getSpawnLocation();
    }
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
    if (noMobSpawning) {
      world.setGameRule(org.bukkit.GameRule.DO_MOB_SPAWNING, false);
    }
  }

  /** Loads the saved lobby spawn from the database. Old config.yml spawn values move once. */
  private void loadSpawnFromDatabase() {
    if (lobbyWorld == null) {
      return;
    }
    Location stored = null;
    try {
      stored =
          plugin
              .storage()
              .query(
                  connection -> {
                    try (java.sql.PreparedStatement statement =
                            connection.prepareStatement(
                                "SELECT world, x, y, z, yaw, pitch FROM lobby_spawn "
                                    + "WHERE id = 1");
                        java.sql.ResultSet result = statement.executeQuery()) {
                      if (!result.next()) {
                        return null;
                      }
                      World world = Bukkit.getWorld(result.getString("world"));
                      if (world == null) {
                        return null;
                      }
                      return new Location(
                          world,
                          result.getDouble("x"),
                          result.getDouble("y"),
                          result.getDouble("z"),
                          result.getFloat("yaw"),
                          result.getFloat("pitch"));
                    }
                  })
              .join();
    } catch (RuntimeException exception) {
      PluginLog.warn(
          plugin.getLogger(), "Lobby: could not load saved spawn: " + exception.getMessage());
    }
    if (stored != null) {
      lobbySpawn = stored;
      return;
    }
    // One-time migration of old config.yml -> lobby.spawn.
    ConfigurationSection section = plugin.config().getSection("lobby.spawn");
    if (section == null) {
      return;
    }
    String worldName = section.getString("world");
    if (worldName == null || worldName.isBlank()) {
      return;
    }
    World world = Bukkit.getWorld(worldName);
    if (world == null) {
      return;
    }
    Location legacy =
        new Location(
            world,
            section.getDouble("x"),
            section.getDouble("y"),
            section.getDouble("z"),
            (float) section.getDouble("yaw"),
            (float) section.getDouble("pitch"));
    lobbySpawn = legacy;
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
    lobbyWorld.setSpawnLocation(location.getBlockX(), location.getBlockY(), location.getBlockZ());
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
    if (proxyEnabled) {
      sendToProxyLobby(player, context);
      return;
    }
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

  private void sendToProxyLobby(Player player, CommandContext context) {
    try (ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes)) {
      out.writeUTF("Connect");
      out.writeUTF(proxyServerName);
      player.sendPluginMessage(plugin, PROXY_CHANNEL, bytes.toByteArray());
      plugin
          .feedback()
          .sound(player, com.fracturedsmp.core.config.SoundProfile.Event.TELEPORT);
      context.send("lobby.connecting", "server", proxyServerName);
    } catch (IOException exception) {
      PluginLog.warn(
          plugin.getLogger(),
          "Lobby: could not send player "
              + player.getName()
              + " to proxy server '"
              + proxyServerName
              + "': "
              + exception.getMessage());
      context.fail("teleport.failed");
    }
  }

  // ---------------------------------------------------------------- listeners

  @EventHandler(priority = EventPriority.MONITOR)
  public void onJoin(PlayerJoinEvent event) {
    if (proxyEnabled || !teleportOnJoin) {
      return;
    }
    Location spawn = lobbySpawn();
    if (spawn == null) {
      return;
    }
    Player player = event.getPlayer();
    plugin
        .scheduler()
        .syncLater(
            () -> {
              if (player.isOnline()) {
                player.teleport(spawn);
              }
            },
            1L);
  }

  @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void onDamage(EntityDamageEvent event) {
    if (!(event.getEntity() instanceof Player player)) {
      return;
    }
    if (!isLobby(player.getLocation())) {
      return;
    }
    if (noPvp && event instanceof EntityDamageByEntityEvent) {
      if (protectedAction(player, "pvp")) {
        event.setCancelled(true);
      }
      return;
    }
    if (noDamage && protectedAction(player, "damage")) {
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
      event.setCancelled(true);
    }
  }
}
