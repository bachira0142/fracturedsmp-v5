package com.fracturedsmp.modules.settings;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.command.CommandContext;
import com.fracturedsmp.core.command.CommandSpec;
import com.fracturedsmp.core.module.AbstractModule;
import com.fracturedsmp.core.module.ModuleInfo;
import com.fracturedsmp.core.permission.PermissionNodes;
import com.fracturedsmp.core.player.PlayerData;
import com.fracturedsmp.core.role.Role;
import com.fracturedsmp.core.role.RoleConfig;
import com.fracturedsmp.util.ChatGuard;
import com.fracturedsmp.util.TeleportWarmup;
import com.fracturedsmp.util.Text;
import io.papermc.paper.event.player.AsyncChatEvent;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

/** Settings menu, chat formatting, private messages and teleport requests. */
public final class SettingsModule extends AbstractModule implements Listener {
  private record TpRequest(UUID requester, String requesterName, long expiresAt, boolean here) {}

  private final Map<UUID, UUID> lastMessagePartner = new ConcurrentHashMap<>();
  private final Map<UUID, Map<UUID, TpRequest>> incomingRequests = new ConcurrentHashMap<>();
  private final Map<UUID, Long> mutedUntil = new ConcurrentHashMap<>();
  private final Map<UUID, Long> lastChatAt = new ConcurrentHashMap<>();
  private final Map<UUID, Deque<String>> chatHistory = new ConcurrentHashMap<>();

  public SettingsModule(FracturedSMPPlugin plugin) {
    super(
        plugin,
        new ModuleInfo("settings", "Player Settings", "Preferences, messages and TPA", true));
  }

  @Override
  protected void onEnable() {
    listen(this);
    command(
        CommandSpec.builder("settings")
            .permission(PermissionNodes.SETTINGS_USE)
            .usage("settings")
            .root(context -> new SettingsMenu(plugin).open(context.player()))
            .build());
    command(
        CommandSpec.builder("msg")
            .permission(PermissionNodes.SETTINGS_MSG)
            .usage("msg <player> <message>")
            .fallbackToRoot()
            .root(this::message)
            .completer((sender, args) -> args.size() == 1 ? onlineNames(sender) : List.of())
            .build());
    command(
        CommandSpec.builder("reply")
            .permission(PermissionNodes.SETTINGS_MSG)
            .usage("reply <message>")
            .fallbackToRoot()
            .root(this::reply)
            .build());
    command(
        CommandSpec.builder("tpa")
            .permission(PermissionNodes.TELEPORT_REQUEST)
            .usage("tpa <player>")
            .fallbackToRoot()
            .root(this::tpa)
            .completer((sender, args) -> args.size() == 1 ? onlineNames(sender) : List.of())
            .build());
    command(
        CommandSpec.builder("tpahere")
            .permission(PermissionNodes.TELEPORT_REQUEST)
            .usage("tpahere <player>")
            .fallbackToRoot()
            .root(this::tpahere)
            .completer((sender, args) -> args.size() == 1 ? onlineNames(sender) : List.of())
            .build());
    command(
        CommandSpec.builder("tpaccept")
            .permission(PermissionNodes.TELEPORT_REQUEST)
            .usage("tpaccept [player]")
            .fallbackToRoot()
            .root(this::accept)
            .completer(
                (sender, args) ->
                    args.size() == 1
                        ? incomingRequests
                            .getOrDefault(
                                sender instanceof Player p ? p.getUniqueId() : null, Map.of())
                            .values()
                            .stream()
                            .map(TpRequest::requesterName)
                            .toList()
                        : List.of())
            .build());
    command(
        CommandSpec.builder("tpdeny")
            .permission(PermissionNodes.TELEPORT_REQUEST)
            .usage("tpdeny [player]")
            .fallbackToRoot()
            .root(this::deny)
            .completer(
                (sender, args) ->
                    args.size() == 1
                        ? incomingRequests
                            .getOrDefault(
                                sender instanceof Player p ? p.getUniqueId() : null, Map.of())
                            .values()
                            .stream()
                            .map(TpRequest::requesterName)
                            .toList()
                        : List.of())
            .build());
    command(
        CommandSpec.builder("mute")
            .permission(PermissionNodes.CHAT_MUTE)
            .consoleAllowed()
            .usage("mute <player> [minutes] [reason]")
            .fallbackToRoot()
            .root(this::mute)
            .completer((sender, args) -> args.size() == 1 ? onlineNames(sender) : List.of())
            .build());
    command(
        CommandSpec.builder("unmute")
            .permission(PermissionNodes.CHAT_MUTE)
            .consoleAllowed()
            .usage("unmute <player>")
            .fallbackToRoot()
            .root(this::unmute)
            .completer((sender, args) -> args.size() == 1 ? onlineNames(sender) : List.of())
            .build());
  }

  @Override
  protected void onDisable() {
    lastMessagePartner.clear();
    incomingRequests.clear();
    mutedUntil.clear();
    lastChatAt.clear();
    chatHistory.clear();
  }

  private void mute(CommandContext context) {
    context.requireArgs(1);
    Player target = plugin.vanish().findVisiblePlayer(context.sender(), context.arg(0));
    if (target == null) {
      context.send("general.offline-player", "player", context.arg(0));
      return;
    }
    if (plugin.permissions().has(target, PermissionNodes.CHAT_MUTE_EXEMPT)) {
      context.send("chat.cannot-mute");
      return;
    }
    int minutes = plugin.config().getInt("chat.mute.default-minutes", 30);
    int argIndex = 1;
    if (context.argCount() >= 2) {
      try {
        minutes = Math.max(1, Integer.parseInt(context.arg(1)));
        argIndex = 2;
      } catch (NumberFormatException ignored) {
        minutes = plugin.config().getInt("chat.mute.default-minutes", 30);
      }
    }
    String reason = argIndex < context.argCount() ? context.joinArgs(argIndex) : "";
    long until = System.currentTimeMillis() + minutes * 60_000L;
    mutedUntil.put(target.getUniqueId(), until);
    context.send("chat.mute-confirm", "player", target.getName(), "minutes", minutes);
    if (plugin.config().getBoolean("chat.mute.notify", true)) {
      plugin.messages().send(target, "chat.muted-notify", "minutes", minutes);
    }
    plugin.audit().record(context.sender(), "chat_mute", target.getName(), minutes + "m " + reason);
  }

  private void unmute(CommandContext context) {
    context.requireArgs(1);
    Player target = plugin.vanish().findVisiblePlayer(context.sender(), context.arg(0));
    if (target == null) {
      context.send("general.offline-player", "player", context.arg(0));
      return;
    }
    if (mutedUntil.remove(target.getUniqueId()) == null) {
      context.send("chat.not-muted", "player", target.getName());
      return;
    }
    context.send("chat.unmute-confirm", "player", target.getName());
    if (plugin.config().getBoolean("chat.mute.notify", true)) {
      plugin.messages().send(target, "chat.unmuted-notify");
    }
    plugin.audit().record(context.sender(), "chat_unmute", target.getName(), "");
  }

  private boolean moderationChatCheck(AsyncChatEvent event, String plainMessage) {
    Player source = event.getPlayer();
    Long muted = mutedUntil.get(source.getUniqueId());
    if (muted != null) {
      if (muted > System.currentTimeMillis()) {
        event.setCancelled(true);
        long minutes = Math.max(1, (muted - System.currentTimeMillis() + 59_999L) / 60_000L);
        plugin
            .scheduler()
            .sync(() -> plugin.messages().send(source, "chat.muted-until", "minutes", minutes));
        return true;
      }
      mutedUntil.remove(source.getUniqueId());
    }
    int maxLength = plugin.config().getInt("chat.max-length", 256);
    if (ChatGuard.tooLong(plainMessage, maxLength)) {
      event.setCancelled(true);
      plugin
          .scheduler()
          .sync(() -> plugin.messages().send(source, "chat.too-long", "max", maxLength));
      return true;
    }
    long now = System.currentTimeMillis();
    if (plugin.config().getBoolean("chat.spam.enabled", true)) {
      long minInterval = plugin.config().getLong("chat.spam.min-interval-millis", 1500L);
      Long last = lastChatAt.get(source.getUniqueId());
      if (last != null && now - last < minInterval) {
        event.setCancelled(true);
        plugin.scheduler().sync(() -> plugin.messages().send(source, "chat.spam"));
        return true;
      }
    }
    int historySize = Math.max(1, plugin.config().getInt("chat.repeat.history-size", 5));
    Deque<String> history =
        chatHistory.computeIfAbsent(source.getUniqueId(), ignored -> new ArrayDeque<>());
    if (plugin.config().getBoolean("chat.repeat.enabled", true)) {
      double threshold = plugin.config().getDouble("chat.repeat.similarity-threshold", 0.85);
      if (ChatGuard.isRepeat(new java.util.ArrayList<>(history), plainMessage, threshold)) {
        event.setCancelled(true);
        plugin.scheduler().sync(() -> plugin.messages().send(source, "chat.repeat"));
        return true;
      }
    }
    history.addLast(plainMessage);
    while (history.size() > historySize) {
      history.removeFirst();
    }
    lastChatAt.put(source.getUniqueId(), now);
    return false;
  }

  private List<String> onlineNames(org.bukkit.command.CommandSender sender) {
    return plugin.vanish().visibleOnlineNames(sender);
  }

  private void message(CommandContext context) {
    context.requireArgs(2);
    Player sender = context.playerOrFail();
    String targetName = context.arg(0);
    Player target = plugin.vanish().findVisiblePlayer(sender, targetName);
    if (target == null) {
      context.send("msg.no-recipient");
      return;
    }
    if (!rateLimit(sender)) {
      return;
    }
    if (!acceptsMessages(target)) {
      context.send("settings.closed-messages");
      return;
    }
    String body = Text.sanitizePlain(context.joinArgs(1), 256);
    if (body.isEmpty()) {
      context.send("input.empty");
      return;
    }
    deliver(sender, target, body);
  }

  private void reply(CommandContext context) {
    context.requireArgs(1);
    Player sender = context.playerOrFail();
    UUID targetId = lastMessagePartner.get(sender.getUniqueId());
    if (targetId == null) {
      context.send("msg.reply-none");
      return;
    }
    Player target = Bukkit.getPlayer(targetId);
    if (target == null || !plugin.vanish().canSee(sender, target)) {
      context.send("msg.no-recipient");
      return;
    }
    if (!rateLimit(sender)) {
      return;
    }
    if (!acceptsMessages(target)) {
      context.send("settings.closed-messages");
      return;
    }
    String body = Text.sanitizePlain(context.joinArgs(0), 256);
    if (body.isEmpty()) {
      context.send("input.empty");
      return;
    }
    deliver(sender, target, body);
  }

  private boolean rateLimit(Player player, String bucket) {
    if (plugin.permissions().isStaff(player) && plugin.config().staffRateLimitBypass()) {
      return true;
    }
    return plugin
        .rateLimiter()
        .tryAcquire(
            bucket + ":" + player.getUniqueId(),
            plugin.config().getInt("security.rate-limit.chat.limit", 4),
            Math.max(1, plugin.config().getLong("security.rate-limit.chat.window-seconds", 5))
                * 1000L);
  }

  private boolean rateLimit(Player player) {
    return rateLimit(player, "msg");
  }

  private boolean acceptsMessages(Player player) {
    return plugin
        .playerService()
        .get(player.getUniqueId())
        .map(data -> data.settings().privateMessages())
        .orElse(true);
  }

  private void deliver(Player sender, Player target, String body) {
    plugin.messages().send(sender, "msg.sent", "target", target.getName(), "message", body);
    plugin.feedback().notify(target, "msg.received", "sender", sender.getName(), "message", body);
    lastMessagePartner.put(sender.getUniqueId(), target.getUniqueId());
    lastMessagePartner.put(target.getUniqueId(), sender.getUniqueId());
  }

  private void tpa(CommandContext context) {
    handleTpa(context, false);
  }

  private void tpahere(CommandContext context) {
    handleTpa(context, true);
  }

  private void handleTpa(CommandContext context, boolean here) {
    context.requireArgs(1);
    Player sender = context.playerOrFail();
    Player target = plugin.vanish().findVisiblePlayer(sender, context.arg(0));
    if (target == null) {
      context.send("general.offline-player", "player", context.arg(0));
      return;
    }
    if (target.equals(sender)) {
      context.send("tpa.self");
      return;
    }
    if (!enabled(sender, true) || !enabled(target, true)) {
      context.send("settings.closed-tpa");
      return;
    }
    if (!(plugin.permissions().isStaff(sender) && plugin.config().staffRateLimitBypass())
        && !plugin
            .rateLimiter()
            .tryAcquire(
                "tpa:" + sender.getUniqueId(),
                plugin.config().getInt("security.rate-limit.commands.limit", 8),
                Math.max(
                        1,
                        plugin.config().getLong("security.rate-limit.commands.window-seconds", 5))
                    * 1000L)) {
      context.send("command.rate-limited");
      return;
    }
    long expiresAt =
        System.currentTimeMillis()
            + Math.max(5, plugin.config().getInt("settings.tpa-expire-seconds", 60)) * 1000L;
    incomingRequests
        .computeIfAbsent(target.getUniqueId(), ignored -> new ConcurrentHashMap<>())
        .put(
            sender.getUniqueId(),
            new TpRequest(sender.getUniqueId(), sender.getName(), expiresAt, here));
    if (here) {
      context.send("tpa.sent-here", "player", target.getName());
      plugin.messages().send(target, "tpa.received-here", "player", sender.getName());
    } else {
      context.send("tpa.sent", "player", target.getName());
      plugin.messages().send(target, "tpa.received", "player", sender.getName());
    }
    plugin.feedback().sound(target, com.fracturedsmp.core.config.SoundProfile.Event.NOTIFICATION);
  }

  private void accept(CommandContext context) {
    Player target = context.playerOrFail();
    Optional<TpRequest> request =
        takeRequest(target, context.argCount() == 0 ? null : context.arg(0));
    if (request.isEmpty()) {
      context.send("tpa.none");
      return;
    }
    Player requester = Bukkit.getPlayer(request.get().requester());
    if (requester == null) {
      context.send("msg.no-recipient");
      return;
    }
    if (!enabled(target, true)) {
      context.send("settings.closed-tpa");
      return;
    }
    context.send("tpa.accepted");
    plugin.messages().send(requester, "tpa.accepted-target", "player", target.getName());
    if (request.get().here()) {
      plugin
          .teleport()
          .start(target, requester.getLocation(), TeleportWarmup.getDelay(plugin), null, null);
    } else {
      plugin
          .teleport()
          .start(requester, target.getLocation(), TeleportWarmup.getDelay(plugin), null, null);
    }
  }

  private void deny(CommandContext context) {
    Player target = context.playerOrFail();
    Optional<TpRequest> request =
        takeRequest(target, context.argCount() == 0 ? null : context.arg(0));
    if (request.isEmpty()) {
      context.send("tpa.none");
      return;
    }
    context.send("tpa.denied");
    Player requester = Bukkit.getPlayer(request.get().requester());
    if (requester != null) {
      plugin.messages().send(requester, "tpa.denied-target", "player", target.getName());
    }
  }

  private Optional<TpRequest> takeRequest(Player target, String requesterName) {
    Map<UUID, TpRequest> requests = incomingRequests.get(target.getUniqueId());
    if (requests == null || requests.isEmpty()) {
      return Optional.empty();
    }
    long now = System.currentTimeMillis();
    requests.values().removeIf(request -> request.expiresAt() <= now);
    if (requests.isEmpty()) {
      incomingRequests.remove(target.getUniqueId());
      return Optional.empty();
    }
    TpRequest found = null;
    if (requesterName == null) {
      found = requests.values().stream().findFirst().orElse(null);
    } else {
      for (TpRequest request : requests.values()) {
        if (request.requesterName().equalsIgnoreCase(requesterName)) {
          found = request;
          break;
        }
      }
    }
    if (found != null) {
      requests.remove(found.requester());
      if (requests.isEmpty()) {
        incomingRequests.remove(target.getUniqueId());
      }
    }
    return Optional.ofNullable(found);
  }

  private boolean enabled(Player player, boolean teleportRequests) {
    if (!teleportRequests) {
      return true;
    }
    return plugin
        .playerService()
        .get(player.getUniqueId())
        .map(PlayerData::settings)
        .map(settings -> settings.teleportRequests())
        .orElse(true);
  }

  @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
  public void onChat(AsyncChatEvent event) {
    Player source = event.getPlayer();
    String plainMessage = PlainTextComponentSerializer.plainText().serialize(event.message());
    if (moderationChatCheck(event, plainMessage)) {
      return;
    }
    if (!rateLimit(source, "chat")) {
      event.setCancelled(true);
      plugin.scheduler().sync(() -> plugin.messages().send(source, "command.rate-limited"));
      return;
    }
    String format =
        plugin
            .config()
            .getString(
                "settings.chat-format", "{team}{tag}{player} <dark_gray>></dark_gray> {message}");
    String escapedMessage = Text.escape(plainMessage);
    String playerName = Text.escape(source.getName());
    RoleConfig roleConfig = plugin.roles().config();
    Role primaryRole = null;
    int highestPriority = 0;
    for (Role role : plugin.roles().roles(source.getUniqueId())) {
      int priority = roleConfig.priority(role);
      if (priority > highestPriority) {
        highestPriority = priority;
        primaryRole = role;
      }
    }
    String roleId = primaryRole == null ? "member" : primaryRole.id();
    String mmColor =
        plugin.config().getString("settings.role-colors." + roleId, roleColor(primaryRole));
    if (source.isOp() && primaryRole != Role.LEADER && primaryRole != Role.CO_OWNER) {
      mmColor = "red";
    }
    String messageColor = plugin.config().getString("settings.message-colors." + roleId, "white");
    String tag = plugin.config().getString("settings.role-tags." + roleId, "");
    if (tag.isBlank() && primaryRole != null && primaryRole != Role.MEMBER) {
      tag = roleConfig.prefix(primaryRole);
    }
    String displayName = playerName;

    // Per-player overrides live under settings.custom-chat.<name> so the owner's tag is data,
    // never hardcoded in Java. Falls back to the documented vsad_ defaults on older configs.
    org.bukkit.configuration.ConfigurationSection customSection =
        plugin.config().getSection("settings.custom-chat");
    org.bukkit.configuration.ConfigurationSection custom = null;
    if (customSection != null) {
      for (String key : customSection.getKeys(false)) {
        if (key.equalsIgnoreCase(source.getName())) {
          custom = customSection.getConfigurationSection(key);
          break;
        }
      }
    }
    if (custom != null) {
      displayName = Text.escape(custom.getString("display-name", source.getName()));
      tag = custom.getString("tag", tag);
      mmColor = custom.getString("name-color", mmColor);
      messageColor = custom.getString("message-color", messageColor);
    } else if (customSection == null && source.getName().equalsIgnoreCase("vsad_")) {
      displayName = "Vsad";
      tag = "<gradient:#000000:#ffffff>[Leader]</gradient>";
      mmColor = "gold";
      messageColor = "light_purple";
    }
    if (!tag.isBlank() && !tag.endsWith(" ")) {
      tag = tag + " ";
    }
    String teamTag = "";
    var clans =
        plugin
            .moduleManager()
            .module("clans")
            .filter(com.fracturedsmp.modules.clans.ClanModule.class::isInstance)
            .map(com.fracturedsmp.modules.clans.ClanModule.class::cast);
    if (clans.isPresent()) {
      var clan = clans.get().getPlayerClan(source.getUniqueId());
      if (clan.isPresent()) {
        var clanValue = clan.get();
        String colorOpen = clanValue.color == null ? "<gold>" : clanValue.color.openTag();
        String colorClose = clanValue.color == null ? "</gold>" : clanValue.color.closeTag();
        teamTag = colorOpen + "[" + Text.escape(clanValue.displayName) + "]" + colorClose + " ";
      }
    }
    String coloredName = "<" + mmColor + ">" + displayName + "</" + mmColor + ">";
    String coloredMessage = "<" + messageColor + ">" + escapedMessage + "</" + messageColor + ">";
    String template =
        format
            .replace("{team}", teamTag)
            .replace("{tag}", tag)
            .replace("{player}", coloredName)
            .replace("{message}", coloredMessage);
    Component rendered = Text.parse(template);
    event.renderer((chatSource, viewerName, message, viewer) -> rendered);
    event
        .viewers()
        .removeIf(
            audience ->
                audience instanceof Player viewer
                    && !viewer.equals(source)
                    && plugin
                        .playerService()
                        .get(viewer.getUniqueId())
                        .map(data -> !data.settings().showOtherChat())
                        .orElse(false));
  }

  @EventHandler
  public void onQuit(PlayerQuitEvent event) {
    UUID uuid = event.getPlayer().getUniqueId();
    lastMessagePartner.remove(uuid);
    lastChatAt.remove(uuid);
    chatHistory.remove(uuid);
    for (Map<UUID, TpRequest> requests : incomingRequests.values()) {
      requests.remove(uuid);
    }
    incomingRequests.remove(uuid);
    Iterator<Map.Entry<UUID, Map<UUID, TpRequest>>> iterator =
        incomingRequests.entrySet().iterator();
    while (iterator.hasNext()) {
      if (iterator.next().getValue().isEmpty()) {
        iterator.remove();
      }
    }
  }

  private String roleColor(Role role) {
    return switch (role != null ? role.id() : "") {
      case "leader" -> "gold";
      case "co_owner" -> "light_purple";
      case "admin" -> "red";
      case "moderator" -> "blue";
      case "clan_leader" -> "aqua";
      case "helper" -> "green";
      case "media" -> "light_purple";
      default -> "white";
    };
  }
}
