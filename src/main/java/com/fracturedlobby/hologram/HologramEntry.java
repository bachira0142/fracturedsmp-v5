package com.fracturedlobby.hologram;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;

import java.util.UUID;

/**
 * Persistent leaderboard hologram definition stored in holograms.yml.
 */
public final class HologramEntry {

    private final String id;
    private final String boardId;
    private final String worldName;
    private final double x;
    private final double y;
    private final double z;
    private final float yaw;
    private final float pitch;
    private UUID textEntityUuid;
    private UUID itemEntityUuid;

    public HologramEntry(
        String id,
        String boardId,
        String worldName,
        double x,
        double y,
        double z,
        float yaw,
        float pitch,
        UUID textEntityUuid,
        UUID itemEntityUuid
    ) {
        this.id = id;
        this.boardId = boardId;
        this.worldName = worldName;
        this.x = x;
        this.y = y;
        this.z = z;
        this.yaw = yaw;
        this.pitch = pitch;
        this.textEntityUuid = textEntityUuid;
        this.itemEntityUuid = itemEntityUuid;
    }

    public String getId() { return id; }
    public String getBoardId() { return boardId; }
    public String getWorldName() { return worldName; }
    public double getX() { return x; }
    public double getY() { return y; }
    public double getZ() { return z; }
    public float getYaw() { return yaw; }
    public float getPitch() { return pitch; }
    public UUID getTextEntityUuid() { return textEntityUuid; }
    public void setTextEntityUuid(UUID textEntityUuid) { this.textEntityUuid = textEntityUuid; }
    public UUID getItemEntityUuid() { return itemEntityUuid; }
    public void setItemEntityUuid(UUID itemEntityUuid) { this.itemEntityUuid = itemEntityUuid; }

    public Location toLocation() {
        World world = Bukkit.getWorld(worldName);
        if (world == null) {
            return null;
        }
        return new Location(world, x, y, z, yaw, pitch);
    }

    public int chunkX() {
        return ((int) Math.floor(x)) >> 4;
    }

    public int chunkZ() {
        return ((int) Math.floor(z)) >> 4;
    }
}
