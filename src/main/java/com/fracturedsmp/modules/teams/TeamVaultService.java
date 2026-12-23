package com.fracturedsmp.modules.teams;

import com.fracturedsmp.core.config.SoundProfile;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.modules.mailbox.MailboxService;
import com.fracturedsmp.storage.DatabaseManager;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Shared 54-slot Team Vault backed by MySQL/SQLite with itemized deposit/withdraw activity logs.
 * Uses one shared live Bukkit Inventory per team so concurrent viewers never dupe items!
 */
public final class TeamVaultService implements Listener {
    public record VaultLog(String actorName, String action, String itemSummary, long createdAt) {}

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("MM/dd HH:mm").withZone(ZoneId.systemDefault());

    private static final class VaultHolder implements InventoryHolder {
        final String teamName;
        Inventory inv;
        VaultHolder(String teamName) { this.teamName = teamName; }
        @Override
        public Inventory getInventory() { return inv; }
    }

    private final Plugin plugin;
    private final DatabaseManager db;
    private final TeamService teams;
    private final SoundProfile sounds;

    private final Map<String, Inventory> liveVaults = new ConcurrentHashMap<>();
    private final Map<UUID, Map<Material, Integer>> openSnapshots = new ConcurrentHashMap<>();

    public TeamVaultService(Plugin plugin, DatabaseManager db, TeamService teams, SoundProfile sounds) {
        this.plugin = plugin;
        this.db = db;
        this.teams = teams;
        this.sounds = sounds;
    }

    public void shutdown() {
        for (Map.Entry<String, Inventory> e : liveVaults.entrySet()) {
            for (var viewer : List.copyOf(e.getValue().getViewers())) viewer.closeInventory();
            saveVaultSync(e.getKey(), e.getValue());
        }
        liveVaults.clear();
        openSnapshots.clear();
    }

    public String openVault(Player player) {
        String teamName = teams.getPlayerTeam(player.getUniqueId());
        if (teamName == null) return "You must be in a team to open /team vault.";
        String key = teamName.toLowerCase(Locale.ROOT);
        Inventory inv = liveVaults.computeIfAbsent(key, k -> loadOrCreateVault(teamName));
        openSnapshots.put(player.getUniqueId(), snapshotCounts(inv));
        player.openInventory(inv);
        sounds.play(player, SoundProfile.Cue.OPEN);
        return null;
    }

    public List<VaultLog> getRecentLogs(String teamName, int limit) {
        List<VaultLog> out = new ArrayList<>();
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement(
                     "SELECT actor_name, action, item_summary, created_at FROM team_vault_logs WHERE LOWER(team_name) = ? ORDER BY id DESC LIMIT ?")) {
            ps.setString(1, teamName.toLowerCase(Locale.ROOT));
            ps.setInt(2, Math.clamp(limit, 1, 30));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(new VaultLog(rs.getString(1), rs.getString(2), rs.getString(3), rs.getLong(4)));
                }
            }
        } catch (SQLException ignored) {}
        return out;
    }

    public void sendVaultLogs(Player player) {
        String teamName = teams.getPlayerTeam(player.getUniqueId());
        if (teamName == null) {
            player.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "You are not in a team."));
            return;
        }
        List<VaultLog> logs = getRecentLogs(teamName, 12);
        player.sendMessage(GuiTheme.mm(GuiTheme.ACCENT + "<bold>📦 [" + teamName + "] Team Vault Activity Log:</bold>"));
        if (logs.isEmpty()) {
            player.sendMessage(GuiTheme.mm(GuiTheme.MUTED + "No vault deposits or withdrawals recorded yet."));
            return;
        }
        for (VaultLog l : logs) {
            String badge = "DEPOSIT".equals(l.action()) ? GuiTheme.SUCCESS + "[+]" : GuiTheme.DANGER + "[-]";
            String ts = TIME_FMT.format(Instant.ofEpochMilli(l.createdAt()));
            player.sendMessage(GuiTheme.mm(" " + GuiTheme.DARK + ts + " " + badge + " <white>" + l.actorName() + GuiTheme.MUTED + " " + l.itemSummary()));
        }
    }

    @EventHandler
    public void onVaultClose(InventoryCloseEvent event) {
        if (!(event.getInventory().getHolder() instanceof VaultHolder holder)) return;
        if (!(event.getPlayer() instanceof Player p)) return;

        Map<Material, Integer> before = openSnapshots.remove(p.getUniqueId());
        Map<Material, Integer> after = snapshotCounts(event.getInventory());
        if (before != null) {
            List<String> deposited = new ArrayList<>();
            List<String> withdrew = new ArrayList<>();
            for (Material mat : unionKeys(before, after)) {
                int diff = after.getOrDefault(mat, 0) - before.getOrDefault(mat, 0);
                if (diff > 0) deposited.add(diff + "x " + mat.name().toLowerCase(Locale.ROOT).replace('_', ' '));
                else if (diff < 0) withdrew.add(Math.abs(diff) + "x " + mat.name().toLowerCase(Locale.ROOT).replace('_', ' '));
            }
            if (!deposited.isEmpty()) logAsync(holder.teamName, p.getName(), "DEPOSIT", String.join(", ", deposited));
            if (!withdrew.isEmpty()) logAsync(holder.teamName, p.getName(), "WITHDRAW", String.join(", ", withdrew));
        }

        // Persist vault contents asynchronously
        String encoded = encodeContents(event.getInventory());
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> persistEncoded(holder.teamName, encoded));
    }

    private Inventory loadOrCreateVault(String teamName) {
        VaultHolder holder = new VaultHolder(teamName);
        Inventory inv = Bukkit.createInventory(holder, 54, GuiTheme.mm(GuiTheme.ACCENT + "<bold>📦 [" + teamName + "] Shared Vault</bold>"));
        holder.inv = inv;

        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("SELECT contents_b64 FROM team_vaults WHERE LOWER(team_name) = ?")) {
            ps.setString(1, teamName.toLowerCase(Locale.ROOT));
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    decodeInto(rs.getString(1), inv);
                }
            }
        } catch (SQLException ignored) {}
        return inv;
    }

    private void saveVaultSync(String teamName, Inventory inv) {
        persistEncoded(teamName, encodeContents(inv));
    }

    private void persistEncoded(String teamName, String encoded) {
        String sql = db.isMysql()
                ? "INSERT INTO team_vaults (team_name, contents_b64, updated_at) VALUES (?, ?, ?) ON DUPLICATE KEY UPDATE contents_b64=VALUES(contents_b64), updated_at=VALUES(updated_at)"
                : "INSERT INTO team_vaults (team_name, contents_b64, updated_at) VALUES (?, ?, ?) ON CONFLICT(team_name) DO UPDATE SET contents_b64=excluded.contents_b64, updated_at=excluded.updated_at";
        try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, teamName.toLowerCase(Locale.ROOT));
            ps.setString(2, encoded);
            ps.setLong(3, System.currentTimeMillis());
            ps.executeUpdate();
        } catch (SQLException ignored) {}
    }

    private void logAsync(String teamName, String actor, String action, String summary) {
        String safe = summary.length() > 92 ? summary.substring(0, 92) + "..." : summary;
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try (Connection c = db.getConnection();
                 PreparedStatement ps = c.prepareStatement(
                         "INSERT INTO team_vault_logs (team_name, actor_name, action, item_summary, created_at) VALUES (?, ?, ?, ?, ?)")) {
                ps.setString(1, teamName.toLowerCase(Locale.ROOT));
                ps.setString(2, actor);
                ps.setString(3, action);
                ps.setString(4, safe);
                ps.setLong(5, System.currentTimeMillis());
                ps.executeUpdate();
            } catch (SQLException ignored) {}
        });
    }

    private static String encodeContents(Inventory inv) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack it = inv.getItem(i);
            if (it == null || it.getType().isAir()) continue;
            if (!sb.isEmpty()) sb.append('|');
            sb.append(i).append(':').append(MailboxService.serialize(it));
        }
        return Base64.getEncoder().encodeToString(sb.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    private static void decodeInto(String blob, Inventory inv) {
        if (blob == null || blob.isBlank()) return;
        try {
            String raw = new String(Base64.getDecoder().decode(blob), java.nio.charset.StandardCharsets.UTF_8);
            if (raw.isBlank()) return;
            for (String entry : raw.split("\\|")) {
                int idx = entry.indexOf(':');
                if (idx <= 0) continue;
                int slot = Integer.parseInt(entry.substring(0, idx));
                ItemStack it = MailboxService.deserialize(entry.substring(idx + 1));
                if (slot >= 0 && slot < inv.getSize() && it != null) inv.setItem(slot, it);
            }
        } catch (Exception ignored) {}
    }

    private static Map<Material, Integer> snapshotCounts(Inventory inv) {
        Map<Material, Integer> m = new HashMap<>();
        for (ItemStack it : inv.getContents()) {
            if (it != null && !it.getType().isAir()) {
                m.merge(it.getType(), it.getAmount(), Integer::sum);
            }
        }
        return m;
    }

    private static List<Material> unionKeys(Map<Material, Integer> a, Map<Material, Integer> b) {
        List<Material> out = new ArrayList<>(a.keySet());
        for (Material m : b.keySet()) if (!a.containsKey(m)) out.add(m);
        return out;
    }
}
