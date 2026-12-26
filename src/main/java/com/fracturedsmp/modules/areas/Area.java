package com.fracturedsmp.modules.areas;

import org.bukkit.Location;

import java.util.Locale;
import java.util.Optional;

/** A named cuboid area of type LOBBY or WORLD. Bounds are inclusive block coordinates. */
public record Area(
        String name,
        Type type,
        String world,
        int minX,
        int minY,
        int minZ,
        int maxX,
        int maxY,
        int maxZ,
        long createdAt) {

    public enum Type {
        LOBBY,
        WORLD;

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        public static Optional<Type> fromString(String raw) {
            if (raw == null) return Optional.empty();
            return switch (raw.trim().toLowerCase(Locale.ROOT)) {
                case "lobby" -> Optional.of(LOBBY);
                case "world" -> Optional.of(WORLD);
                default -> Optional.empty();
            };
        }
    }

    public boolean contains(Location location) {
        if (location == null || location.getWorld() == null) return false;
        return contains(location.getWorld().getName(), location.getBlockX(), location.getBlockY(), location.getBlockZ());
    }

    public boolean contains(String worldName, int x, int y, int z) {
        if (worldName == null || !worldName.equalsIgnoreCase(world)) return false;
        return x >= minX && x <= maxX && y >= minY && y <= maxY && z >= minZ && z <= maxZ;
    }

    public int sizeX() { return maxX - minX + 1; }
    public int sizeY() { return maxY - minY + 1; }
    public int sizeZ() { return maxZ - minZ + 1; }
}
