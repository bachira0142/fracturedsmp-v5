package com.fracturedsmp.modules.rules;

import com.fracturedsmp.core.config.SoundProfile;
import com.fracturedsmp.core.integrations.BedrockBridge;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.modules.factions.FactionService;
import com.fracturedsmp.storage.DatabaseManager;
import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.event.player.AsyncChatEvent;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import net.kyori.adventure.text.event.ClickCallback;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.plugin.Plugin;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class RulesAgreementService implements Listener {
    private final Plugin plugin;
    private final DatabaseManager db;
    private final SoundProfile sounds;
    private final BedrockBridge bedrock;
    private FactionService factions;
    private final Set<UUID> accepted = ConcurrentHashMap.newKeySet();

    public RulesAgreementService(Plugin plugin, DatabaseManager db, SoundProfile sounds, BedrockBridge bedrock) {
        this.plugin = plugin;
        this.db = db;
        this.sounds = sounds;
        this.bedrock = bedrock;
    }

    public void setFactions(FactionService factions) { this.factions = factions; }

    public void reload() {
        accepted.clear();
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("SELECT uuid FROM rules_accepted");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                try { accepted.add(UUID.fromString(rs.getString(1))); } catch (Exception ignored) {}
            }
        } catch (SQLException ignored) {}
    }

    public boolean hasAccepted(UUID uuid) {
        if (!plugin.getConfig().getBoolean("rules-agreement.enabled", true)) return true;
        return accepted.contains(uuid);
    }

    public boolean accept(Player player) {
        UUID id = player.getUniqueId();
        boolean firstTime = accepted.add(id);
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            String sql = db.isMysql()
                    ? "INSERT INTO rules_accepted (uuid, accepted_at) VALUES (?, ?) ON DUPLICATE KEY UPDATE accepted_at=VALUES(accepted_at)"
                    : "INSERT INTO rules_accepted (uuid, accepted_at) VALUES (?, ?) ON CONFLICT(uuid) DO UPDATE SET accepted_at=excluded.accepted_at";
            try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
                ps.setString(1, id.toString());
                ps.setLong(2, System.currentTimeMillis());
                ps.executeUpdate();
            } catch (SQLException ignored) {}
        });
        sounds.play(player, SoundProfile.Cue.SUCCESS);
        player.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "<bold>✔ RULES ACCEPTED!</bold> "
                + GuiTheme.MUTED + "Welcome to <white>FracturedSMP</white> — type <white>/menu</white> or visit the Spawn NPCs to start!"));
        if (factions != null && !factions.hasClan(id)) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> factions.promptClanSelection(player, true), 12L);
        }
        return firstTime;
    }

    public void openRulesUi(Player player, boolean mandatory) {
        String body = GuiTheme.DANGER + "1. No Hacking, X-Ray, Auto-Clickers, or Duping (Instant Ban)\n"
                + GuiTheme.GOLD + "2. No Lag Machines or Chunk-Bans (24 Hoppers / 16 Pistons max)\n"
                + GuiTheme.DANGER + "3. No IRL Threats, Doxxing, or Hate Speech\n"
                + GuiTheme.SUCCESS + "4. Raiding, Base Hunting & Insiding ARE ALLOWED!\n"
                + GuiTheme.ACCENT + "5. No Combat-Logging (disconnecting spawns a killable clone)";

        if (bedrock.isBedrockPlayer(player)) {
            sendClickableChatRules(player, body);
            return;
        }
        try {
            ActionButton agree = ActionButton.builder(GuiTheme.mm(GuiTheme.SUCCESS + "<bold>✔ I Agree to the Rules</bold>"))
                    .width(200)
                    .action(DialogAction.customClick((r, audience) -> {
                        if (audience instanceof Player p) accept(p);
                    }, ClickCallback.Options.builder().uses(1).build()))
                    .build();
            ActionButton close = ActionButton.builder(GuiTheme.mm(mandatory ? GuiTheme.DANGER + "✕ Disconnect" : GuiTheme.MUTED + "✕ Close"))
                    .width(130)
                    .action(mandatory ? DialogAction.customClick((r, audience) -> {
                        if (audience instanceof Player p && !hasAccepted(p.getUniqueId())) {
                            p.kick(GuiTheme.mm(GuiTheme.DANGER + "You must agree to the FracturedSMP rules to play."));
                        }
                    }, ClickCallback.Options.builder().uses(1).build()) : null)
                    .build();

            Dialog dialog = Dialog.create(b -> b.empty()
                    .base(DialogBase.builder(GuiTheme.mm(GuiTheme.PRIMARY + "<bold>📜 FRACTURED SMP RULES</bold>"))
                            .canCloseWithEscape(!mandatory)
                            .afterAction(DialogBase.DialogAfterAction.CLOSE)
                            .body(List.of(DialogBody.plainMessage(GuiTheme.mm(body), 320)))
                            .build())
                    .type(DialogType.confirmation(agree, close)));
            player.showDialog(dialog);
        } catch (Throwable ignored) {
            sendClickableChatRules(player, body);
        }
    }

    private void sendClickableChatRules(Player player, String body) {
        player.sendMessage(GuiTheme.mm(GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"));
        player.sendMessage(GuiTheme.mm(GuiTheme.PRIMARY + "<bold>📜 FRACTURED SMP RULES</bold>"));
        player.sendMessage(GuiTheme.mm(body));
        player.sendMessage(GuiTheme.mm("\n<#4ade80><bold><click:run_command:'/rules agree'>[✔ CLICK HERE TO AGREE]</click></bold></#4ade80>"));
        player.sendMessage(GuiTheme.mm(GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"));
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        if (!plugin.getConfig().getBoolean("rules-agreement.enabled", true)) return;
        if (!plugin.getConfig().getBoolean("rules-agreement.require-on-first-join", true)) return;
        Player p = event.getPlayer();
        if (hasAccepted(p.getUniqueId()) || p.hasPermission("fractured.staff.menu")) return;
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (p.isOnline() && !hasAccepted(p.getUniqueId())) {
                openRulesUi(p, true);
            }
        }, 25L);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMoveBeforeAgree(PlayerMoveEvent event) {
        if (!plugin.getConfig().getBoolean("rules-agreement.require-on-first-join", true)) return;
        if (event.getFrom().getBlockX() == event.getTo().getBlockX() && event.getFrom().getBlockZ() == event.getTo().getBlockZ()) return;
        Player p = event.getPlayer();
        if (!hasAccepted(p.getUniqueId()) && !p.hasPermission("fractured.staff.menu")) {
            event.setCancelled(true);
            p.sendActionBar(GuiTheme.mm(GuiTheme.GOLD + "📜 Please accept /rules first! Run /rules agree"));
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onChatBeforeAgree(AsyncChatEvent event) {
        if (!plugin.getConfig().getBoolean("rules-agreement.require-on-first-join", true)) return;
        Player p = event.getPlayer();
        if (!hasAccepted(p.getUniqueId()) && !p.hasPermission("fractured.staff.menu")) {
            event.setCancelled(true);
            p.sendMessage(GuiTheme.mm(GuiTheme.GOLD + "📜 Please accept the rules first: <#4ade80><click:run_command:'/rules agree'>[✔ I Agree]</click></#4ade80>"));
        }
    }
}
