package com.fracturedsmp.modules.market;

import com.fracturedsmp.economy.MoneyUtil;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class ShopCatalog {
    public record ShopItem(String key, String categoryId, Material material, int amount, long baseBuyCents, long baseSellCents) {}
    public record Category(String id, String display, Material icon, List<ShopItem> items) {}

    private final Plugin plugin;
    private final Map<String, Category> categories = new LinkedHashMap<>();
    private final Map<Material, ShopItem> byMaterial = new EnumMap<>(Material.class);

    public ShopCatalog(Plugin plugin) {
        this.plugin = plugin;
    }

    public void reload() {
        categories.clear();
        byMaterial.clear();
        File f = new File(plugin.getDataFolder(), "shop.yml");
        if (!f.exists()) plugin.saveResource("shop.yml", false);
        YamlConfiguration yml = YamlConfiguration.loadConfiguration(f);

        ConfigurationSection catRoot = yml.getConfigurationSection("categories");
        if (catRoot == null) return;

        for (String catId : catRoot.getKeys(false)) {
            ConfigurationSection cs = catRoot.getConfigurationSection(catId);
            if (cs == null) continue;
            String display = cs.getString("display", catId);
            Material icon = Material.matchMaterial(cs.getString("icon", "CHEST"));
            if (icon == null) icon = Material.CHEST;

            List<ShopItem> items = new ArrayList<>();
            ConfigurationSection itemsSec = cs.getConfigurationSection("items");
            if (itemsSec != null) {
                for (String key : itemsSec.getKeys(false)) {
                    ConfigurationSection is = itemsSec.getConfigurationSection(key);
                    if (is == null) continue;
                    Material mat = Material.matchMaterial(is.getString("material", "STONE"));
                    if (mat == null) continue;
                    int amt = Math.max(1, is.getInt("amount", 1));
                    long buy = Math.max(0L, MoneyUtil.parseCents(is.getString("buy", "0")));
                    long sell = Math.max(0L, MoneyUtil.parseCents(is.getString("sell", "0")));
                    ShopItem si = new ShopItem(catId + "." + key, catId, mat, amt, buy, sell);
                    items.add(si);
                    byMaterial.putIfAbsent(mat, si);
                }
            }
            categories.put(catId, new Category(catId, display, icon, items));
        }
    }

    public List<Category> getCategories() {
        return new ArrayList<>(categories.values());
    }

    public Category getCategory(String id) {
        return categories.get(id);
    }

    public ShopItem findByMaterial(Material mat) {
        return byMaterial.get(mat);
    }
}
