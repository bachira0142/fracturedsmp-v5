package com.fracturedsmp.core.security;

import com.fracturedsmp.core.ui.GuiTheme;
import net.kyori.adventure.title.Title;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.plugin.Plugin;

import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class FreezeService implements Listener {
    private final Plugin plugin;
    private final Set<UUID> frozen = ConcurrentHashMap.newKeySet();

    public FreezeService(Plugin plugin) {
        this.plugin = plugin;
    }

    public boolean isFrozen(UUID uuid) {
        return frozen.contains(uuid);
    }

    public boolean toggle(Player target) {
        UUID id = target.getUniqueId();
        if (frozen.remove(id)) {
            target.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "You have been unfrozen by staff."));
            return false;
        }
        frozen.add(id);
        target.showTitle(Title.title(
                GuiTheme.mm(GuiTheme.DANGER + "<bold>YOU ARE FROZEN</bold>"),
                GuiTheme.mm(GuiTheme.MUTED + "Do not log out. Follow staff instructions."),
                Title.Times.times(Duration.ofMillis(200), Duration.ofSeconds(4), Duration.ofMillis(400))
        ));
        target.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "<bold>FROZEN!</bold> " + GuiTheme.MUTED + "You have been frozen by a staff member."));
        return true;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        if (!frozen.contains(e.getPlayer().getUniqueId())) return;
        if (e.getFrom().getBlockX() != e.getTo().getBlockX()
                || e.getFrom().getBlockY() != e.getTo().getBlockY()
                || e.getFrom().getBlockZ() != e.getTo().getBlockZ()) {
            e.setTo(e.getFrom());
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        if (frozen.contains(e.getPlayer().getUniqueId())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        if (frozen.contains(e.getPlayer().getUniqueId())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent e) {
        if (e.getEntity() instanceof Player p && frozen.contains(p.getUniqueId())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onAttack(EntityDamageByEntityEvent e) {
        if (e.getDamager() instanceof Player p && frozen.contains(p.getUniqueId())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCmd(PlayerCommandPreprocessEvent e) {
        if (!frozen.contains(e.getPlayer().getUniqueId())) return;
        String base = e.getMessage().substring(1).split(" ")[0].toLowerCase();
        List<String> allowed = plugin.getConfig().getStringList("security.freeze.allowed-commands");
        if (!allowed.contains(base)) {
            e.setCancelled(true);
            e.getPlayer().sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Commands are blocked while you are frozen."));
        }
    }
}
