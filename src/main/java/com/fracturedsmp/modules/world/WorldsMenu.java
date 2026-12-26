package com.fracturedsmp.modules.world;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.core.ui.MenuManager;
import com.fracturedsmp.core.ui.ReactiveMenu;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Player;

import java.util.List;

/** Interactive 27-slot Worlds & Dimensions Teleport GUI (/worlds, /world list). */
public final class WorldsMenu extends ReactiveMenu {
    private final FracturedSMPPlugin plugin;

    public WorldsMenu(MenuManager manager, FracturedSMPPlugin plugin) {
        super(manager, 4, GuiTheme.mm(GuiTheme.PRIMARY + "<bold>🌍 Worlds & Dimensions (/worlds)</bold>"));
        this.plugin = plugin;
    }

    @Override
    public void render(Player viewer) {
        fillBorder(GuiTheme.borderDark());
        fillAnimatedCornerAccents();

        // Top Center: Server Spawn shortcut (/spawn)
        setSlot(4, GuiTheme.button(Material.BEACON, GuiTheme.GOLD + "<bold>🏛 Server Spawn (/spawn)</bold>", true,
                GuiTheme.MUTED + "Return safely to the main Server Spawn!",
                GuiTheme.SUCCESS + "▸ Click to teleport to Spawn"), e -> {
            playClick(viewer);
            Bukkit.getScheduler().runTask(plugin, () -> {
                viewer.closeInventory();
                plugin.getSpawn().teleportToSpawn(viewer);
            });
        });

        // All Accessible Loaded Worlds (Overworld, Nether, End + any Multiverse worlds!)
        List<World> worlds = plugin.getWorldTeleports().getAccessibleWorlds(viewer);
        int[] slots = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25};
        for (int i = 0; i < Math.min(slots.length, worlds.size()); i++) {
            World w = worlds.get(i);
            Material icon = switch (w.getEnvironment()) {
                case NORMAL -> Material.GRASS_BLOCK;
                case NETHER -> Material.NETHERRACK;
                case THE_END -> Material.END_STONE;
                default -> Material.COMPASS;
            };
            String pretty = plugin.getWorldTeleports().prettyWorldName(w);
            boolean current = viewer.getWorld().equals(w);
            boolean endLocked = w.getEnvironment() == World.Environment.THE_END && plugin.getEndDimension().isEndLocked();
            String status = current ? GuiTheme.SUCCESS + "● You are here"
                    : (endLocked ? GuiTheme.GOLD + "🔒 Locked (" + plugin.getEndDimension().formattedCountdown() + " · VoidBorn OK)"
                    : GuiTheme.SUCCESS + "✔ Open to Travel");

            setSlot(slots[i], GuiTheme.button(
                    icon,
                    GuiTheme.ACCENT + "<bold>🌍 " + pretty + "</bold>",
                    current,
                    GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━",
                    GuiTheme.MUTED + "World ID: <white>" + w.getName(),
                    GuiTheme.MUTED + "Players Inside: <white>" + w.getPlayers().size(),
                    GuiTheme.MUTED + "Status: " + status,
                    GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━",
                    GuiTheme.SUCCESS + "▸ Left-Click: Teleport to World Spawn",
                    GuiTheme.GOLD + "▸ Right-Click: Random TP (/rtp " + w.getName() + ")"
            ), e -> {
                playClick(viewer);
                Bukkit.getScheduler().runTask(plugin, () -> {
                    viewer.closeInventory();
                    if (e.isRightClick()) {
                        plugin.getSpawn().randomTeleport(viewer, w.getName());
                    } else {
                        String err = plugin.getWorldTeleports().teleportToWorld(viewer, w.getName(), false);
                        if (err != null) viewer.sendMessage(GuiTheme.mm(GuiTheme.DANGER + err));
                    }
                });
            });
        }

        // Bottom Bar: Back, Quick Wilderness RTP, Clan Dimension Spawn
        setSlot(27, GuiTheme.backButton(manager.hasPrevious(viewer)), e -> {
            playClick(viewer);
            manager.back(viewer);
        });

        setSlot(31, GuiTheme.button(Material.COMPASS, GuiTheme.SUCCESS + "<bold>🧭 Random TP (/rtp)</bold>", true,
                GuiTheme.MUTED + "Teleport randomly into safe wilderness!",
                GuiTheme.ACCENT + "Tip: Use /rtp nether or /rtp end too!"), e -> {
            playClick(viewer);
            Bukkit.getScheduler().runTask(plugin, () -> {
                viewer.closeInventory();
                plugin.getSpawn().randomTeleport(viewer);
            });
        });

        var myClan = plugin.getFactions().getPlayerFaction(viewer.getUniqueId());
        if (myClan != null) {
            setSlot(35, GuiTheme.button(myClan.icon(), myClan.tag() + " <white>Dimension", true,
                    GuiTheme.MUTED + "Warp directly to your Clan's Home Dimension:",
                    "<white>" + myClan.dimensionName() + " (/clan spawn)"), e -> {
                playClick(viewer);
                Bukkit.getScheduler().runTask(plugin, () -> {
                    viewer.closeInventory();
                    viewer.performCommand("clan spawn");
                });
            });
        }
    }
}
