package com.fracturedsmp.modules.areas;

import com.fracturedsmp.core.ui.GuiTheme;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.util.List;

/** Area Shard selection wand ported from FracturedSMP v3. */
public final class AreaCustomItems {
    public static final NamespacedKey CUSTOM_ITEM_KEY = new NamespacedKey("fracturedsmp", "custom_item");
    public static final NamespacedKey CUSTOM_ENCHANT_KEY = new NamespacedKey("fracturedsmp", "custom_enchantment");
    public static final String AREA_SHARD_ID = "area_shard";
    public static final String AREA_SHARD_ENCHANTMENT = "boundary_vision";

    private AreaCustomItems() {}

    public static ItemStack areaShard() {
        ItemStack item = new ItemStack(Material.AMETHYST_SHARD);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(GuiTheme.mm(GuiTheme.PRIMARY + "<bold>Area Shard</bold>"));
            meta.lore(List.of(
                    GuiTheme.mm(GuiTheme.MUTED + "Custom Wand · Cuboid Areas"),
                    GuiTheme.mm(GuiTheme.MUTED + "Enchantment: " + GuiTheme.ACCENT + "Boundary Vision I"),
                    Component.empty(),
                    GuiTheme.mm("<white>Left-click a block: " + GuiTheme.GOLD + "Corner 1"),
                    GuiTheme.mm("<white>Right-click a block: " + GuiTheme.GOLD + "Corner 2"),
                    GuiTheme.mm(GuiTheme.MUTED + "Then run <white>/area create <name> <lobby|world></white>.")
            ));
            meta.addEnchant(Enchantment.UNBREAKING, 1, true);
            meta.setEnchantmentGlintOverride(true);
            meta.addItemFlags(ItemFlag.HIDE_ENCHANTS, ItemFlag.HIDE_ATTRIBUTES);
            PersistentDataContainer pdc = meta.getPersistentDataContainer();
            pdc.set(CUSTOM_ITEM_KEY, PersistentDataType.STRING, AREA_SHARD_ID);
            pdc.set(CUSTOM_ENCHANT_KEY, PersistentDataType.STRING, AREA_SHARD_ENCHANTMENT);
            item.setItemMeta(meta);
        }
        return item;
    }

    public static boolean isAreaShard(ItemStack item) {
        if (item == null || item.getType() != Material.AMETHYST_SHARD || !item.hasItemMeta()) return false;
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return false;
        return AREA_SHARD_ID.equals(meta.getPersistentDataContainer().get(CUSTOM_ITEM_KEY, PersistentDataType.STRING));
    }
}
