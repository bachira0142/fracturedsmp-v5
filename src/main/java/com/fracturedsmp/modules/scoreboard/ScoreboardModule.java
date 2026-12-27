package com.fracturedsmp.modules.scoreboard;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.module.AbstractModule;
import com.fracturedsmp.core.module.ModuleInfo;
import com.fracturedsmp.core.player.PlayerData;
import com.fracturedsmp.modules.clans.ClanModule;
import com.fracturedsmp.util.Text;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Score;
import org.bukkit.scoreboard.Scoreboard;

/**
 * Per-player sidebar driven by the scoreboard section of config.yml. Updates at the configured
 * interval (default once per second), and only pushes lines whose rendered component actually
 * changed. Score entries are stable technical keys; visible text is Adventure.
 */
public final class ScoreboardModule extends AbstractModule implements Listener {
  private static final String OBJECTIVE = "fractured";
  private static final String DEFAULT_TITLE = "<bold>FRACTURED SMP</bold>";

  private final Map<UUID, List<Component>> lastLines = new ConcurrentHashMap<>();
  private final Map<UUID, List<Object>> lastInputs = new ConcurrentHashMap<>();
  private final Map<UUID, Component> lastTitle = new ConcurrentHashMap<>();
  private volatile boolean active;
  private boolean enabled;
  private long intervalMillis = 1000L;
  private long lastTickMillis;

  public ScoreboardModule(FracturedSMPPlugin plugin) {
    super(plugin, new ModuleInfo("scoreboard", "Scoreboard", "Per-player sidebar", true));
    load();
  }

  private ClanModule clans() {
    if (plugin.moduleManager() == null) {
      return null;
    }
    return plugin
        .moduleManager()
        .module("clans")
        .filter(ClanModule.class::isInstance)
        .map(ClanModule.class::cast)
        .orElse(null);
  }

  private void load() {
    enabled = plugin.config().getBoolean("scoreboard.enabled", true);
    intervalMillis =
        Math.max(1, plugin.config().getInt("scoreboard.update-interval-seconds", 1)) * 1000L;
  }

  @Override
  protected void onEnable() {
    active = true;
    listen(this);
    schedule(this::tick, 20L, 20L);
    for (Player player : Bukkit.getOnlinePlayers()) {
      apply(player);
    }
  }

  @Override
  protected void onDisable() {
    active = false;
    for (Player player : Bukkit.getOnlinePlayers()) {
      player.setScoreboard(Bukkit.getScoreboardManager().getMainScoreboard());
    }
    lastLines.clear();
    lastInputs.clear();
    lastTitle.clear();
  }

  @Override
  protected void onReload() {
    active = true;
    load();
    lastLines.clear();
    lastInputs.clear();
    lastTitle.clear();
    if (!enabled) {
      for (Player player : Bukkit.getOnlinePlayers()) {
        player.setScoreboard(Bukkit.getScoreboardManager().getMainScoreboard());
      }
      plugin.applyNametagsTo(Bukkit.getScoreboardManager().getMainScoreboard());
      return;
    }
    for (Player player : Bukkit.getOnlinePlayers()) {
      apply(player);
    }
  }

  @EventHandler
  public void onJoin(PlayerJoinEvent event) {
    plugin.scheduler().syncLater(() -> apply(event.getPlayer()), 40L);
  }

  @EventHandler
  public void onQuit(PlayerQuitEvent event) {
    lastLines.remove(event.getPlayer().getUniqueId());
    lastInputs.remove(event.getPlayer().getUniqueId());
    lastTitle.remove(event.getPlayer().getUniqueId());
  }

  private void tick() {
    if (!active || !enabled) {
      return;
    }
    long now = System.currentTimeMillis();
    if (now - lastTickMillis < intervalMillis) {
      return;
    }
    lastTickMillis = now;
    for (Player player : Bukkit.getOnlinePlayers()) {
      PlayerData data = plugin.playerService().get(player.getUniqueId()).orElse(null);
      if (data == null) {
        continue;
      }
      if (!data.settings().scoreboard()) {
        if (player.getScoreboard() != Bukkit.getScoreboardManager().getMainScoreboard()) {
          player.setScoreboard(Bukkit.getScoreboardManager().getMainScoreboard());
          plugin.applyNametagsTo(Bukkit.getScoreboardManager().getMainScoreboard());
          lastLines.remove(player.getUniqueId());
          lastInputs.remove(player.getUniqueId());
          lastTitle.remove(player.getUniqueId());
        }
        continue;
      }
      apply(player);
    }
  }

  private void apply(Player player) {
    if (!active || !enabled || !player.isOnline()) {
      return;
    }
    PlayerData data = plugin.playerService().get(player.getUniqueId()).orElse(null);
    if (data == null || !data.settings().scoreboard()) {
      return;
    }
    Scoreboard scoreboard = player.getScoreboard();
    Objective objective = scoreboard.getObjective(OBJECTIVE);
    if (objective == null || scoreboard == Bukkit.getScoreboardManager().getMainScoreboard()) {
      scoreboard = Bukkit.getScoreboardManager().getNewScoreboard();
      objective = scoreboard.registerNewObjective(OBJECTIVE, Criteria.DUMMY, title());
      objective.setDisplaySlot(DisplaySlot.SIDEBAR);
      player.setScoreboard(scoreboard);
      plugin.applyNametagsTo(scoreboard);
      lastLines.remove(player.getUniqueId());
      lastInputs.remove(player.getUniqueId());
    }
    Component title = title();
    Component previousTitle = lastTitle.put(player.getUniqueId(), title);
    if (!title.equals(previousTitle)) {
      objective.displayName(title);
    }
    String teamPrefix = "";
    String clanName = "None";
    String clanTag = "";
    String rankName = "None";
    String dimensionName = "-";
    String warState = "Peace";
    ClanModule clanModule = clans();
    if (clanModule != null) {
      var clan = clanModule.getPlayerClan(player.getUniqueId());
      if (clan.isPresent()) {
        teamPrefix = clan.get().prefix().trim();
        clanName = clan.get().displayName;
        clanTag = clan.get().colouredTag();
        rankName = clan.get().rankOf(player.getUniqueId()).name();
        String dimension = clanModule.dimensionOf(clan.get());
        if (dimension != null) {
          dimensionName = plugin.messages().raw("clan.dimension-" + dimension);
        }
        warState = clanModule.warSummary(clan.get());
      }
    }
    long playtimeMinutes = data.playtimeSeconds() / 60L;
    String balance = plugin.config().formatMoney(data.balanceCents());
    String roleDisplay = plugin.roles().displayRoles(player.getUniqueId());
    double kdrValue =
        data.deaths() <= 0L ? (double) data.kills() : ((double) data.kills() / data.deaths());
    String kdr = String.format(java.util.Locale.ROOT, "%.2f", kdrValue);
    int online = plugin.vanish().visibleOnlineCount(player);
    List<Object> inputs =
        List.of(
            player.getName(),
            roleDisplay,
            balance,
            data.shards(),
            online,
            player.getPing(),
            teamPrefix,
            clanName,
            clanTag,
            rankName,
            dimensionName,
            warState,
            data.kills(),
            data.deaths(),
            kdr,
            playtimeMinutes);
    if (inputs.equals(lastInputs.get(player.getUniqueId()))
        && lastLines.containsKey(player.getUniqueId())) {
      return;
    }
    List<Component> rendered =
        renderLines(
            "player",
            player.getName(),
            "role",
            roleDisplay,
            "balance",
            balance,
            "shards",
            data.shards(),
            "online",
            online,
            "max_players",
            Bukkit.getMaxPlayers(),
            "ping",
            player.getPing(),
            "team",
            teamPrefix,
            "clan",
            clanName,
            "clan_tag",
            Text.parse(clanTag),
            "rank",
            rankName,
            "dimension",
            dimensionName,
            "war",
            warState,
            "world",
            player.getWorld().getName(),
            "kills",
            data.kills(),
            "deaths",
            data.deaths(),
            "kdr",
            kdr,
            "playtime",
            playtimeMinutes);
    if (rendered.size() > 15) {
      rendered = rendered.subList(0, 15);
    }
    List<Component> previous = lastLines.get(player.getUniqueId());
    if (previous != null && previous.size() == rendered.size() && previous.equals(rendered)) {
      return;
    }
    if (previous != null) {
      for (int index = rendered.size(); index < previous.size(); index++) {
        try {
          scoreboard.resetScores(lineKey(index));
        } catch (IllegalStateException e) {
          plugin
              .getLogger()
              .warning(
                  "Failed to reset scoreboard score at line "
                      + index
                      + " (entry may not be registered): "
                      + e.getMessage());
        }
      }
    }
    List<Component> copy = new ArrayList<>(rendered);
    for (int index = 0; index < copy.size(); index++) {
      Score score = objective.getScore(lineKey(index));
      Component text = copy.get(index);
      if (previous == null || index >= previous.size() || !text.equals(previous.get(index))) {
        score.customName(text);
      }
      score.setScore(copy.size() - index);
    }
    lastLines.put(player.getUniqueId(), copy);
    lastInputs.put(player.getUniqueId(), inputs);
    if (plugin.config().debug()) {
      plugin
          .getLogger()
          .info("Scoreboard refreshed for " + player.getName() + " (" + Text.plain(title) + ")");
    }
  }

  private Component title() {
    String raw = plugin.config().getString("scoreboard.title", DEFAULT_TITLE);
    return MiniMessage.miniMessage().deserialize(raw == null ? DEFAULT_TITLE : raw);
  }

  private List<Component> renderLines(Object... placeholders) {
    List<String> lines = plugin.config().getStringList("scoreboard.lines");
    List<Component> components = new ArrayList<>(lines.size());
    for (String line : lines) {
      components.add(MiniMessage.miniMessage().deserialize(apply(line, placeholders)));
    }
    return components;
  }

  private String apply(String template, Object... placeholders) {
    String result = template;
    for (int index = 0; index + 1 < placeholders.length; index += 2) {
      String placeholder = String.valueOf(placeholders[index]);
      Object value = placeholders[index + 1];
      String replacement;
      if (value instanceof Component component) {
        replacement = MiniMessage.miniMessage().serialize(component);
      } else {
        replacement = MiniMessage.miniMessage().escapeTags(String.valueOf(value));
      }
      result = result.replace("{" + placeholder + "}", replacement);
    }
    return result;
  }

  private String lineKey(int index) {
    return "line_" + index;
  }
}
