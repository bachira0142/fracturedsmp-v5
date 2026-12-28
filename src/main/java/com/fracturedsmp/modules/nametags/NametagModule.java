package com.fracturedsmp.modules.nametags;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.module.AbstractModule;
import com.fracturedsmp.core.module.ModuleInfo;
import com.fracturedsmp.core.role.Role;
import com.fracturedsmp.core.role.RoleConfig;
import com.fracturedsmp.util.Text;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Locale;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

/**
 * Scoreboard-team nametags and priority-sorted tab list names for all server roles. Prefix, suffix
 * and colour come from roles.yml (and config.yml -> nametags). Work is event driven: join, quit,
 * role change and reload. No per-tick scans.
 */
public final class NametagModule extends AbstractModule implements Listener {
  private final RoleConfig roleConfig;
  private volatile boolean active;

  public NametagModule(FracturedSMPPlugin plugin) {
    super(
        plugin, new ModuleInfo("nametags", "Nametags", "Role prefixes and colours on heads", true));
    this.roleConfig = plugin.roles().config();
  }

  @Override
  protected void onEnable() {
    active = true;
    listen(this);
    applyAll();
  }

  @Override
  protected void onDisable() {
    active = false;
    Scoreboard main = mainScoreboard();
    if (main != null) {
      cleanBoard(main);
    }
    for (Player player : Bukkit.getOnlinePlayers()) {
      cleanBoard(player.getScoreboard());
      player.playerListName(null);
    }
  }

  @Override
  protected void onReload() {
    active = true;
    applyAll();
  }

  @EventHandler
  public void onJoin(PlayerJoinEvent event) {
    plugin.scheduler().syncLater(this::applyAll, 20L);
  }

  @EventHandler
  public void onQuit(PlayerQuitEvent event) {
    String name = event.getPlayer().getName();
    plugin
        .scheduler()
        .syncLater(
            () -> {
              if (!active) {
                return;
              }
              Scoreboard main = mainScoreboard();
              if (main != null) {
                removeEntry(main, name);
              }
              for (Player online : Bukkit.getOnlinePlayers()) {
                removeEntry(online.getScoreboard(), name);
              }
            },
            1L);
  }

  /** Rebuilds nametags on every online player's scoreboard and refreshes tab list names. */
  public void applyAll() {
    if (!active) {
      return;
    }
    boolean enabled = plugin.config().getBoolean("nametags.enabled", true);
    if (!enabled) {
      for (Player viewer : Bukkit.getOnlinePlayers()) {
        cleanBoard(viewer.getScoreboard());
        viewer.playerListName(Component.text(viewer.getName()));
      }
      return;
    }
    for (Player viewer : Bukkit.getOnlinePlayers()) {
      applyBoard(viewer.getScoreboard());
      applyTabName(viewer);
    }
  }

  /** Adds the role teams to a scoreboard, used when another module creates a per-player board. */
  public void applyToScoreboard(Scoreboard board) {
    if (!active || board == null) {
      return;
    }
    if (!plugin.config().getBoolean("nametags.enabled", true)) {
      cleanBoard(board);
      return;
    }
    applyBoard(board);
  }

  private void applyBoard(Scoreboard board) {
    if (board == null) {
      return;
    }
    ensureTeams(board);
    for (Player target : Bukkit.getOnlinePlayers()) {
      Role role = plugin.roles().primaryRole(target.getUniqueId());
      for (Role candidate : Role.values()) {
        Team team = board.getTeam(teamName(candidate));
        if (team == null) {
          continue;
        }
        if (candidate == role) {
          team.addEntry(target.getName());
        } else {
          team.removeEntry(target.getName());
        }
      }
    }
  }

  private void applyTabName(Player player) {
    Role role = plugin.roles().primaryRole(player.getUniqueId());
    String prefix = prefix(role);
    String suffix = suffix(role);
    String color = roleConfig.color(role);
    Component tab =
        Text.parse(
            "<!italic>"
                + prefix
                + "<"
                + safeColor(color)
                + ">"
                + Text.escape(player.getName())
                + "</"
                + safeColor(color)
                + ">"
                + suffix);
    player.playerListName(tab);
  }

  private void ensureTeams(Scoreboard board) {
    for (Role role : Role.values()) {
      Team legacy = board.getTeam("fs_" + role.id());
      if (legacy != null) {
        legacy.unregister();
      }
      Team team = board.getTeam(teamName(role));
      if (team == null) {
        team = board.registerNewTeam(teamName(role));
      }
      team.prefix(Text.parse("<!italic>" + prefix(role)));
      team.suffix(Text.parse("<!italic>" + suffix(role)));
      team.color(colorOf(role));
    }
  }

  private String prefix(Role role) {
    String raw = roleConfig.prefix(role);
    if (raw == null || raw.isBlank()) {
      return "";
    }
    return raw.endsWith(" ") ? raw : raw + " ";
  }

  private String suffix(Role role) {
    String raw = roleConfig.suffix(role);
    if (raw == null || raw.isBlank()) {
      return "";
    }
    return raw.startsWith(" ") ? raw : " " + raw;
  }

  private NamedTextColor colorOf(Role role) {
    return NamedTextColor.NAMES.value(safeColor(roleConfig.color(role)));
  }

  private String safeColor(String raw) {
    String color = raw == null || raw.isBlank() ? "white" : raw.trim().toLowerCase(Locale.ROOT);
    return NamedTextColor.NAMES.value(color) == null ? "white" : color;
  }

  /** Priority-prefixed team name (<= 16 chars) so Tab sorts Leader -> Co-Owner -> ... -> Member. */
  public static String sortedTeamName(Role role, int rankIndex) {
    String base = String.format(Locale.ROOT, "f%02d_%s", rankIndex, role.id());
    return base.length() <= 16 ? base : base.substring(0, 16);
  }

  private String teamName(Role role) {
    Role[] ordered =
        Arrays.stream(Role.values())
            .sorted(Comparator.comparingInt(roleConfig::priority).reversed())
            .toArray(Role[]::new);
    for (int index = 0; index < ordered.length; index++) {
      if (ordered[index] == role) {
        return sortedTeamName(role, index + 1);
      }
    }
    return sortedTeamName(role, 99);
  }

  private Scoreboard mainScoreboard() {
    return Bukkit.getScoreboardManager() == null
        ? null
        : Bukkit.getScoreboardManager().getMainScoreboard();
  }

  private void cleanBoard(Scoreboard board) {
    if (board == null) {
      return;
    }
    for (Role role : Role.values()) {
      Team current = board.getTeam(teamName(role));
      if (current != null) {
        current.unregister();
      }
      Team legacy = board.getTeam("fs_" + role.id());
      if (legacy != null) {
        legacy.unregister();
      }
    }
  }

  private void removeEntry(Scoreboard board, String name) {
    if (board == null) {
      return;
    }
    for (Role role : Role.values()) {
      Team team = board.getTeam(teamName(role));
      if (team != null && team.hasEntry(name)) {
        team.removeEntry(name);
      }
    }
  }
}
