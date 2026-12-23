package com.fracturedsmp.core.config;

import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;

public final class SoundProfile {
    public enum Cue { CLICK, PAGE, OPEN, SUCCESS, ERROR, PURCHASE, TELEPORT, BROADCAST, MAJOR_EVENT }
    private record Entry(Sound sound, float volume, float pitch) {}

    private final Plugin plugin;
    private final Map<Cue, Entry> map = new EnumMap<>(Cue.class);
    private Predicate<Player> soundsEnabledPredicate = p -> true;

    public SoundProfile(Plugin plugin) {
        this.plugin = plugin;
    }

    public void setSoundsEnabledPredicate(Predicate<Player> predicate) {
        this.soundsEnabledPredicate = predicate;
    }

    public void reload() {
        map.clear();
        File f = new File(plugin.getDataFolder(), "sounds.yml");
        if (!f.exists()) plugin.saveResource("sounds.yml", false);
        YamlConfiguration yml = YamlConfiguration.loadConfiguration(f);
        ConfigurationSection root = yml.getConfigurationSection("sounds");

        putDefault(Cue.CLICK, Sound.UI_BUTTON_CLICK, 0.55f, 1.2f);
        putDefault(Cue.PAGE, Sound.ITEM_BOOK_PAGE_TURN, 0.7f, 1.0f);
        putDefault(Cue.OPEN, Sound.BLOCK_CHEST_OPEN, 0.5f, 1.15f);
        putDefault(Cue.SUCCESS, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.75f, 1.25f);
        putDefault(Cue.ERROR, Sound.BLOCK_NOTE_BLOCK_BASS, 0.8f, 0.65f);
        putDefault(Cue.PURCHASE, Sound.ENTITY_PLAYER_LEVELUP, 0.55f, 1.45f);
        putDefault(Cue.TELEPORT, Sound.ENTITY_ENDERMAN_TELEPORT, 0.65f, 1.2f);
        putDefault(Cue.BROADCAST, Sound.BLOCK_BELL_USE, 0.7f, 1.05f);
        putDefault(Cue.MAJOR_EVENT, Sound.BLOCK_END_PORTAL_SPAWN, 0.75f, 1.0f);

        if (root == null) return;
        var registry = RegistryAccess.registryAccess().getRegistry(RegistryKey.SOUND_EVENT);

        for (Cue cue : Cue.values()) {
            ConfigurationSection s = root.getConfigurationSection(cue.name().toLowerCase(Locale.ROOT));
            if (s == null) continue;
            String rawKey = s.getString("sound", "");
            if (rawKey.isBlank()) continue;
            String normalized = rawKey.trim().toLowerCase(Locale.ROOT).replace('_', '.');
            NamespacedKey key = NamespacedKey.fromString(normalized);
            if (key == null) continue;
            Sound snd = registry.get(key);
            if (snd == null) continue;
            float vol = (float) Math.clamp(s.getDouble("volume", 0.6), 0.0, 2.0);
            float pitch = (float) Math.clamp(s.getDouble("pitch", 1.0), 0.1, 2.0);
            map.put(cue, new Entry(snd, vol, pitch));
        }
    }

    private void putDefault(Cue cue, Sound sound, float vol, float pitch) {
        map.put(cue, new Entry(sound, vol, pitch));
    }

    public void play(Player player, Cue cue) {
        if (player == null || !soundsEnabledPredicate.test(player)) return;
        Entry e = map.get(cue);
        if (e != null) {
            player.playSound(player.getLocation(), e.sound(), e.volume(), e.pitch());
        }
    }
}
