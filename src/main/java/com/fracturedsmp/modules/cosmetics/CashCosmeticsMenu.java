package com.fracturedsmp.modules.cosmetics;

import com.fracturedsmp.FracturedSMPPlugin;
import com.fracturedsmp.core.ui.GuiTheme;
import com.fracturedsmp.core.ui.MenuManager;
import com.fracturedsmp.core.ui.ReactiveMenu;
import com.fracturedsmp.economy.MoneyUtil;
import com.fracturedsmp.modules.factions.FactionService;
import org.bukkit.DyeColor;
import org.bukkit.Material;
import org.bukkit.block.banner.Pattern;
import org.bukkit.block.banner.PatternType;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BannerMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.List;

public final class CashCosmeticsMenu extends ReactiveMenu {
    private final FracturedSMPPlugin plugin;

    public CashCosmeticsMenu(MenuManager manager, FracturedSMPPlugin plugin) {
        super(manager, 3, GuiTheme.mm(GuiTheme.GOLD + "<bold>★ High-Cost Cash Cosmetics ★</bold>"));
        this.plugin = plugin;
    }

    @Override
    public void render(Player viewer) {
        fillBorder(GuiTheme.borderDark());
        fillAnimatedCornerAccents();

        String sym = plugin.getEconomy().symbol();
        long renamePrice = Math.max(1000L, MoneyUtil.parseCents(plugin.getConfig().getString("cash-cosmetics.rename-tag-price", "100000.00")));
        long bannerPrice = Math.max(1000L, MoneyUtil.parseCents(plugin.getConfig().getString("cash-cosmetics.team-banner-price", "150000.00")));
        long glowPrice = Math.max(1000L, MoneyUtil.parseCents(plugin.getConfig().getString("cash-cosmetics.glow-outline-price", "75000.00")));
        int glowMins = Math.clamp(plugin.getConfig().getInt("cash-cosmetics.glow-duration-minutes", 60), 5, 240);

        // 1. $100k Hex & Gradient Item Rename Tag
        setSlot(11, GuiTheme.button(Material.NAME_TAG, GuiTheme.PRIMARY + "<bold>✦ Hex Item Rename Tag</bold>", true,
                GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━",
                GuiTheme.MUTED + "Price: " + GuiTheme.GOLD + MoneyUtil.format(sym, renamePrice),
                GuiTheme.MUTED + "Hold any item & rename it with",
                GuiTheme.ACCENT + "Hex Colors & <gradient> tags!",
                GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━",
                GuiTheme.SUCCESS + "▸ Click to rename held item (Anvil GUI)"), e -> {
            ItemStack hand = viewer.getInventory().getItemInMainHand();
            if (hand.getType().isAir()) {
                playError(viewer);
                viewer.sendActionBar(GuiTheme.mm(GuiTheme.DANGER + "Hold the item you want to rename in your main hand!"));
                return;
            }
            if (plugin.getEconomy().getBalance(viewer.getUniqueId()) < renamePrice) {
                playError(viewer);
                viewer.sendActionBar(GuiTheme.mm(GuiTheme.DANGER + "Need " + MoneyUtil.format(sym, renamePrice) + "!"));
                return;
            }
            playClick(viewer);
            manager.preserveStackForInput(viewer, "Enter Item Name (MiniMessage/Hex)", rawName -> {
                String clean = rawName.trim();
                if (clean.length() < 2 || clean.length() > 64) {
                    viewer.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Item name must be 2-64 characters."));
                    manager.reopenCurrent(viewer);
                    return;
                }
                ItemStack heldNow = viewer.getInventory().getItemInMainHand();
                if (heldNow.getType().isAir()) {
                    viewer.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "You must still be holding the item!"));
                    manager.reopenCurrent(viewer);
                    return;
                }
                if (!plugin.getEconomy().withdraw(viewer.getUniqueId(), renamePrice, "cosmetic:item-rename")) {
                    viewer.sendMessage(GuiTheme.mm(GuiTheme.DANGER + "Insufficient funds!"));
                    manager.reopenCurrent(viewer);
                    return;
                }
                // Strip click/hover/insert exploits while keeping hex/gradient/bold styling!
                String safe = clean.replaceAll("(?i)<\\s*/?\\s*(click|hover|insertion|font|nbt|keybind|selector|translatable)[^>]*>", "");
                heldNow.editMeta(meta -> meta.displayName(GuiTheme.mm("<!italic>" + safe)));
                playPurchase(viewer);
                viewer.sendMessage(GuiTheme.mm(GuiTheme.SUCCESS + "✔ Renamed your item to " + safe + GuiTheme.SUCCESS + " for " + GuiTheme.GOLD + MoneyUtil.format(sym, renamePrice) + "!"));
                manager.reopenCurrent(viewer);
            });
        });

        // 2. $150k Custom Team / Faction Banner
        setSlot(13, GuiTheme.button(Material.CYAN_BANNER, GuiTheme.GOLD + "<bold>⚑ Custom Team Banner</bold>", true,
                GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━",
                GuiTheme.MUTED + "Price: " + GuiTheme.GOLD + MoneyUtil.format(sym, bannerPrice),
                GuiTheme.MUTED + "Crafts a custom-patterned Team Banner",
                GuiTheme.MUTED + "to plant at your base or wear on a shield!",
                GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━",
                GuiTheme.SUCCESS + "▸ Click to purchase Team Banner"), e -> {
            if (!plugin.getEconomy().withdraw(viewer.getUniqueId(), bannerPrice, "cosmetic:team-banner")) {
                playError(viewer);
                viewer.sendActionBar(GuiTheme.mm(GuiTheme.DANGER + "Need " + MoneyUtil.format(sym, bannerPrice) + "!"));
                return;
            }
            String team = plugin.getTeams().getPlayerTeam(viewer.getUniqueId());
            FactionService.FactionDef fac = plugin.getFactions().getPlayerFaction(viewer.getUniqueId());
            Material baseMat = Material.CYAN_BANNER;
            DyeColor accent = DyeColor.PURPLE;
            if (fac != null) {
                if (fac.id().equalsIgnoreCase("arcs")) { baseMat = Material.RED_BANNER; accent = DyeColor.ORANGE; }
                else if (fac.id().equalsIgnoreCase("executors")) { baseMat = Material.PURPLE_BANNER; accent = DyeColor.MAGENTA; }
                else if (fac.id().equalsIgnoreCase("vsaders")) { baseMat = Material.LIME_BANNER; accent = DyeColor.CYAN; }
            }
            ItemStack banner = new ItemStack(baseMat, 1);
            String title = team != null ? "<gradient:#3fe0d0:#fbbf24><bold>⚑ [" + team + "] War Banner</bold></gradient>"
                    : "<gradient:#3fe0d0:#7c5cff><bold>⚑ " + viewer.getName() + "'s Royal Banner</bold></gradient>";
            DyeColor finalAccent = accent;
            banner.editMeta(BannerMeta.class, meta -> {
                meta.displayName(GuiTheme.mm("<!italic>" + title));
                meta.lore(List.of(
                        GuiTheme.mm(GuiTheme.MUTED + "Exclusive High-Cost Cosmetic Banner"),
                        GuiTheme.mm(GuiTheme.ACCENT + "Combine with a Shield in a Crafting Table!")
                ));
                meta.addPattern(new Pattern(DyeColor.BLACK, PatternType.BORDER));
                meta.addPattern(new Pattern(finalAccent, PatternType.RHOMBUS));
                meta.addPattern(new Pattern(DyeColor.WHITE, PatternType.SKULL));
            });
            plugin.getMailbox().deliverOrMail(viewer, banner, "Custom Team Banner");
            playPurchase(viewer);
            viewer.sendActionBar(GuiTheme.mm(GuiTheme.SUCCESS + "✔ Purchased Custom Team Banner!"));
            refresh(viewer);
        });

        // 3. $75k Temporary Glowing Outline (1 Hour)
        setSlot(15, GuiTheme.button(Material.GLOW_INK_SAC, GuiTheme.ACCENT + "<bold>✦ Glowing Outline (" + glowMins + "m)</bold>", true,
                GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━",
                GuiTheme.MUTED + "Price: " + GuiTheme.GOLD + MoneyUtil.format(sym, glowPrice),
                GuiTheme.MUTED + "Activates a prestigious glowing outline",
                GuiTheme.MUTED + "around your player for <white>" + glowMins + " minutes</white>!",
                GuiTheme.DARK + "━━━━━━━━━━━━━━━━━━━",
                GuiTheme.SUCCESS + "▸ Click to activate Glowing Aura"), e -> {
            if (!plugin.getEconomy().withdraw(viewer.getUniqueId(), glowPrice, "cosmetic:glow-aura")) {
                playError(viewer);
                viewer.sendActionBar(GuiTheme.mm(GuiTheme.DANGER + "Need " + MoneyUtil.format(sym, glowPrice) + "!"));
                return;
            }
            viewer.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, glowMins * 1200, 0, true, false, false));
            playPurchase(viewer);
            viewer.sendActionBar(GuiTheme.mm(GuiTheme.SUCCESS + "✦ Glowing Outline active for " + glowMins + " minutes!"));
            refresh(viewer);
        });

        setSlot(18, GuiTheme.backButton(manager.hasPrevious(viewer)), e -> {
            playClick(viewer);
            manager.back(viewer);
        });
    }
}
