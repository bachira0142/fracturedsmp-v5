package com.fracturedlobby.hologram;

import com.fracturedlobby.config.LobbyConfig;
import com.fracturedlobby.db.LeaderboardDefinition;
import com.fracturedlobby.db.LeaderboardEntry;
import com.fracturedlobby.db.SmpDatabaseService;
import com.fracturedlobby.util.TextFormatter;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.TextDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Manages persistent Paper TextDisplay + optional ItemDisplay leaderboard holograms.
 * Uses PDC tags and UUID tracking in holograms.yml to survive restarts and chunk unloads without duplicating.
 */
public final class HologramManager {

    private static final String ROLE_TEXT = "text";
    private static final String ROLE_ITEM = "item";

    private final Plugin plugin;
    private volatile LobbyConfig config;
    private final SmpDatabaseService databaseService;
    private final File storageFile;

    private final NamespacedKey holoIdKey;
    private final NamespacedKey holoRoleKey;

    private final Map<String, HologramEntry> holograms = new LinkedHashMap<>();
    private int nextNumericId = 1;

    public HologramManager(Plugin plugin, LobbyConfig config, SmpDatabaseService databaseService) {
        this.plugin = plugin;
        this.config = config;
        this.databaseService = databaseService;
        this.storageFile = new File(plugin.getDataFolder(), "holograms.yml");
        this.holoIdKey = new NamespacedKey(plugin, "holo_id");
        this.holoRoleKey = new NamespacedKey(plugin, "holo_role");
    }

    public void load() {
        holograms.clear();
        nextNumericId = 1;
        if (!storageFile.exists()) {
            save();
            return;
        }
        YamlConfiguration yml = YamlConfiguration.loadConfiguration(storageFile);
        nextNumericId = Math.max(1, yml.getInt("next-id", 1));
        ConfigurationSection sec = yml.getConfigurationSection("holograms");
        if (sec != null) {
            for (String id : sec.getKeys(false)) {
                ConfigurationSection entrySec = sec.getConfigurationSection(id);
                if (entrySec == null) {
                    continue;
                }
                String boardId = entrySec.getString("board-id", "kills").toLowerCase(Locale.ROOT);
                String world = entrySec.getString("world", "world");
                double x = entrySec.getDouble("x");
                double y = entrySec.getDouble("y");
                double z = entrySec.getDouble("z");
                float yaw = (float) entrySec.getDouble("yaw");
                float pitch = (float) entrySec.getDouble("pitch");
                UUID textUuid = parseUuid(entrySec.getString("text-uuid"));
                UUID itemUuid = parseUuid(entrySec.getString("item-uuid"));

                holograms.put(id, new HologramEntry(id, boardId, world, x, y, z, yaw, pitch, textUuid, itemUuid));
                try {
                    int num = Integer.parseInt(id);
                    if (num >= nextNumericId) {
                        nextNumericId = num + 1;
                    }
                } catch (NumberFormatException ignored) {
                }
            }
        }
        refreshAll();
    }

    public void reload(LobbyConfig newConfig) {
        this.config = newConfig;
        refreshAll();
    }

    public synchronized void save() {
        if (!plugin.getDataFolder().exists()) {
            plugin.getDataFolder().mkdirs();
        }
        YamlConfiguration yml = new YamlConfiguration();
        yml.set("next-id", nextNumericId);
        for (HologramEntry entry : holograms.values()) {
            String base = "holograms." + entry.getId();
            yml.set(base + ".board-id", entry.getBoardId());
            yml.set(base + ".world", entry.getWorldName());
            yml.set(base + ".x", entry.getX());
            yml.set(base + ".y", entry.getY());
            yml.set(base + ".z", entry.getZ());
            yml.set(base + ".yaw", entry.getYaw());
            yml.set(base + ".pitch", entry.getPitch());
            yml.set(base + ".text-uuid", entry.getTextEntityUuid() != null ? entry.getTextEntityUuid().toString() : null);
            yml.set(base + ".item-uuid", entry.getItemEntityUuid() != null ? entry.getItemEntityUuid().toString() : null);
        }
        try {
            yml.save(storageFile);
        } catch (IOException ex) {
            plugin.getLogger().warning("Failed to save holograms.yml: " + ex.getMessage());
        }
    }

    public HologramEntry createHologram(Location location, String rawBoardId) {
        String boardId = rawBoardId.toLowerCase(Locale.ROOT);
        if (!config.getLeaderboards().containsKey(boardId)) {
            return null;
        }
        String id = String.valueOf(nextNumericId++);
        HologramEntry entry = new HologramEntry(
            id,
            boardId,
            location.getWorld().getName(),
            location.getX(),
            location.getY(),
            location.getZ(),
            location.getYaw(),
            location.getPitch(),
            null,
            null
        );
        holograms.put(id, entry);
        syncHologramEntities(entry);
        save();
        return entry;
    }

    public int removeNearby(Location origin, double radius) {
        if (origin == null || origin.getWorld() == null) {
            return 0;
        }
        double radiusSq = radius * radius;
        String worldName = origin.getWorld().getName();
        int removed = 0;

        Iterator<Map.Entry<String, HologramEntry>> it = holograms.entrySet().iterator();
        while (it.hasNext()) {
            HologramEntry entry = it.next().getValue();
            if (!entry.getWorldName().equals(worldName)) {
                continue;
            }
            double dx = entry.getX() - origin.getX();
            double dy = entry.getY() - origin.getY();
            double dz = entry.getZ() - origin.getZ();
            if ((dx * dx + dy * dy + dz * dz) <= radiusSq) {
                despawnEntities(entry);
                it.remove();
                removed++;
            }
        }
        if (removed > 0) {
            save();
        }
        return removed;
    }

    public void refreshAll() {
        boolean dirty = false;
        for (HologramEntry entry : holograms.values()) {
            World world = Bukkit.getWorld(entry.getWorldName());
            if (world == null || !world.isChunkLoaded(entry.chunkX(), entry.chunkZ())) {
                continue;
            }
            if (syncHologramEntities(entry)) {
                dirty = true;
            }
        }
        if (dirty) {
            save();
        }
    }

    public void handleChunkLoad(Chunk chunk) {
        String worldName = chunk.getWorld().getName();
        int cx = chunk.getX();
        int cz = chunk.getZ();
        boolean dirty = false;

        // Remove any orphaned display entities whose hologram entry was deleted while chunk was unloaded
        for (Entity entity : chunk.getEntities()) {
            String taggedId = entity.getPersistentDataContainer().get(holoIdKey, PersistentDataType.STRING);
            if (taggedId != null && !holograms.containsKey(taggedId)) {
                entity.remove();
            }
        }

        for (HologramEntry entry : holograms.values()) {
            if (entry.getWorldName().equals(worldName) && entry.chunkX() == cx && entry.chunkZ() == cz) {
                if (syncHologramEntities(entry)) {
                    dirty = true;
                }
            }
        }
        if (dirty) {
            save();
        }
    }

    private boolean syncHologramEntities(HologramEntry entry) {
        Location loc = entry.toLocation();
        if (loc == null || loc.getWorld() == null) {
            return false;
        }
        World world = loc.getWorld();
        if (!world.isChunkLoaded(entry.chunkX(), entry.chunkZ())) {
            return false;
        }

        boolean uuidChanged = false;
        LeaderboardDefinition def = config.getLeaderboards().get(entry.getBoardId());

        // Find matching entities in the chunk via PDC tag to guarantee zero duplicates
        Chunk chunk = world.getChunkAt(entry.chunkX(), entry.chunkZ());
        List<TextDisplay> foundText = new ArrayList<>();
        List<ItemDisplay> foundItem = new ArrayList<>();
        for (Entity entity : chunk.getEntities()) {
            PersistentDataContainer pdc = entity.getPersistentDataContainer();
            String taggedId = pdc.get(holoIdKey, PersistentDataType.STRING);
            if (!entry.getId().equals(taggedId)) {
                continue;
            }
            String role = pdc.get(holoRoleKey, PersistentDataType.STRING);
            if (entity instanceof TextDisplay td && ROLE_TEXT.equals(role)) {
                foundText.add(td);
            } else if (entity instanceof ItemDisplay idisp && ROLE_ITEM.equals(role)) {
                foundItem.add(idisp);
            } else {
                entity.remove();
            }
        }

        // Deduplicate TextDisplay
        TextDisplay activeText = null;
        if (!foundText.isEmpty()) {
            for (TextDisplay td : foundText) {
                if (td.getUniqueId().equals(entry.getTextEntityUuid())) {
                    activeText = td;
                    break;
                }
            }
            if (activeText == null) {
                activeText = foundText.get(0);
            }
            for (TextDisplay td : foundText) {
                if (td != activeText) {
                    td.remove();
                }
            }
        }

        if (activeText == null || !activeText.isValid()) {
            activeText = world.spawn(loc, TextDisplay.class, td -> configureTextDisplay(td, entry.getId()));
        } else {
            configureTextDisplay(activeText, entry.getId());
        }
        activeText.text(buildBoardComponent(entry.getBoardId(), def));

        if (!activeText.getUniqueId().equals(entry.getTextEntityUuid())) {
            entry.setTextEntityUuid(activeText.getUniqueId());
            uuidChanged = true;
        }

        // Handle optional floating ItemDisplay above the TextDisplay
        if (config.isHoloItemDisplayEnabled() && def != null && def.itemMaterial() != Material.AIR) {
            Location itemLoc = loc.clone().add(0.0, config.getHoloItemYOffset(), 0.0);
            ItemDisplay activeItem = null;
            if (!foundItem.isEmpty()) {
                for (ItemDisplay idisp : foundItem) {
                    if (idisp.getUniqueId().equals(entry.getItemEntityUuid())) {
                        activeItem = idisp;
                        break;
                    }
                }
                if (activeItem == null) {
                    activeItem = foundItem.get(0);
                }
                for (ItemDisplay idisp : foundItem) {
                    if (idisp != activeItem) {
                        idisp.remove();
                    }
                }
            }

            if (activeItem == null || !activeItem.isValid()) {
                activeItem = world.spawn(itemLoc, ItemDisplay.class, idisp -> configureItemDisplay(idisp, entry.getId(), def.itemMaterial()));
            } else {
                activeItem.teleport(itemLoc);
                configureItemDisplay(activeItem, entry.getId(), def.itemMaterial());
            }

            if (!activeItem.getUniqueId().equals(entry.getItemEntityUuid())) {
                entry.setItemEntityUuid(activeItem.getUniqueId());
                uuidChanged = true;
            }
        } else {
            for (ItemDisplay idisp : foundItem) {
                idisp.remove();
            }
            if (entry.getItemEntityUuid() != null) {
                entry.setItemEntityUuid(null);
                uuidChanged = true;
            }
        }

        return uuidChanged;
    }

    private void configureTextDisplay(TextDisplay td, String holoId) {
        td.setPersistent(true);
        td.setBillboard(config.getHoloBillboard());
        td.setAlignment(TextDisplay.TextAlignment.CENTER);
        td.setLineWidth(config.getHoloLineWidth());
        td.setBackgroundColor(Color.fromARGB(config.getHoloBackgroundArgb()));
        td.setShadowed(config.isHoloShadowed());
        td.setSeeThrough(config.isHoloSeeThrough());
        td.getPersistentDataContainer().set(holoIdKey, PersistentDataType.STRING, holoId);
        td.getPersistentDataContainer().set(holoRoleKey, PersistentDataType.STRING, ROLE_TEXT);
    }

    private void configureItemDisplay(ItemDisplay idisp, String holoId, Material material) {
        float scale = Math.max(0.1f, config.getHoloItemScale());
        idisp.setPersistent(true);
        idisp.setItemStack(ItemStack.of(material));
        idisp.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.GROUND);
        idisp.setBillboard(config.getHoloBillboard());
        idisp.setTransformation(new Transformation(
            new Vector3f(0f, 0f, 0f),
            new AxisAngle4f(),
            new Vector3f(scale, scale, scale),
            new AxisAngle4f()
        ));
        idisp.getPersistentDataContainer().set(holoIdKey, PersistentDataType.STRING, holoId);
        idisp.getPersistentDataContainer().set(holoRoleKey, PersistentDataType.STRING, ROLE_ITEM);
    }

    private Component buildBoardComponent(String boardId, LeaderboardDefinition def) {
        if (def == null) {
            return TextFormatter.mini("<red>Unknown board: " + boardId + "</red>");
        }
        List<LeaderboardEntry> entries = databaseService.getLeaderboard(boardId);
        StringBuilder sb = new StringBuilder();
        sb.append(def.title()).append("\n<dark_gray>───────────────</dark_gray>\n");

        int limit = def.limit();
        for (int rank = 1; rank <= limit; rank++) {
            if (rank <= entries.size()) {
                LeaderboardEntry row = entries.get(rank - 1);
                String line = def.entryFormat()
                    .replace("{rank}", String.valueOf(rank))
                    .replace("{name}", escapeMiniMessage(row.name()))
                    .replace("{value}", escapeMiniMessage(row.formattedValue()))
                    .replace("{prefix}", row.prefix());
                sb.append(line);
            } else {
                sb.append(def.emptyFormat().replace("{rank}", String.valueOf(rank)));
            }
            if (rank < limit) {
                sb.append('\n');
            }
        }
        String footer = config.getHoloFooter();
        if (footer != null && !footer.isBlank()) {
            sb.append("\n<dark_gray>───────────────</dark_gray>\n").append(footer);
        }
        return TextFormatter.mini(sb.toString());
    }

    private void despawnEntities(HologramEntry entry) {
        World world = Bukkit.getWorld(entry.getWorldName());
        if (world != null && world.isChunkLoaded(entry.chunkX(), entry.chunkZ())) {
            Chunk chunk = world.getChunkAt(entry.chunkX(), entry.chunkZ());
            for (Entity entity : chunk.getEntities()) {
                String tagged = entity.getPersistentDataContainer().get(holoIdKey, PersistentDataType.STRING);
                if (entry.getId().equals(tagged)) {
                    entity.remove();
                }
            }
        }
        if (entry.getTextEntityUuid() != null) {
            Entity e = Bukkit.getEntity(entry.getTextEntityUuid());
            if (e != null) {
                e.remove();
            }
        }
        if (entry.getItemEntityUuid() != null) {
            Entity e = Bukkit.getEntity(entry.getItemEntityUuid());
            if (e != null) {
                e.remove();
            }
        }
    }

    public Collection<HologramEntry> listHolograms() {
        return Collections.unmodifiableCollection(holograms.values());
    }

    private static UUID parseUuid(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    private static String escapeMiniMessage(String text) {
        if (text == null) {
            return "";
        }
        return text.replace("<", "\\<").replace(">", "\\>");
    }
}
