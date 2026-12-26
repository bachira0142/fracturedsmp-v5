package com.fracturedsmp.modules.auth;

import com.fracturedsmp.core.config.SoundProfile;
import com.fracturedsmp.core.module.ModuleManager;
import com.fracturedsmp.core.security.AuditService;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.modules.auth.AuthService.AuthRecord;
import com.fracturedsmp.modules.factions.FactionService;
import com.fracturedsmp.storage.DatabaseManager;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.sql.SQLException;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Plugin-owned /register and /login system ported from FracturedSMP v3.
 * Supports PBKDF2 hashing, IP-bound session windows, lockout protection, and full pre-auth gating.
 */
public final class AuthModule implements Listener {
    private record Session(String ip, long loginAtMillis) {}

    private static final Set<String> ALLOWED_COMMANDS = Set.of("login", "register", "l", "reg");

    private final Plugin plugin;
    private final ModuleManager modules;
    private final AuthService auth;
    private final SoundProfile sounds;
    private final AuditService audit;
    private final File file;
    private FactionService factions;

    private final Map<UUID, Session> sessions = new ConcurrentHashMap<>();
    private final Map<UUID, AuthRecord> records = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> attempts = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lockedUntil = new ConcurrentHashMap<>();
    private BukkitTask reminderTask;

    private volatile boolean enabled = true;
    private volatile long sessionTimeoutMillis = 5L * 60_000L;
    private volatile int minLength = 4;
    private volatile int maxLength = 32;
    private volatile int maxAttempts = 5;
    private volatile long lockoutMillis = 5L * 60_000L;
    private volatile boolean animations = true;

    public AuthModule(Plugin plugin, DatabaseManager db, ModuleManager modules, SoundProfile sounds, AuditService audit) {
        this.plugin = plugin;
        this.modules = modules;
        this.auth = new AuthService(db);
        this.sounds = sounds;
        this.audit = audit;
        this.file = new File(plugin.getDataFolder(), "auth.yml");
    }

    public void setFactions(FactionService factions) { this.factions = factions; }

    public void reload() {
        if (!file.exists()) {
            plugin.saveResource("auth.yml", false);
        }
        YamlConfiguration yml = YamlConfiguration.loadConfiguration(file);
        this.enabled = modules.isEnabled("auth") && yml.getBoolean("enabled", true);
        this.sessionTimeoutMillis = Math.max(1, yml.getInt("session-timeout-minutes", 5)) * 60_000L;
        this.minLength = Math.max(1, yml.getInt("password.min-length", 4));
        this.maxLength = Math.max(minLength, yml.getInt("password.max-length", 32));
        this.maxAttempts = Math.max(1, yml.getInt("max-login-attempts", 5));
        this.lockoutMillis = Math.max(1, yml.getInt("lockout-minutes", 5)) * 60_000L;
        this.animations = yml.getBoolean("animations", true);
    }

    public void start() {
        if (reminderTask != null) {
            reminderTask.cancel();
        }
        reminderTask = Bukkit.getScheduler().runTaskTimer(plugin, this::remind, 100L, 100L);
    }

    public void shutdown() {
        if (reminderTask != null) {
            reminderTask.cancel();
            reminderTask = null;
        }
        sessions.clear();
        records.clear();
        attempts.clear();
        lockedUntil.clear();
    }

    public boolean isEnabled() {
        return enabled && modules.isEnabled("auth");
    }

    public boolean isAuthenticated(Player player) {
        if (player == null || !isEnabled()) {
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
        sessions.put(player.getUniqueId(), new Session(session.ip(), System.currentTimeMillis()));
        return true;
    }

    public boolean isRegisteredCached(UUID uuid) {
        return records.containsKey(uuid);
    }

    public void handleRegister(Player player, String[] args) {
        if (!isEnabled()) {
            player.sendMessage(GuiTheme.mm(GuiTheme.MUTED + "Built-in authentication is currently disabled."));
            return;
        }
        if (isAuthenticated(player)) {
            player.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "You are already logged in."));
            return;
        }
        if (args.length != 2) {
            player.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Usage: /register <password> <confirmPassword>"));
            return;
        }
        UUID uuid = player.getUniqueId();
        if (records.containsKey(uuid)) {
            player.sendMessage(GuiTheme.mm(GuiTheme.GOLD + "You are already registered. Use <white>/login <password></white>."));
            return;
        }
        String password = args[0];
        if (password.length() < minLength || password.length() > maxLength) {
            player.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Password must be between " + minLength + " and " + maxLength + " characters."));
            return;
        }
        if (!password.equals(args[1])) {
            player.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Passwords do not match."));
            return;
        }

        String ip = ipOf(player);
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                AuthRecord created = auth.register(uuid, password, ip);
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (!player.isOnline()) return;
                    records.put(uuid, created);
                    sessions.put(uuid, new Session(ip, System.currentTimeMillis()));
                    player.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "✔ Account registered and logged in!"));
                    celebrate(player, GuiTheme.SUCCESS + "<bold>REGISTERED!</bold>", GuiTheme.MUTED + "Welcome to FracturedSMP");
                    audit.log(player.getName(), "AUTH_REGISTER", "Registered from " + ip);
                    if (factions != null && !factions.hasClan(uuid)) Bukkit.getScheduler().runTaskLater(plugin, () -> factions.promptClanSelection(player, true), 15L);
                });
            } catch (SQLException e) {
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (player.isOnline()) {
                        player.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Could not register right now: " + e.getMessage()));
                    }
                });
            }
        });
    }

    public void handleLogin(Player player, String[] args) {
        if (!isEnabled()) {
            player.sendMessage(GuiTheme.mm(GuiTheme.MUTED + "Built-in authentication is currently disabled."));
            return;
        }
        if (isAuthenticated(player)) {
            player.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "You are already logged in."));
            return;
        }
        if (args.length != 1) {
            player.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Usage: /login <password>"));
            return;
        }
        UUID uuid = player.getUniqueId();
        long locked = lockedUntil.getOrDefault(uuid, 0L);
        if (locked > System.currentTimeMillis()) {
            long minutes = (locked - System.currentTimeMillis() + 59_999L) / 60_000L;
            player.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Too many failed attempts. Try again in " + minutes + " minute(s)."));
            return;
        }
        AuthRecord record = records.get(uuid);
        if (record == null) {
            player.sendMessage(GuiTheme.mm(GuiTheme.GOLD + "You are not registered yet. Use <white>/register <password> <password></white>."));
            promptRegister(player);
            return;
        }
        String candidate = args[0];
        String ip = ipOf(player);
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            boolean valid = auth.verify(candidate, record);
            if (!valid) {
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (!player.isOnline()) return;
                    int count = attempts.merge(uuid, 1, Integer::sum);
                    sounds.play(player, SoundProfile.Cue.ERROR);
                    if (count >= maxAttempts) {
                        lockedUntil.put(uuid, System.currentTimeMillis() + lockoutMillis);
                        attempts.remove(uuid);
                        player.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Locked out after " + maxAttempts + " failed login attempts."));
                    } else {
                        player.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Incorrect password. Remaining attempts: <white>" + (maxAttempts - count) + "</white>."));
                    }
                });
                return;
            }
            try {
                auth.recordLogin(uuid, ip);
            } catch (SQLException ignored) {}
            AuthRecord refreshed = new AuthRecord(record.passwordHash(), record.salt(), record.registeredAt(), ip, System.currentTimeMillis());
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (!player.isOnline()) return;
                attempts.remove(uuid);
                lockedUntil.remove(uuid);
                records.put(uuid, refreshed);
                sessions.put(uuid, new Session(ip, System.currentTimeMillis()));
                player.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "✔ Logged in successfully!"));
                celebrate(player, GuiTheme.SUCCESS + "<bold>LOGGED IN</bold>", GuiTheme.MUTED + "Welcome back to FracturedSMP");
                if (factions != null && !factions.hasClan(uuid)) Bukkit.getScheduler().runTaskLater(plugin, () -> factions.promptClanSelection(player, true), 15L);
            });
        });
    }

    public boolean resetPlayer(UUID targetUuid, String actorName) {
        sessions.remove(targetUuid);
        records.remove(targetUuid);
        attempts.remove(targetUuid);
        lockedUntil.remove(targetUuid);
        try {
            boolean ok = auth.resetAccount(targetUuid);
            if (ok) {
                audit.log(actorName, "AUTH_RESET", "Reset auth record for " + targetUuid);
            }
            return ok;
        } catch (SQLException e) {
            return false;
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        if (!isEnabled()) return;
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();
        String ip = ipOf(player);
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                Optional<AuthRecord> loaded = auth.load(uuid);
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (!player.isOnline()) return;
                    loaded.ifPresent(value -> records.put(uuid, value));
                    if (loaded.isEmpty()) {
                        promptRegister(player);
                        player.sendMessage(GuiTheme.mm(GuiTheme.PRIMARY + "<bold>AUTH</bold> <#475569>» " + GuiTheme.GOLD + "Please register using <white>/register <password> <password></white>."));
                        return;
                    }
                    AuthRecord value = loaded.get();
                    if (ip.equals(value.lastIp()) && System.currentTimeMillis() - value.lastLoginAt() <= sessionTimeoutMillis) {
                        sessions.put(uuid, new Session(ip, System.currentTimeMillis()));
                        player.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "✔ Session restored automatically!"));
                        celebrate(player, GuiTheme.PRIMARY + "<bold>WELCOME BACK</bold>", GuiTheme.MUTED + "Session restored");
                        if (factions != null && !factions.hasClan(uuid)) Bukkit.getScheduler().runTaskLater(plugin, () -> factions.promptClanSelection(player, true), 15L);
                    } else {
                        promptLogin(player);
                        player.sendMessage(GuiTheme.mm(GuiTheme.PRIMARY + "<bold>AUTH</bold> <#475569>» " + GuiTheme.GOLD + "Please log in using <white>/login <password></white>."));
                    }
                });
            } catch (SQLException e) {
                plugin.getLogger().warning("Auth load failed for " + player.getName() + ": " + e.getMessage());
            }
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        sessions.remove(uuid);
        records.remove(uuid);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onCommand(PlayerCommandPreprocessEvent event) {
        if (isEnabled() && !isAuthenticated(event.getPlayer())) {
            String command = event.getMessage().substring(1).split("\\s+")[0].toLowerCase(Locale.ROOT);
            int colon = command.indexOf(':');
            if (colon >= 0) {
                command = command.substring(colon + 1);
            }
            if (!ALLOWED_COMMANDS.contains(command)) {
                event.setCancelled(true);
                prompt(event.getPlayer());
            }
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncChatEvent event) {
        if (isEnabled() && !isAuthenticated(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onMove(PlayerMoveEvent event) {
        if (!isEnabled() || isAuthenticated(event.getPlayer())) return;
        if (event.getTo() != null && (event.getFrom().getBlockX() != event.getTo().getBlockX()
                || event.getFrom().getBlockY() != event.getTo().getBlockY()
                || event.getFrom().getBlockZ() != event.getTo().getBlockZ())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteract(PlayerInteractEvent event) {
        if (isEnabled() && !isAuthenticated(event.getPlayer())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDamage(EntityDamageEvent event) {
        if (isEnabled() && event.getEntity() instanceof Player p && !isAuthenticated(p)) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDamageByEntity(EntityDamageByEntityEvent event) {
        if (!isEnabled()) return;
        if (event.getDamager() instanceof Player p && !isAuthenticated(p)) event.setCancelled(true);
        if (event.getEntity() instanceof Player p && !isAuthenticated(p)) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPickup(EntityPickupItemEvent event) {
        if (isEnabled() && event.getEntity() instanceof Player p && !isAuthenticated(p)) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onBlockBreak(BlockBreakEvent event) {
        if (isEnabled() && !isAuthenticated(event.getPlayer())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onBlockPlace(BlockPlaceEvent event) {
        if (isEnabled() && !isAuthenticated(event.getPlayer())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDrop(PlayerDropItemEvent event) {
        if (isEnabled() && !isAuthenticated(event.getPlayer())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInventoryClick(InventoryClickEvent event) {
        if (isEnabled() && event.getWhoClicked() instanceof Player p && !isAuthenticated(p)) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInventoryDrag(InventoryDragEvent event) {
        if (isEnabled() && event.getWhoClicked() instanceof Player p && !isAuthenticated(p)) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onConsume(PlayerItemConsumeEvent event) {
        if (isEnabled() && !isAuthenticated(event.getPlayer())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onSwap(PlayerSwapHandItemsEvent event) {
        if (isEnabled() && !isAuthenticated(event.getPlayer())) event.setCancelled(true);
    }

    private void remind() {
        if (!isEnabled()) return;
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (!isAuthenticated(player)) {
                prompt(player);
            }
        }
    }

    private void prompt(Player player) {
        if (records.containsKey(player.getUniqueId())) {
            promptLogin(player);
        } else {
            promptRegister(player);
        }
    }

    private void promptRegister(Player player) {
        player.sendActionBar(GuiTheme.mm(GuiTheme.GOLD + "Use <white>/register <password> <password></white> to play"));
    }

    private void promptLogin(Player player) {
        player.sendActionBar(GuiTheme.mm(GuiTheme.GOLD + "Use <white>/login <password></white> to unlock your account"));
    }

    private void celebrate(Player player, String titleMm, String subtitleMm) {
        if (!animations) return;
        sounds.play(player, SoundProfile.Cue.SUCCESS);
        player.showTitle(Title.title(GuiTheme.mm(titleMm), GuiTheme.mm(subtitleMm)));
    }

    private String ipOf(Player player) {
        if (player.getAddress() == null || player.getAddress().getAddress() == null) {
            return "";
        }
        return player.getAddress().getAddress().getHostAddress();
    }
}
