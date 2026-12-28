package com.fracturedsmp.modules.lobby;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.command.CommandContext;
import com.fracturedsmp.core.command.CommandSpec;
import com.fracturedsmp.core.module.AbstractModule;
import com.fracturedsmp.core.module.ModuleInfo;
import com.fracturedsmp.core.permission.PermissionNodes;
import com.fracturedsmp.util.PluginLog;
import com.fracturedsmp.util.Text;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Difficulty;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Bisected;
import org.bukkit.block.data.type.Slab;
import org.bukkit.block.data.type.Stairs;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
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
import org.bukkit.event.entity.EntityDismountEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerGameModeChangeEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerToggleFlightEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

/**
 * Configurable lobby world, spawn, join flow, protections, Velocity proxy transfer, and built-in
 * LobbyBeautify flair (void rescue, instant spawn heal/feed, launchpads, double jump, lobby chairs,
 * lobby speed boost, and welcome title/chime).
 */
public final class LobbyModule extends AbstractModule implements Listener {
  private static final String PROXY_CHANNEL = "BungeeCord";

  private final NamespacedKey seatKey;
  private final Set<UUID> boostedPlayers = ConcurrentHashMap.newKeySet();
  private final Set<UUID> doubleJumpGranted = ConcurrentHashMap.newKeySet();
  private final Map<UUID, Long> launchCooldowns = new ConcurrentHashMap<>();
  private final Map<UUID, Long> doubleJumpCooldowns = new ConcurrentHashMap<>();
  private final Map<UUID, UUID> activeSeats = new ConcurrentHashMap<>();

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
  private boolean noInteract = true;

  // LobbyBeautify v5 settings (merged from 3.9.7 + LobbyDecor)
  private boolean voidReturnEnabled = true;
  private double voidReturnY = 0.0;
  private boolean instantSpawnEnabled = true;
  private boolean instantSpawnHeal = true;
  private boolean instantSpawnFeed = true;
  private float instantSpawnSaturation = 20.0f;
  private boolean launchpadsEnabled = true;
  private double launchpadForward = 1.45;
  private double launchpadUpward = 0.90;
  private long launchpadCooldownMs = 700L;
  private boolean doubleJumpEnabled = true;
  private double doubleJumpForward = 1.05;
  private double doubleJumpUpward = 0.72;
  private long doubleJumpCooldownMs = 1200L;
  private boolean chairsEnabled = true;
  private boolean chairsAllowStairs = true;
  private boolean chairsAllowSlabs = true;
  private boolean speedBoostEnabled = true;
  private int speedBoostAmplifier = 0;
  private boolean welcomeTitleEnabled = true;
  private String welcomeTitle = "<gradient:#3fe0d0:#7c5cff><bold>FRACTURED SMP</bold></gradient>";
  private String welcomeSubtitle = "<gray>Welcome to the Lobby!</gray>";
  private boolean welcomeSound = true;
  private boolean welcomeParticles = true;

  public LobbyModule(FracturedSMPPlugin plugin) {
    super(plugin, new ModuleInfo("lobby", "Lobby", "Lobby world, spawn, protections & flair", true));
    this.seatKey = new NamespacedKey(plugin, "lobby_seat");
  }

  @Override
  protected void onEnable() {
    loadSettings();
    syncProxyChannel();
    if (!proxyEnabled) {
      loadWorld();
      loadSpawnFromDatabase();
      purgeSeats();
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
      cleanupPlayerStates();
      lobbyWorld = null;
      lobbySpawn = null;
    } else {
      loadWorld();
      loadSpawnFromDatabase();
      for (Player online : Bukkit.getOnlinePlayers()) {
        syncLobbyPlayerState(online, false);
      }
    }
  }

  @Override
  protected void onDisable() {
    cleanupPlayerStates();
    purgeSeats();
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
    noInteract = plugin.config().getBoolean("lobby.no-interact", true);

    voidReturnEnabled = plugin.config().getBoolean("lobby.beautify.void-return.enabled", true);
    voidReturnY = plugin.config().getDouble("lobby.beautify.void-return.threshold-y", 0.0);
    instantSpawnEnabled = plugin.config().getBoolean("lobby.beautify.instant-spawn.enabled", true);
    instantSpawnHeal = plugin.config().getBoolean("lobby.beautify.instant-spawn.heal", true);
    instantSpawnFeed = plugin.config().getBoolean("lobby.beautify.instant-spawn.feed", true);
    instantSpawnSaturation =
        (float) plugin.config().getDouble("lobby.beautify.instant-spawn.saturation", 20.0);
    launchpadsEnabled = plugin.config().getBoolean("lobby.beautify.launchpads.enabled", true);
    launchpadForward = plugin.config().getDouble("lobby.beautify.launchpads.forward-power", 1.45);
    launchpadUpward = plugin.config().getDouble("lobby.beautify.launchpads.upward-power", 0.90);
    launchpadCooldownMs =
        Math.max(0L, plugin.config().getLong("lobby.beautify.launchpads.cooldown-ms", 700L));
    doubleJumpEnabled = plugin.config().getBoolean("lobby.beautify.double-jump.enabled", true);
    doubleJumpForward = plugin.config().getDouble("lobby.beautify.double-jump.forward-power", 1.05);
    doubleJumpUpward = plugin.config().getDouble("lobby.beautify.double-jump.upward-power", 0.72);
    doubleJumpCooldownMs =
        Math.max(0L, plugin.config().getLong("lobby.beautify.double-jump.cooldown-ms", 1200L));
    chairsEnabled = plugin.config().getBoolean("lobby.beautify.chairs.enabled", true);
    chairsAllowStairs = plugin.config().getBoolean("lobby.beautify.chairs.allow-stairs", true);
    chairsAllowSlabs = plugin.config().getBoolean("lobby.beautify.chairs.allow-slabs", true);
    speedBoostEnabled = plugin.config().getBoolean("lobby.beautify.speed-boost.enabled", true);
    speedBoostAmplifier =
        Math.max(0, Math.min(3, plugin.config().getInt("lobby.beautify.speed-boost.amplifier", 0)));
    welcomeTitleEnabled = plugin.config().getBoolean("lobby.beautify.welcome-title.enabled", true);
    welcomeTitle =
        plugin
            .config()
            .getString(
                "lobby.beautify.welcome-title.title",
                "<gradient:#3fe0d0:#7c5cff><bold>FRACTURED SMP</bold></gradient>");
    welcomeSubtitle =
        plugin
            .config()
            .getString(
                "lobby.beautify.welcome-title.subtitle", "<gray>Welcome to the Lobby!</gray>");
    welcomeSound = plugin.config().getBoolean("lobby.beautify.welcome-title.sound", true);
    welcomeParticles = plugin.config().getBoolean("lobby.beautify.welcome-title.particles", true);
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

  @SuppressWarnings("removal")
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

  // ---------------------------------------------------------------- beautify helpers

  private static boolean isSurvivalLike(Player player) {
    GameMode gm = player.getGameMode();
    return gm == GameMode.ADVENTURE || gm == GameMode.SURVIVAL;
  }

  private static boolean isStandingOnSolid(Player player) {
    return player.getLocation().clone().subtract(0.0, 0.15, 0.0).getBlock().getType().isSolid();
  }

  private void syncLobbyPlayerState(Player player, boolean onEnter) {
    if (player == null || !player.isOnline() || proxyEnabled) {
      return;
    }
    if (isLobby(player.getLocation())) {
      if (instantSpawnEnabled && onEnter) {
        if (instantSpawnHeal) {
          AttributeInstance maxHp = player.getAttribute(Attribute.MAX_HEALTH);
          player.setHealth(maxHp == null ? 20.0 : maxHp.getValue());
          player.setFireTicks(0);
        }
        if (instantSpawnFeed) {
          player.setFoodLevel(20);
          player.setSaturation(instantSpawnSaturation);
        }
      }
      if (speedBoostEnabled) {
        player.addPotionEffect(
            new PotionEffect(
                PotionEffectType.SPEED,
                PotionEffect.INFINITE_DURATION,
                speedBoostAmplifier,
                true,
                false,
                false));
        boostedPlayers.add(player.getUniqueId());
      } else {
        removeSpeedBoost(player);
      }
      if (doubleJumpEnabled && isSurvivalLike(player) && !player.getAllowFlight()) {
        player.setAllowFlight(true);
        doubleJumpGranted.add(player.getUniqueId());
      }
      if (onEnter && welcomeTitleEnabled) {
        Component titleComp = Text.parse(welcomeTitle);
        Component subComp = Text.parse(welcomeSubtitle);
        player.showTitle(
            Title.title(
                titleComp,
                subComp,
                Title.Times.times(
                    Duration.ofMillis(300), Duration.ofMillis(2200), Duration.ofMillis(450))));
        if (welcomeSound) {
          player.playSound(player.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.7f, 1.2f);
        }
        if (welcomeParticles) {
          Location center = player.getLocation().add(0.0, 0.3, 0.0);
          for (int i = 0; i < 16; i++) {
            double angle = (2.0 * Math.PI * i) / 16.0;
            player
                .getWorld()
                .spawnParticle(
                    Particle.END_ROD,
                    center.getX() + Math.cos(angle) * 1.1,
                    center.getY(),
                    center.getZ() + Math.sin(angle) * 1.1,
                    1,
                    0,
                    0.04,
                    0,
                    0.01);
          }
        }
      }
    } else {
      removeSpeedBoost(player);
      revokeDoubleJump(player);
      removeSeat(player.getUniqueId());
    }
  }

  private void removeSpeedBoost(Player player) {
    if (boostedPlayers.remove(player.getUniqueId())) {
      player.removePotionEffect(PotionEffectType.SPEED);
    }
  }

  private void revokeDoubleJump(Player player) {
    if (doubleJumpGranted.remove(player.getUniqueId()) && isSurvivalLike(player)) {
      player.setFlying(false);
      player.setAllowFlight(false);
    }
  }

  private void cleanupPlayerStates() {
    for (UUID id : List.copyOf(boostedPlayers)) {
      Player player = Bukkit.getPlayer(id);
      if (player != null) {
        removeSpeedBoost(player);
      }
    }
    for (UUID id : List.copyOf(doubleJumpGranted)) {
      Player player = Bukkit.getPlayer(id);
      if (player != null) {
        revokeDoubleJump(player);
      }
    }
    boostedPlayers.clear();
    doubleJumpGranted.clear();
    launchCooldowns.clear();
    doubleJumpCooldowns.clear();
  }

  private void removeSeat(UUID playerId) {
    UUID seatId = activeSeats.remove(playerId);
    if (seatId == null) {
      return;
    }
    Entity seat = Bukkit.getEntity(seatId);
    if (seat != null && seat.isValid()) {
      seat.eject();
      seat.remove();
    }
  }

  private void purgeSeats() {
    for (UUID seatId : activeSeats.values()) {
      Entity seat = Bukkit.getEntity(seatId);
      if (seat != null && seat.isValid()) {
        seat.eject();
        seat.remove();
      }
    }
    activeSeats.clear();
    for (World world : Bukkit.getWorlds()) {
      for (Entity entity : world.getEntities()) {
        if (entity.getPersistentDataContainer().has(seatKey, PersistentDataType.BYTE)) {
          entity.remove();
        }
      }
    }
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
              plugin.feedback().sound(player, com.fracturedsmp.core.config.SoundProfile.Event.TELEPORT);
              context.send("lobby.teleported");
              syncLobbyPlayerState(player, true);
            },
            null);
  }

  private void sendToProxyLobby(Player player, CommandContext context) {
    try (ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes)) {
      out.writeUTF("Connect");
      out.writeUTF(proxyServerName);
      player.sendPluginMessage(plugin, PROXY_CHANNEL, bytes.toByteArray());
      plugin.feedback().sound(player, com.fracturedsmp.core.config.SoundProfile.Event.TELEPORT);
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
    if (proxyEnabled) {
      return;
    }
    Player player = event.getPlayer();
    Location spawn = lobbySpawn();
    plugin
        .scheduler()
        .syncLater(
            () -> {
              if (!player.isOnline()) {
                return;
              }
              if (teleportOnJoin && spawn != null) {
                player.teleport(spawn);
              }
              syncLobbyPlayerState(player, true);
            },
            1L);
  }

  @EventHandler(priority = EventPriority.MONITOR)
  public void onWorldChange(PlayerChangedWorldEvent event) {
    if (proxyEnabled) {
      return;
    }
    syncLobbyPlayerState(event.getPlayer(), true);
  }

  @EventHandler
  public void onGameModeChange(PlayerGameModeChangeEvent event) {
    if (proxyEnabled || !doubleJumpEnabled) {
      return;
    }
    Player player = event.getPlayer();
    if (!isLobby(player.getLocation())) {
      return;
    }
    if (event.getNewGameMode() == GameMode.ADVENTURE
        || event.getNewGameMode() == GameMode.SURVIVAL) {
      plugin
          .scheduler()
          .syncLater(
              () -> {
                if (player.isOnline() && isLobby(player.getLocation())) {
                  player.setAllowFlight(true);
                  doubleJumpGranted.add(player.getUniqueId());
                }
              },
              1L);
    }
  }

  @EventHandler
  public void onQuit(PlayerQuitEvent event) {
    Player player = event.getPlayer();
    removeSpeedBoost(player);
    revokeDoubleJump(player);
    removeSeat(player.getUniqueId());
    launchCooldowns.remove(player.getUniqueId());
    doubleJumpCooldowns.remove(player.getUniqueId());
  }

  @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void onMove(PlayerMoveEvent event) {
    if (proxyEnabled || event.getTo() == null) {
      return;
    }
    Player player = event.getPlayer();
    if (!isLobby(event.getTo())) {
      return;
    }
    if (voidReturnEnabled && event.getTo().getY() < voidReturnY) {
      Location spawn = lobbySpawn();
      if (spawn != null) {
        player.setFallDistance(0.0f);
        player.teleport(spawn);
        return;
      }
    }
    if (doubleJumpEnabled
        && isSurvivalLike(player)
        && doubleJumpGranted.contains(player.getUniqueId())
        && !player.getAllowFlight()
        && isStandingOnSolid(player)) {
      player.setAllowFlight(true);
    }
  }

  @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void onToggleFlight(PlayerToggleFlightEvent event) {
    if (proxyEnabled || !doubleJumpEnabled) {
      return;
    }
    Player player = event.getPlayer();
    if (!isLobby(player.getLocation())
        || !isSurvivalLike(player)
        || !doubleJumpGranted.contains(player.getUniqueId())) {
      return;
    }
    event.setCancelled(true);
    player.setAllowFlight(false);
    player.setFlying(false);

    long now = System.currentTimeMillis();
    Long last = doubleJumpCooldowns.get(player.getUniqueId());
    if (doubleJumpCooldownMs > 0L && last != null && (now - last) < doubleJumpCooldownMs) {
      return;
    }
    doubleJumpCooldowns.put(player.getUniqueId(), now);

    Vector dir = player.getLocation().getDirection().setY(0);
    if (dir.lengthSquared() > 0.0001) {
      dir.normalize().multiply(doubleJumpForward);
    }
    dir.setY(doubleJumpUpward);
    player.setVelocity(dir);
    player.playSound(player.getLocation(), Sound.ENTITY_ENDER_DRAGON_FLAP, 0.7f, 1.4f);
    player.getWorld().spawnParticle(Particle.CLOUD, player.getLocation(), 10, 0.3, 0.1, 0.3, 0.05);
  }

  @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void onInteract(PlayerInteractEvent event) {
    if (proxyEnabled) {
      return;
    }
    Player player = event.getPlayer();
    if (!isLobby(player.getLocation())) {
      return;
    }
    // Launch pads (gold/iron pressure plates)
    if (event.getAction() == Action.PHYSICAL && launchpadsEnabled) {
      Block clicked = event.getClickedBlock();
      if (clicked == null) {
        return;
      }
      Material type = clicked.getType();
      if (type != Material.LIGHT_WEIGHTED_PRESSURE_PLATE
          && type != Material.HEAVY_WEIGHTED_PRESSURE_PLATE) {
        return;
      }
      long now = System.currentTimeMillis();
      Long last = launchCooldowns.get(player.getUniqueId());
      if (launchpadCooldownMs > 0L && last != null && (now - last) < launchpadCooldownMs) {
        return;
      }
      launchCooldowns.put(player.getUniqueId(), now);

      Vector dir = player.getLocation().getDirection().setY(0);
      if (dir.lengthSquared() > 0.0001) {
        dir.normalize().multiply(launchpadForward);
      }
      dir.setY(launchpadUpward);
      player.setVelocity(dir);
      player.playSound(player.getLocation(), Sound.ENTITY_FIREWORK_ROCKET_LAUNCH, 0.8f, 1.3f);
      player
          .getWorld()
          .spawnParticle(Particle.FIREWORK, player.getLocation(), 12, 0.3, 0.1, 0.3, 0.05);
      return;
    }

    // Lobby chairs (right-click bottom stairs/slabs with empty hand)
    if (chairsEnabled
        && event.getAction() == Action.RIGHT_CLICK_BLOCK
        && event.getHand() == EquipmentSlot.HAND
        && event.getBlockFace() != BlockFace.DOWN
        && !player.isSneaking()
        && !player.isInsideVehicle()
        && player.getInventory().getItemInMainHand().getType().isAir()) {
      Block block = event.getClickedBlock();
      if (block == null || !block.getRelative(BlockFace.UP).isPassable()) {
        return;
      }
      boolean sitOk =
          (chairsAllowStairs
                  && block.getBlockData() instanceof Stairs stairs
                  && stairs.getHalf() == Bisected.Half.BOTTOM)
              || (chairsAllowSlabs
                  && block.getBlockData() instanceof Slab slab
                  && slab.getType() == Slab.Type.BOTTOM);
      if (!sitOk) {
        return;
      }
      event.setCancelled(true);
      removeSeat(player.getUniqueId());
      Location seatLoc = block.getLocation().add(0.5, 0.45, 0.5);
      seatLoc.setYaw(player.getLocation().getYaw());
      ArmorStand seat =
          block
              .getWorld()
              .spawn(
                  seatLoc,
                  ArmorStand.class,
                  stand -> {
                    stand.setPersistent(false);
                    stand.setVisible(false);
                    stand.setMarker(true);
                    stand.setGravity(false);
                    stand.setInvulnerable(true);
                    stand.setSmall(true);
                    stand.setSilent(true);
                    stand.getPersistentDataContainer().set(seatKey, PersistentDataType.BYTE, (byte) 1);
                  });
      activeSeats.put(player.getUniqueId(), seat.getUniqueId());
      seat.addPassenger(player);
      return;
    }

    // Lobby block interaction protection (from 3.9.9)
    if (noInteract
        && event.getAction() == Action.RIGHT_CLICK_BLOCK
        && event.getClickedBlock() != null
        && LobbyProtectionRules.isProtectedInteractionBlock(event.getClickedBlock().getType())
        && protectedAction(player, "interact")) {
      event.setCancelled(true);
      plugin.messages().sendActionBar(player, "lobby.protected");
    }
  }

  @EventHandler
  public void onDismount(EntityDismountEvent event) {
    if (!(event.getEntity() instanceof Player player)) {
      return;
    }
    Entity vehicle = event.getDismounted();
    if (!vehicle.getPersistentDataContainer().has(seatKey, PersistentDataType.BYTE)) {
      return;
    }
    activeSeats.remove(player.getUniqueId());
    plugin
        .scheduler()
        .sync(
            () -> {
              if (vehicle.isValid()) {
                vehicle.remove();
              }
              if (player.isOnline()) {
                player.teleport(player.getLocation().add(0.0, 0.5, 0.0));
              }
            });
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
