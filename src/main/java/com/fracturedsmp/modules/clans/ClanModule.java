package com.fracturedsmp.modules.clans;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.command.CommandContext;
import com.fracturedsmp.core.command.CommandSpec;
import com.fracturedsmp.core.command.SubCommand;
import com.fracturedsmp.core.config.SoundProfile;
import com.fracturedsmp.core.moderation.LightBansMutes;
import com.fracturedsmp.core.module.AbstractModule;
import com.fracturedsmp.core.module.ModuleInfo;
import com.fracturedsmp.core.permission.PermissionNodes;
import com.fracturedsmp.core.role.Role;
import com.fracturedsmp.core.security.AuditService;
import com.fracturedsmp.modules.lobby.LobbyModule;
import com.fracturedsmp.storage.StorageProvider;
import com.fracturedsmp.util.ItemBuilder;
import com.fracturedsmp.util.TeleportWarmup;
import com.fracturedsmp.util.Text;
import com.fracturedsmp.util.TimeUtil;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityResurrectEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

/** Clan management: creation, ranks, colours, homes and clan wars. */
public final class ClanModule extends AbstractModule implements Listener {

  /** A clan with its members, ranks and homes. */
  private record PendingInvite(String clanKey, UUID inviter, long expiresAt) {}

  private record PendingWar(String attackerKey, String defenderKey, long expiresAt) {}

  /** One row in the /clanwars menu: an active war or a pending war declaration. */
  /** A dimension assignment from config.yml -> clans.dimensions. */
  private static final List<String> DIMENSION_ORDER = List.of("end", "overworld", "nether");

  private static final List<String> CHANNELS = List.of("civilians", "soldiers", "commanders");

  private final AuditService audit;
  private final StorageProvider storage;
  private final Map<String, Clan> clans = new ConcurrentHashMap<>();
  private final Map<UUID, Clan> playerClans = new ConcurrentHashMap<>();
  private final Map<UUID, PendingInvite> invites = new HashMap<>();
  private final Map<String, War> wars = new HashMap<>();
  private final Map<String, PendingWar> pendingWars = new HashMap<>();
  private final Map<String, String> clanDimension = new ConcurrentHashMap<>();
  private final Map<String, Location> capitals = new ConcurrentHashMap<>();
  private final Map<UUID, LeaderTotemState> totemStates = new ConcurrentHashMap<>();
  private final Map<UUID, Long> leaderCooldownUntil = new ConcurrentHashMap<>();
  private final Set<UUID> totemRecipients = ConcurrentHashMap.newKeySet();
  private final Map<UUID, Long> rtpCooldownUntil = new ConcurrentHashMap<>();
  private final Map<UUID, String> leaderChatView = new ConcurrentHashMap<>();
  private final NamespacedKey totemKey = new NamespacedKey("fracturedsmp", "clan_leader_totem");

  public ClanModule(FracturedSMPPlugin plugin) {
    super(
        plugin,
        new ModuleInfo("clans", "Clans", "Clan management, ranks, colours and homes", true));
    this.audit = plugin.audit();
    this.storage = plugin.storage();
  }

  @Override
  protected void onEnable() {
    load();
    loadConfiguredClans();
    loadCapitalsFromDatabase();
    listen(this);
    registerCommands();
    schedule(this::tickWars, 200L, 200L);
  }

  @Override
  protected void onReload() {
    loadConfiguredClans();
    loadCapitalsFromDatabase();
    for (Player online : Bukkit.getOnlinePlayers()) {
      removeExtraLeaderTotems(online);
    }
  }

  @Override
  protected void onDisable() {
    // Flush active wars so scores and state survive a restart.
    for (War war : new ArrayList<>(wars.values())) {
      saveWar(war);
    }
    clans.clear();
    playerClans.clear();
    invites.clear();
    wars.clear();
    pendingWars.clear();
    clanDimension.clear();
    capitals.clear();
    totemStates.clear();
    leaderChatView.clear();
  }

  // ---------------------------------------------------------------- config clans, capitals

  /** Creates or updates the dimension clans configured in clans.dimensions. */
  private void loadConfiguredClans() {
    clanDimension.clear();
    Set<String> configuredKeys = new HashSet<>();
    for (String dimension : DIMENSION_ORDER) {
      String name = config().getString("clans.dimensions." + dimension + ".clan", "");
      String leaderName = config().getString("clans.dimensions." + dimension + ".leader", "");
      if (leaderName == null || leaderName.isBlank()) {
        leaderName = config().roles().leaderName().orElse("");
      }
      if (name == null || name.isBlank() || leaderName == null || leaderName.isBlank()) {
        if (name != null && !name.isBlank()) {
          plugin
              .getLogger()
              .warning(
                  "Clan dimension "
                      + dimension
                      + ": no leader set and no server Leader in roles.yml; skipped.");
        }
        continue;
      }
      String clanNameProper = Text.sanitizePlain(name, 24);
      String properName = clanNameProper;
      String key = properName.toLowerCase(Locale.ROOT);
      ClanColor color;
      String lowerClanName = clanNameProper.toLowerCase(Locale.ROOT);
      if (lowerClanName.equals("vsaders")) {
        color = ClanColor.BLACK;
      } else if (lowerClanName.equals("arcs")) {
        color = ClanColor.RED;
      } else if (lowerClanName.equals("voidborn")) {
        color = ClanColor.PALE_YELLOW;
      } else {
        color =
            ClanColor.parse(
                config().getString("clans.dimensions." + dimension + ".color", "gold"),
                defaultColour());
      }
      UUID leaderId = resolvePlayerId(leaderName.trim());
      Clan clan = clans.get(key);
      if (clan == null) {
        clan = new Clan(properName, properName, color, leaderId, now());
        clans.put(key, clan);
      }
      clan.displayName = properName;
      clan.color = color;
      Clan previous = playerClans.get(leaderId);
      if (previous != null && previous != clan) {
        previous.members.remove(leaderId);
        previous.ranks.remove(leaderId);
        saveClan(previous);
      }
      if (!clan.createdBy.equals(leaderId)) {
        clan.ranks.remove(leaderId);
        clan.ranks.remove(clan.createdBy);
        clan.createdBy = leaderId;
      }
      if (!clan.members.contains(leaderId)) {
        clan.members.add(leaderId);
      }
      playerClans.put(leaderId, clan);
      clanDimension.put(key, dimension);
      configuredKeys.add(key);
      saveClan(clan);
    }
    if (config().getBoolean("clans.prune-unconfigured", true)) {
      for (Clan existing : new ArrayList<>(clans.values())) {
        if (!configuredKeys.contains(existing.name.toLowerCase(Locale.ROOT))) {
          removeClan(existing);
          plugin
              .getLogger()
              .info("Removed unconfigured clan '" + existing.displayName + "' (clans.dimensions)");
        }
      }
    }
  }

  private UUID resolvePlayerId(String name) {
    Player online = Bukkit.getPlayerExact(name);
    if (online != null) {
      return online.getUniqueId();
    }
    for (Player candidate : Bukkit.getOnlinePlayers()) {
      if (candidate.getName().equalsIgnoreCase(name)) {
        return candidate.getUniqueId();
      }
    }
    return Bukkit.getOfflinePlayer(name).getUniqueId();
  }

  /** Loads clan capitals from the database. Old config.yml values are moved once. */
  private void loadCapitalsFromDatabase() {
    capitals.clear();
    try {
      storage
          .query(
              connection -> {
                Map<String, Location> loaded = new HashMap<>();
                try (PreparedStatement statement =
                        connection.prepareStatement(
                            "SELECT clan_name, world, x, y, z, yaw, pitch FROM clan_capitals");
                    ResultSet result = statement.executeQuery()) {
                  while (result.next()) {
                    String worldName = result.getString("world");
                    World world = Bukkit.getWorld(worldName);
                    if (world == null) {
                      continue;
                    }
                    loaded.put(
                        result.getString("clan_name").toLowerCase(Locale.ROOT),
                        new Location(
                            world,
                            result.getDouble("x"),
                            result.getDouble("y"),
                            result.getDouble("z"),
                            result.getFloat("yaw"),
                            result.getFloat("pitch")));
                  }
                }
                return loaded;
              })
          .join()
          .forEach(capitals::put);
    } catch (RuntimeException exception) {
      plugin.getLogger().warning("Could not load clan capitals: " + exception.getMessage());
    }
    // One-time migration from old config.yml -> clans.capitals.
    ConfigurationSection section = null;
    try {
      section = config().getSection("clans.capitals");
    } catch (RuntimeException ignored) {
      section = null;
    }
    if (section == null || section.getKeys(false).isEmpty()) {
      return;
    }
    for (String key : section.getKeys(false)) {
      ConfigurationSection capital = section.getConfigurationSection(key);
      if (capital == null || capitals.containsKey(key.toLowerCase(Locale.ROOT))) {
        continue;
      }
      World world = Bukkit.getWorld(capital.getString("world", ""));
      if (world == null) {
        continue;
      }
      Location location =
          new Location(
              world,
              capital.getDouble("x"),
              capital.getDouble("y"),
              capital.getDouble("z"),
              (float) capital.getDouble("yaw"),
              (float) capital.getDouble("pitch"));
      capitals.put(key.toLowerCase(Locale.ROOT), location);
      saveCapital(key, location);
    }
  }

  /** Configured clans that are ready for the selection UI, in End, Overworld, Nether order. */
  public List<Clan> selectableClans() {
    List<Clan> result = new ArrayList<>();
    for (String dimension : DIMENSION_ORDER) {
      for (Map.Entry<String, String> entry : clanDimension.entrySet()) {
        if (!entry.getValue().equals(dimension)) {
          continue;
        }
        Clan clan = clans.get(entry.getKey());
        if (clan != null && !clan.createdBy.toString().isEmpty()) {
          result.add(clan);
        }
      }
    }
    return result;
  }

  public String dimensionOf(Clan clan) {
    return clanDimension.get(clan.name.toLowerCase(Locale.ROOT));
  }

  public boolean selectionEnabled() {
    return config().getBoolean("clans.selection.enabled", true);
  }

  /** Called after login/registration. Opens the clan selection UI when one is configured. */
  public void onPlayerAuthenticated(Player player) {
    if (player == null || !player.isOnline()) {
      return;
    }
    if (plugin.moduleManager() != null && !plugin.moduleManager().isEnabled("clans")) {
      return;
    }
    if (!selectionEnabled() || playerClans.containsKey(player.getUniqueId())) {
      return;
    }
    List<Clan> selectable = selectableClans();
    if (selectable.isEmpty()) {
      return;
    }
    plugin
        .scheduler()
        .sync(
            () -> {
              if (player.isOnline() && !playerClans.containsKey(player.getUniqueId())) {
                player.sendTitle(
                    "Select Your Clan", "Choose a clan to begin your journey", 10, 60, 10);
              }
            });
    plugin
        .scheduler()
        .syncLater(
            () -> {
              if (player.isOnline() && !playerClans.containsKey(player.getUniqueId())) {
                new ClanSelectionMenu(plugin, this, selectable).open(player);
              }
            },
            60L);
  }

  @EventHandler
  public void onJoinSelection(PlayerJoinEvent event) {
    reconcileLeaderOnJoin(event.getPlayer());
    removeExtraLeaderTotems(event.getPlayer());
    if (plugin.moduleManager() == null || !plugin.moduleManager().isEnabled("auth")) {
      plugin.scheduler().syncLater(() -> onPlayerAuthenticated(event.getPlayer()), 40L);
    }
  }

  private void reconcileLeaderOnJoin(Player player) {
    if (player == null) {
      return;
    }
    for (String dimension : DIMENSION_ORDER) {
      String leaderName = config().getString("clans.dimensions." + dimension + ".leader", "");
      if (leaderName == null
          || leaderName.isBlank()
          || !leaderName.equalsIgnoreCase(player.getName())) {
        continue;
      }
      String clanName = config().getString("clans.dimensions." + dimension + ".clan", "");
      if (clanName == null || clanName.isBlank()) {
        continue;
      }
      Clan clan = clans.get(clanName.toLowerCase(Locale.ROOT));
      if (clan == null) {
        continue;
      }
      if (!clan.createdBy.equals(player.getUniqueId())) {
        clan.ranks.remove(clan.createdBy);
        clan.createdBy = player.getUniqueId();
      }
      if (!clan.members.contains(player.getUniqueId())) {
        clan.members.add(player.getUniqueId());
      }
      clan.ranks.remove(player.getUniqueId());
      playerClans.put(player.getUniqueId(), clan);
      saveClan(clan);
    }
  }

  // ---------------------------------------------------------------- API

  public Optional<Clan> getPlayerClan(UUID uuid) {
    return Optional.ofNullable(playerClans.get(uuid));
  }

  public List<Clan> allClans() {
    return new ArrayList<>(clans.values());
  }

  // ---------------------------------------------------------------- loading

  private record ClanRow(
      String name,
      String displayName,
      ClanColor color,
      List<UUID> members,
      Map<UUID, ClanRank> ranks,
      UUID createdBy,
      long createdAt) {}

  private record HomeRow(
      String clanName,
      String homeName,
      String world,
      double x,
      double y,
      double z,
      float yaw,
      float pitch) {}

  private record WarRow(
      String clanA, String clanB, int scoreA, int scoreB, long startedAt, long endsAt) {}

  private record LoadedClans(
      List<ClanRow> clans, List<HomeRow> homes, List<WarRow> wars, List<String[]> staleWars) {}

  private void load() {
    clans.clear();
    playerClans.clear();
    invites.clear();
    wars.clear();
    pendingWars.clear();
    LoadedClans loaded =
        storage
            .query(
                connection -> {
                  List<ClanRow> clanRows = readClanRows(connection);
                  Set<String> knownClans = new HashSet<>();
                  for (ClanRow row : clanRows) {
                    knownClans.add(row.name().toLowerCase(Locale.ROOT));
                  }
                  List<HomeRow> homeRows = readHomeRows(connection);
                  WarReadResult warResult = readWarRows(connection, knownClans);
                  return new LoadedClans(
                      clanRows, homeRows, warResult.wars(), warResult.staleWars());
                })
            .join();
    for (ClanRow row : loaded.clans()) {
      Clan clan =
          new Clan(row.name(), row.displayName(), row.color(), row.createdBy(), row.createdAt());
      clan.members.addAll(row.members());
      clan.ranks.putAll(row.ranks());
      clans.put(row.name().toLowerCase(Locale.ROOT), clan);
      for (UUID member : clan.members) {
        playerClans.put(member, clan);
      }
    }
    for (HomeRow row : loaded.homes()) {
      Clan clan = clans.get(row.clanName().toLowerCase(Locale.ROOT));
      World world = Bukkit.getWorld(row.world());
      if (clan == null || world == null) {
        continue;
      }
      clan.homes.put(
          row.homeName().toLowerCase(Locale.ROOT),
          new Location(world, row.x(), row.y(), row.z(), row.yaw(), row.pitch()));
    }
    for (String[] stale : loaded.staleWars()) {
      deleteWarRow(stale[0], stale[1]);
    }
    for (WarRow row : loaded.wars()) {
      wars.put(
          warKey(row.clanA(), row.clanB()),
          new War(
              row.clanA(), row.clanB(), row.scoreA(), row.scoreB(), row.startedAt(), row.endsAt()));
    }
  }

  private List<ClanRow> readClanRows(Connection connection) {
    List<ClanRow> rows = new ArrayList<>();
    try (PreparedStatement statement =
            connection.prepareStatement(
                "SELECT name, display_name, color, members, ranks, created_by, created_at "
                    + "FROM clans");
        ResultSet result = statement.executeQuery()) {
      while (result.next()) {
        String name = result.getString("name");
        String createdByRaw = result.getString("created_by");
        UUID createdBy;
        try {
          createdBy = UUID.fromString(createdByRaw);
        } catch (IllegalArgumentException exception) {
          continue;
        }
        ClanColor color = ClanColor.parse(result.getString("color"), defaultColour());
        List<UUID> members = new ArrayList<>();
        for (String member : result.getString("members").split(",")) {
          if (member.isBlank()) {
            continue;
          }
          try {
            members.add(UUID.fromString(member.trim()));
          } catch (IllegalArgumentException e) {
            plugin
                .getLogger()
                .warning(
                    "Skipping malformed clan member entry: '"
                        + member.trim()
                        + "': "
                        + e.getMessage());
          }
        }
        Map<UUID, ClanRank> ranks = new HashMap<>();
        for (String entry : result.getString("ranks").split(",")) {
          int split = entry.indexOf(':');
          if (split <= 0) {
            continue;
          }
          try {
            UUID uuid = UUID.fromString(entry.substring(0, split).trim());
            ClanRank rank = ClanRank.valueOf(entry.substring(split + 1).trim());
            if (rank != ClanRank.LEADER) {
              ranks.put(uuid, rank);
            }
          } catch (IllegalArgumentException e) {
            plugin
                .getLogger()
                .warning(
                    "Skipping malformed clan rank entry: '"
                        + entry.substring(split + 1).trim()
                        + "': "
                        + e.getMessage());
          }
        }
        rows.add(
            new ClanRow(
                name,
                result.getString("display_name"),
                color,
                List.copyOf(members),
                Map.copyOf(ranks),
                createdBy,
                result.getLong("created_at")));
      }
    } catch (Exception exception) {
      plugin.getLogger().warning("Failed to load clans: " + exception.getMessage());
    }
    return rows;
  }

  private List<HomeRow> readHomeRows(Connection connection) {
    List<HomeRow> rows = new ArrayList<>();
    try (PreparedStatement statement =
            connection.prepareStatement(
                "SELECT clan_name, home_name, world, x, y, z, yaw, pitch FROM clan_homes");
        ResultSet result = statement.executeQuery()) {
      while (result.next()) {
        rows.add(
            new HomeRow(
                result.getString("clan_name"),
                result.getString("home_name"),
                result.getString("world"),
                result.getDouble("x"),
                result.getDouble("y"),
                result.getDouble("z"),
                result.getFloat("yaw"),
                result.getFloat("pitch")));
      }
    } catch (Exception exception) {
      plugin.getLogger().warning("Failed to load clan homes: " + exception.getMessage());
    }
    return rows;
  }

  private record WarReadResult(List<WarRow> wars, List<String[]> staleWars) {}

  private WarReadResult readWarRows(Connection connection, Set<String> knownClans) {
    List<WarRow> warRows = new ArrayList<>();
    List<String[]> staleWars = new ArrayList<>();
    try (PreparedStatement statement =
            connection.prepareStatement(
                "SELECT clan_a, clan_b, score_a, score_b, started_at, ends_at FROM clan_wars");
        ResultSet result = statement.executeQuery()) {
      while (result.next()) {
        String clanA = result.getString("clan_a").toLowerCase(Locale.ROOT);
        String clanB = result.getString("clan_b").toLowerCase(Locale.ROOT);
        if (!knownClans.contains(clanA) || !knownClans.contains(clanB)) {
          staleWars.add(new String[] {clanA, clanB});
          continue;
        }
        warRows.add(
            new WarRow(
                clanA,
                clanB,
                result.getInt("score_a"),
                result.getInt("score_b"),
                result.getLong("started_at"),
                result.getLong("ends_at")));
      }
    } catch (Exception exception) {
      plugin.getLogger().warning("Failed to load clan wars: " + exception.getMessage());
    }
    return new WarReadResult(warRows, staleWars);
  }

  // ---------------------------------------------------------------- commands

  private void registerCommands() {
    command(
        CommandSpec.builder("clan")
            .permission(PermissionNodes.CLAN_USE)
            .usage(
                "clan <create|list|join|delete|transfer|recruit|rank|promote|colour|stats|size|home|sethome|delhome|announce|setcapital|chat|war>")
            .root(
                context -> {
                  if (!context.isPlayer()) {
                    context.usage("/clan <create|list|join|delete|stats|home|chat|war>");
                    return;
                  }
                  new ClanMenu(plugin, this).open(context.player());
                })
            .subcommand(
                SubCommand.builder("create")
                    .permission(PermissionNodes.CLAN_CREATE)
                    .usage("clan create <name>")
                    .action(this::create)
                    .build())
            .subcommand(SubCommand.builder("list").usage("clan list").action(this::list).build())
            .subcommand(
                SubCommand.builder("delete")
                    .permission(PermissionNodes.CLAN_DELETE)
                    .usage("clan delete")
                    .action(this::delete)
                    .build())
            .subcommand(
                SubCommand.builder("transfer")
                    .permission(PermissionNodes.CLAN_TRANSFER)
                    .usage("clan transfer <player>")
                    .action(this::transfer)
                    .completer((sender, args) -> onlineNames())
                    .build())
            .subcommand(
                SubCommand.builder("join")
                    .permission(PermissionNodes.CLAN_JOIN)
                    .usage("clan join <clan>")
                    .action(this::join)
                    .completer((sender, args) -> clanNames())
                    .build())
            .subcommand(
                SubCommand.builder("leave")
                    .permission(PermissionNodes.CLAN_LEAVE)
                    .usage("clan leave")
                    .action(this::leave)
                    .build())
            .subcommand(
                SubCommand.builder("stats")
                    .permission(PermissionNodes.CLAN_STATS)
                    .usage("clan stats")
                    .action(this::stats)
                    .build())
            .subcommand(
                SubCommand.builder("size")
                    .permission(PermissionNodes.CLAN_SIZE)
                    .usage("clan size")
                    .action(this::size)
                    .build())
            .subcommand(
                SubCommand.builder("home")
                    .permission(PermissionNodes.CLAN_HOME)
                    .usage("clan home <name>")
                    .action(this::homeGo)
                    .completer((sender, args) -> homeNames(sender))
                    .build())
            .subcommand(
                SubCommand.builder("sethome")
                    .permission(PermissionNodes.CLAN_SETHOME)
                    .usage("clan sethome <name>")
                    .action(this::homeSet)
                    .build())
            .subcommand(
                SubCommand.builder("delhome")
                    .permission(PermissionNodes.CLAN_DELHOME)
                    .usage("clan delhome <name>")
                    .action(this::homeDel)
                    .completer((sender, args) -> homeNames(sender))
                    .build())
            .subcommand(
                SubCommand.builder("announce")
                    .permission(PermissionNodes.CLAN_ANNOUNCE)
                    .usage("clan announce <message>")
                    .action(this::announce)
                    .build())
            .subcommand(
                SubCommand.builder("recruit")
                    .permission(PermissionNodes.CLAN_RECRUIT)
                    .usage("clan recruit <player>")
                    .action(this::recruit)
                    .completer((sender, args) -> onlineNames())
                    .build())
            .subcommand(
                SubCommand.builder("rank")
                    .permission(PermissionNodes.CLAN_RANK)
                    .usage("clan rank <player> <rank>")
                    .action(this::rank)
                    .completer(this::completeRank)
                    .build())
            .subcommand(
                SubCommand.builder("promote")
                    .permission(PermissionNodes.CLAN_RANK)
                    .usage("clan promote <player> [soldier|commander]")
                    .action(this::promote)
                    .completer(this::completeRank)
                    .build())
            .subcommand(
                SubCommand.builder("setcapital")
                    .permission(PermissionNodes.CLAN_USE)
                    .usage("clan setcapital")
                    .action(this::setCapital)
                    .build())
            .subcommand(
                SubCommand.builder("chat")
                    .permission(PermissionNodes.CLAN_USE)
                    .usage("clan chat <civilians|soldiers|commanders> <message>")
                    .action(this::clanChat)
                    .completer(this::completeClanChat)
                    .build())
            .subcommand(
                SubCommand.builder("colour")
                    .permission(PermissionNodes.CLAN_COLOUR)
                    .usage("clan colour <color>")
                    .action(this::colour)
                    .completer((sender, args) -> colourNames())
                    .build())
            .subcommand(
                SubCommand.builder("war declare")
                    .usage("clan war declare <clan>")
                    .action(this::warDeclare)
                    .completer((sender, args) -> clanNames())
                    .build())
            .subcommand(
                SubCommand.builder("war status")
                    .usage("clan war status")
                    .action(this::warStatus)
                    .build())
            .subcommand(
                SubCommand.builder("war surrender")
                    .usage("clan war surrender")
                    .action(this::warSurrender)
                    .build())
            .subcommand(
                SubCommand.builder("war toggle")
                    .permission(PermissionNodes.CLAN_WAR_ADMIN)
                    .consoleAllowed()
                    .usage("clan war toggle <on|off>")
                    .action(this::warToggle)
                    .completer(
                        (sender, args) -> args.size() == 1 ? List.of("on", "off") : List.of())
                    .build())
            .build());
    command(
        CommandSpec.builder("clanwars")
            .permission(PermissionNodes.CLAN_USE)
            .consoleAllowed()
            .usage("clanwars [on|off|status]")
            .root(
                context -> {
                  if (context.isPlayer()) {
                    new ClanWarsMenu(plugin, this).open(context.player());
                  } else {
                    context.usage("/clanwars <on|off|status>");
                  }
                })
            .subcommand(
                SubCommand.builder("on")
                    .permission(PermissionNodes.CLAN_WAR_ADMIN)
                    .consoleAllowed()
                    .usage("clanwars on")
                    .action(context -> setWarsEnabled(context, true))
                    .build())
            .subcommand(
                SubCommand.builder("off")
                    .permission(PermissionNodes.CLAN_WAR_ADMIN)
                    .consoleAllowed()
                    .usage("clanwars off")
                    .action(context -> setWarsEnabled(context, false))
                    .build())
            .subcommand(
                SubCommand.builder("status")
                    .consoleAllowed()
                    .usage("clanwars status")
                    .action(
                        context ->
                            context.send(
                                "clan.war-toggle-status",
                                "state",
                                warsEnabled() ? "enabled" : "disabled"))
                    .build())
            .build());
    command(
        CommandSpec.builder("clanglobal")
            .permission(PermissionNodes.CLAN_GLOBAL)
            .consoleAllowed()
            .usage("clanglobal delete <clan>")
            .subcommand(
                SubCommand.builder("delete")
                    .permission(PermissionNodes.CLAN_GLOBAL)
                    .consoleAllowed()
                    .usage("clanglobal delete <clan>")
                    .action(this::globalDelete)
                    .completer((sender, args) -> args.size() == 1 ? clanNames() : List.of())
                    .build())
            .build());
    command(
        CommandSpec.builder("leader")
            .permission(PermissionNodes.LEADER_TOTEM)
            .consoleAllowed()
            .usage("leader totem [player]")
            .subcommand(
                SubCommand.builder("totem")
                    .permission(PermissionNodes.LEADER_TOTEM)
                    .consoleAllowed()
                    .allowFrozen()
                    .usage("leader totem [player]")
                    .action(this::giveTotem)
                    .completer((sender, args) -> args.size() == 1 ? onlineNames() : List.of())
                    .build())
            .subcommand(
                SubCommand.builder("armor")
                    .permission(PermissionNodes.LEADER_TOTEM)
                    .consoleAllowed()
                    .usage("leader armor <clan>")
                    .action(this::giveLeaderArmor)
                    .completer((sender, args) -> args.size() == 1 ? clanNames() : List.of())
                    .build())
            .subcommand(
                SubCommand.builder("gear")
                    .permission(PermissionNodes.LEADER_TOTEM)
                    .consoleAllowed()
                    .usage("leader gear <clan>")
                    .action(this::giveGear)
                    .completer((sender, args) -> args.size() == 1 ? clanNames() : List.of())
                    .build())
            .build());
    command(
        CommandSpec.builder("rtp")
            .permission(PermissionNodes.CLAN_RTP)
            .usage("rtp")
            .root(this::randomTeleport)
            .build());
    command(
        CommandSpec.builder("pvp")
            .permission(PermissionNodes.PVP_ADMIN)
            .consoleAllowed()
            .usage("pvp <on|off|status>")
            .fallbackToRoot()
            .root(this::pvpCommand)
            .completer(
                (sender, args) -> args.size() == 1 ? List.of("on", "off", "status") : List.of())
            .build());
    command(
        CommandSpec.builder("tpend")
            .permission(PermissionNodes.LEADER_DIMENSION_TELEPORT)
            .usage("tpend")
            .root(ctx -> leaderDimensionTeleport(ctx, "end"))
            .build());
    command(
        CommandSpec.builder("tpnether")
            .permission(PermissionNodes.LEADER_DIMENSION_TELEPORT)
            .usage("tpnether")
            .root(ctx -> leaderDimensionTeleport(ctx, "nether"))
            .build());
  }

  private List<String> onlineNames() {
    return Bukkit.getOnlinePlayers().stream().map(Player::getName).toList();
  }

  private List<String> clanNames() {
    return clans.values().stream()
        .map(clan -> clan.name)
        .sorted(String.CASE_INSENSITIVE_ORDER)
        .toList();
  }

  private List<String> colourNames() {
    List<String> names = new ArrayList<>();
    for (ClanColor colour : ClanColor.values()) {
      names.add(colour.id());
    }
    return names;
  }

  private List<String> homeNames(org.bukkit.command.CommandSender sender) {
    if (!(sender instanceof Player player)) {
      return List.of();
    }
    Clan clan = playerClans.get(player.getUniqueId());
    if (clan == null) {
      return List.of();
    }
    return new ArrayList<>(clan.homes.keySet());
  }

  private List<String> completeRank(org.bukkit.command.CommandSender sender, List<String> args) {
    List<String> roles = List.of("commander", "soldier", "civilian");
    List<String> names = onlineNames();
    if (args.isEmpty()) {
      List<String> suggestions = new ArrayList<>(names);
      suggestions.addAll(roles);
      return suggestions;
    }
    String first = args.get(0);
    boolean firstIsRank = false;
    try {
      ClanRank.valueOf(first.toUpperCase(Locale.ROOT));
      firstIsRank = true;
    } catch (IllegalArgumentException ignored) {
    }
    boolean firstIsPlayer = names.stream().anyMatch(name -> name.equalsIgnoreCase(first));
    if (args.size() == 1) {
      if (firstIsRank) {
        return names;
      }
      if (firstIsPlayer) {
        return roles;
      }
      List<String> suggestions = new ArrayList<>(names);
      suggestions.addAll(roles);
      return suggestions;
    }
    // Second argument: suggest the missing one.
    if (firstIsRank) {
      return names;
    }
    return roles;
  }

  private void list(CommandContext context) {
    sendClanList(context.sender());
  }

  /** Sends the same formatted clan list used by /clan list. */
  public void sendClanList(CommandSender sender) {
    if (clans.isEmpty()) {
      plugin.messages().send(sender, "clan.list-empty");
      return;
    }
    plugin.messages().send(sender, "clan.list-header", "count", clans.size());
    for (Clan clan : clans.values()) {
      plugin
          .messages()
          .send(
              sender,
              "clan.list-entry",
              "clan",
              clan.displayName,
              "members",
              clan.memberCount(),
              "leader",
              nameOf(clan.createdBy));
    }
  }

  /** Server-wide clan cap is 3 (one clan per dimension), even if the config asks for more. */
  public static int normalisedMaxClans(int configuredMax) {
    return Math.max(1, Math.min(3, configuredMax));
  }

  /** Returns true when another clan may be created with the given number of existing clans. */
  public static boolean canCreateClan(int existingClans, int configuredMax) {
    return existingClans < normalisedMaxClans(configuredMax);
  }

  /**
   * Only configured eligible usernames may create clans when that list is set. Otherwise only the
   * Clan Leader role and the server Leader may create clans. Regular players are always blocked.
   */
  private boolean eligibleToCreateClan(Player player) {
    List<String> eligible = config().getStringList("clans.eligible-usernames");
    if (!eligible.isEmpty()) {
      for (String name : eligible) {
        if (name != null && name.trim().equalsIgnoreCase(player.getName())) {
          return true;
        }
      }
      return false;
    }
    return plugin.roles().hasRole(player.getUniqueId(), Role.CLAN_LEADER)
        || plugin.roles().isLeader(player.getUniqueId());
  }

  private void create(CommandContext context) {
    context.requireArgs(1);
    Player player = context.playerOrFail();
    if (!eligibleToCreateClan(player)) {
      context.fail("clan.not-eligible");
      return;
    }
    String name = context.arg(0);
    if (!name.matches("[A-Za-z0-9_-]{3,24}")) {
      context.fail("clan.invalid-name");
      return;
    }
    if (playerClans.containsKey(player.getUniqueId())) {
      context.fail("clan.already-in-clan");
      return;
    }
    int configuredMax = config().getInt("clans.max-clans", 3);
    if (!canCreateClan(clans.size(), configuredMax)) {
      context.fail("clan.created-limit", "max", normalisedMaxClans(configuredMax));
      return;
    }
    String key = name.toLowerCase(Locale.ROOT);
    if (clans.containsKey(key)) {
      context.fail("clan.name-taken", "clan", name);
      return;
    }
    Clan clan = new Clan(name, name, defaultColour(), player.getUniqueId(), now());
    clan.members.add(player.getUniqueId());
    clans.put(key, clan);
    playerClans.put(player.getUniqueId(), clan);
    saveClan(clan);
    context.send("clan.created", "clan", name);
    audit.record(player, "clan_create", name, "");
  }

  private void delete(CommandContext context) {
    Player player = context.playerOrFail();
    Clan clan = leaderClan(context, player);
    if (clan == null) {
      return;
    }
    removeClan(clan);
    context.send("clan.deleted", "clan", clan.displayName);
    audit.record(player, "clan_delete", clan.displayName, "");
  }

  /** Staff/admin delete by clan name. Works for any clan, including configured ones. */
  private void globalDelete(CommandContext context) {
    context.requireArgs(1);
    String raw = context.arg(0);
    Clan clan = clans.get(raw.toLowerCase(Locale.ROOT));
    if (clan == null) {
      context.fail("clan.not-found", "clan", raw);
      return;
    }
    String name = clan.displayName;
    removeClan(clan);
    context.send("clan.deleted", "clan", name);
    audit.record(context.sender(), "clanglobal_delete", name, "");
  }

  private void transfer(CommandContext context) {
    context.requireArgs(1);
    Player player = context.playerOrFail();
    Clan clan = leaderClan(context, player);
    if (clan == null) {
      return;
    }
    Player target = Bukkit.getPlayerExact(context.arg(0));
    if (target == null) {
      context.send("general.unknown-player", "player", context.arg(0));
      return;
    }
    if (!clan.hasMember(target.getUniqueId()) || target.equals(player)) {
      context.fail("clan.not-member-of-clan", "player", target.getName());
      return;
    }
    clan.ranks.put(player.getUniqueId(), ClanRank.COMMANDER);
    clan.ranks.remove(target.getUniqueId());
    clan.createdBy = target.getUniqueId();
    saveClan(clan);
    context.send("clan.transferred", "clan", clan.displayName, "player", target.getName());
    plugin.messages().send(target, "clan.leader-transferred", "clan", clan.displayName);
    audit.record(player, "clan_transfer", clan.displayName, target.getName());
  }

  private void join(CommandContext context) {
    context.requireArgs(1);
    Player player = context.playerOrFail();
    String key = context.arg(0).toLowerCase(Locale.ROOT);
    Clan clan = clans.get(key);
    if (clan == null) {
      context.fail("clan.not-found", "clan", context.arg(0));
      return;
    }
    PendingInvite invite = invites.get(player.getUniqueId());
    long now = System.currentTimeMillis();
    if (invite == null || !invite.clanKey().equals(key) || invite.expiresAt() < now) {
      invites.remove(player.getUniqueId());
      context.fail("clan.no-invite");
      return;
    }
    if (clan.hasMember(player.getUniqueId()) || playerClans.containsKey(player.getUniqueId())) {
      context.fail("clan.already-in-clan");
      return;
    }
    invites.remove(player.getUniqueId());
    joinClan(player, clan, true);
    context.send("clan.joined", "clan", clan.displayName);
    Player inviter = Bukkit.getPlayer(invite.inviter());
    if (inviter != null) {
      plugin
          .messages()
          .send(
              inviter, "clan.member-joined", "player", player.getName(), "clan", clan.displayName);
    }
    audit.record(player, "clan_join", clan.displayName, "");
  }

  /** Adds a player to a clan as a Civilian and teleports them to the clan capital. */
  public void joinClan(Player player, Clan clan, boolean announce) {
    joinClan(player, clan, announce, true);
  }

  /** Adds a player to a clan. When teleport is false the player stays where they are. */
  public void joinClan(Player player, Clan clan, boolean announce, boolean teleport) {
    if (clan.hasMember(player.getUniqueId())) {
      return;
    }
    clan.members.add(player.getUniqueId());
    clan.ranks.put(player.getUniqueId(), ClanRank.CIVILIAN);
    playerClans.put(player.getUniqueId(), clan);
    saveClan(clan);
    plugin
        .eventBus()
        .publish(new com.fracturedsmp.core.event.QuestProgressEvent(player.getUniqueId(), "clan"));
    if (announce) {
      plugin.messages().send(player, "clan.selected", "clan", clan.displayName);
    }
    if (teleport) {
      teleportToCapital(player, clan);
    }
  }

  /** Called from the selection UI: joins the clan and asks where to go next. */
  public void selectClan(Player player, Clan clan) {
    joinClan(player, clan, true, false);
  }

  public boolean hasCapital(Clan clan) {
    return clan != null && capitals.containsKey(clan.name.toLowerCase(Locale.ROOT));
  }

  public void teleportToCapital(Player player, Clan clan) {
    Location capital = capitals.get(clan.name.toLowerCase(Locale.ROOT));
    if (capital == null) {
      plugin.messages().send(player, "clan.capital-missing");
      return;
    }
    plugin.teleport().start(player, capital, 0, null, null);
    plugin.messages().send(player, "clan.capital-teleport", "clan", clan.displayName);
  }

  /** Teleports a clan member to one of their clan homes, used by the /clan menu. */
  public boolean teleportToClanHome(Player player, String homeName) {
    if (player == null) {
      return false;
    }
    Clan clan = playerClans.get(player.getUniqueId());
    if (clan == null) {
      plugin.messages().send(player, "clan.not-member");
      return false;
    }
    String name = homeName == null ? "" : homeName.toLowerCase(Locale.ROOT);
    Location location = clan.homes.get(name);
    if (location == null) {
      plugin.messages().send(player, "clan.home-not-found", "home", name);
      return false;
    }
    int warmup = TeleportWarmup.getDelay(plugin);
    plugin.teleport().start(player, location, warmup, null, null);
    plugin.messages().send(player, "clan.home-teleport", "clan", clan.displayName, "home", name);
    return true;
  }

  private void leave(CommandContext context) {
    Player player = context.playerOrFail();
    if (playerClans.get(player.getUniqueId()) == null) {
      context.fail("clan.not-member");
      return;
    }
    context.fail("clan.cannot-leave");
  }

  private void setCapital(CommandContext context) {
    Player player = context.playerOrFail();
    Clan clan = leaderClan(context, player);
    if (clan == null) {
      return;
    }
    Location location = player.getLocation();
    String key = clan.name.toLowerCase(Locale.ROOT);
    capitals.put(key, location.clone());
    saveCapital(clan.name, location);
    context.send(
        "clan.setcapital",
        "clan",
        clan.displayName,
        "world",
        location.getWorld().getName(),
        "x",
        String.format(Locale.ROOT, "%.1f", location.getX()),
        "y",
        String.format(Locale.ROOT, "%.1f", location.getY()),
        "z",
        String.format(Locale.ROOT, "%.1f", location.getZ()));
    audit.record(player, "clan_setcapital", clan.displayName, location.toString());
  }

  private void stats(CommandContext context) {
    Player player = context.playerOrFail();
    Clan clan = memberClan(context, player);
    if (clan == null) {
      return;
    }
    sendClanStats(context.sender(), clan);
  }

  /** Sends the formatted clan stats used by /clan stats and the /clan menu. */
  public void sendClanStats(CommandSender sender, Clan clan) {
    if (sender == null || clan == null) {
      return;
    }
    StringBuilder builder = new StringBuilder();
    builder
        .append("Clan: ")
        .append(clan.displayName)
        .append(" [")
        .append(clan.memberCount())
        .append("]\nLeader: ")
        .append(leaderName(clan))
        .append("\nMembers:");
    for (UUID member : clan.members) {
      builder
          .append("\n  - ")
          .append(nameOf(member))
          .append(" (")
          .append(clan.rankOf(member))
          .append(")");
    }
    plugin.messages().send(sender, "clan.stats", "stats", builder.toString());
  }

  /** Displayed clan leader, preferring the configured dimension leader name. */
  public String leaderName(Clan clan) {
    if (clan == null) {
      return "";
    }
    String dimension = dimensionOf(clan);
    if (dimension != null) {
      String name = plugin.config().getString("clans.dimensions." + dimension + ".leader", "");
      if (name != null && !name.isBlank()) {
        return name;
      }
    }
    return nameOf(clan.createdBy);
  }

  private void size(CommandContext context) {
    Player player = context.playerOrFail();
    Clan clan = memberClan(context, player);
    if (clan == null) {
      return;
    }
    context.send("clan.size", "size", String.valueOf(clan.memberCount()));
  }

  private void homeSet(CommandContext context) {
    context.requireArgs(1);
    Player player = context.playerOrFail();
    Clan clan = leaderClan(context, player);
    if (clan == null) {
      return;
    }
    String name = context.arg(0).toLowerCase(Locale.ROOT);
    clan.homes.put(name, player.getLocation().clone());
    saveHome(clan.name, name, player.getLocation());
    context.send("clan.home-set", "clan", clan.displayName, "home", name);
  }

  private void homeGo(CommandContext context) {
    context.requireArgs(1);
    Player player = context.playerOrFail();
    Clan clan = memberClan(context, player);
    if (clan == null) {
      return;
    }
    String name = context.arg(0).toLowerCase(Locale.ROOT);
    Location location = clan.homes.get(name);
    if (location == null) {
      context.fail("clan.home-not-found", "home", name);
      return;
    }
    int warmup = TeleportWarmup.getDelay(plugin);
    plugin.teleport().start(player, location, warmup, null, null);
    context.send("clan.home-teleport", "clan", clan.displayName, "home", name);
  }

  private void homeDel(CommandContext context) {
    context.requireArgs(1);
    Player player = context.playerOrFail();
    Clan clan = leaderClan(context, player);
    if (clan == null) {
      return;
    }
    String name = context.arg(0).toLowerCase(Locale.ROOT);
    if (clan.homes.remove(name) == null) {
      context.fail("clan.home-not-found", "home", name);
      return;
    }
    deleteHome(clan.name, name);
    context.send("clan.delhome", "clan", clan.displayName, "home", name);
  }

  private void announce(CommandContext context) {
    context.requireArgs(1);
    Player player = context.playerOrFail();
    Clan clan = leaderClan(context, player);
    if (clan == null) {
      return;
    }
    String message = Text.sanitizePlain(context.joinArgs(0), 256);
    if (message.isEmpty()) {
      context.usage("clan announce <message>");
      return;
    }
    String formatted = clan.colouredTag() + " <white>" + Text.escape(message) + "</white>";
    for (UUID member : clan.members) {
      Player online = Bukkit.getPlayer(member);
      if (online != null) {
        online.sendMessage(Text.parse(formatted));
        plugin
            .messages()
            .sendTitle(
                online,
                "clan.announce-title",
                "clan.announce-subtitle",
                "clan",
                clan.displayName,
                "message",
                message);
        plugin
            .feedback()
            .sound(online, com.fracturedsmp.core.config.SoundProfile.Event.NOTIFICATION);
      }
    }
    context.send("clan.announced", "clan", clan.displayName, "message", message);
    audit.record(player, "clan_announce", clan.displayName, message);
  }

  private void recruit(CommandContext context) {
    context.requireArgs(1);
    Player player = context.playerOrFail();
    Clan clan = leaderClan(context, player);
    if (clan == null) {
      return;
    }
    Player target = Bukkit.getPlayerExact(context.arg(0));
    if (target == null) {
      context.send("general.unknown-player", "player", context.arg(0));
      return;
    }
    if (clan.hasMember(target.getUniqueId())) {
      context.fail("clan.already-member", "player", target.getName());
      return;
    }
    long expiresAt =
        System.currentTimeMillis() + config().getLong("clans.invite-expire-minutes", 5L) * 60_000L;
    invites.put(
        target.getUniqueId(),
        new PendingInvite(clan.name.toLowerCase(Locale.ROOT), player.getUniqueId(), expiresAt));
    plugin
        .messages()
        .send(target, "clan.invited", "player", player.getName(), "clan", clan.displayName);
    context.send("clan.recruited", "clan", clan.displayName, "player", target.getName());
    audit.record(player, "clan_recruit", clan.displayName, target.getName());
  }

  private void rank(CommandContext context) {
    if (context.argCount() < 2) {
      context.fail("command.usage", "usage", "/clan rank <player> <rank>");
      return;
    }
    String first = context.arg(0);
    String second = context.argCount() >= 2 ? context.arg(1) : "soldier";
    // Accept either order: /clan rank <player> <rank> or /clan rank <rank> <player>.
    String targetName;
    String rankName;
    try {
      ClanRank.valueOf(first.toUpperCase(Locale.ROOT));
      rankName = first;
      targetName = second;
    } catch (IllegalArgumentException ignored) {
      targetName = first;
      rankName = second;
    }
    promoteInternal(context, targetName, rankName);
  }

  private void promote(CommandContext context) {
    context.requireArgs(1);
    String requested = context.argCount() >= 2 ? context.arg(1) : "soldier";
    promoteInternal(context, context.arg(0), requested);
  }

  private void promoteInternal(CommandContext context, String targetName, String rankName) {
    Player player = context.playerOrFail();
    Clan clan = memberClan(context, player);
    if (clan == null) {
      return;
    }
    ClanRank actorRank = clan.rankOf(player.getUniqueId());
    Player target = Bukkit.getPlayerExact(targetName);
    if (target == null) {
      context.send("general.unknown-player", "player", targetName);
      return;
    }
    if (!clan.hasMember(target.getUniqueId()) || target.equals(player)) {
      context.fail("clan.not-member-of-clan", "player", target.getName());
      return;
    }
    ClanRank rank;
    try {
      rank = ClanRank.valueOf(rankName.toUpperCase(Locale.ROOT));
    } catch (IllegalArgumentException exception) {
      context.fail("clan.invalid-rank", "rank", rankName);
      return;
    }
    if (rank == ClanRank.LEADER) {
      context.fail("clan.invalid-rank", "rank", rankName);
      return;
    }
    ClanRank targetRank = clan.rankOf(target.getUniqueId());
    if (actorRank == ClanRank.LEADER) {
      // The leader may grant Soldier or Commander.
    } else if (actorRank == ClanRank.COMMANDER) {
      if (!config().getBoolean("clans.rank-permissions.commander-can-promote", true)) {
        context.fail("clan.promote-denied");
        return;
      }
      if (rank != ClanRank.SOLDIER || targetRank != ClanRank.CIVILIAN) {
        context.fail(rank == ClanRank.COMMANDER ? "clan.promote-denied" : "clan.promote-rank");
        return;
      }
    } else {
      context.fail("clan.promote-denied");
      return;
    }
    if (rank == ClanRank.SOLDIER && targetRank != ClanRank.CIVILIAN) {
      context.fail("clan.rank-must-be-civilian", "player", target.getName());
      return;
    }
    clan.ranks.put(target.getUniqueId(), rank);
    saveClan(clan);
    context.send(
        "clan.rank-set", "clan", clan.displayName, "player", target.getName(), "rank", rank.name());
    plugin
        .messages()
        .send(target, "clan.promoted-notify", "rank", rank.name(), "clan", clan.displayName);
    audit.record(player, "clan_rank", clan.displayName, target.getName() + ":" + rank.name());
  }

  private List<String> completeClanChat(
      org.bukkit.command.CommandSender sender, List<String> args) {
    if (args.size() == 1) {
      return List.of("civilians", "soldiers", "commanders", "view");
    }
    if (args.size() == 2 && args.get(0).equalsIgnoreCase("view")) {
      return CHANNELS;
    }
    return List.of();
  }

  private boolean channelEnabled(String channel) {
    return config().getBoolean("clans.chat." + channel, true);
  }

  private String channelOf(ClanRank rank) {
    return switch (rank) {
      case CIVILIAN -> "civilians";
      case SOLDIER -> "soldiers";
      case COMMANDER -> "commanders";
      default -> null;
    };
  }

  private void clanChat(CommandContext context) {
    context.requireArgs(1);
    Player player = context.playerOrFail();
    Clan clan = memberClan(context, player);
    if (clan == null) {
      return;
    }
    LightBansMutes.MuteState mute = plugin.lightBansMutes().activeMute(player);
    if (mute.muted() && !context.arg(0).equalsIgnoreCase("view")) {
      if (mute.permanent()) {
        context.send("chat.muted-permanent");
      } else {
        context.send("chat.muted-until", "minutes", mute.minutesLeft());
      }
      return;
    }
    if (context.arg(0).equalsIgnoreCase("view")) {
      if (!clan.isLeader(player.getUniqueId())) {
        context.fail("clan.chat-view-only-leader");
        return;
      }
      if (context.argCount() < 2) {
        context.fail("clan.chat-view-usage");
        return;
      }
      String channel = context.arg(1).toLowerCase(Locale.ROOT);
      if (!CHANNELS.contains(channel)) {
        context.fail("clan.chat-view-usage");
        return;
      }
      String previous = leaderChatView.get(player.getUniqueId());
      if (channel.equals(previous)) {
        leaderChatView.remove(player.getUniqueId());
        context.send("clan.chat-view-cleared");
      } else {
        leaderChatView.put(player.getUniqueId(), channel);
        context.send("clan.chat-view-set", "channel", channel);
      }
      return;
    }
    String channel = context.arg(0).toLowerCase(Locale.ROOT);
    if (!CHANNELS.contains(channel)) {
      context.fail("clan.chat-usage");
      return;
    }
    if (!channelEnabled(channel)) {
      context.fail("clan.chat-disabled", "channel", channel);
      return;
    }
    ClanRank rank = clan.rankOf(player.getUniqueId());
    String ownChannel = channelOf(rank);
    if (ownChannel != null && !ownChannel.equals(channel)) {
      context.fail("clan.chat-wrong-channel", "channel", ownChannel);
      return;
    }
    if (context.argCount() < 2) {
      context.fail("clan.chat-usage");
      return;
    }
    String message = Text.sanitizePlain(context.joinArgs(1), 256);
    if (message.isEmpty()) {
      context.fail("clan.chat-usage");
      return;
    }
    String safeName = Text.escape(player.getName());
    String safeMessage = Text.escape(message);
    String formatted =
        plugin
            .messages()
            .raw("clan.chat-format")
            .replace("{channel}", channel)
            .replace("{player}", safeName)
            .replace("{message}", safeMessage);
    String leaderFormatted =
        plugin
            .messages()
            .raw("clan.chat-leader-copy")
            .replace("{channel}", channel)
            .replace("{player}", safeName)
            .replace("{message}", safeMessage);
    for (UUID memberId : clan.members) {
      Player member = Bukkit.getPlayer(memberId);
      if (member == null) {
        continue;
      }
      if (memberId.equals(player.getUniqueId())) {
        plugin.messages().sendRaw(member, formatted);
        continue;
      }
      String memberChannel = channelOf(clan.rankOf(memberId));
      if (channel.equals(memberChannel)) {
        plugin.messages().sendRaw(member, formatted);
      } else if (clan.isLeader(memberId) && channel.equals(leaderChatView.get(memberId))) {
        plugin.messages().sendRaw(member, leaderFormatted);
      }
    }
    context.send("clan.chat-sent", "channel", channel);
  }

  private void colour(CommandContext context) {
    context.requireArgs(1);
    Player player = context.playerOrFail();
    Clan clan = leaderClan(context, player);
    if (clan == null) {
      return;
    }
    ClanColor forced = forcedColor(clan.name);
    if (forced != null) {
      clan.color = forced;
      saveClan(clan);
      context.send("clan.colour-set", "color", forced.id());
      return;
    }
    ClanColor color = ClanColor.parse(context.arg(0), null);
    if (color == null) {
      context.fail(
          "clan.invalid-colour",
          "color",
          context.arg(0),
          "available",
          String.join(", ", colourNames()));
      return;
    }
    clan.color = color;
    saveClan(clan);
    context.send("clan.colour-set", "color", color.id());
    audit.record(player, "clan_colour", clan.displayName, color.name());
  }

  // ---------------------------------------------------------------- clan wars

  private String warKey(String a, String b) {
    return a.compareTo(b) <= 0 ? a + "|" + b : b + "|" + a;
  }

  private War warFor(String clanKey) {
    for (War war : wars.values()) {
      if (war.involves(clanKey)) {
        return war;
      }
    }
    return null;
  }

  private War warBetween(String a, String b) {
    return wars.get(warKey(a, b));
  }

  private boolean warsEnabled() {
    return config().getBoolean("clans.war.enabled", true);
  }

  private int warKillsToWin() {
    // 0 or negative means no fixed kill target; wars run to the time limit or a surrender.
    return Math.max(0, config().getInt("clans.war.kills-to-win", 0));
  }

  private void setWarsEnabled(CommandContext context, boolean enabled) {
    config().set("clans.war.enabled", enabled);
    config().saveFile("clans.war.enabled");
    context.send("clan.war-toggle", "state", enabled ? "enabled" : "disabled");
    audit.record(context.sender(), "clan_war_toggle", "clans.war.enabled", String.valueOf(enabled));
  }

  private void warToggle(CommandContext context) {
    if (context.argCount() < 1
        || (!context.arg(0).equalsIgnoreCase("on") && !context.arg(0).equalsIgnoreCase("off"))) {
      context.usage("clan war toggle <on|off>");
      return;
    }
    setWarsEnabled(context, context.arg(0).equalsIgnoreCase("on"));
  }

  private long warDurationMillis() {
    return Math.max(1, config().getLong("clans.war.duration-minutes", 30L)) * 60_000L;
  }

  private long warPendingMillis() {
    return Math.max(1, config().getLong("clans.war.declare-expire-minutes", 5L)) * 60_000L;
  }

  private void warDeclare(CommandContext context) {
    context.requireArgs(1);
    Player player = context.playerOrFail();
    Clan own = leaderClan(context, player);
    if (own == null) {
      return;
    }
    if (!warsEnabled()) {
      context.fail("clan.war-disabled");
      return;
    }
    String ownKey = own.name.toLowerCase(Locale.ROOT);
    String targetKey = context.arg(0).toLowerCase(Locale.ROOT);
    Clan target = clans.get(targetKey);
    if (target == null) {
      context.fail("clan.not-found", "clan", context.arg(0));
      return;
    }
    if (targetKey.equals(ownKey)) {
      context.fail("clan.war-self");
      return;
    }
    if (warFor(ownKey) != null) {
      context.fail("clan.war-already");
      return;
    }
    if (warFor(targetKey) != null) {
      context.fail("clan.war-target-busy");
      return;
    }
    PendingWar existing = pendingWars.get(ownKey);
    long now = System.currentTimeMillis();
    if (existing != null && existing.expiresAt() > now) {
      context.fail("clan.war-pending");
      return;
    }
    pendingWars.put(ownKey, new PendingWar(ownKey, targetKey, now + warPendingMillis()));
    long minutes = Math.max(1, warPendingMillis() / 60_000L);
    context.send(
        "clan.war-declared",
        "clan",
        target.displayName,
        "minutes",
        minutes,
        "own",
        own.displayName);
    broadcastClan(targetKey, "clan.war-declared-target", "clan", own.displayName);
    broadcastClanTitle(targetKey, "clan.war-declared-target", "clan", own.displayName);
    broadcastClanTitle(ownKey, "clan.war-declared", "clan", target.displayName, "minutes", minutes);
    broadcastClanSound(ownKey, SoundProfile.Event.WAR_DECLARE);
    broadcastClanSound(targetKey, SoundProfile.Event.WAR_DECLARE);
    audit.record(player, "clan_war_declare", own.displayName, target.displayName);
  }

  /** Rows for the /clanwars menu: pending declarations first, then active wars. */
  public List<WarEntry> warEntries() {
    long now = System.currentTimeMillis();
    List<WarEntry> entries = new ArrayList<>();
    for (PendingWar pending : pendingWars.values()) {
      if (pending.expiresAt() <= now) {
        continue;
      }
      Clan attacker = clans.get(pending.attackerKey());
      Clan defender = clans.get(pending.defenderKey());
      entries.add(
          new WarEntry(
              true,
              attacker == null ? pending.attackerKey() : attacker.displayName,
              defender == null ? pending.defenderKey() : defender.displayName,
              attacker == null ? "?" : nameOf(attacker.createdBy),
              defender == null ? "?" : nameOf(defender.createdBy),
              0,
              0,
              pending.expiresAt(),
              pending.attackerKey(),
              pending.defenderKey()));
    }
    for (War war : wars.values()) {
      Clan a = clans.get(war.clanA);
      Clan b = clans.get(war.clanB);
      entries.add(
          new WarEntry(
              false,
              a == null ? war.clanA : a.displayName,
              b == null ? war.clanB : b.displayName,
              a == null ? "?" : nameOf(a.createdBy),
              b == null ? "?" : nameOf(b.createdBy),
              war.scoreA,
              war.scoreB,
              war.endsAt,
              war.clanA,
              war.clanB));
    }
    return entries;
  }

  /** Called from the /clanwars menu when the defender leader accepts a declaration. */
  public boolean acceptWarRequest(Player player, String attackerKeyRaw) {
    Clan own = playerClans.get(player.getUniqueId());
    if (own == null) {
      plugin.messages().send(player, "clan.not-member");
      return false;
    }
    if (!own.isLeader(player.getUniqueId())) {
      plugin.messages().send(player, "clan.not-leader");
      return false;
    }
    if (!warsEnabled()) {
      plugin.messages().send(player, "clan.war-disabled");
      return false;
    }
    String ownKey = own.name.toLowerCase(Locale.ROOT);
    String attackerKey = attackerKeyRaw.toLowerCase(Locale.ROOT);
    Clan attacker = clans.get(attackerKey);
    PendingWar pending = pendingWars.get(attackerKey);
    long now = System.currentTimeMillis();
    if (attacker == null
        || pending == null
        || !pending.defenderKey().equals(ownKey)
        || pending.expiresAt() <= now) {
      pendingWars.remove(attackerKey);
      plugin.messages().send(player, "clan.war-no-request", "clan", nameOfClan(attackerKey));
      return false;
    }
    pendingWars.remove(attackerKey);
    if (warFor(ownKey) != null) {
      plugin.messages().send(player, "clan.war-already");
      return false;
    }
    if (warFor(attackerKey) != null) {
      plugin.messages().send(player, "clan.war-target-busy");
      return false;
    }
    String a = attackerKey.compareTo(ownKey) <= 0 ? attackerKey : ownKey;
    String b = a.equals(attackerKey) ? ownKey : attackerKey;
    War war = new War(a, b, 0, 0, now, now + warDurationMillis());
    wars.put(warKey(a, b), war);
    saveWar(war);
    int kills = warKillsToWin();
    String killsText = kills == 0 ? "no limit" : String.valueOf(kills);
    long minutes = Math.max(1, warDurationMillis() / 60_000L);
    Clan clanA = clans.get(a);
    Clan clanB = clans.get(b);
    String nameA = clanA == null ? a : clanA.displayName;
    String nameB = clanB == null ? b : clanB.displayName;
    broadcastClan(
        a,
        "clan.war-started",
        "clanA",
        nameA,
        "clanB",
        nameB,
        "kills",
        killsText,
        "minutes",
        minutes);
    broadcastClan(
        b,
        "clan.war-started",
        "clanA",
        nameA,
        "clanB",
        nameB,
        "kills",
        killsText,
        "minutes",
        minutes);
    broadcastClanTitle(
        a,
        "clan.war-started",
        "clanA",
        nameA,
        "clanB",
        nameB,
        "kills",
        killsText,
        "minutes",
        minutes);
    broadcastClanTitle(
        b,
        "clan.war-started",
        "clanA",
        nameA,
        "clanB",
        nameB,
        "kills",
        killsText,
        "minutes",
        minutes);
    broadcastClanSound(a, SoundProfile.Event.WAR_START);
    broadcastClanSound(b, SoundProfile.Event.WAR_START);
    audit.record(player, "clan_war_start", attacker.displayName, own.displayName);
    return true;
  }

  private void warStatus(CommandContext context) {
    Player player = context.playerOrFail();
    Clan own = memberClan(context, player);
    if (own == null) {
      return;
    }
    String ownKey = own.name.toLowerCase(Locale.ROOT);
    War war = warFor(ownKey);
    if (war == null) {
      context.fail("clan.war-none");
      return;
    }
    String enemyKey = war.opponentOf(ownKey);
    Clan enemy = clans.get(enemyKey);
    context.send(
        "clan.war-status",
        "own",
        own.displayName,
        "ownScore",
        war.scoreOf(ownKey),
        "enemyScore",
        war.scoreAgainst(ownKey),
        "enemy",
        enemy == null ? enemyKey : enemy.displayName,
        "kills",
        warKillsToWin() == 0 ? "no limit" : String.valueOf(warKillsToWin()),
        "time",
        TimeUtil.formatDuration(Math.max(0L, war.endsAt - System.currentTimeMillis())));
  }

  private void warSurrender(CommandContext context) {
    Player player = context.playerOrFail();
    Clan own = leaderClan(context, player);
    if (own == null) {
      return;
    }
    String ownKey = own.name.toLowerCase(Locale.ROOT);
    War war = warFor(ownKey);
    PendingWar pendingAsAttacker = pendingWars.get(ownKey);
    PendingWar pendingAsDefender = null;
    for (PendingWar candidate : pendingWars.values()) {
      if (candidate.defenderKey().equals(ownKey)) {
        pendingAsDefender = candidate;
        break;
      }
    }
    if (war == null && pendingAsAttacker == null && pendingAsDefender == null) {
      context.fail("clan.war-none");
      return;
    }
    if (war == null) {
      PendingWar pending = pendingAsAttacker != null ? pendingAsAttacker : pendingAsDefender;
      String opponentKey =
          pending.attackerKey().equals(ownKey) ? pending.defenderKey() : pending.attackerKey();
      if (pendingAsAttacker != null) {
        pendingWars.remove(ownKey);
      }
      if (pendingAsDefender != null) {
        pendingWars.remove(pendingAsDefender.attackerKey());
      }
      String opponentName = nameOfClan(opponentKey);
      context.send("clan.war-surrendered", "clan", own.displayName, "opponent", opponentName);
      broadcastClan(
          ownKey, "clan.war-surrendered", "clan", own.displayName, "opponent", opponentName);
      broadcastClan(
          opponentKey, "clan.war-surrendered", "clan", own.displayName, "opponent", opponentName);
      audit.record(player, "clan_war_surrender", own.displayName, opponentName);
      return;
    }
    String opponentKey = war.opponentOf(ownKey);
    String opponentName = nameOfClan(opponentKey);
    context.send("clan.war-surrendered", "clan", own.displayName, "opponent", opponentName);
    broadcastClan(
        ownKey, "clan.war-surrendered", "clan", own.displayName, "opponent", opponentName);
    broadcastClan(
        opponentKey, "clan.war-surrendered", "clan", own.displayName, "opponent", opponentName);
    broadcastClanTitle(
        ownKey, "clan.war-surrendered", "clan", own.displayName, "opponent", opponentName);
    broadcastClanTitle(
        opponentKey, "clan.war-surrendered", "clan", own.displayName, "opponent", opponentName);
    audit.record(player, "clan_war_surrender", own.displayName, opponentName);
    finishWar(war, opponentKey);
  }

  private void tickWars() {
    long now = System.currentTimeMillis();
    invites.values().removeIf(invite -> invite.expiresAt() <= now);
    pendingWars.values().removeIf(pending -> pending.expiresAt() <= now);
    for (War war : new ArrayList<>(wars.values())) {
      if (war.endsAt <= now) {
        finishWar(war, null);
      }
    }
  }

  public boolean isInCombat(UUID uuid) {
    return plugin.combat() != null && plugin.combat().isInCombat(uuid);
  }

  @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
  public void onPlayerRespawn(PlayerRespawnEvent event) {
    Player player = event.getPlayer();
    removeExtraLeaderTotems(player);
    if (event.isBedSpawn() || event.isAnchorSpawn()) {
      return;
    }
    Clan clan = playerClans.get(player.getUniqueId());
    if (clan != null) {
      Location capital = capitals.get(clan.name.toLowerCase(Locale.ROOT));
      if (capital != null && capital.getWorld() != null) {
        event.setRespawnLocation(capital.clone());
        return;
      }
    }
    try {
      LobbyModule lobby =
          plugin.moduleManager() == null
              ? null
              : plugin
                  .moduleManager()
                  .module("lobby")
                  .filter(LobbyModule.class::isInstance)
                  .map(LobbyModule.class::cast)
                  .orElse(null);
      if (lobby != null && lobby.lobbySpawn() != null) {
        event.setRespawnLocation(lobby.lobbySpawn().clone());
      }
    } catch (Exception ignored) {
      // Fall back to the server's default respawn location.
    }
  }

  @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void onPlayerDeath(PlayerDeathEvent event) {
    Player victim = event.getEntity();
    Player killer = victim.getKiller();
    if (killer == null || killer.getUniqueId().equals(victim.getUniqueId())) {
      return;
    }
    Clan victimClan = playerClans.get(victim.getUniqueId());
    Clan killerClan = playerClans.get(killer.getUniqueId());
    if (victimClan == null || killerClan == null || victimClan == killerClan) {
      return;
    }
    String killerKey = killerClan.name.toLowerCase(Locale.ROOT);
    String victimKey = victimClan.name.toLowerCase(Locale.ROOT);
    War war = warBetween(killerKey, victimKey);
    if (war == null) {
      return;
    }
    war.addScore(killerKey);
    saveWar(war);
    int kills = warKillsToWin();
    broadcastClan(
        killerKey,
        "clan.war-kill",
        "killer",
        killer.getName(),
        "killerClan",
        killerClan.displayName,
        "victim",
        victim.getName(),
        "victimClan",
        victimClan.displayName,
        "scoreA",
        war.scoreOf(killerKey),
        "scoreB",
        war.scoreAgainst(killerKey));
    broadcastClan(
        victimKey,
        "clan.war-kill",
        "killer",
        killer.getName(),
        "killerClan",
        killerClan.displayName,
        "victim",
        victim.getName(),
        "victimClan",
        victimClan.displayName,
        "scoreA",
        war.scoreOf(victimKey),
        "scoreB",
        war.scoreAgainst(victimKey));
    if (kills > 0 && war.scoreOf(killerKey) >= kills) {
      finishWar(war, killerKey);
    }
  }

  private void finishWar(War war, String winnerKey) {
    wars.remove(warKey(war.clanA, war.clanB));
    deleteWarRow(war.clanA, war.clanB);
    String nameA = nameOfClan(war.clanA);
    String nameB = nameOfClan(war.clanB);
    if (winnerKey == null) {
      String score = war.scoreA + " - " + war.scoreB;
      broadcastClan(war.clanA, "clan.war-draw", "clanA", nameA, "clanB", nameB, "score", score);
      broadcastClan(war.clanB, "clan.war-draw", "clanA", nameA, "clanB", nameB, "score", score);
      broadcastClanTitle(
          war.clanA, "clan.war-draw", "clanA", nameA, "clanB", nameB, "score", score);
      broadcastClanTitle(
          war.clanB, "clan.war-draw", "clanA", nameA, "clanB", nameB, "score", score);
      broadcastClanSound(war.clanA, SoundProfile.Event.WAR_DRAW);
      broadcastClanSound(war.clanB, SoundProfile.Event.WAR_DRAW);
      return;
    }
    String loserKey = war.opponentOf(winnerKey);
    String winnerName = nameOfClan(winnerKey);
    String loserName = nameOfClan(loserKey);
    String score = war.scoreOf(winnerKey) + " - " + war.scoreAgainst(winnerKey);
    broadcastClan(
        winnerKey, "clan.war-won", "clan", winnerName, "opponent", loserName, "score", score);
    broadcastClan(
        loserKey, "clan.war-lost", "clan", loserName, "opponent", winnerName, "score", score);
    broadcastClanTitle(
        winnerKey, "clan.war-won", "clan", winnerName, "opponent", loserName, "score", score);
    broadcastClanTitle(
        loserKey, "clan.war-lost", "clan", loserName, "opponent", winnerName, "score", score);
    broadcastClanSound(winnerKey, SoundProfile.Event.WAR_VICTORY);
    broadcastClanSound(loserKey, SoundProfile.Event.WAR_LOST);
  }

  private void cancelWarsFor(Clan clan) {
    String key = clan.name.toLowerCase(Locale.ROOT);
    for (War war : new ArrayList<>(wars.values())) {
      if (war.involves(key)) {
        finishWar(war, null);
      }
    }
    pendingWars
        .entrySet()
        .removeIf(
            entry -> entry.getKey().equals(key) || entry.getValue().defenderKey().equals(key));
  }

  private String nameOfClan(String key) {
    Clan clan = clans.get(key);
    return clan == null ? key : clan.displayName;
  }

  private void broadcastClan(String clanKey, String messageKey, Object... placeholders) {
    Clan clan = clans.get(clanKey);
    if (clan == null) {
      return;
    }
    for (UUID member : clan.members) {
      Player online = Bukkit.getPlayer(member);
      if (online != null) {
        plugin.messages().send(online, messageKey, placeholders);
      }
    }
  }

  private void broadcastClanTitle(String clanKey, String messageKey, Object... placeholders) {
    Clan clan = clans.get(clanKey);
    if (clan == null) {
      return;
    }
    net.kyori.adventure.text.Component title = plugin.messages().get(messageKey, placeholders);
    for (UUID member : clan.members) {
      Player online = Bukkit.getPlayer(member);
      if (online != null) {
        online.showTitle(
            Title.title(
                title,
                net.kyori.adventure.text.Component.empty(),
                Title.Times.times(
                    java.time.Duration.ZERO,
                    java.time.Duration.ofSeconds(3),
                    java.time.Duration.ofMillis(500))));
      }
    }
  }

  private void broadcastClanSound(String clanKey, SoundProfile.Event event) {
    Clan clan = clans.get(clanKey);
    if (clan == null) {
      return;
    }
    for (UUID member : clan.members) {
      Player online = Bukkit.getPlayer(member);
      if (online != null) {
        plugin.feedback().sound(online, event);
      }
    }
  }

  private void saveWar(War war) {
    String clanA = war.clanA;
    String clanB = war.clanB;
    int scoreA = war.scoreA;
    int scoreB = war.scoreB;
    long startedAt = war.startedAt;
    long endsAt = war.endsAt;
    storage
        .execute(
            connection -> {
              int updated;
              try (PreparedStatement statement =
                  connection.prepareStatement(
                      "UPDATE clan_wars SET score_a = ?, score_b = ?, started_at = ?, ends_at = ? "
                          + "WHERE clan_a = ? AND clan_b = ?")) {
                statement.setInt(1, scoreA);
                statement.setInt(2, scoreB);
                statement.setLong(3, startedAt);
                statement.setLong(4, endsAt);
                statement.setString(5, clanA);
                statement.setString(6, clanB);
                updated = statement.executeUpdate();
              }
              if (updated > 0) {
                return;
              }
              try (PreparedStatement statement =
                  connection.prepareStatement(
                      "INSERT INTO clan_wars (clan_a, clan_b, score_a, score_b, started_at, "
                          + "ends_at) VALUES (?, ?, ?, ?, ?, ?)")) {
                statement.setString(1, clanA);
                statement.setString(2, clanB);
                statement.setInt(3, scoreA);
                statement.setInt(4, scoreB);
                statement.setLong(5, startedAt);
                statement.setLong(6, endsAt);
                statement.executeUpdate();
              }
            })
        .exceptionally(
            error -> {
              plugin
                  .getLogger()
                  .warning(
                      "Could not save clan war "
                          + clanA
                          + " vs "
                          + clanB
                          + ": "
                          + error.getMessage());
              return null;
            });
  }

  private void deleteWarRow(String clanA, String clanB) {
    storage.execute(
        connection -> {
          try (PreparedStatement statement =
              connection.prepareStatement(
                  "DELETE FROM clan_wars WHERE clan_a = ? AND clan_b = ?")) {
            statement.setString(1, clanA);
            statement.setString(2, clanB);
            statement.executeUpdate();
          }
        });
  }

  // ---------------------------------------------------------------- helpers

  private Clan memberClan(CommandContext context, Player player) {
    Clan clan = playerClans.get(player.getUniqueId());
    if (clan == null) {
      context.fail("clan.not-member");
    }
    return clan;
  }

  private Clan leaderClan(CommandContext context, Player player) {
    Clan clan = memberClan(context, player);
    if (clan == null) {
      return null;
    }
    if (!clan.isLeader(player.getUniqueId())) {
      context.fail("clan.not-leader");
      return null;
    }
    return clan;
  }

  private String nameOf(UUID uuid) {
    String name = Bukkit.getOfflinePlayer(uuid).getName();
    return name != null ? name : uuid.toString().substring(0, 8);
  }

  private long now() {
    return System.currentTimeMillis();
  }

  private com.fracturedsmp.core.config.ConfigManager config() {
    return plugin.config();
  }

  private static String serializeMembers(List<UUID> members) {
    StringBuilder builder = new StringBuilder();
    for (UUID member : members) {
      if (!builder.isEmpty()) {
        builder.append(',');
      }
      builder.append(member);
    }
    return builder.toString();
  }

  private static String serializeRanks(Map<UUID, ClanRank> ranks) {
    StringBuilder builder = new StringBuilder();
    for (Map.Entry<UUID, ClanRank> entry : ranks.entrySet()) {
      if (!builder.isEmpty()) {
        builder.append(',');
      }
      builder.append(entry.getKey()).append(':').append(entry.getValue().name());
    }
    return builder.toString();
  }

  private void saveClan(Clan clan) {
    String name = clan.name;
    String displayName = clan.displayName;
    String color = clan.color.name();
    String members = serializeMembers(clan.members);
    String ranks = serializeRanks(clan.ranks);
    String createdBy = clan.createdBy.toString();
    long createdAt = clan.createdAt;
    storage
        .execute(
            connection -> {
              int updated;
              try (PreparedStatement statement =
                  connection.prepareStatement(
                      "UPDATE clans SET display_name = ?, color = ?, members = ?, ranks = ?, "
                          + "created_by = ? WHERE name = ?")) {
                statement.setString(1, displayName);
                statement.setString(2, color);
                statement.setString(3, members);
                statement.setString(4, ranks);
                statement.setString(5, createdBy);
                statement.setString(6, name);
                updated = statement.executeUpdate();
              }
              if (updated > 0) {
                return;
              }
              try (PreparedStatement statement =
                  connection.prepareStatement(
                      "INSERT INTO clans (name, display_name, prefix, suffix, color, members,"
                          + " ranks, created_by, created_at) VALUES (?, ?, '', '', ?, ?, ?, ?,"
                          + " ?)")) {
                statement.setString(1, name);
                statement.setString(2, displayName);
                statement.setString(3, color);
                statement.setString(4, members);
                statement.setString(5, ranks);
                statement.setString(6, createdBy);
                statement.setLong(7, createdAt);
                statement.executeUpdate();
              }
            })
        .exceptionally(
            error -> {
              plugin.getLogger().warning("Could not save clan " + name + ": " + error.getMessage());
              return null;
            });
  }

  private void removeClan(Clan clan) {
    cancelWarsFor(clan);
    for (String home : new ArrayList<>(clan.homes.keySet())) {
      deleteHome(clan.name, home);
    }
    clan.homes.clear();
    clans.remove(clan.name.toLowerCase(Locale.ROOT));
    clan.members.forEach(playerClans::remove);
    capitals.remove(clan.name.toLowerCase(Locale.ROOT));
    deleteCapital(clan.name);
    storage.execute(
        connection -> {
          try (PreparedStatement statement =
              connection.prepareStatement("DELETE FROM clans WHERE name = ?")) {
            statement.setString(1, clan.name);
            statement.executeUpdate();
          }
        });
  }

  private void saveCapital(String clanName, Location location) {
    String world = location.getWorld() == null ? "world" : location.getWorld().getName();
    double x = location.getX();
    double y = location.getY();
    double z = location.getZ();
    float yaw = location.getYaw();
    float pitch = location.getPitch();
    long savedAt = now();
    String key = clanName.toLowerCase(Locale.ROOT);
    storage
        .execute(
            connection -> {
              int updated;
              try (PreparedStatement statement =
                  connection.prepareStatement(
                      "UPDATE clan_capitals SET world = ?, x = ?, y = ?, z = ?, yaw = ?, "
                          + "pitch = ?, updated_at = ? WHERE clan_name = ?")) {
                statement.setString(1, world);
                statement.setDouble(2, x);
                statement.setDouble(3, y);
                statement.setDouble(4, z);
                statement.setFloat(5, yaw);
                statement.setFloat(6, pitch);
                statement.setLong(7, savedAt);
                statement.setString(8, key);
                updated = statement.executeUpdate();
              }
              if (updated > 0) {
                return;
              }
              try (PreparedStatement statement =
                  connection.prepareStatement(
                      "INSERT INTO clan_capitals (clan_name, world, x, y, z, yaw, pitch, "
                          + "updated_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?)")) {
                statement.setString(1, key);
                statement.setString(2, world);
                statement.setDouble(3, x);
                statement.setDouble(4, y);
                statement.setDouble(5, z);
                statement.setFloat(6, yaw);
                statement.setFloat(7, pitch);
                statement.setLong(8, savedAt);
                statement.executeUpdate();
              }
            })
        .exceptionally(
            error -> {
              plugin
                  .getLogger()
                  .warning("Could not save clan capital " + clanName + ": " + error.getMessage());
              return null;
            });
  }

  private void deleteCapital(String clanName) {
    storage.execute(
        connection -> {
          try (PreparedStatement statement =
              connection.prepareStatement("DELETE FROM clan_capitals WHERE clan_name = ?")) {
            statement.setString(1, clanName.toLowerCase(Locale.ROOT));
            statement.executeUpdate();
          }
        });
  }

  private void saveHome(String clanName, String key, Location location) {
    String world = location.getWorld() == null ? "world" : location.getWorld().getName();
    double x = location.getX();
    double y = location.getY();
    double z = location.getZ();
    float yaw = location.getYaw();
    float pitch = location.getPitch();
    long savedAt = now();
    storage.execute(
        connection -> {
          int updated;
          try (PreparedStatement statement =
              connection.prepareStatement(
                  "UPDATE clan_homes SET world = ?, x = ?, y = ?, z = ?, yaw = ?, pitch = ?, "
                      + "created_at = ? WHERE clan_name = ? AND home_name = ?")) {
            statement.setString(1, world);
            statement.setDouble(2, x);
            statement.setDouble(3, y);
            statement.setDouble(4, z);
            statement.setFloat(5, yaw);
            statement.setFloat(6, pitch);
            statement.setLong(7, savedAt);
            statement.setString(8, clanName);
            statement.setString(9, key);
            updated = statement.executeUpdate();
          }
          if (updated > 0) {
            return;
          }
          try (PreparedStatement statement =
              connection.prepareStatement(
                  "INSERT INTO clan_homes (clan_name, home_name, world, x, y, z, yaw, pitch, "
                      + "created_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)")) {
            statement.setString(1, clanName);
            statement.setString(2, key);
            statement.setString(3, world);
            statement.setDouble(4, x);
            statement.setDouble(5, y);
            statement.setDouble(6, z);
            statement.setFloat(7, yaw);
            statement.setFloat(8, pitch);
            statement.setLong(9, savedAt);
            statement.executeUpdate();
          }
        });
  }

  private void deleteHome(String clanName, String key) {
    storage.execute(
        connection -> {
          try (PreparedStatement statement =
              connection.prepareStatement(
                  "DELETE FROM clan_homes WHERE clan_name = ? AND home_name = ?")) {
            statement.setString(1, clanName);
            statement.setString(2, key);
            statement.executeUpdate();
          }
        });
  }

  // ---------------------------------------------------------------- totem, selection, combat

  /** Short war state for menus and the scoreboard, e.g. "Peace" or "War vs Nether". */
  public String warSummary(Clan clan) {
    if (clan == null) {
      return "Peace";
    }
    War war = warFor(clan.name.toLowerCase(Locale.ROOT));
    if (war == null) {
      return "Peace";
    }
    String opponent = war.opponentOf(clan.name.toLowerCase(Locale.ROOT));
    return "War vs " + nameOfClan(opponent) + " " + war.scoreOf(clan.name.toLowerCase(Locale.ROOT));
  }

  public boolean isAtWar(Clan first, Clan second) {
    if (first == null || second == null) {
      return false;
    }
    return warBetween(first.name.toLowerCase(Locale.ROOT), second.name.toLowerCase(Locale.ROOT))
        != null;
  }

  @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void onTotemPickup(org.bukkit.event.entity.EntityPickupItemEvent event) {
    if (event.getEntity() instanceof Player player) {
      plugin.scheduler().syncLater(() -> removeExtraLeaderTotems(player), 1L);
    }
  }

  @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void onTotemInventoryClick(org.bukkit.event.inventory.InventoryClickEvent event) {
    if (event.getWhoClicked() instanceof Player player) {
      plugin.scheduler().syncLater(() -> removeExtraLeaderTotems(player), 1L);
    }
  }

  @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void onTotemInventoryDrag(org.bukkit.event.inventory.InventoryDragEvent event) {
    if (event.getWhoClicked() instanceof Player player) {
      plugin.scheduler().syncLater(() -> removeExtraLeaderTotems(player), 1L);
    }
  }

  private boolean isLeaderTotem(ItemStack item) {
    if (item == null || item.getType() != Material.TOTEM_OF_UNDYING) {
      return false;
    }
    ItemMeta meta = item.getItemMeta();
    return meta != null && meta.getPersistentDataContainer().has(totemKey, PersistentDataType.BYTE);
  }

  private ItemStack createLeaderTotem(Player viewer) {
    int maxUses = Math.max(1, config().getInt("clans.leader-totem.max-uses", 1000));
    LeaderTotemState state =
        viewer == null
            ? new LeaderTotemState(maxUses)
            : totemStates.computeIfAbsent(
                viewer.getUniqueId(), ignored -> new LeaderTotemState(maxUses));
    ItemStack item =
        new ItemBuilder(Material.TOTEM_OF_UNDYING)
            .name(plugin.messages().get("clan.totem-item-name"))
            .lore(plugin.messages().getList("clan.totem-item-lore", "uses", state.remaining()))
            .glow(true)
            .build();
    ItemMeta meta = item.getItemMeta();
    if (meta != null) {
      meta.getPersistentDataContainer().set(totemKey, PersistentDataType.BYTE, (byte) 1);
      item.setItemMeta(meta);
    }
    return item;
  }

  private void giveTotem(CommandContext context) {
    if (context.isPlayer()) {
      Player player = context.player();
      boolean allowed =
          player.isOp()
              || plugin.roles().isLeader(player.getUniqueId())
              || plugin.roles().isCoOwner(player.getUniqueId())
              || plugin.roles().hasRole(player.getUniqueId(), Role.ADMIN)
              || plugin.permissions().has(player, PermissionNodes.ADMIN)
              || plugin.permissions().has(player, PermissionNodes.LEADER_TOTEM);
      if (!allowed) {
        context.fail("clan.totem-permission");
        return;
      }
      if (isInCombat(player.getUniqueId())) {
        context.fail("command.combat-blocked");
        return;
      }
    }
    if (!config().getBoolean("clans.leader-totem.enabled", true)) {
      context.fail("clan.totem-disabled");
      return;
    }
    Player target;
    if (context.argCount() >= 1) {
      target = Bukkit.getPlayerExact(context.arg(0));
      if (target == null) {
        context.send("general.unknown-player", "player", context.arg(0));
        return;
      }
    } else {
      target = context.playerOrFail();
    }
    if (hasLeaderTotem(target)) {
      context.fail("clan.totem-already-received");
      return;
    }
    boolean staffTarget = isStaffOrLeader(target);
    boolean staffCanObtain =
        config().getBoolean("clans.leader-totem.staff-obtainable", true)
            || config().getBoolean("clans.leader-totem.staff-can-obtain", true)
            || config().getBoolean("clans.leader-totem.obtainable-by-staff", true);
    if (staffTarget && !staffCanObtain) {
      context.fail("clan.totem-disabled");
      return;
    }
    if (staffTarget && staffCanObtain && totemRecipients.contains(target.getUniqueId())) {
      context.fail("clan.totem-already-received");
      return;
    }
    ItemStack totem = createLeaderTotem(target);
    if (target.getInventory().firstEmpty() < 0) {
      context.send("general.inventory-full");
      return;
    }
    var leftovers = target.getInventory().addItem(totem);
    if (!leftovers.isEmpty()) {
      context.send("general.inventory-full");
      return;
    }
    if (staffTarget && staffCanObtain) {
      totemRecipients.add(target.getUniqueId());
    }
    removeExtraLeaderTotems(target);
    context.send("clan.totem-given", "player", target.getName());
    audit.record(context.sender(), "leader_totem", target.getName(), "");
  }

  private void giveLeaderArmor(CommandContext context) {
    if (context.argCount() < 1) {
      context.fail("command.usage", "usage", "/leader armor <clan>");
      return;
    }
    if (context.isPlayer()) {
      Player player = context.player();
      boolean allowed =
          player.isOp()
              || plugin.roles().isLeader(player.getUniqueId())
              || plugin.roles().isCoOwner(player.getUniqueId())
              || plugin.roles().hasRole(player.getUniqueId(), Role.ADMIN)
              || plugin.permissions().has(player, PermissionNodes.ADMIN)
              || plugin.permissions().has(player, PermissionNodes.LEADER_TOTEM);
      if (!allowed) {
        context.fail("clan.totem-permission");
        return;
      }
      if (isInCombat(player.getUniqueId())) {
        context.fail("command.combat-blocked");
        return;
      }
      Long cooldownUntil = leaderCooldownUntil.get(player.getUniqueId());
      if (cooldownUntil != null && cooldownUntil > System.currentTimeMillis()) {
        context.fail(
            "clan.leader-cooldown",
            "time",
            TimeUtil.formatDuration(cooldownUntil - System.currentTimeMillis()));
        return;
      }
    }
    String clanKey = context.arg(0).toLowerCase(Locale.ROOT);
    Clan clan = clans.get(clanKey);
    if (clan == null) {
      // allow by name
      for (Clan c : clans.values()) {
        if (c.name.equalsIgnoreCase(context.arg(0))
            || c.displayName.equalsIgnoreCase(context.arg(0))) {
          clan = c;
          break;
        }
      }
    }
    if (clan == null) {
      context.fail("clan.unknown", "clan", context.arg(0));
      return;
    }
    if (!config().getBoolean("clans.leader-armor.enabled", true)) {
      context.fail("clan.totem-disabled");
      return;
    }
    Player target = context.playerOrFail();
    equipLeaderArmor(target, clan);

    context.send("clan.totem-given", "player", target.getName());
    audit.record(context.sender(), "leader_armor", target.getName(), clan.name);
    if (context.isPlayer()) {
      leaderCooldownUntil.put(
          context.player().getUniqueId(), System.currentTimeMillis() + 7L * 24 * 60 * 60 * 1000);
    }
  }

  private void giveGear(CommandContext context) {
    if (context.argCount() < 1) {
      context.fail("command.usage", "usage", "/leader gear <clan>");
      return;
    }
    if (context.isPlayer()) {
      Player player = context.player();
      boolean allowed =
          player.isOp()
              || plugin.roles().isLeader(player.getUniqueId())
              || plugin.roles().isCoOwner(player.getUniqueId())
              || plugin.roles().hasRole(player.getUniqueId(), Role.ADMIN)
              || plugin.permissions().has(player, PermissionNodes.ADMIN)
              || plugin.permissions().has(player, PermissionNodes.LEADER_TOTEM);
      if (!allowed) {
        context.fail("clan.totem-permission");
        return;
      }
      if (isInCombat(player.getUniqueId())) {
        context.fail("command.combat-blocked");
        return;
      }
      Long cooldownUntil = leaderCooldownUntil.get(player.getUniqueId());
      if (cooldownUntil != null && cooldownUntil > System.currentTimeMillis()) {
        context.fail(
            "clan.leader-cooldown",
            "time",
            TimeUtil.formatDuration(cooldownUntil - System.currentTimeMillis()));
        return;
      }
    }
    String clanKey = context.arg(0).toLowerCase(Locale.ROOT);
    Clan clan = clans.get(clanKey);
    if (clan == null) {
      for (Clan c : clans.values()) {
        if (c.name.equalsIgnoreCase(context.arg(0))
            || c.displayName.equalsIgnoreCase(context.arg(0))) {
          clan = c;
          break;
        }
      }
    }
    if (clan == null) {
      context.fail("clan.unknown", "clan", context.arg(0));
      return;
    }
    if (!config().getBoolean("clans.leader-armor.enabled", true)) {
      context.fail("clan.totem-disabled");
      return;
    }
    Player target = context.playerOrFail();
    equipLeaderArmor(target, clan);
    giveTotemIfAllowed(target);
    if (target.getInventory().firstEmpty() >= 0) {
      var leftovers = target.getInventory().addItem(createGoatHorn());
      if (!leftovers.isEmpty()) {
        // inventory full; ignore
      }
    }
    context.send("clan.totem-given", "player", target.getName());
    audit.record(context.sender(), "leader_gear", target.getName(), clan.name);
    if (context.isPlayer()) {
      leaderCooldownUntil.put(
          context.player().getUniqueId(), System.currentTimeMillis() + 7L * 24 * 60 * 60 * 1000);
    }
  }

  private boolean isStaffOrLeader(Player player) {
    if (player == null) {
      return false;
    }
    return player.isOp()
        || plugin.roles().isLeader(player.getUniqueId())
        || plugin.roles().isCoOwner(player.getUniqueId())
        || plugin.roles().hasRole(player.getUniqueId(), Role.ADMIN)
        || plugin.permissions().isStaff(player);
  }

  private void equipLeaderArmor(Player target, Clan clan) {
    org.bukkit.inventory.meta.trim.TrimMaterial trimMaterial;
    String key = clan.name.toLowerCase(Locale.ROOT);
    if (key.contains("vsader")) {
      trimMaterial = org.bukkit.inventory.meta.trim.TrimMaterial.NETHERITE;
    } else if (key.contains("arc")) {
      trimMaterial = org.bukkit.inventory.meta.trim.TrimMaterial.REDSTONE;
    } else {
      trimMaterial = org.bukkit.inventory.meta.trim.TrimMaterial.GOLD;
    }
    Material[] pieces = {
      Material.NETHERITE_HELMET,
      Material.NETHERITE_CHESTPLATE,
      Material.NETHERITE_LEGGINGS,
      Material.NETHERITE_BOOTS
    };
    for (Material mat : pieces) {
      ItemStack item = new ItemStack(mat);
      if (item.getItemMeta() instanceof org.bukkit.inventory.meta.ArmorMeta armorMeta) {
        armorMeta.setTrim(
            new org.bukkit.inventory.meta.trim.ArmorTrim(
                trimMaterial, org.bukkit.inventory.meta.trim.TrimPattern.SENTRY));
        item.setItemMeta(armorMeta);
      }
      item.addUnsafeEnchantment(org.bukkit.enchantments.Enchantment.PROTECTION, 4);
      item.addUnsafeEnchantment(org.bukkit.enchantments.Enchantment.UNBREAKING, 3);
      item.addUnsafeEnchantment(org.bukkit.enchantments.Enchantment.MENDING, 1);
      item.addUnsafeEnchantment(org.bukkit.enchantments.Enchantment.BINDING_CURSE, 1);
      if (mat == Material.NETHERITE_HELMET) {
        item.addUnsafeEnchantment(org.bukkit.enchantments.Enchantment.RESPIRATION, 3);
        item.addUnsafeEnchantment(org.bukkit.enchantments.Enchantment.AQUA_AFFINITY, 1);
      }
      if (mat == Material.NETHERITE_LEGGINGS) {
        item.addUnsafeEnchantment(org.bukkit.enchantments.Enchantment.SWIFT_SNEAK, 3);
      }
      if (mat == Material.NETHERITE_BOOTS) {
        item.addUnsafeEnchantment(org.bukkit.enchantments.Enchantment.FEATHER_FALLING, 4);
        item.addUnsafeEnchantment(org.bukkit.enchantments.Enchantment.DEPTH_STRIDER, 3);
        item.addUnsafeEnchantment(org.bukkit.enchantments.Enchantment.SOUL_SPEED, 3);
      }
      ItemMeta meta = item.getItemMeta();
      if (meta != null) {
        meta.getPersistentDataContainer().set(totemKey, PersistentDataType.BYTE, (byte) 1);
        meta.getPersistentDataContainer()
            .set(
                new NamespacedKey("fracturedsmp", "leader_armor_clan"),
                PersistentDataType.STRING,
                clan.name);
        String themeName = clan.displayName + " Leader " + prettyArmorName(mat);
        meta.displayName(net.kyori.adventure.text.Component.text(themeName));
        item.setItemMeta(meta);
      }
      if (mat == Material.NETHERITE_HELMET) target.getInventory().setHelmet(item);
      else if (mat == Material.NETHERITE_CHESTPLATE) target.getInventory().setChestplate(item);
      else if (mat == Material.NETHERITE_LEGGINGS) target.getInventory().setLeggings(item);
      else if (mat == Material.NETHERITE_BOOTS) target.getInventory().setBoots(item);
    }
  }

  private boolean hasLeaderTotem(Player player) {
    if (player == null) {
      return false;
    }
    for (ItemStack item : player.getInventory().getContents()) {
      if (isLeaderTotem(item)) {
        return true;
      }
    }
    return isLeaderTotem(player.getInventory().getItemInOffHand());
  }

  private boolean giveTotemIfAllowed(Player target) {
    boolean staffTarget = isStaffOrLeader(target);
    boolean staffCanObtain =
        config().getBoolean("clans.leader-totem.staff-obtainable", true)
            || config().getBoolean("clans.leader-totem.staff-can-obtain", true)
            || config().getBoolean("clans.leader-totem.obtainable-by-staff", true);
    if (staffTarget && !staffCanObtain) {
      return false;
    }
    if (staffTarget && staffCanObtain && totemRecipients.contains(target.getUniqueId())) {
      return false;
    }
    if (hasLeaderTotem(target)) {
      return false;
    }
    if (!config().getBoolean("clans.leader-totem.enabled", true)) {
      return false;
    }
    ItemStack totem = createLeaderTotem(target);
    if (target.getInventory().firstEmpty() < 0) {
      return false;
    }
    var leftovers = target.getInventory().addItem(totem);
    if (!leftovers.isEmpty()) {
      return false;
    }
    if (staffTarget && staffCanObtain) {
      totemRecipients.add(target.getUniqueId());
    }
    removeExtraLeaderTotems(target);
    return true;
  }

  private ItemStack createGoatHorn() {
    ItemStack item = new ItemStack(Material.GOAT_HORN);
    if (item.getItemMeta() instanceof org.bukkit.inventory.meta.MusicInstrumentMeta meta) {
      meta.setInstrument(
          org.bukkit.Registry.INSTRUMENT.get(
              io.papermc.paper.registry.keys.InstrumentKeys.SEEK_GOAT_HORN));
      item.setItemMeta(meta);
    }
    return item;
  }

  private void removeExtraLeaderTotems(Player player) {
    if (player == null) {
      return;
    }
    org.bukkit.inventory.PlayerInventory inv = player.getInventory();
    int kept = 0;
    for (int slot = 0; slot < inv.getSize(); slot++) {
      ItemStack item = inv.getItem(slot);
      if (isLeaderTotem(item)) {
        if (kept == 0) {
          kept = 1;
        } else {
          inv.setItem(slot, null);
        }
      }
    }
    ItemStack off = inv.getItemInOffHand();
    if (isLeaderTotem(off)) {
      if (kept == 0) {
        kept = 1;
      } else {
        inv.setItemInOffHand(new ItemStack(Material.AIR));
      }
    }
  }

  private String prettyArmorName(Material mat) {
    return mat.name().replace("NETHERITE_", "").toLowerCase(Locale.ROOT);
  }

  @EventHandler(priority = EventPriority.HIGH)
  public void onTotemResurrect(EntityResurrectEvent event) {
    if (!(event.getEntity() instanceof Player player)) {
      return;
    }
    ItemStack main = player.getInventory().getItemInMainHand();
    ItemStack off = player.getInventory().getItemInOffHand();
    boolean offHandTotem = isLeaderTotem(off);
    ItemStack totem = isLeaderTotem(main) ? main : isLeaderTotem(off) ? off : null;
    if (totem == null) {
      return;
    }
    // Only leaders with a valid clan may use the enchanted totem.
    if (!config().getBoolean("clans.leader-totem.enabled", true)) {
      event.setCancelled(true);
      plugin.messages().send(player, "clan.totem-disabled");
      plugin.feedback().sound(player, com.fracturedsmp.core.config.SoundProfile.Event.ERROR);
      return;
    }
    Clan clan = playerClans.get(player.getUniqueId());
    if (clan == null || clan.rankOf(player.getUniqueId()) != ClanRank.LEADER) {
      event.setCancelled(true);
      plugin.messages().send(player, "clan.totem-not-leader");
      plugin.feedback().sound(player, com.fracturedsmp.core.config.SoundProfile.Event.ERROR);
      return;
    }
    int maxUses = Math.max(1, config().getInt("clans.leader-totem.max-uses", 1000));
    LeaderTotemState state =
        totemStates.computeIfAbsent(player.getUniqueId(), ignored -> new LeaderTotemState(maxUses));
    if (!state.canActivate()) {
      event.setCancelled(true);
      plugin.messages().send(player, "clan.totem-depleted");
      plugin.feedback().sound(player, com.fracturedsmp.core.config.SoundProfile.Event.ERROR);
      return;
    }
    boolean last = state.activate();
    // Let vanilla resurrection happen, then refresh lore and restore the totem.
    event.setCancelled(false);
    plugin.feedback().sound(player, com.fracturedsmp.core.config.SoundProfile.Event.SUCCESS);
    plugin
        .scheduler()
        .syncLater(
            () -> {
              if (!player.isOnline()) {
                return;
              }
              plugin
                  .messages()
                  .send(player, "clan.totem-activation", "used", state.uses(), "max", maxUses);
              if (last) {
                plugin.messages().send(player, "clan.totem-vulnerable");
                plugin
                    .feedback()
                    .sound(player, com.fracturedsmp.core.config.SoundProfile.Event.ERROR);
              } else if (!isLeaderTotem(player.getInventory().getItemInMainHand())
                  && !isLeaderTotem(player.getInventory().getItemInOffHand())) {
                ItemStack refreshed = createLeaderTotem(player);
                if (offHandTotem) {
                  player.getInventory().setItemInOffHand(refreshed);
                } else {
                  player.getInventory().setItemInMainHand(refreshed);
                }
              }
            },
            1L);
  }

  private Player attackerOf(EntityDamageByEntityEvent event) {
    if (event.getDamager() instanceof Player player) {
      return player;
    }
    if (event.getDamager() instanceof org.bukkit.entity.Projectile projectile
        && projectile.getShooter() instanceof Player player) {
      return player;
    }
    return null;
  }

  @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
  public void onPlayerCombat(EntityDamageByEntityEvent event) {
    if (!(event.getEntity() instanceof Player victim)) {
      return;
    }
    Player attacker = attackerOf(event);
    if (attacker == null || attacker.getUniqueId().equals(victim.getUniqueId())) {
      return;
    }
    boolean globalPvp = config().getBoolean("combat.global-pvp", true);
    Clan attackerClan = playerClans.get(attacker.getUniqueId());
    Clan victimClan = playerClans.get(victim.getUniqueId());
    boolean sameClan = attackerClan != null && attackerClan == victimClan;
    ClanRank attackerRank =
        attackerClan == null ? null : attackerClan.rankOf(attacker.getUniqueId());
    ClanRank victimRank = victimClan == null ? null : victimClan.rankOf(victim.getUniqueId());
    boolean warActive =
        attackerClan != null && victimClan != null && isAtWar(attackerClan, victimClan);
    LeaderTotemState victimTotem = totemStates.get(victim.getUniqueId());
    boolean leaderVulnerable = victimTotem != null && victimTotem.exhausted();
    ClanCombatRules.Decision decision =
        ClanCombatRules.decide(
            globalPvp,
            attackerClan != null,
            victimClan != null,
            sameClan,
            attackerRank,
            victimRank,
            warActive,
            config().getBoolean("combat.require-war-for-clan-combat", true),
            leaderVulnerable);
    if (!decision.allowed()) {
      event.setCancelled(true);
      if (decision.messageKey() != null) {
        plugin.messages().sendActionBar(attacker, decision.messageKey());
      }
      return;
    }
    if (plugin.combat() != null) {
      plugin.combat().tag(attacker, victim);
    }
  }

  // ---------------------------------------------------------------- cross-dimension, rtp, pvp

  private boolean isLobbyWorld(World world) {
    if (world == null || plugin.moduleManager() == null) {
      return false;
    }
    return plugin
        .moduleManager()
        .module("lobby")
        .filter(LobbyModule.class::isInstance)
        .map(LobbyModule.class::cast)
        .map(module -> module.isLobby(new Location(world, 0, 0, 0)))
        .orElse(false);
  }

  private boolean isArmy(ClanRank rank) {
    return rank == ClanRank.SOLDIER || rank == ClanRank.COMMANDER || rank == ClanRank.LEADER;
  }

  @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
  public void onCrossDimension(PlayerTeleportEvent event) {
    if (config().getBoolean("clans.cross-dimension.allow-army-travel", false)) {
      return;
    }
    World to = event.getTo() == null ? null : event.getTo().getWorld();
    if (to == null || isLobbyWorld(to)) {
      return;
    }
    Player player = event.getPlayer();
    Clan clan = playerClans.get(player.getUniqueId());
    if (clan == null || !isArmy(clan.rankOf(player.getUniqueId()))) {
      return;
    }
    String home = dimensionOf(clan);
    if (home == null) {
      return;
    }
    String target = dimensionOfWorld(to);
    if (target == null || target.equals(home)) {
      return;
    }
    event.setCancelled(true);
    plugin
        .messages()
        .send(
            player,
            "clan.cross-dimension-blocked",
            "dimension",
            plugin.messages().raw("clan.dimension-" + home));
  }

  private World worldForDimension(String dimension) {
    String configured = config().getString("clans.dimensions." + dimension + ".world", "");
    if (configured != null && !configured.isBlank()) {
      World named = Bukkit.getWorld(configured.trim());
      if (named != null && !isLobbyWorld(named)) {
        return named;
      }
    }
    org.bukkit.World.Environment environment =
        switch (dimension) {
          case "nether" -> org.bukkit.World.Environment.NETHER;
          case "end" -> org.bukkit.World.Environment.THE_END;
          default -> org.bukkit.World.Environment.NORMAL;
        };
    for (World world : Bukkit.getWorlds()) {
      if (world.getEnvironment() == environment && !isLobbyWorld(world)) {
        return world;
      }
    }
    return null;
  }

  private String dimensionOfWorld(World world) {
    if (world == null || isLobbyWorld(world)) {
      return null;
    }
    if (world.getEnvironment() == org.bukkit.World.Environment.NETHER) {
      return "nether";
    }
    if (world.getEnvironment() == org.bukkit.World.Environment.THE_END) {
      return "end";
    }
    return "overworld";
  }

  /** Random teleport used by NPC actions: always targets the player's clan dimension. */
  public boolean rtpToClanDimension(Player player) {
    if (player == null) {
      return false;
    }
    if (!config().getBoolean("clans.rtp.enabled", true)) {
      plugin.messages().send(player, "clan.rtp-disabled");
      return false;
    }
    Clan clan = playerClans.get(player.getUniqueId());
    String dimension = clan == null ? null : dimensionOf(clan);
    if (dimension == null) {
      plugin.messages().send(player, clan == null ? "clan.rtp-no-clan" : "clan.rtp-no-dimension");
      return false;
    }
    return teleportRandomInDimension(player, dimension);
  }

  private void randomTeleport(CommandContext context) {
    Player player = context.playerOrFail();
    int cooldownSeconds = Math.max(0, config().getInt("clans.rtp.cooldown-seconds", 0));
    if (cooldownSeconds > 0) {
      long now = System.currentTimeMillis();
      Long until = rtpCooldownUntil.get(player.getUniqueId());
      if (until != null && until > now) {
        long remaining = Math.max(1, (until - now + 999L) / 1000L);
        context.fail("clan.rtp-cooldown", "seconds", remaining);
        return;
      }
    }
    if (!config().getBoolean("clans.rtp.enabled", true)) {
      context.fail("clan.rtp-disabled");
      return;
    }
    Clan clan = playerClans.get(player.getUniqueId());
    String dimension = clan == null ? null : dimensionOf(clan);
    if (dimension == null) {
      if (config().getBoolean("clans.rtp.require-clan", false)) {
        context.fail(clan == null ? "clan.rtp-no-clan" : "clan.rtp-no-dimension");
        return;
      }
      // No clan (or clan has no dimension): use the player's current dimension, else overworld.
      dimension = dimensionOfWorld(player.getWorld());
      if (dimension == null) {
        dimension = "overworld";
      }
    }
    if (!teleportRandomInDimension(player, dimension)) {
      context.fail("clan.rtp-failed");
      return;
    }
    int cd = Math.max(0, config().getInt("clans.rtp.cooldown-seconds", 0));
    if (cd > 0) {
      rtpCooldownUntil.put(player.getUniqueId(), System.currentTimeMillis() + cd * 1000L);
    }
  }

  private void leaderDimensionTeleport(CommandContext context, String dimension) {
    Player player = context.playerOrFail();
    World world = null;
    for (World candidate : Bukkit.getWorlds()) {
      if (dimension.equals("nether") && candidate.getEnvironment() == World.Environment.NETHER) {
        world = candidate;
        break;
      }
      if (dimension.equals("end") && candidate.getEnvironment() == World.Environment.THE_END) {
        world = candidate;
        break;
      }
    }
    if (world == null) {
      context.fail("clan.rtp-world-missing");
      return;
    }
    int minRadius = Math.max(0, config().getInt("clans.rtp.min-radius", 100));
    int maxRadius = Math.max(minRadius + 1, config().getInt("clans.rtp.max-radius", 1000));
    int attempts = Math.max(1, config().getInt("clans.rtp.attempts", 12));
    if (world.getEnvironment() == World.Environment.THE_END) {
      attempts = Math.max(attempts, 40);
    }
    double borderLimit = Math.max(1.0, world.getWorldBorder().getSize() / 2.0);
    java.util.concurrent.ThreadLocalRandom random =
        java.util.concurrent.ThreadLocalRandom.current();
    for (int i = 0; i < attempts; i++) {
      int x = random.nextInt(-maxRadius, maxRadius + 1);
      int z = random.nextInt(-maxRadius, maxRadius + 1);
      if (Math.abs(x) < minRadius && Math.abs(z) < minRadius) {
        continue;
      }
      if (Math.abs(x) > borderLimit || Math.abs(z) > borderLimit) {
        continue;
      }
      Location target = findSafeRtpLocation(world, x, z);
      if (target == null) {
        continue;
      }
      plugin
          .teleport()
          .start(
              player,
              target,
              0,
              () -> {
                plugin
                    .feedback()
                    .sound(player, com.fracturedsmp.core.config.SoundProfile.Event.TELEPORT);
              },
              null);
      return;
    }
    context.fail("clan.rtp-failed");
  }

  private boolean teleportRandomInDimension(Player player, String dimension) {
    World world = worldForDimension(dimension);
    if (world == null) {
      plugin.messages().send(player, "clan.rtp-world-missing");
      return false;
    }
    int minRadius = Math.max(0, config().getInt("clans.rtp.min-radius", 100));
    int maxRadius = Math.max(minRadius + 1, config().getInt("clans.rtp.max-radius", 1000));
    int attempts = Math.max(1, config().getInt("clans.rtp.attempts", 12));
    if (world.getEnvironment() == org.bukkit.World.Environment.THE_END) {
      attempts = Math.max(attempts, 40);
    }
    double borderLimit = Math.max(1.0, world.getWorldBorder().getSize() / 2.0);
    java.util.concurrent.ThreadLocalRandom random =
        java.util.concurrent.ThreadLocalRandom.current();
    for (int attempt = 0; attempt < attempts; attempt++) {
      double angle = random.nextDouble() * Math.PI * 2.0;
      int distance = minRadius + random.nextInt(Math.max(1, maxRadius - minRadius));
      int x = (int) Math.round(Math.cos(angle) * distance);
      int z = (int) Math.round(Math.sin(angle) * distance);
      if (Math.abs(x) > borderLimit || Math.abs(z) > borderLimit) {
        continue;
      }
      Location target = findSafeRtpLocation(world, x, z);
      if (target == null) {
        continue;
      }
      plugin
          .teleport()
          .start(
              player,
              target,
              TeleportWarmup.getDelay(plugin, "clans.rtp.warmup-seconds"),
              null,
              null);
      plugin.feedback().sound(player, SoundProfile.Event.TELEPORT);
      plugin
          .messages()
          .send(
              player,
              "clan.rtp-teleport",
              "dimension",
              plugin.messages().raw("clan.dimension-" + dimension));
      return true;
    }
    return false;
  }

  private Location findSafeRtpLocation(World world, int x, int z) {
    int minY = world.getMinHeight() + 1;
    if (world.getEnvironment() == org.bukkit.World.Environment.NETHER) {
      int roofY = Math.min(126, world.getMaxHeight() - 2);
      for (int y = roofY; y > minY; y--) {
        org.bukkit.block.Block below = world.getBlockAt(x, y - 1, z);
        if (below.isPassable() || below.isLiquid()) {
          continue;
        }
        org.bukkit.Material belowType = below.getType();
        if (belowType == org.bukkit.Material.BEDROCK
            || belowType == org.bukkit.Material.NETHER_WART_BLOCK && !below.isSolid()) {
          continue;
        }
        org.bukkit.block.Block feet = world.getBlockAt(x, y, z);
        org.bukkit.block.Block head = world.getBlockAt(x, y + 1, z);
        if (!feet.isPassable() || !head.isPassable()) {
          continue;
        }
        if (feet.isLiquid() || head.isLiquid()) {
          continue;
        }
        return new Location(world, x + 0.5, y, z + 0.5);
      }
      return null;
    }
    if (world.getEnvironment() == org.bukkit.World.Environment.THE_END) {
      for (int y = 80; y > minY; y--) {
        org.bukkit.block.Block below = world.getBlockAt(x, y - 1, z);
        if (below.isPassable() || below.isLiquid()) {
          continue;
        }
        if (below.getType() == org.bukkit.Material.BEDROCK) {
          continue;
        }
        org.bukkit.block.Block feet = world.getBlockAt(x, y, z);
        org.bukkit.block.Block head = world.getBlockAt(x, y + 1, z);
        if (!feet.isPassable() || !head.isPassable()) {
          continue;
        }
        if (feet.isLiquid() || head.isLiquid()) {
          continue;
        }
        return new Location(world, x + 0.5, y, z + 0.5);
      }
      return null;
    }
    int y = world.getHighestBlockYAt(x, z) + 1;
    if (y <= minY || y >= world.getMaxHeight() - 1) {
      return null;
    }
    org.bukkit.block.Block below = world.getBlockAt(x, y - 1, z);
    if (below.isLiquid() || below.isPassable()) {
      return null;
    }
    if (!world.getBlockAt(x, y, z).isPassable() || !world.getBlockAt(x, y + 1, z).isPassable()) {
      return null;
    }
    return new Location(world, x + 0.5, y, z + 0.5);
  }

  private void pvpCommand(CommandContext context) {
    if (context.argCount() == 0 || context.arg(0).equalsIgnoreCase("status")) {
      context.send(
          "combat.pvp-status",
          "state",
          config().getBoolean("combat.global-pvp", true) ? "enabled" : "disabled");
      return;
    }
    String action = context.arg(0).toLowerCase(Locale.ROOT);
    if (!action.equals("on") && !action.equals("off")) {
      context.usage("pvp <on|off|status>");
      return;
    }
    boolean enabled = action.equals("on");
    config().set("combat.global-pvp", enabled);
    config().saveFile("combat.global-pvp");
    context.send("combat.pvp-toggle", "state", enabled ? "enabled" : "disabled");
    audit.record(context.sender(), "pvp_toggle", "combat.global-pvp", String.valueOf(enabled));
  }

  private ClanColor forcedColor(String clanKey) {
    if (clanKey == null) {
      return null;
    }
    return switch (clanKey.toLowerCase(Locale.ROOT)) {
      case "vsaders" -> ClanColor.BLACK;
      case "arcs" -> ClanColor.RED;
      case "voidborn" -> ClanColor.PALE_YELLOW;
      default -> null;
    };
  }

  private ClanColor defaultColour() {
    return ClanColor.parse(config().getString("clans.default-colour", "gold"), ClanColor.GOLD);
  }
}
