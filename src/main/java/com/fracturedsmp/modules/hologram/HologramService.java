package com.fracturedsmp.modules.hologram;

import com.fracturedsmp.core.integrations.HoverboardBridge;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.economy.EconomyService;
import com.fracturedsmp.economy.MoneyUtil;
import com.fracturedsmp.modules.bounty.BountyService;
import com.fracturedsmp.modules.events.CommunityMilestoneService;
import com.fracturedsmp.modules.market.OrdersService;
import com.fracturedsmp.modules.teams.TeamService;
import com.fracturedsmp.modules.unstable.ArtifactService;
import com.fracturedsmp.modules.unstable.UnstableModule;
import com.fracturedsmp.modules.votes.VotePartyService;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.TextDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * Floating Hoverboards (3D TextDisplay / ItemDisplay + FancyHolograms / DecentHolograms bridge).
 * Includes Spawn Hub Trio (/holo hub), Top Clans (/holo clans), Top Orders (/holo orders),
 * Top Bounties (/holo bounties), Baltop (/holo leaderboard), and Black Market Countdown (/holo bm).
 */
public final class HologramService {
    private final Plugin plugin;
    private final EconomyService economy;
    private BountyService bounties;
    private OrdersService orders;
    private TeamService clans;
    private UnstableModule unstable;
    private VotePartyService votes;
    private CommunityMilestoneService milestones;
    private HoverboardBridge hoverboardBridge;
    private final NamespacedKey holoKey;
    private BukkitTask updateTask;
    private BukkitTask spinTask;
    private float spinAngle = 0f;

    public HologramService(Plugin plugin, EconomyService economy) {
        this.plugin = plugin;
        this.economy = economy;
        this.holoKey = new NamespacedKey(plugin, "fractured_hologram");
    }

    public void setBounties(BountyService bounties) { this.bounties = bounties; }
    public void setOrders(OrdersService orders) { this.orders = orders; }
    public void setClans(TeamService clans) { this.clans = clans; }
    public void setUnstable(UnstableModule unstable) { this.unstable = unstable; }
    public void setVotes(VotePartyService votes) { this.votes = votes; }
    public void setMilestones(CommunityMilestoneService milestones) { this.milestones = milestones; }
    public void setHoverboardBridge(HoverboardBridge hoverboardBridge) { this.hoverboardBridge = hoverboardBridge; }

    public String backendLabel() {
        return hoverboardBridge != null ? hoverboardBridge.activeBackend() : "Native Paper 1.21.11 TextDisplay";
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

    /** Spawns a symmetrical 3-panel Spawn Hoverboard Trio (Top Orders | Top Clans | Top Bounties)! */
    public void spawnHubTrio(Location center) {
        Vector forward = center.getDirection().setY(0);
        if (forward.lengthSquared() < 0.01) forward = new Vector(0, 0, 1);
        forward.normalize();
        Vector right = new Vector(-forward.getZ(), 0, forward.getX()).normalize();

        Location base = center.clone().add(forward.clone().multiply(4.5)).add(0, 2.2, 0);
        spawnOrdersLeaderboard(base.clone().add(right.clone().multiply(-3.8)));
        spawnClansLeaderboard(base.clone());
        spawnBountyLeaderboard(base.clone().add(right.clone().multiply(3.8)));
    }

    public void spawnBaltopLeaderboard(Location loc) {
        spawnDynamicBoard(loc, "baltop", buildLeaderboardText(), Color.fromARGB(165, 15, 23, 42));
    }

    public void spawnClansLeaderboard(Location loc) {
        spawnDynamicBoard(loc, "clans", buildClansBoardText(), Color.fromARGB(165, 15, 28, 48));
    }

    public void spawnBlackMarketBoard(Location loc) {
        spawnDynamicBoard(loc, "bm", buildBlackMarketBoardText(), Color.fromARGB(170, 38, 12, 32));
    }

    public void spawnVotersLeaderboard(Location loc) {
        spawnDynamicBoard(loc, "voters", buildVotersBoardText(), Color.fromARGB(165, 16, 36, 30));
    }

    public void spawnMilestoneBoard(Location loc) {
        spawnDynamicBoard(loc, "milestone", buildMilestoneBoardText(), Color.fromARGB(160, 15, 30, 35));
    }

    public void spawnOrdersLeaderboard(Location loc) {
        spawnDynamicBoard(loc, "orders", buildOrdersBoardText(), Color.fromARGB(165, 15, 25, 45));
    }

    public void spawnBountyLeaderboard(Location loc) {
        spawnDynamicBoard(loc, "bounties", buildBountyBoardText(), Color.fromARGB(165, 35, 10, 20));
    }

    private void spawnDynamicBoard(Location loc, String type, Component text, Color bg) {
        loc.getWorld().spawn(loc, TextDisplay.class, td -> {
            td.text(text);
            td.setBillboard(Display.Billboard.CENTER);
            td.setShadowed(true);
            td.setBackgroundColor(bg);
            td.getPersistentDataContainer().set(holoKey, PersistentDataType.STRING, type);
        });
    }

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
        Component clansText = buildClansBoardText();
        Component bmText = buildBlackMarketBoardText();
        Component votersText = buildVotersBoardText();
        Component milestoneText = buildMilestoneBoardText();
        for (World w : Bukkit.getWorlds()) {
            for (TextDisplay td : w.getEntitiesByClass(TextDisplay.class)) {
                String type = td.getPersistentDataContainer().get(holoKey, PersistentDataType.STRING);
                if ("baltop".equals(type)) td.text(baltop);
                else if ("bounties".equals(type)) td.text(bountyText);
                else if ("orders".equals(type)) td.text(ordersText);
                else if ("clans".equals(type)) td.text(clansText);
                else if ("bm".equals(type)) td.text(bmText);
                else if ("voters".equals(type)) td.text(votersText);
                else if ("milestone".equals(type)) td.text(milestoneText);
            }
        }
    }

    private Component buildClansBoardText() {
        StringBuilder sb = new StringBuilder();
        sb.append(GuiTheme.PRIMARY).append("<bold>⚑ TOP CLANS LEADERBOARD ⚑</bold>\n");
        sb.append(GuiTheme.DARK).append("━━━━━━━━━━━━━━━━━━━━\n");
        List<TeamService.TeamInfo> top = clans == null ? List.of() : clans.getTopClans(6);
        if (top.isEmpty()) {
            sb.append(GuiTheme.MUTED).append("No clans founded yet!\n").append(GuiTheme.ACCENT).append("Create yours with /clan create <name>");
        } else {
            int rank = 1;
            for (TeamService.TeamInfo t : top) {
                sb.append(GuiTheme.GOLD).append("#").append(rank++).append(" ").append(GuiTheme.ACCENT).append("[").append(t.displayTag()).append("] ")
                  .append("<white>").append(t.name()).append(" ").append(GuiTheme.DARK).append("— ")
                  .append(GuiTheme.SUCCESS).append("Lv.").append(t.level()).append(" ")
                  .append(GuiTheme.MUTED).append("(").append(MoneyUtil.formatCompact(economy.symbol(), t.bankCents())).append(")\n");
            }
            sb.append(GuiTheme.ACCENT).append("Run /clan to join or create a Clan!");
        }
        return GuiTheme.mm(sb.toString().trim());
    }

    private Component buildBlackMarketBoardText() {
        StringBuilder sb = new StringBuilder();
        sb.append(GuiTheme.UNSTABLE).append("<bold>☠ ROTATING BLACK MARKET ☠</bold>\n");
        sb.append(GuiTheme.DARK).append("━━━━━━━━━━━━━━━━━━━━\n");
        if (unstable == null) {
            sb.append(GuiTheme.MUTED).append("Loading contraband...");
        } else {
            sb.append(GuiTheme.GOLD).append("Next Restock: <white>").append(unstable.formattedRestockCountdown()).append("\n");
            int shown = 0;
            for (UnstableModule.BlackMarketOffer o : unstable.getOffers()) {
                if (shown++ >= 5) break;
                int left = unstable.getRemainingStock(o);
                String stockStr = o.maxStock() <= 0 ? "∞" : (left <= 0 ? "<red>SOLD OUT" : "<green>" + left + "/" + o.maxStock());
                sb.append(GuiTheme.MUTED).append("• ").append(o.name()).append(" ").append(GuiTheme.DARK).append("[").append(stockStr).append(GuiTheme.DARK).append("]\n");
            }
            sb.append(GuiTheme.ACCENT).append("Open /bm to trade Cash & Shards!");
        }
        return GuiTheme.mm(sb.toString().trim());
    }

    private Component buildVotersBoardText() {
        StringBuilder sb = new StringBuilder();
        sb.append(GuiTheme.SUCCESS).append("<bold>🗳 TOP VOTERS LEADERBOARD 🗳</bold>\n");
        sb.append(GuiTheme.DARK).append("━━━━━━━━━━━━━━━━━━━━\n");
        if (votes == null) {
            sb.append(GuiTheme.MUTED).append("Run /vote to support the server!");
        } else {
            sb.append(GuiTheme.GOLD).append("VoteParty: <white>").append(votes.getCurrentVotes()).append("/").append(votes.getVotesRequired()).append("\n");
            List<VotePartyService.VoterTopEntry> top = votes.getTopVoters(6);
            if (top.isEmpty()) {
                sb.append(GuiTheme.MUTED).append("No votes yet — run /vote for free Keys!");
            } else {
                int rank = 1;
                for (VotePartyService.VoterTopEntry e : top) {
                    sb.append(GuiTheme.GOLD).append("#").append(rank++).append(" <white>").append(e.name())
                      .append(" ").append(GuiTheme.DARK).append("— ").append(GuiTheme.SUCCESS).append(e.totalVotes()).append(" votes\n");
                }
            }
        }
        return GuiTheme.mm(sb.toString().trim());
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
            sb.append(GuiTheme.GOLD).append("Reward: <white>0% Tax + Order Bonus (2h)");
        }
        return GuiTheme.mm(sb.toString().trim());
    }

    private Component buildOrdersBoardText() {
        StringBuilder sb = new StringBuilder();
        sb.append(GuiTheme.ACCENT).append("<bold>📜 TOP PLAYER BUY ORDERS 📜</bold>\n");
        sb.append(GuiTheme.DARK).append("━━━━━━━━━━━━━━━━━━━━\n");
        List<OrdersService.BuyOrder> list = orders == null ? List.of() : orders.getActiveOrders(OrdersService.SortMode.LARGEST_ESCROW);
        if (list.isEmpty()) {
            sb.append(GuiTheme.MUTED).append("100% Player Economy — No Admin Shop!\n")
              .append(GuiTheme.GOLD).append("Post contracts with <white>/orders</white>!");
        } else {
            int shown = 0;
            for (OrdersService.BuyOrder o : list) {
                if (shown++ >= 6) break;
                sb.append(GuiTheme.SUCCESS).append("• <white>").append(o.remaining()).append("x ")
                  .append(o.material().name().replace('_', ' ')).append(" ")
                  .append(GuiTheme.DARK).append("→ ").append(GuiTheme.GOLD)
                  .append(MoneyUtil.formatCompact(economy.symbol(), o.totalEscrowCents())).append("\n");
            }
            sb.append(GuiTheme.ACCENT).append("Run /orders to fill & earn Clan XP!");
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
