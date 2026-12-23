package com.fracturedsmp.modules.patchnotes;

import com.fracturedsmp.core.config.SoundProfile;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.economy.EconomyService;
import com.fracturedsmp.economy.MoneyUtil;
import com.fracturedsmp.modules.mailbox.MailboxService;
import com.fracturedsmp.modules.rules.RulesAgreementService;
import com.fracturedsmp.storage.DatabaseManager;
import net.kyori.adventure.inventory.Book;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class PatchNotesService implements Listener {
    private record SeenState(String version, boolean giftClaimed) {}

    private final Plugin plugin;
    private final DatabaseManager db;
    private final EconomyService economy;
    private final MailboxService mailbox;
    private final SoundProfile sounds;
    private final RulesAgreementService rules;

    private YamlConfiguration cfg;
    private final Map<UUID, SeenState> seenCache = new ConcurrentHashMap<>();

    public PatchNotesService(
            Plugin plugin, DatabaseManager db, EconomyService economy,
            MailboxService mailbox, SoundProfile sounds, RulesAgreementService rules
    ) {
        this.plugin = plugin;
        this.db = db;
        this.economy = economy;
        this.mailbox = mailbox;
        this.sounds = sounds;
        this.rules = rules;
    }

    public void reload() {
        File f = new File(plugin.getDataFolder(), "patchnotes.yml");
        if (!f.exists()) plugin.saveResource("patchnotes.yml", false);
        this.cfg = YamlConfiguration.loadConfiguration(f);

        seenCache.clear();
        try (Connection c = db.getConnection();
             PreparedStatement ps = c.prepareStatement("SELECT uuid, version, gift_claimed FROM patch_notes_seen");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                try {
                    seenCache.put(UUID.fromString(rs.getString(1)), new SeenState(rs.getString(2), rs.getBoolean(3)));
                } catch (Exception ignored) {}
            }
        } catch (SQLException ignored) {}
    }

    public String currentVersion() {
        return cfg == null ? "5.0.0" : cfg.getString("patch-notes.version", "5.0.0");
    }

    public void openBook(Player player) {
        if (cfg == null) return;
        String title = cfg.getString("patch-notes.title", "FracturedSMP Patch Notes");
        String author = cfg.getString("patch-notes.author", "FracturedSMP Team");
        List<String> rawPages = cfg.getStringList("patch-notes.pages");
        List<Component> pages = new ArrayList<>();
        for (String p : rawPages) {
            pages.add(GuiTheme.mm(p.replace("\\n", "\n")));
        }
        if (pages.isEmpty()) {
            pages.add(GuiTheme.mm("<bold>FracturedSMP " + currentVersion() + "</bold>\n\n<green><click:run_command:'/patchnotes claim'>[Claim Gift]</click>"));
        }
        Book book = Book.book(GuiTheme.mm(title), GuiTheme.mm(author), pages);
        player.openBook(book);
        sounds.play(player, SoundProfile.Cue.PAGE);
        markSeen(player.getUniqueId(), false);
    }

    public String claimUpdateGift(Player player) {
        if (cfg == null || !cfg.getBoolean("patch-notes.enabled", true)) return "Patch notes gift is currently disabled.";
        UUID id = player.getUniqueId();
        String ver = currentVersion();
        SeenState cur = seenCache.get(id);
        if (cur != null && ver.equals(cur.version()) && cur.giftClaimed()) {
            return "You already claimed the Update Gift for v" + ver + "!";
        }
        markSeen(id, true);

        long cash = Math.max(0L, MoneyUtil.parseCents(cfg.getString("patch-notes.gift-cash", "5000.00")));
        if (cash > 0) economy.deposit(id, cash, "patchnotes:gift:" + ver);

        String matName = cfg.getString("patch-notes.gift-item", "GOLDEN_APPLE");
        int amt = Math.clamp(cfg.getInt("patch-notes.gift-amount", 3), 1, 64);
        Material mat = Material.matchMaterial(matName);
        if (mat != null && mat.isItem()) {
            mailbox.deliverOrMail(player, new ItemStack(mat, amt), "Update Gift " + ver);
        }

        sounds.play(player, SoundProfile.Cue.PURCHASE);
        player.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "<bold>🎁 UPDATE GIFT CLAIMED (" + ver + ")!</bold> "
                + GuiTheme.MUTED + "Received " + GuiTheme.GOLD + MoneyUtil.format(economy.symbol(), cash)
                + (mat != null ? GuiTheme.MUTED + " + <white>" + amt + "x " + mat.name().replace('_', ' ') : "")));
        return null;
    }

    private void markSeen(UUID uuid, boolean claimed) {
        String ver = currentVersion();
        SeenState prev = seenCache.get(uuid);
        boolean finalClaimed = claimed || (prev != null && ver.equals(prev.version()) && prev.giftClaimed());
        seenCache.put(uuid, new SeenState(ver, finalClaimed));
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            String sql = db.isMysql()
                    ? "INSERT INTO patch_notes_seen (uuid, version, gift_claimed) VALUES (?, ?, ?) ON DUPLICATE KEY UPDATE version=VALUES(version), gift_claimed=VALUES(gift_claimed)"
                    : "INSERT INTO patch_notes_seen (uuid, version, gift_claimed) VALUES (?, ?, ?) ON CONFLICT(uuid) DO UPDATE SET version=excluded.version, gift_claimed=excluded.gift_claimed";
            try (Connection c = db.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
                ps.setString(1, uuid.toString());
                ps.setString(2, ver);
                ps.setBoolean(3, finalClaimed);
                ps.executeUpdate();
            } catch (SQLException ignored) {}
        });
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        if (cfg == null || !cfg.getBoolean("patch-notes.enabled", true)) return;
        Player p = event.getPlayer();
        SeenState st = seenCache.get(p.getUniqueId());
        if (st != null && currentVersion().equals(st.version())) return;

        // Open 3.5 seconds after join (only if player already accepted rules so dialogs don't collide!)
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (p.isOnline() && rules.hasAccepted(p.getUniqueId())) {
                openBook(p);
            }
        }, 70L);
    }
}
