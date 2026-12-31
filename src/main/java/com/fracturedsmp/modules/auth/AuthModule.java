package com.fracturedsmp.modules.auth;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.command.CommandContext;
import com.fracturedsmp.core.command.CommandSpec;
import com.fracturedsmp.core.config.SoundProfile;
import com.fracturedsmp.core.module.AbstractModule;
import com.fracturedsmp.core.module.ModuleInfo;
import com.fracturedsmp.core.permission.PermissionNodes;
import com.fracturedsmp.modules.auth.AuthService.AuthRecord;
import com.fracturedsmp.util.PluginLog;
import io.papermc.paper.event.player.AsyncChatEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityMountEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;

/**
 * Plugin-owned /register and /login. Passwords are PBKDF2-hashed in the player_auth table. A
 * successful login (or a rejoin from the same IP inside the session window) authenticates the
 * player; until then movement, chat, commands, interaction, damage and pickup are blocked, but
 * looking around stays allowed.
 */
public final class AuthModule extends AbstractModule implements Listener {
  private record Session(String ip, long loginAtMillis) {}

  private static final Set<String> ALLOWED_COMMANDS = Set.of("login", "register");

  private final AuthService auth;
  private final Map<UUID, Session> sessions = new ConcurrentHashMap<>();
  private final Map<UUID, AuthRecord> records = new ConcurrentHashMap<>();
  private final Set<UUID> loading = ConcurrentHashMap.newKeySet();
  private final Map<String, Integer> attempts = new ConcurrentHashMap<>();
  private final Map<String, Long> lockedUntil = new ConcurrentHashMap<>();

  private boolean enabled;
  private long sessionTimeoutMillis;
  private int minLength = 6;
  private int maxLength = 32;
  private int maxAttempts = 5;
  private long lockoutMillis = 5L * 60L * 1000L;
  private boolean animations = true;

  public AuthModule(FracturedSMPPlugin plugin) {
    super(plugin, new ModuleInfo("auth", "Player Authentication", "/register and /login", true));
    this.auth = new AuthService(plugin.storage(), plugin.async());
    load();
  }

  private void load() {
    enabled = plugin.config().getBoolean("auth.enabled", true);
    sessionTimeoutMillis =
        Math.max(0, plugin.config().getInt("auth.session-timeout-minutes", 0)) * 60_000L;
    minLength = Math.max(1, plugin.config().getInt("auth.password.min-length", 6));
    maxLength = Math.max(minLength, plugin.config().getInt("auth.password.max-length", 32));
    maxAttempts = Math.max(1, plugin.config().getInt("auth.max-login-attempts", 5));
    lockoutMillis = Math.max(1, plugin.config().getInt("auth.lockout-minutes", 5)) * 60_000L;
    animations = plugin.config().getBoolean("auth.animations", true);
  }

  @Override
  protected void onEnable() {
    command(
        CommandSpec.builder("register")
            .permission(PermissionNodes.AUTH_REGISTER)
            .usage("register <password> <password>")
            .fallbackToRoot()
            .root(this::register)
            .build());
    command(
        CommandSpec.builder("login")
            .permission(PermissionNodes.AUTH_LOGIN)
            .usage("login <password>")
            .fallbackToRoot()
            .root(this::login)
            .build());
    listen(this);
    schedule(this::remind, 100L, 100L);
  }

  @Override
  protected void onDisable() {
    sessions.clear();
    records.clear();
    loading.clear();
    attempts.clear();
    lockedUntil.clear();
  }

  @Override
  protected void onReload() {
    load();
  }

  public boolean isAuthenticated(Player player) {
    if (!enabled) {
      return true;
    }
    Session session = sessions.get(player.getUniqueId());
    if (session == null) {
      return false;
    }
    if (!session.ip().equals(ipOf(player))) {
      sessions.remove(player.getUniqueId());
      return false;
    }
    // Refresh the session timer at most once every 30 seconds so movement packets do not
    // rewrite the map on every tick.
    if (System.currentTimeMillis() - session.loginAtMillis() >= 30_000L) {
      sessions.put(player.getUniqueId(), new Session(session.ip(), System.currentTimeMillis()));
    }
    return true;
  }

  @EventHandler
  public void onJoin(PlayerJoinEvent event) {
    if (!enabled) {
      plugin.scheduler().syncLater(() -> plugin.notifyAuthenticated(event.getPlayer()), 40L);
      return;
    }
    final Player player = event.getPlayer();
    final UUID uuid = player.getUniqueId();
    loading.add(uuid);
    auth.load(uuid)
        .whenComplete(
            (loaded, error) ->
                plugin
                    .scheduler()
                    .sync(
                        () -> {
                          loading.remove(uuid);
                          if (error != null) {
                            plugin
                                .getLogger()
                                .severe(
                                    "Could not load auth data for "
                                        + player.getName()
                                        + ": "
                                        + error.getMessage());
                            if (player.isOnline()) {
                              player.kick(plugin.messages().get("general.data-error"));
                            }
                            return;
                          }
                          if (!player.isOnline()) {
                            return;
                          }
                          Optional<AuthRecord> record = loaded;
                          record.ifPresent(value -> records.put(uuid, value));
                          if (record.isEmpty()) {
                            promptRegister(player);
                            return;
                          }
                          AuthRecord value = record.get();
                          String ip = ipOf(player);
                          if (sessionTimeoutMillis > 0
                              && ip.equals(value.lastIp())
                              && System.currentTimeMillis() - value.lastLoginAt()
                                  <= sessionTimeoutMillis) {
                            sessions.put(uuid, new Session(ip, System.currentTimeMillis()));
                            plugin.messages().send(player, "auth.welcome-back");
                            celebrate(
                                player, "auth.welcome-back-title", "auth.welcome-back-subtitle");
                            plugin.notifyAuthenticated(player);
                          } else {
                            promptLogin(player);
                          }
                        }));
  }

  @EventHandler
  public void onQuit(PlayerQuitEvent event) {
    UUID uuid = event.getPlayer().getUniqueId();
    sessions.remove(uuid);
    records.remove(uuid);
    loading.remove(uuid);
    // Keep attempts/lockout so a rejoining attacker cannot reset the lockout.
  }

  @EventHandler(priority = EventPriority.LOWEST)
  public void onCommand(PlayerCommandPreprocessEvent event) {
    String raw = event.getMessage();
    if (raw == null || raw.length() < 2) {
      return;
    }
    String[] parts = raw.substring(1).split("\\s+");
    String command = parts[0].toLowerCase(Locale.ROOT);
    int colon = command.indexOf(':');
    if (colon >= 0) {
      command = command.substring(colon + 1);
    }
    // Handle authentication commands inside the plugin and log a masked line instead of the
    // command details, so passwords never appear in the console through the plugin.
    if (command.equals("login") || command.equals("register")) {
      if (!enabled || isAuthenticated(event.getPlayer())) {
        event.setCancelled(true);
        return;
      }
      event.setCancelled(true);
      PluginLog.info(
          plugin.getLogger(),
          "Auth: " + event.getPlayer().getName() + " used /" + command + " (details hidden)");
      List<String> args = new ArrayList<>();
      for (int index = 1; index < parts.length; index++) {
        if (!parts[index].isBlank()) {
          args.add(parts[index]);
        }
      }
      CommandContext context =
          new CommandContext(plugin, event.getPlayer(), event.getPlayer(), command, args);
      if (command.equals("register")) {
        register(context);
      } else {
        login(context);
      }
      return;
    }
    if (enabled && !isAuthenticated(event.getPlayer())) {
      if (!ALLOWED_COMMANDS.contains(command)) {
        event.setCancelled(true);
        prompt(event.getPlayer());
      }
    }
  }

  @EventHandler(priority = EventPriority.LOWEST)
  public void onChat(AsyncChatEvent event) {
    if (enabled && !isAuthenticated(event.getPlayer())) {
      event.setCancelled(true);
    }
  }

  @EventHandler(priority = EventPriority.LOWEST)
  public void onMove(PlayerMoveEvent event) {
    if (!enabled || isAuthenticated(event.getPlayer())) {
      return;
    }
    if (event.getFrom().getBlockX() != event.getTo().getBlockX()
        || event.getFrom().getBlockY() != event.getTo().getBlockY()
        || event.getFrom().getBlockZ() != event.getTo().getBlockZ()) {
      event.setCancelled(true);
    }
  }

  @EventHandler(priority = EventPriority.LOWEST)
  public void onInteract(PlayerInteractEvent event) {
    if (enabled && !isAuthenticated(event.getPlayer())) {
      event.setCancelled(true);
    }
  }

  @EventHandler(priority = EventPriority.LOWEST)
  public void onDamage(EntityDamageEvent event) {
    if (enabled && event.getEntity() instanceof Player player && !isAuthenticated(player)) {
      event.setCancelled(true);
    }
  }

  @EventHandler(priority = EventPriority.LOWEST)
  public void onPickup(EntityPickupItemEvent event) {
    if (enabled && event.getEntity() instanceof Player player && !isAuthenticated(player)) {
      event.setCancelled(true);
    }
  }

  @EventHandler(priority = EventPriority.LOWEST)
  public void onBlockBreak(BlockBreakEvent event) {
    if (enabled && !isAuthenticated(event.getPlayer())) {
      event.setCancelled(true);
    }
  }

  @EventHandler(priority = EventPriority.LOWEST)
  public void onBlockPlace(BlockPlaceEvent event) {
    if (enabled && !isAuthenticated(event.getPlayer())) {
      event.setCancelled(true);
    }
  }

  @EventHandler(priority = EventPriority.LOWEST)
  public void onDrop(PlayerDropItemEvent event) {
    if (enabled && !isAuthenticated(event.getPlayer())) {
      event.setCancelled(true);
    }
  }

  @EventHandler(priority = EventPriority.LOWEST)
  public void onDamageByEntity(EntityDamageByEntityEvent event) {
    if (!enabled) {
      return;
    }
    if (event.getDamager() instanceof Player player && !isAuthenticated(player)) {
      event.setCancelled(true);
    }
    if (event.getEntity() instanceof Player player && !isAuthenticated(player)) {
      event.setCancelled(true);
    }
  }

  @EventHandler(priority = EventPriority.LOWEST)
  public void onInventoryClick(InventoryClickEvent event) {
    if (enabled && event.getWhoClicked() instanceof Player player && !isAuthenticated(player)) {
      event.setCancelled(true);
    }
  }

  @EventHandler(priority = EventPriority.LOWEST)
  public void onInventoryDrag(InventoryDragEvent event) {
    if (enabled && event.getWhoClicked() instanceof Player player && !isAuthenticated(player)) {
      event.setCancelled(true);
    }
  }

  @EventHandler(priority = EventPriority.LOWEST)
  public void onConsume(PlayerItemConsumeEvent event) {
    if (enabled && !isAuthenticated(event.getPlayer())) {
      event.setCancelled(true);
    }
  }

  @EventHandler(priority = EventPriority.LOWEST)
  public void onSwap(PlayerSwapHandItemsEvent event) {
    if (enabled && !isAuthenticated(event.getPlayer())) {
      event.setCancelled(true);
    }
  }

  @EventHandler(priority = EventPriority.LOWEST)
  public void onInteractEntity(PlayerInteractEntityEvent event) {
    block(event.getPlayer(), event);
  }

  @EventHandler(priority = EventPriority.LOWEST)
  public void onInteractAtEntity(PlayerInteractAtEntityEvent event) {
    block(event.getPlayer(), event);
  }

  @EventHandler(priority = EventPriority.LOWEST)
  public void onArmorStand(PlayerArmorStandManipulateEvent event) {
    block(event.getPlayer(), event);
  }

  @EventHandler(priority = EventPriority.LOWEST)
  public void onInventoryOpen(InventoryOpenEvent event) {
    if (event.getPlayer() instanceof Player player) {
      block(player, event);
    }
  }

  @EventHandler(priority = EventPriority.LOWEST)
  public void onMount(EntityMountEvent event) {
    if (event.getEntity() instanceof Player player) {
      block(player, event);
    }
  }

  private void block(Player player, Cancellable event) {
    if (enabled && !isAuthenticated(player)) {
      event.setCancelled(true);
    }
  }

  private void register(CommandContext context) {
    Player player = context.player();
    if (!enabled || isAuthenticated(player)) {
      return;
    }
    if (context.argCount() != 2) {
      context.send("auth.usage-register");
      return;
    }
    UUID uuid = player.getUniqueId();
    if (loading.contains(uuid)) {
      context.send("general.data-loading");
      return;
    }
    if (records.containsKey(uuid)) {
      context.send("auth.registered-already");
      return;
    }
    String password = context.arg(0);
    if (password.length() < minLength || password.length() > maxLength) {
      context.send("auth.password-length", "min", minLength, "max", maxLength);
      return;
    }
    if (!password.equals(context.arg(1))) {
      context.send("auth.password-mismatch");
      return;
    }
    String ip = ipOf(player);
    auth.register(uuid, password, ip)
        .whenComplete(
            (created, error) ->
                plugin
                    .scheduler()
                    .sync(
                        () -> {
                          if (!player.isOnline()) {
                            return;
                          }
                          if (error != null) {
                            plugin
                                .getLogger()
                                .warning(
                                    "Registration failed for "
                                        + player.getName()
                                        + ": "
                                        + error.getMessage());
                            context.send("general.error");
                            return;
                          }
                          if (created == null || created.isEmpty()) {
                            context.send("auth.registered-already");
                            return;
                          }
                          records.put(uuid, created.get());
                          sessions.put(uuid, new Session(ip, System.currentTimeMillis()));
                          context.send("auth.register-success");
                          celebrate(player, "auth.register-title", "auth.register-subtitle");
                          plugin.notifyAuthenticated(player);
                        }));
  }

  private void login(CommandContext context) {
    Player player = context.player();
    if (!enabled || isAuthenticated(player)) {
      return;
    }
    if (context.argCount() != 1) {
      context.send("auth.usage-login");
      return;
    }
    UUID uuid = player.getUniqueId();
    if (loading.contains(uuid)) {
      context.send("general.data-loading");
      return;
    }
    String lockKey = uuid + "|" + ipOf(player);
    long locked = lockedUntil.getOrDefault(lockKey, 0L);
    if (locked > System.currentTimeMillis()) {
      long minutes = (locked - System.currentTimeMillis() + 59_999L) / 60_000L;
      context.send("auth.locked", "minutes", minutes);
      return;
    }
    AuthRecord record = records.get(uuid);
    if (record == null) {
      context.send("auth.not-registered");
      promptRegister(player);
      return;
    }
    String password = context.arg(0);
    auth.verifyAsync(password, record)
        .whenComplete(
            (valid, error) ->
                plugin
                    .scheduler()
                    .sync(
                        () -> {
                          if (!player.isOnline()) {
                            return;
                          }
                          if (error != null) {
                            plugin.messages().send(player, "general.error");
                            return;
                          }
                          if (!Boolean.TRUE.equals(valid)) {
                            int count = attempts.merge(lockKey, 1, Integer::sum);
                            if (count >= maxAttempts) {
                              lockedUntil.put(lockKey, System.currentTimeMillis() + lockoutMillis);
                              attempts.remove(lockKey);
                              plugin
                                  .messages()
                                  .send(player, "auth.lockout", "attempts", maxAttempts);
                            } else {
                              plugin
                                  .messages()
                                  .send(
                                      player,
                                      "auth.wrong-password",
                                      "remaining",
                                      maxAttempts - count);
                            }
                            return;
                          }
                          attempts.remove(lockKey);
                          lockedUntil.remove(lockKey);
                          String ip = ipOf(player);
                          sessions.put(uuid, new Session(ip, System.currentTimeMillis()));
                          auth.recordLogin(uuid, ip);
                          plugin.messages().send(player, "auth.login-success");
                          celebrate(player, "auth.login-title", "auth.login-subtitle");
                          plugin.notifyAuthenticated(player);
                        }));
  }

  private void remind() {
    if (!enabled) {
      return;
    }
    for (Player player : Bukkit.getOnlinePlayers()) {
      if (isAuthenticated(player) || loading.contains(player.getUniqueId())) {
        continue;
      }
      // Periodic reminder stays light: an action bar line, not chat spam.
      if (records.containsKey(player.getUniqueId())) {
        plugin.messages().sendActionBar(player, "auth.login-prompt");
      } else {
        plugin.messages().sendActionBar(player, "auth.register-prompt");
      }
    }
  }

  private void prompt(Player player) {
    if (loading.contains(player.getUniqueId())) {
      return;
    }
    if (records.containsKey(player.getUniqueId())) {
      promptLogin(player);
    } else {
      promptRegister(player);
    }
  }

  private void promptRegister(Player player) {
    plugin.messages().send(player, "auth.register-prompt");
    plugin
        .messages()
        .sendTitle(player, "auth.register-prompt-title", "auth.register-prompt-subtitle");
    plugin.messages().sendActionBar(player, "auth.register-prompt");
    plugin.feedback().sound(player, com.fracturedsmp.core.config.SoundProfile.Event.NOTIFICATION);
  }

  private void promptLogin(Player player) {
    plugin.messages().send(player, "auth.login-prompt");
    plugin.messages().sendTitle(player, "auth.login-prompt-title", "auth.login-prompt-subtitle");
    plugin.messages().sendActionBar(player, "auth.login-prompt");
    plugin.feedback().sound(player, com.fracturedsmp.core.config.SoundProfile.Event.NOTIFICATION);
  }

  private void celebrate(Player player, String titleKey, String subtitleKey) {
    if (!animations) {
      return;
    }
    plugin.feedback().sound(player, SoundProfile.Event.SUCCESS);
    plugin.messages().sendTitle(player, titleKey, subtitleKey);
  }

  private String ipOf(Player player) {
    if (player.getAddress() == null || player.getAddress().getAddress() == null) {
      return "";
    }
    return player.getAddress().getAddress().getHostAddress();
  }
}
