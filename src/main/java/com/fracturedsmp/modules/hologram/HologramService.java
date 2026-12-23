package com.fracturedsmp.modules.hologram;

import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.economy.EconomyService;
import com.fracturedsmp.economy.MoneyUtil;
import com.fracturedsmp.modules.bounty.BountyService;
import com.fracturedsmp.modules.events.CommunityMilestoneService;
import com.fracturedsmp.modules.market.OrdersService;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import com.fracturedsmp.modules.unstable.ArtifactService;
import org.bukkit.Material;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.TextDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.List;

public final class HologramService {
    private final Plugin plugin;
    private final EconomyService economy;
    private BountyService bounties;
    private OrdersService orders;
    private CommunityMilestoneService milestones;
    private final NamespacedKey holoKey;
    private BukkitTask updateTask;
    private BukkitTask spinTask;
    private float spinAngle = 0f;

    public HologramService(Plugin plugin, EconomyService economy) {
        this.plugin = plugin;
        this.economy = economy;
        this.holoKey = new NamespacedKey(plugin, "fractured_hologram");
    }

    public void setBounties(BountyService bounties) {
        this.bounties = bounties;
    }

    public void setOrders(OrdersService orders) {
        this.orders = orders;
    }

    public void setMilestones(CommunityMilestoneService milestones) {
        this.milestones = milestones;
    }

    public void start() {
        updateTask = Bukkit.getScheduler().runTaskTimer(plugin, this::refreshLeaderboards, 200L, 400L);
        spinTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickItemShowcaseSpin, 10L, 4L);
    }

    public void shutdown() {
        if (updateTask != null) { updateTask.cancel(); updateTask = null; }
        if (spinTask != null) { spinTask.cancel(); spinTask = null; }
    }

    public void spawnText(Location loc, String miniMessageText) {
        loc.getWorld().spawn(loc, TextDisplay.class, td -> {
            td.text(GuiTheme.mm(miniMessageText.replace("\\n", "\n")));
            td.setBillboard(Display.Billboard.CENTER);
            td.setShadowed(true);
            td.setBackgroundColor(Color.fromARGB(140, 15, 23, 42));
            td.getPersistentDataContainer().set(holoKey, PersistentDataType.STRING, "static");
        });
    }

    public void spawnBaltopLeaderboard(Location loc) {
        loc.getWorld().spawn(loc, TextDisplay.class, td -> {
            td.text(buildLeaderboardText());
            td.setBillboard(Display.Billboard.CENTER);
            td.setShadowed(true);
            td.setBackgroundColor(Color.fromARGB(160, 15, 23, 42));
            td.getPersistentDataContainer().set(holoKey, PersistentDataType.STRING, "baltop");
        });
    }


    /** Spawns a floating, smoothly rotating 3D ItemDisplay preview of a 1-of-1 Fracture Artifact + TextDisplay pedestal! */
    public boolean spawnArtifactShowcase(Location loc, ArtifactService artifacts, String artifactId) {
        if (loc.getWorld() == null || artifacts == null) return false;
        ArtifactService.ArtifactDef def = artifacts.getDefinition(artifactId);
        if (def == null) return false;

        ItemStack preview = new ItemStack(def.material());
        preview.editMeta(meta -> {
            meta.setCustomModelData(def.customModelData());
            meta.setEnchantmentGlintOverride(true);
        });

        loc.getWorld().spawn(loc.clone().add(0, 1.35, 0), ItemDisplay.class, id -> {
            id.setItemStack(preview);
            id.setBillboard(Display.Billboard.FIXED);
            id.setGlowing(true);
            id.setTransformation(new Transformation(
                    new Vector3f(0f, 0f, 0f),
                    new AxisAngle4f(0f, 0f, 1f, 0f),
                    new Vector3f(1.35f, 1.35f, 1.35f),
                    new AxisAngle4f(0f, 0f, 1f, 0f)
            ));
            id.getPersistentDataContainer().set(holoKey, PersistentDataType.STRING, "showcase:" + def.id());
        });

        loc.getWorld().spawn(loc.clone().add(0, 2.35, 0), TextDisplay.class, td -> {
            td.text(GuiTheme.mm(def.display() + "\n" + GuiTheme.GOLD + "★ 1-of-1 Fracture Artifact ★\n" + GuiTheme.MUTED + def.abilityDesc()));
            td.setBillboard(Display.Billboard.CENTER);
            td.setShadowed(true);
            td.setBackgroundColor(Color.fromARGB(150, 15, 23, 42));
            td.getPersistentDataContainer().set(holoKey, PersistentDataType.STRING, "static");
        });
        return true;
    }

    private void tickItemShowcaseSpin() {
        spinAngle = (spinAngle + 0.14f) % ((float) (Math.PI * 2.0));
        for (World w : Bukkit.getWorlds()) {
            for (ItemDisplay id : w.getEntitiesByClass(ItemDisplay.class)) {
                String tag = id.getPersistentDataContainer().get(holoKey, PersistentDataType.STRING);
                if (tag != null && tag.startsWith("showcase:")) {
                    id.setTransformation(new Transformation(
                            new Vector3f(0f, (float) Math.sin(spinAngle * 2.0) * 0.12f, 0f),
                            new AxisAngle4f(spinAngle, 0f, 1f, 0f),
                            new Vector3f(1.35f, 1.35f, 1.35f),
                            new AxisAngle4f(0f, 0f, 1f, 0f)
                    ));
                }
            }
        }
    }

    public void spawnMilestoneBoard(Location loc) {
        loc.getWorld().spawn(loc, TextDisplay.class, td -> {
            td.text(buildMilestoneBoardText());
            td.setBillboard(Display.Billboard.CENTER);
            td.setShadowed(true);
            td.setBackgroundColor(Color.fromARGB(160, 15, 30, 35));
            td.getPersistentDataContainer().set(holoKey, PersistentDataType.STRING, "milestone");
        });
    }

    public void spawnOrdersLeaderboard(Location loc) {
        loc.getWorld().spawn(loc, TextDisplay.class, td -> {
            td.text(buildOrdersBoardText());
            td.setBillboard(Display.Billboard.CENTER);
            td.setShadowed(true);
            td.setBackgroundColor(Color.fromARGB(160, 15, 25, 45));
            td.getPersistentDataContainer().set(holoKey, PersistentDataType.STRING, "orders");
        });
    }

    public void spawnBountyLeaderboard(Location loc) {
        loc.getWorld().spawn(loc, TextDisplay.class, td -> {
            td.text(buildBountyBoardText());
            td.setBillboard(Display.Billboard.CENTER);
            td.setShadowed(true);
            td.setBackgroundColor(Color.fromARGB(160, 35, 10, 20));
            td.getPersistentDataContainer().set(holoKey, PersistentDataType.STRING, "bounties");
        });
    }

    public int removeNearby(Location center, double radius) {
        int removed = 0;
        for (Entity e : center.getWorld().getNearbyEntities(center, radius, radius, radius)) {
            if ((e instanceof TextDisplay || e instanceof ItemDisplay) && e.getPersistentDataContainer().has(holoKey, PersistentDataType.STRING)) {
                e.remove();
                removed++;
            }
        }
        return removed;
    }

    public List<String> listAll() {
        List<String> out = new ArrayList<>();
        for (World w : Bukkit.getWorlds()) {
            for (TextDisplay td : w.getEntitiesByClass(TextDisplay.class)) {
                String type = td.getPersistentDataContainer().get(holoKey, PersistentDataType.STRING);
                if (type != null) {
                    Location l = td.getLocation();
                    out.add(type + " @ " + w.getName() + String.format(" (%.0f, %.0f, %.0f)", l.getX(), l.getY(), l.getZ()));
                }
            }
        }
        return out;
    }

    private void refreshLeaderboards() {
        Component baltop = buildLeaderboardText();
        Component bountyText = buildBountyBoardText();
        Component ordersText = buildOrdersBoardText();
        Component milestoneText = buildMilestoneBoardText();
        for (World w : Bukkit.getWorlds()) {
            for (TextDisplay td : w.getEntitiesByClass(TextDisplay.class)) {
                String type = td.getPersistentDataContainer().get(holoKey, PersistentDataType.STRING);
                if ("baltop".equals(type)) td.text(baltop);
                else if ("bounties".equals(type)) td.text(bountyText);
                else if ("orders".equals(type)) td.text(ordersText);
                else if ("milestone".equals(type)) td.text(milestoneText);
            }
        }
    }

    private Component buildLeaderboardText() {
        StringBuilder sb = new StringBuilder();
        sb.append(GuiTheme.PRIMARY).append("<bold>★ RICHEST PLAYERS ★</bold>\n");
        sb.append(GuiTheme.DARK).append("━━━━━━━━━━━━━━━━━━━━\n");
        List<EconomyService.BaltopEntry> top = economy.getTop(10, 0);
        if (top.isEmpty()) {
            sb.append(GuiTheme.MUTED).append("No balances recorded yet.");
        } else {
            int rank = 1;
            for (EconomyService.BaltopEntry e : top) {
                sb.append(GuiTheme.GOLD).append("#").append(rank++).append(" <white>").append(e.name())
                  .append(" ").append(GuiTheme.DARK).append("— ").append(GuiTheme.SUCCESS)
                  .append(MoneyUtil.formatCompact(economy.symbol(), e.balanceCents())).append("\n");
            }
        }
        return GuiTheme.mm(sb.toString().trim());
    }



    private Component buildMilestoneBoardText() {
        StringBuilder sb = new StringBuilder();
        sb.append(GuiTheme.SUCCESS).append("<bold>★ COMMUNITY MILESTONE ★</bold>\n");
        sb.append(GuiTheme.DARK).append("━━━━━━━━━━━━━━━━━━━━\n");
        if (milestones == null) {
            sb.append(GuiTheme.MUTED).append("Loading milestone...");
        } else {
            sb.append(milestones.getStatusSummary()).append("\n");
            sb.append(GuiTheme.GOLD).append("Reward: <white>2.0x Server Sell Boost (2h)");
        }
        return GuiTheme.mm(sb.toString().trim());
    }

    private Component buildOrdersBoardText() {
        StringBuilder sb = new StringBuilder();
        sb.append(GuiTheme.ACCENT).append("<bold>📜 TOP BUY ORDERS (NEWBIE MONEY!) 📜</bold>\n");
        sb.append(GuiTheme.DARK).append("━━━━━━━━━━━━━━━━━━━━\n");
        List<OrdersService.BuyOrder> list = orders == null ? List.of() : orders.getActiveOrders();
        if (list.isEmpty()) {
            sb.append(GuiTheme.MUTED).append("Post bulk orders with <white>/orders create</white>\n")
              .append(GuiTheme.GOLD).append("Grind & sell items to rich players for fast cash!");
        } else {
            int shown = 0;
            for (OrdersService.BuyOrder o : list) {
                if (shown++ >= 6) break;
                long pool = (long) o.remaining() * o.unitPriceCents();
                sb.append(GuiTheme.SUCCESS).append("• <white>").append(o.remaining()).append("x ")
                  .append(o.material().name().replace('_', ' ')).append(" ")
                  .append(GuiTheme.DARK).append("→ ").append(GuiTheme.GOLD)
                  .append(MoneyUtil.formatCompact(economy.symbol(), pool)).append("\n");
            }
            sb.append(GuiTheme.ACCENT).append("Run /orders to fill & get paid instantly!");
        }
        return GuiTheme.mm(sb.toString().trim());
    }

    private Component buildBountyBoardText() {
        StringBuilder sb = new StringBuilder();
        sb.append(GuiTheme.UNSTABLE).append("<bold>☠ TOP PVP BOUNTIES ☠</bold>\n");
        sb.append(GuiTheme.DARK).append("━━━━━━━━━━━━━━━━━━━━\n");
        List<BountyService.BountyEntry> list = bounties == null ? List.of() : bounties.getActiveBounties();
        if (list.isEmpty()) {
            sb.append(GuiTheme.MUTED).append("No active bounties right now.\n").append(GuiTheme.GOLD).append("/bounty set <player> <amount>");
        } else {
            int rank = 1;
            for (BountyService.BountyEntry e : list) {
                if (rank > 8) break;
                sb.append(GuiTheme.DANGER).append("#").append(rank++).append(" <white>").append(e.targetName())
                  .append(" ").append(GuiTheme.DARK).append("— ").append(GuiTheme.GOLD)
                  .append(MoneyUtil.formatCompact(economy.symbol(), e.amountCents())).append("\n");
            }
        }
        return GuiTheme.mm(sb.toString().trim());
    }
}
