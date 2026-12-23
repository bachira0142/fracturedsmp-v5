package com.fracturedsmp.modules.staff;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.security.ModerationService;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.core.ui.MenuManager;
import com.fracturedsmp.core.ui.ReactiveMenu;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;

import java.time.Duration;
import java.util.UUID;

public final class StaffPlayerActionMenu extends ReactiveMenu {
    private final FracturedSMPPlugin plugin;
    private final UUID targetUuid;
    private final String targetName;

    public StaffPlayerActionMenu(MenuManager manager, FracturedSMPPlugin plugin, UUID targetUuid, String targetName) {
        super(manager, 5, GuiTheme.mm(GuiTheme.DANGER + "<bold>Moderate: </bold><white>" + targetName));
        this.plugin = plugin;
        this.targetUuid = targetUuid;
        this.targetName = targetName;
    }

    @Override
    public void render(Player viewer) {
        fillBorder(GuiTheme.borderDark());
        Player target = Bukkit.getPlayer(targetUuid);
        boolean online = target != null && target.isOnline();
        boolean frozen = plugin.getFreeze().isFrozen(targetUuid);
        ModerationService.MuteEntry mute = plugin.getModeration().getActiveMute(targetUuid);

        ItemStack profile = GuiTheme.button(
                Material.PLAYER_HEAD,
                GuiTheme.GOLD + "<bold>" + targetName + "</bold>",
                online,
                GuiTheme.MUTED + "Status: " + (online ? GuiTheme.SUCCESS + "● ONLINE (" + target.getPing() + "ms)" : GuiTheme.DANGER + "○ OFFLINE"),
                GuiTheme.MUTED + "Frozen: " + (frozen ? GuiTheme.DANGER + "YES" : GuiTheme.SUCCESS + "No"),
                GuiTheme.MUTED + "Muted: " + (mute != null ? GuiTheme.GOLD + ModerationService.formatDuration(mute.remainingSeconds()) : GuiTheme.SUCCESS + "No")
        );
        if (online) {
            try { profile.editMeta(SkullMeta.class, sm -> sm.setPlayerProfile(target.getPlayerProfile())); } catch (Exception ignored) {}
        }
        setSlot(4, profile);

        // Row 2: Live Inspection & Movement (InvSee, EnderChest, Freeze, Teleport)
        setSlot(10, GuiTheme.button(Material.CHEST, GuiTheme.ACCENT + "<bold>InvSee (Live Inventory)</bold>", false,
                GuiTheme.MUTED + "Inspect & manage " + targetName + "'s live inventory."), e -> {
            if (!viewer.hasPermission("fractured.staff.invsee")) { playError(viewer); return; }
            if (!online) { playError(viewer); return; }
            playClick(viewer);
            plugin.getAudit().log(viewer.getName(), "INVSEE", targetName);
            Bukkit.getScheduler().runTask(plugin, () -> viewer.openInventory(target.getInventory()));
        });

        setSlot(12, GuiTheme.button(Material.ENDER_CHEST, GuiTheme.UNSTABLE + "<bold>EnderChest View</bold>", false,
                GuiTheme.MUTED + "Inspect " + targetName + "'s Ender Chest."), e -> {
            if (!viewer.hasPermission("fractured.staff.invsee")) { playError(viewer); return; }
            if (!online) { playError(viewer); return; }
            playClick(viewer);
            plugin.getAudit().log(viewer.getName(), "ENDERCHEST", targetName);
            Bukkit.getScheduler().runTask(plugin, () -> viewer.openInventory(target.getEnderChest()));
        });

        setSlot(14, GuiTheme.button(frozen ? Material.BLUE_ICE : Material.PACKED_ICE,
                frozen ? GuiTheme.SUCCESS + "<bold>Unfreeze Player</bold>" : GuiTheme.DANGER + "<bold>❄ Freeze Player</bold>",
                frozen,
                GuiTheme.MUTED + "Instantly locks movement & triggers SS alert."), e -> {
            if (!viewer.hasPermission("fractured.staff.freeze")) { playError(viewer); return; }
            if (!online) { playError(viewer); return; }
            boolean now = plugin.getFreeze().toggleFreeze(viewer, target);
            playClick(viewer);
            viewer.sendActionBar(GuiTheme.mm(now ? GuiTheme.DANGER + "❄ Froze " + targetName : GuiTheme.SUCCESS + "✔ Unfroze " + targetName));
            refresh(viewer);
        });

        setSlot(16, GuiTheme.button(Material.ENDER_PEARL, GuiTheme.SUCCESS + "<bold>Teleport to Player</bold>", false,
                GuiTheme.MUTED + "Instantly warp to " + targetName + "'s coordinates."), e -> {
            if (!online) { playError(viewer); return; }
            playClick(viewer);
            Bukkit.getScheduler().runTask(plugin, () -> {
                viewer.closeInventory();
                viewer.teleport(target.getLocation());
                viewer.sendActionBar(GuiTheme.mm(GuiTheme.SUCCESS + "Teleported to <white>" + targetName));
            });
        });

        // Row 3: Quick-Punish Mutes (10m, 1h, 24h, Unmute)
        setSlot(19, GuiTheme.button(Material.PAPER, GuiTheme.GOLD + "<bold>Quick Mute: 10m</bold>", false,
                GuiTheme.MUTED + "Reason: Chat Spam / Disrespect"), e -> applyQuickMute(viewer, target, Duration.ofMinutes(10), "Chat Spam / Disrespect"));
        setSlot(20, GuiTheme.button(Material.BOOK, GuiTheme.GOLD + "<bold>Quick Mute: 1h</bold>", false,
                GuiTheme.MUTED + "Reason: Toxicity / Advertising"), e -> applyQuickMute(viewer, target, Duration.ofHours(1), "Toxicity / Advertising"));
        setSlot(21, GuiTheme.button(Material.WRITABLE_BOOK, GuiTheme.DANGER + "<bold>Quick Mute: 24h</bold>", false,
                GuiTheme.MUTED + "Reason: Severe Chat Violation"), e -> applyQuickMute(viewer, target, Duration.ofHours(24), "Severe Chat Violation"));
        setSlot(22, GuiTheme.button(Material.LIME_DYE, GuiTheme.SUCCESS + "<bold>Unmute Player</bold>", mute != null,
                GuiTheme.MUTED + "Lift any active chat mute immediately."), e -> {
            if (!viewer.hasPermission("fractured.staff.punish")) { playError(viewer); return; }
            plugin.getModeration().unmute(targetUuid, viewer.getName());
            playSuccess(viewer);
            refresh(viewer);
        });

        // Row 3 Right: Quick-Punish Bans (1d, 7d, Permanent)
        setSlot(23, GuiTheme.button(Material.IRON_AXE, GuiTheme.DANGER + "<bold>Quick Ban: 1 Day</bold>", false,
                GuiTheme.MUTED + "Reason: Bug Abuse / Minor Exploit"), e -> applyQuickBan(viewer, target, Duration.ofDays(1), "Bug Abuse / Minor Exploit"));
        setSlot(24, GuiTheme.button(Material.DIAMOND_AXE, GuiTheme.DANGER + "<bold>Quick Ban: 7 Days</bold>", false,
                GuiTheme.MUTED + "Reason: Unfair Advantage / Cheating"), e -> applyQuickBan(viewer, target, Duration.ofDays(7), "Unfair Advantage / Cheating"));
        setSlot(25, GuiTheme.button(Material.NETHERITE_AXE, "<#ff2222><bold>Permanent Ban</bold>", true,
                GuiTheme.MUTED + "Reason: Hacked Client / Dupe / Grief"), e -> applyQuickBan(viewer, target, null, "Hacked Client / Dupe / Grief"));

        setSlot(36, GuiTheme.backButton(true), e -> {
            playClick(viewer);
            manager.back(viewer);
        });
    }

    private void applyQuickMute(Player staff, Player target, Duration dur, String reason) {
        if (!staff.hasPermission("fractured.staff.punish") || target == null || !target.isOnline()) { playError(staff); return; }
        plugin.getModeration().mute(target, dur, reason, staff.getName());
        playSuccess(staff);
        refresh(staff);
    }

    private void applyQuickBan(Player staff, Player target, Duration dur, String reason) {
        if (!staff.hasPermission("fractured.staff.punish") || target == null || !target.isOnline()) { playError(staff); return; }
        playClick(staff);
        Bukkit.getScheduler().runTask(plugin, () -> {
            staff.closeInventory();
            plugin.getModeration().quickBan(target, dur, reason, staff.getName());
        });
    }
}
