package com.fracturedsmp.core.role;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.security.PlayerUuid;
import java.io.File;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

/**
 * Loads role definitions and player lists from roles.yml. A UUID under roles.&lt;role&gt;.uuids
 * assigns the role by account and always wins; a name under roles.&lt;role&gt;.players still works
 * for legacy and first-join binding.
 */
public final class RoleConfig {
  private static final List<Role> ASSIGNABLE_ROLES =
      List.of(
          Role.LEADER,
          Role.CO_OWNER,
          Role.ADMIN,
          Role.MODERATOR,
          Role.CLAN_LEADER,
          Role.HELPER,
          Role.MEDIA);

  private final FracturedSMPPlugin plugin;
  private final File file;
  private volatile Map<Role, RoleDefinition> definitions = Map.of();
  private volatile Map<Role, List<String>> configuredPlayers = Map.of();
  private volatile Map<Role, List<UUID>> configuredUuids = Map.of();

  public RoleConfig(FracturedSMPPlugin plugin) {
    this.plugin = plugin;
    this.file = new File(plugin.getDataFolder(), "roles.yml");
    reload();
  }

  public synchronized void reload() {
    Map<Role, RoleDefinition> loadedDefinitions = new EnumMap<>(Role.class);
    loadedDefinitions.putAll(PermissionResolver.defaults());
    Map<Role, List<String>> loadedPlayers = new EnumMap<>(Role.class);
    Map<Role, List<UUID>> loadedUuids = new EnumMap<>(Role.class);
    for (Role role : Role.values()) {
      loadedPlayers.put(role, List.of());
      loadedUuids.put(role, List.of());
    }
    YamlConfiguration configuration;
    try {
      if (file.exists()) {
        configuration = com.fracturedsmp.core.config.YamlConfigFiles.loadStrict(file.toPath());
      } else {
        configuration = new YamlConfiguration();
      }
    } catch (Exception exception) {
      plugin
          .getLogger()
          .warning(
              "Could not read roles.yml; file left unchanged and last valid roles are kept: "
                  + exception.getMessage());
      if (definitions.isEmpty()) {
        definitions = Map.copyOf(loadedDefinitions);
        configuredPlayers = Map.copyOf(loadedPlayers);
        configuredUuids = Map.copyOf(loadedUuids);
      }
      return;
    }
    ConfigurationSection section = configuration.getConfigurationSection("roles");
    if (section != null) {
      for (Role role : Role.values()) {
        ConfigurationSection roleSection = section.getConfigurationSection(role.id());
        if (roleSection == null) {
          continue;
        }
        String display = roleSection.getString("display", role.defaultDisplay());
        int priority = roleSection.getInt("priority", role.defaultPriority());
        List<String> permissions = roleSection.getStringList("permissions");
        RoleDefinition fallback = loadedDefinitions.get(role);
        Set<String> permissionSet =
            permissions.isEmpty() ? fallback.permissions() : new HashSet<>(permissions);
        String prefix = roleSection.getString("prefix", fallback.prefix());
        String suffix = roleSection.getString("suffix", fallback.suffix());
        String color = roleSection.getString("color", fallback.color());
        loadedDefinitions.put(
            role,
            new RoleDefinition(role, display, priority, permissionSet, prefix, suffix, color));
        if (role == Role.MEMBER) {
          continue;
        }
        List<String> names = new ArrayList<>();
        for (String raw : roleSection.getStringList("players")) {
          String name = raw == null ? "" : raw.trim();
          if (!name.isEmpty()) {
            names.add(name);
          }
        }
        List<UUID> uuids = new ArrayList<>();
        for (String raw : roleSection.getStringList("uuids")) {
          Optional<UUID> parsed = PlayerUuid.parse(raw);
          if (parsed.isEmpty()) {
            plugin
                .getLogger()
                .warning(
                    "roles.yml lists invalid UUID '"
                        + raw
                        + "' under "
                        + role.id()
                        + "; entry ignored.");
            continue;
          }
          if (!uuids.contains(parsed.get())) {
            uuids.add(parsed.get());
          }
        }
        if (role == Role.LEADER && names.size() + uuids.size() > 1) {
          plugin
              .getLogger()
              .warning(
                  "roles.yml lists "
                      + (names.size() + uuids.size())
                      + " leaders. Only one leader is allowed; the first entry is used.");
          if (!names.isEmpty()) {
            names = new ArrayList<>(List.of(names.getFirst()));
            uuids = new ArrayList<>();
          } else {
            uuids = new ArrayList<>(List.of(uuids.getFirst()));
          }
        }
        loadedPlayers.put(role, List.copyOf(names));
        loadedUuids.put(role, List.copyOf(uuids));
      }
    }
    definitions = Map.copyOf(loadedDefinitions);
    configuredPlayers = Map.copyOf(loadedPlayers);
    configuredUuids = Map.copyOf(loadedUuids);
  }

  public RoleDefinition definition(Role role) {
    return definitions.get(role);
  }

  public Map<Role, RoleDefinition> definitions() {
    return definitions;
  }

  public String display(Role role) {
    RoleDefinition definition = definitions.get(role);
    return definition == null ? role.defaultDisplay() : definition.display();
  }

  public int priority(Role role) {
    RoleDefinition definition = definitions.get(role);
    return definition == null ? role.defaultPriority() : definition.priority();
  }

  public String prefix(Role role) {
    RoleDefinition definition = definitions.get(role);
    return definition == null ? "" : definition.prefix();
  }

  public String suffix(Role role) {
    RoleDefinition definition = definitions.get(role);
    return definition == null ? "" : definition.suffix();
  }

  public String color(Role role) {
    RoleDefinition definition = definitions.get(role);
    return definition == null ? "white" : definition.color();
  }

  public List<String> players(Role role) {
    return configuredPlayers.getOrDefault(role, List.of());
  }

  public List<UUID> uuids(Role role) {
    return configuredUuids.getOrDefault(role, List.of());
  }

  /** True when roles.yml has any name or UUID entry for one of the staff/clan roles. */
  public boolean hasConfiguredEntries() {
    for (Role role : ASSIGNABLE_ROLES) {
      if (!players(role).isEmpty() || !uuids(role).isEmpty()) {
        return true;
      }
    }
    return false;
  }

  /**
   * Configured player names mapped to their role. Only leader and admin are listed; every other
   * player is a member by default and does not need to be written in roles.yml.
   */
  public Map<String, Role> configuredAssignments() {
    Map<String, Role> assignments = new LinkedHashMap<>();
    for (Role role : ASSIGNABLE_ROLES) {
      addNames(assignments, role);
    }
    return assignments;
  }

  private void addNames(Map<String, Role> assignments, Role role) {
    for (String name : players(role)) {
      assignments.putIfAbsent(name, role);
    }
  }

  private void addUuids(Map<UUID, Role> assignments, Role role) {
    for (UUID uuid : uuids(role)) {
      assignments.putIfAbsent(uuid, role);
    }
  }

  /** Configured UUID entries mapped to their role. These win over name entries. */
  public Map<UUID, Role> configuredUuidAssignments() {
    Map<UUID, Role> assignments = new LinkedHashMap<>();
    for (Role role : ASSIGNABLE_ROLES) {
      addUuids(assignments, role);
    }
    return assignments;
  }

  /** Finds the role listed for a player name in roles.yml. Spelling is case-sensitive. */
  public Optional<Role> configuredRoleFor(String playerName) {
    if (playerName == null || playerName.isBlank()) {
      return Optional.empty();
    }
    for (Role role : ASSIGNABLE_ROLES) {
      for (String name : players(role)) {
        if (name.equals(playerName)) {
          return Optional.of(role);
        }
      }
    }
    return Optional.empty();
  }

  /** Finds the role for an account: a UUID entry wins, then an exact name entry. */
  public Optional<Role> configuredRoleFor(UUID playerId, String playerName) {
    if (playerId != null) {
      for (Role role : ASSIGNABLE_ROLES) {
        if (uuids(role).contains(playerId)) {
          return Optional.of(role);
        }
      }
    }
    return configuredRoleFor(playerName);
  }

  /** The single configured leader name, if any. */
  public Optional<String> leaderName() {
    List<String> leaders = players(Role.LEADER);
    return leaders.isEmpty() ? Optional.empty() : Optional.of(leaders.getFirst());
  }

  /** The single configured leader UUID, if any. */
  public Optional<UUID> leaderUuid() {
    List<UUID> leaders = uuids(Role.LEADER);
    return leaders.isEmpty() ? Optional.empty() : Optional.of(leaders.getFirst());
  }

  /** True when another player is already the configured leader, by UUID or by name. */
  public boolean hasOtherLeader(UUID playerId, String playerName) {
    Optional<UUID> leaderId = leaderUuid();
    if (leaderId.isPresent()) {
      return playerId == null || !leaderId.get().equals(playerId);
    }
    if (playerName == null || playerName.isBlank()) {
      return leaderName().isPresent();
    }
    String key = playerName.trim();
    return leaderName().filter(name -> !name.equalsIgnoreCase(key)).isPresent();
  }

  /** True when another player is already the configured leader. */
  public boolean hasOtherLeader(String playerName) {
    return hasOtherLeader(null, playerName);
  }

  /**
   * Writes a player into one role list in roles.yml by name (legacy helper). Prefer {@link
   * #assignPlayer(UUID, String, Role)} which stores the UUID.
   */
  public synchronized void assignPlayer(String playerName, Role role) {
    assignPlayer(null, playerName, role);
  }

  /**
   * Writes a player into one role list in roles.yml. When a UUID is given it is stored under uuids;
   * the matching name is removed so the role follows the account. Assigning member removes the
   * player from every list.
   */
  public synchronized void assignPlayer(UUID playerId, String playerName, Role role) {
    String name = playerName == null ? "" : playerName.trim();
    if ((playerId == null && name.isEmpty()) || role == null) {
      return;
    }
    YamlConfiguration configuration;
    try {
      configuration =
          file.exists()
              ? com.fracturedsmp.core.config.YamlConfigFiles.loadStrict(file.toPath())
              : new YamlConfiguration();
    } catch (Exception exception) {
      plugin
          .getLogger()
          .warning("Could not update roles.yml; file left unchanged: " + exception.getMessage());
      return;
    }
    ConfigurationSection rolesSection = configuration.getConfigurationSection("roles");
    if (rolesSection == null) {
      rolesSection = configuration.createSection("roles");
    }
    String uuidText = playerId == null ? null : playerId.toString();
    for (Role candidate : ASSIGNABLE_ROLES) {
      ConfigurationSection section = rolesSection.getConfigurationSection(candidate.id());
      if (section == null) {
        continue;
      }
      List<String> names = new ArrayList<>(section.getStringList("players"));
      List<String> storedUuids = new ArrayList<>(section.getStringList("uuids"));
      boolean changed = false;
      changed |= names.removeIf(existing -> !name.isEmpty() && existing.equalsIgnoreCase(name));
      changed |= storedUuids.removeIf(existing -> uuidText != null && sameUuid(existing, uuidText));
      if (candidate == role) {
        if (candidate == Role.LEADER) {
          if (!names.isEmpty() || !storedUuids.isEmpty()) {
            names.clear();
            storedUuids.clear();
            changed = true;
          }
        }
        if (playerId != null) {
          if (!storedUuids.contains(uuidText)) {
            storedUuids.add(uuidText);
            changed = true;
          }
        } else if (!containsIgnoreCase(names, name)) {
          names.add(name);
          changed = true;
        }
      }
      if (changed) {
        section.set("players", names);
        section.set("uuids", storedUuids);
      }
    }
    save(configuration);
    reload();
  }

  private static boolean sameUuid(String raw, String canonical) {
    Optional<UUID> parsed = PlayerUuid.parse(raw);
    return parsed.isPresent() && parsed.get().toString().equals(canonical);
  }

  private boolean containsIgnoreCase(List<String> names, String target) {
    for (String name : names) {
      if (name.equalsIgnoreCase(target)) {
        return true;
      }
    }
    return false;
  }

  private void save(YamlConfiguration configuration) {
    if (!com.fracturedsmp.core.config.YamlConfigFiles.writeAtomically(
        file.toPath(), configuration, plugin.getLogger(), false)) {
      plugin.getLogger().warning("Could not save roles.yml; file left unchanged.");
    }
  }

  public Set<String> allGrantedPermissions() {
    Set<String> permissions = new HashSet<>();
    for (RoleDefinition definition : definitions.values()) {
      permissions.addAll(definition.permissions());
    }
    return permissions;
  }
}
