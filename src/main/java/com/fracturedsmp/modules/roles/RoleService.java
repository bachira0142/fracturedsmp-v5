package com.fracturedsmp.modules.roles;

import com.fracturedsmp.core.integrations.LuckPermsIntegration;
import com.fracturedsmp.core.integrations.TabIntegration;
import com.fracturedsmp.core.perf.PerformanceGuardrail;
import com.fracturedsmp.core.security.ModerationService;
import com.fracturedsmp.core.security.VanishService;
import com.fracturedsmp.economy.MoneyUtil;
import com.fracturedsmp.modules.bounty.BountyService;
import com.fracturedsmp.modules.scoreboard.ScoreboardModule;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import java.util.regex.Pattern;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.modules.cosmetics.CosmeticsService;
import com.fracturedsmp.modules.factions.FactionService;
import com.fracturedsmp.modules.grace.GracePeriodService;
import com.fracturedsmp.modules.teams.TeamService;
import com.fracturedsmp.storage.DatabaseManager;
import com.destroystokyo.paper.profile.PlayerProfile;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextReplacementConfig;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.permissions.PermissionAttachment;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class RoleService implements Listener {
    public record RoleDef(String id, String display, String prefix, String chatColor, int priority, int homeLimit, List<String> inherits, List<String> permissions) {}
    public record OverrideDef(String prefix, String displayName, String chatColor) {}

    private static final MiniMessage MM = MiniMessage.miniMessage();

    private final Plugin plugin;
    private final DatabaseManager db;
    private final TeamService teams;
    private final FactionService factions;
    private final CosmeticsService cosmetics;
    private final VanishService vanish;
    private final PerformanceGuardrail guardrail;
    private LuckPermsIntegration luckPerms;
    private TabIntegration tabIntegration;
    private GracePeriodService grace;
    private ModerationService moderation;
    private ScoreboardModule scoreboard;
    private BountyService bounties;

    private final Map<String, RoleDef> roles = new LinkedHashMap<>();
    private final Map<String, OverrideDef> overrides = new ConcurrentHashMap<>();
    private final Map<UUID, String> assignedRoles = new ConcurrentHashMap<>();
    private final Map<UUID, PermissionAttachment> attachments = new ConcurrentHashMap<>();
    private final Map<UUID, String> nicknames = new ConcurrentHashMap<>();
    private final Map<UUID, PlayerProfile> originalProfiles = new ConcurrentHashMap<>();
    private BukkitTask tablistTask;

    public RoleService(Plugin plugin, DatabaseManager db, TeamService teams, FactionService factions, CosmeticsService cosmetics, VanishService vanish, PerformanceGuardrail guardrail) {
        this.plugin = plugin;
        this.db = db;
        this.teams = teams;
        this.factions = factions;
        this.cosmetics = cosmetics;
        this.vanish = vanish;
        this.guardrail = guardrail;
    }

    public void setLuckPerms(LuckPermsIntegration luckPerms) {
        this.luckPerms = luckPerms;
    }
    public void setTabIntegration(TabIntegration tabIntegration) {
        this.tabIntegration = tabIntegration;
    }

    public void setGrace(GracePeriodService grace) {
        this.grace = grace;
    }

    public void setChatHelpers(ModerationService moderation, ScoreboardModule scoreboard, BountyService bounties) {
        this.moderation = moderation;
        this.scoreboard = scoreboard;
        this.bounties = bounties;
    }

    public void start() {
        tablistTask = Bukkit.getScheduler().runTaskTimer(plugin, this::updateTablist, 40L, 40L);
    }

    public void shutdown() {
        if (tablistTask != null) { tablistTask.cancel(); tablistTask = null; }
        for (Map.Entry<UUID, PermissionAttachment> e : attachments.entrySet()) {
            Player p = Bukkit.getPlayer(e.getKey());
            if (p != null) p.removeAttachment(e.getValue());
        }
        attachments.clear();
    }

    public void reload() {
        roles.clear();
        overrides.clear();
        File f = new File(plugin.getDataFolder(), "roles.yml");
        if (!f.exists()) plugin.saveResource("roles.yml", false);
        YamlConfiguration yml = YamlConfiguration.loadConfiguration(f);

        ConfigurationSection ov = yml.getConfigurationSection("special-overrides");
        if (ov != null) {
            for (String name : ov.getKeys(false)) {
                ConfigurationSection s = ov.getConfigurationSection(name);
                if (s != null) {
                    overrides.put(name.toLowerCase(Locale.ROOT), new OverrideDef(
                            s.getString("prefix", "<#fbbf24>[Leader]</#fbbf24>"),
                            s.getString("display-name", name),
                            s.getString("chat-color", "<white>")
                    ));
                }
            }
        }

        ConfigurationSection root = yml.getConfigurationSection("roles");
        if (root != null) {
            for (String id : root.getKeys(false)) {
                ConfigurationSection s = root.getConfigurationSection(id);
                if (s == null) continue;
                roles.put(id.toLowerCase(Locale.ROOT), new RoleDef(
                        id.toLowerCase(Locale.ROOT),
                        s.getString("display", id),
                        s.getString("prefix", "[" + id + "]"),
                        s.getString("chat-color", "<white>"),
                        s.getInt("priority", 10),
                        s.getInt("home-limit", 3),
                        s.getStringList("inherits"),
                        s.getStringList("permissions")
                ));
            }
        }

        loadNicknames();
        for (Player p : Bukkit.getOnlinePlayers()) {
            applyPlayer(p);
        }
    }

    public Set<String> getRoleIds() { return roles.keySet(); }
    public RoleDef getRoleDef(String id) { return id == null ? null : roles.get(id.toLowerCase(Locale.ROOT)); }

    public int getHomeLimit(UUID uuid) {
        RoleDef def = roles.get(getRoleId(uuid));
        return def != null ? def.homeLimit() : plugin.getConfig().getInt("teleport.default-home-limit", 3);
    }

    public String getRoleId(UUID uuid) {
        String cached = assignedRoles.get(uuid);
        if (cached != null) return cached;
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("SELECT role_id FROM player_roles WHERE uuid = ?")) {
            ps.setString(1, uuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    String r = rs.getString(1).toLowerCase(Locale.ROOT);
                    if (roles.containsKey(r)) {
                        assignedRoles.put(uuid, r);
                        return r;
                    }
                }
            }
        } catch (SQLException ignored) {}
        return "member";
    }

    public boolean setRole(UUID uuid, String roleId) {
        String key = roleId.toLowerCase(Locale.ROOT);
        if (!roles.containsKey(key)) return false;
        String sql = db.isMysql()
                ? "INSERT INTO player_roles (uuid, role_id) VALUES (?, ?) ON DUPLICATE KEY UPDATE role_id = VALUES(role_id)"
                : "INSERT INTO player_roles (uuid, role_id) VALUES (?, ?) ON CONFLICT(uuid) DO UPDATE SET role_id = excluded.role_id";
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, uuid.toString());
            ps.setString(2, key);
            ps.executeUpdate();
            assignedRoles.put(uuid, key);
            if (luckPerms != null) luckPerms.syncGroupAsync(uuid, key);
            Player online = Bukkit.getPlayer(uuid);
            if (online != null) applyPlayer(online);
            return true;
        } catch (SQLException e) {
            return false;
        }
    }

    public void applyPlayer(Player player) {
        String roleId = getRoleId(player.getUniqueId());
        if (player.isOp()) {
            RoleDef cur = roles.getOrDefault(roleId, roles.get("member"));
            RoleDef adm = roles.get("admin");
            if (cur != null && adm != null && cur.priority() < adm.priority()) {
                setRole(player.getUniqueId(), "admin");
                roleId = "admin";
            }
        } else if (!assignedRoles.containsKey(player.getUniqueId())) {
            setRole(player.getUniqueId(), "member");
        }

        // Rebuild PermissionAttachment cleanly & recalculate!
        PermissionAttachment old = attachments.remove(player.getUniqueId());
        if (old != null) {
            try { player.removeAttachment(old); } catch (IllegalArgumentException ignored) {}
        }
        PermissionAttachment att = player.addAttachment(plugin);
        for (String perm : resolvePermissions(roleId, new HashSet<>())) {
            att.setPermission(perm, true);
        }
        attachments.put(player.getUniqueId(), att);
        player.recalculatePermissions();
        player.updateCommands();

        // Build full visual name: [Role] [Special/Custom Tag] [Team] PlayerName
        String activeTag = cosmetics != null ? cosmetics.getFormattedActiveTag(player.getUniqueId()) : "";
        String tagPart = !activeTag.isBlank() ? activeTag + " " : "";
        FactionService.FactionDef fDef = factions != null ? factions.getPlayerFaction(player.getUniqueId()) : null;
        String factionPart = fDef != null ? fDef.tag() + " " : "";
        String teamPart = teams.getColoredClanBadge(player.getUniqueId());

        OverrideDef ov = overrides.get(player.getName().toLowerCase(Locale.ROOT));
        if (ov != null) {
            player.displayName(GuiTheme.mm(ov.displayName()));
            player.playerListName(GuiTheme.mm(ov.prefix() + " " + factionPart + tagPart + teamPart + ov.displayName()));
        } else {
            RoleDef def = roles.get(roleId);
            String lpPrefix = (luckPerms != null && luckPerms.isActive()) ? luckPerms.getPrefix(player) : null;
            String fallback = resolveRolePrefix(roleId, def);
            String prefix = lpPrefix != null ? lpPrefix + " " : (fallback.isEmpty() ? "" : fallback + " ");
            player.displayName(GuiTheme.mm(prefix + factionPart + tagPart + teamPart + "<white>" + player.getName()));
            player.playerListName(GuiTheme.mm(prefix + factionPart + tagPart + teamPart + "<white>" + player.getName()));
        }
    }


    private String resolveRolePrefix(String roleId, RoleDef def) {
        if (plugin.getConfig().getBoolean("resource-pack.use-glyph-badges", false)) {
            String glyph = switch (roleId.toLowerCase(Locale.ROOT)) {
                case "owner" -> "<white>\uE001</white>";
                case "admin" -> "<white>\uE002</white>";
                case "mod" -> "<white>\uE003</white>";
                case "media" -> "<white>\uE004</white>";
                case "mvp" -> "<white>\uE005</white>";
                case "vip" -> "<white>\uE006</white>";
                default -> null;
            };
            if (glyph != null) return glyph;
        }
        return def != null ? def.prefix() : "";
    }


    private void loadNicknames() {
        nicknames.clear();
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("SELECT uuid, nickname FROM player_nicks");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                try { nicknames.put(UUID.fromString(rs.getString(1)), rs.getString(2)); } catch (Exception ignored) {}
            }
        } catch (SQLException ignored) {}
    }

    public String getEffectiveName(Player p) {
        String nick = nicknames.get(p.getUniqueId());
        return (nick == null || nick.isBlank()) ? p.getName() : nick;
    }

    /** Sets a cosmetic nickname with strict anti-impersonation checks (blocks real player & staff names). */

    /** Creator Disguise Mode (/disguise <name|off>): hides username AND swaps skin via Paper native PlayerProfile! */
    public String setCreatorDisguise(Player player, String disguiseName) {
        UUID id = player.getUniqueId();
        if (disguiseName == null || disguiseName.equalsIgnoreCase("off") || disguiseName.equalsIgnoreCase("reset")) {
            PlayerProfile orig = originalProfiles.remove(id);
            if (orig != null) {
                try { player.setPlayerProfile(orig); } catch (Throwable ignored) {}
            }
            setNickname(player, "reset");
            return null;
        }
        String err = setNickname(player, disguiseName);
        if (err != null) return err;

        originalProfiles.putIfAbsent(id, player.getPlayerProfile());
        String clean = disguiseName.trim();
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                PlayerProfile fake = Bukkit.createProfile(id, clean);
                PlayerProfile skinLookup = Bukkit.createProfile(clean);
                skinLookup.complete(true, true);
                if (skinLookup.hasTextures()) {
                    fake.setProperties(skinLookup.getProperties());
                }
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (player.isOnline()) {
                        try { player.setPlayerProfile(fake); } catch (Throwable ignored) {}
                        applyPlayer(player);
                    }
                });
            } catch (Throwable ignored) {}
        });
        return null;
    }

    public String setNickname(Player player, String rawNick) {
        if (rawNick == null || rawNick.equalsIgnoreCase("reset") || rawNick.equalsIgnoreCase("off")) {
            nicknames.remove(player.getUniqueId());
            Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                try (Connection c = db.getConnection();
                     PreparedStatement ps = c.prepareStatement("DELETE FROM player_nicks WHERE uuid = ?")) {
                    ps.setString(1, player.getUniqueId().toString());
                    ps.executeUpdate();
                } catch (SQLException ignored) {}
            });
            applyPlayer(player);
            return null;
        }
        String clean = rawNick.trim();
        if (!clean.matches("[A-Za-z0-9_]{3,16}")) {
            return "Nickname must be 3-16 letters, numbers, or underscores.";
        }
        String low = clean.toLowerCase(Locale.ROOT);
        if (overrides.containsKey(low) || low.contains("admin") || low.contains("owner") || low.contains("staff") || low.contains("mod")) {
            return "Anti-impersonation: That nickname is reserved for staff/leaders!";
        }
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (!online.getUniqueId().equals(player.getUniqueId())
                    && (online.getName().equalsIgnoreCase(clean) || getEffectiveName(online).equalsIgnoreCase(clean))) {
                return "Anti-impersonation: Another online player already uses that name!";
            }
        }
        var existing = Bukkit.getOfflinePlayer(clean);
        if (existing.hasPlayedBefore() && !existing.getUniqueId().equals(player.getUniqueId())) {
            return "Anti-impersonation: That username belongs to another player on FracturedSMP!";
        }

        nicknames.put(player.getUniqueId(), clean);
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            String sql = db.isMysql()
                    ? "INSERT INTO player_nicks (uuid, nickname) VALUES (?, ?) ON DUPLICATE KEY UPDATE nickname=VALUES(nickname)"
                    : "INSERT INTO player_nicks (uuid, nickname) VALUES (?, ?) ON CONFLICT(uuid) DO UPDATE SET nickname=excluded.nickname";
            try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
                ps.setString(1, player.getUniqueId().toString());
                ps.setString(2, clean);
                ps.executeUpdate();
            } catch (SQLException ignored) {}
        });
        applyPlayer(player);
        return null;
    }

    public Set<String> resolvePermissions(String roleId, Set<String> visited) {
        Set<String> perms = new HashSet<>();
        if (!visited.add(roleId)) return perms;
        RoleDef def = roles.get(roleId);
        if (def == null) return perms;
        perms.addAll(def.permissions());
        for (String parent : def.inherits()) {
            perms.addAll(resolvePermissions(parent.toLowerCase(Locale.ROOT), visited));
        }
        return perms;
    }

    private void updateTablist() {
        if (tabIntegration != null && tabIntegration.yieldTablistToTab()) return;
        if (!plugin.getConfig().getBoolean("chat.tablist-enabled", true)) return;
        String headerRaw = plugin.getConfig().getString("chat.tablist-header", "\n<gradient:#3fe0d0:#7c5cff><bold>FRACTURED SMP</bold></gradient>\n");
        String footerRaw = plugin.getConfig().getString("chat.tablist-footer", "\n<#94a3b8>Online: <white>{online}</white> | TPS: <#4ade80>{tps}</#4ade80>\n");
        String tpsStr = String.format(Locale.US, "%.1f", guardrail.getTps());

        for (Player p : Bukkit.getOnlinePlayers()) {
            int visibleOnline = vanish.countVisibleOnline(p);
            String f = footerRaw
                    .replace("{online}", String.valueOf(visibleOnline))
                    .replace("{ping}", String.valueOf(p.getPing()))
                    .replace("{tps}", tpsStr);
            p.sendPlayerListHeaderAndFooter(GuiTheme.mm(headerRaw), GuiTheme.mm(f));
        }
    }

    @EventHandler(priority = EventPriority.NORMAL)
    public void onJoin(PlayerJoinEvent event) {
        Player p = event.getPlayer();
        applyPlayer(p);
        if (plugin.getConfig().getBoolean("cosmetics-extra.custom-join-quit", true)
                && p.hasPermission("fractured.cosmetic.joinquit")
                && !vanish.isVanished(p.getUniqueId())) {
            event.joinMessage(GuiTheme.mm(GuiTheme.SUCCESS + "✦ <white>" + getEffectiveName(p) + GuiTheme.MUTED + " fractured into the realm!"));
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player p = event.getPlayer();
        if (plugin.getConfig().getBoolean("cosmetics-extra.custom-join-quit", true)
                && p.hasPermission("fractured.cosmetic.joinquit")
                && !vanish.isVanished(p.getUniqueId())) {
            event.quitMessage(GuiTheme.mm(GuiTheme.DARK + "✦ <white>" + getEffectiveName(p) + GuiTheme.MUTED + " vanished into the Void."));
        }
        UUID id = p.getUniqueId();
        originalProfiles.remove(id);
        PermissionAttachment old = attachments.remove(id);
        if (old != null) {
            try { event.getPlayer().removeAttachment(old); } catch (IllegalArgumentException ignored) {}
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        Player p = event.getPlayer();

        // Enforce persistent Quick-Punish Mutes cleanly!
        if (moderation != null) {
            ModerationService.MuteEntry mute = moderation.getActiveMute(p.getUniqueId());
            if (mute != null) {
                event.setCancelled(true);
                p.sendActionBar(GuiTheme.mm(GuiTheme.DANGER + "🔇 Muted (" + ModerationService.formatDuration(mute.remainingSeconds()) + " left): <white>" + mute.reason()));
                return;
            }
        }

        OverrideDef ov = overrides.get(p.getName().toLowerCase(Locale.ROOT));
        String activeTag = cosmetics != null ? cosmetics.getFormattedActiveTag(p.getUniqueId()) : "";
        String tagPart = !activeTag.isBlank() ? activeTag + " " : "";
        FactionService.FactionDef fDef = factions != null ? factions.getPlayerFaction(p.getUniqueId()) : null;
        String factionPart = fDef != null ? fDef.tag() + " " : "";
        String team = teams.getFormattedClanTag(p.getUniqueId());
        String teamPart = teams.getColoredClanBadge(p.getUniqueId());
        if (grace != null && grace.isProtected(p.getUniqueId())) teamPart = GuiTheme.SUCCESS + "[🛡 Newbie] " + teamPart;

        final String prefixPart;
        final String displayPart;
        final String roleDefaultColor;
        if (ov != null) {
            prefixPart = ov.prefix() + " " + factionPart + tagPart + teamPart;
            displayPart = ov.displayName();
            roleDefaultColor = ov.chatColor();
        } else {
            String rId = getRoleId(p.getUniqueId());
            RoleDef def = roles.get(rId);
            String lpPrefix = (luckPerms != null && luckPerms.isActive()) ? luckPerms.getPrefix(p) : null;
            String fallback = resolveRolePrefix(rId, def);
            String prefix = lpPrefix != null ? lpPrefix + " " : (fallback.isEmpty() ? "" : fallback + " ");
            prefixPart = prefix + factionPart + tagPart + teamPart;
            displayPart = "<white>" + getEffectiveName(p);
            roleDefaultColor = def != null ? def.chatColor() : "<#e2e8f0>";
        }

        // Native MiniMessage Hoverable Player Stats Tooltip (Team, K/D, Playtime, Bounty) — 100% In-Memory!
        int kills = scoreboard != null ? scoreboard.getKills(p.getUniqueId()) : 0;
        int deaths = scoreboard != null ? scoreboard.getDeaths(p.getUniqueId()) : 0;
        double kd = deaths == 0 ? kills : ((double) kills / deaths);
        long playSec = scoreboard != null ? scoreboard.getPlaytimeSeconds(p.getUniqueId()) : 0L;
        String playStr = (playSec / 3600L) + "h " + ((playSec % 3600L) / 60L) + "m";
        long bountyCents = bounties != null ? bounties.getBountyAmount(p.getUniqueId()) : 0L;
        String bountyStr = bountyCents > 0 ? GuiTheme.GOLD + MoneyUtil.formatCompact("$", bountyCents) : GuiTheme.DARK + "None";

        Component hoverCard = GuiTheme.mm(
                GuiTheme.PRIMARY + "<bold>" + p.getName() + "</bold>\n"
                + GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━\n"
                + GuiTheme.MUTED + "Team: <white>" + (team == null ? "None" : "[" + team + "]") + "\n"
                + GuiTheme.MUTED + "K/D Ratio: <white>" + kills + "/" + deaths + " (" + String.format(Locale.US, "%.2f", kd) + ")\n"
                + GuiTheme.MUTED + "Playtime: <white>" + playStr + "\n"
                + GuiTheme.MUTED + "Active Bounty: " + bountyStr + "\n"
                + GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━\n"
                + GuiTheme.ACCENT + "Click to send private message!"
        );

        Component nameComp = GuiTheme.mm(displayPart)
                .hoverEvent(HoverEvent.showText(hoverCard))
                .clickEvent(ClickEvent.suggestCommand("/msg " + p.getName() + " "));

        Component headerComp = GuiTheme.mm(prefixPart)
                .append(nameComp)
                .append(GuiTheme.mm(" <#64748b>» "));

        String effectiveColor = cosmetics != null
                ? cosmetics.getEffectiveChatColorTag(p.getUniqueId(), roleDefaultColor)
                : roleDefaultColor;

        String plain = PlainTextComponentSerializer.plainText().serialize(event.message());
        String escaped = MM.escapeTags(plain);
        Component coloredMessage = GuiTheme.mm(effectiveColor + escaped);

        // Chat Item Flexing ([item] or [i], case-insensitive) with full hoverable lore & enchants!
        if (plugin.getConfig().getBoolean("chat.enable-item-showcase", true)
                && (plain.toLowerCase(Locale.ROOT).contains("[item]") || plain.toLowerCase(Locale.ROOT).contains("[i]"))) {
            ItemStack hand = p.getInventory().getItemInMainHand();
            if (!hand.getType().isAir()) {
                Component itemBadge = GuiTheme.mm("<#475569>[<#fbbf24>" + hand.getAmount() + "x ")
                        .append(hand.effectiveName())
                        .append(GuiTheme.mm("<#475569>]"))
                        .hoverEvent(hand.asHoverEvent());
                coloredMessage = coloredMessage.replaceText(TextReplacementConfig.builder()
                        .match(Pattern.compile("(?i)\\[(?:item|i)\\]"))
                        .replacement(itemBadge)
                        .build());
            }
        }

        final Component finalLine = headerComp.append(coloredMessage);
        event.renderer((source, sourceDisplayName, message, viewer) -> finalLine);
    }
}
