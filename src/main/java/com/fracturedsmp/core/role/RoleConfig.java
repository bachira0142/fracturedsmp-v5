package com.fracturedsmp.core.role;

import com.fracturedsmp.FracturedSMPPlugin;
import java.io.File;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

/**
 * Loads role definitions and player lists from roles.yml. Typing a player name under
 * roles.&lt;role&gt;.players assigns that role to the player.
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

  public RoleConfig(FracturedSMPPlugin plugin) {
    this.plugin = plugin;
    this.file = new File(plugin.getDataFolder(), "roles.yml");
    reload();
  }

  public synchronized void reload() {
    Map<Role, RoleDefinition> loadedDefinitions = new EnumMap<>(Role.class);
    loadedDefinitions.putAll(PermissionResolver.defaults());
    Map<Role, List<String>> loadedPlayers = new EnumMap<>(Role.class);
    for (Role role : Role.values()) {
      loadedPlayers.put(role, List.of());
    }
    YamlConfiguration configuration = YamlConfiguration.loadConfiguration(file);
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
        if (role == Role.LEADER && names.size() > 1) {
          plugin
              .getLogger()
              .warning(
                  "roles.yml lists "
                      + names.size()
                      + " leaders. Only one leader is allowed; using '"
                      + names.getFirst()
                      + "'.");
          names = new ArrayList<>(List.of(names.getFirst()));
        }
        loadedPlayers.put(role, List.copyOf(names));
      }
    }
    definitions = Map.copyOf(loadedDefinitions);
    configuredPlayers = Map.copyOf(loadedPlayers);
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

  public Map<String, Role> configuredAssignments() {
    Map<String, Role> assignments = new LinkedHashMap<>();
    for (Role role : ASSIGNABLE_ROLES) {
      addNames(assignments, role);
    }
    return assignments;
  }

  private void addNames(Map<String, Role> assignments, Role role) {
    for (String name : players(role)) {
      assignments.putIfAbsent(name.toLowerCase(Locale.ROOT), role);
    }
  }

  public Optional<Role> configuredRoleFor(String playerName) {
    if (playerName == null || playerName.isBlank()) {
      return Optional.empty();
    }
    String key = playerName.toLowerCase(Locale.ROOT);
    for (Role role : ASSIGNABLE_ROLES) {
      for (String name : players(role)) {
        if (name.equalsIgnoreCase(key)) {
          return Optional.of(role);
        }
      }
    }
    return Optional.empty();
  }

  public Optional<String> leaderName() {
    List<String> leaders = players(Role.LEADER);
    return leaders.isEmpty() ? Optional.empty() : Optional.of(leaders.getFirst());
  }

  public boolean hasOtherLeader(String playerName) {
    if (playerName == null || playerName.isBlank()) {
      return false;
    }
    String key = playerName.trim();
    return leaderName().filter(name -> !name.equalsIgnoreCase(key)).isPresent();
  }

  public synchronized void assignPlayer(String playerName, Role role) {
    String name = playerName == null ? "" : playerName.trim();
    if (name.isEmpty() || role == null) {
      return;
    }
    YamlConfiguration configuration = YamlConfiguration.loadConfiguration(file);
    ConfigurationSection rolesSection = configuration.getConfigurationSection("roles");
    if (rolesSection == null) {
      rolesSection = configuration.createSection("roles");
    }
    for (Role candidate : ASSIGNABLE_ROLES) {
      ConfigurationSection section = rolesSection.getConfigurationSection(candidate.id());
      if (section == null) {
        if (candidate != role) {
          continue;
        }
        section = rolesSection.createSection(candidate.id());
      }
      List<String> names = new ArrayList<>(section.getStringList("players"));
      boolean changed = names.removeIf(existing -> existing.equalsIgnoreCase(name));
      if (candidate == role) {
        if (candidate == Role.LEADER && !names.isEmpty()) {
          names.clear();
          changed = true;
        }
        if (!containsIgnoreCase(names, name)) {
          names.add(name);
          changed = true;
        }
      }
      if (changed) {
        section.set("players", names);
      }
    }
    save(configuration);
    reload();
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
    try {
      if (file.getParentFile() != null) {
        file.getParentFile().mkdirs();
      }
      configuration.save(file);
    } catch (Exception exception) {
      plugin.getLogger().warning("Could not save roles.yml: " + exception.getMessage());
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
