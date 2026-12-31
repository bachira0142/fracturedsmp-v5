package com.fracturedsmp.modules.clans;

import com.fracturedsmp.util.Text;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Location;

public final class Clan {
  public final String name;
  public String displayName;
  public ClanColor color;
  public final List<UUID> members;
  public final Map<UUID, ClanRank> ranks;
  public final Map<String, Location> homes;
  public UUID createdBy;
  public final long createdAt;

  Clan(String name, String displayName, ClanColor color, UUID createdBy, long createdAt) {
    this.name = name;
    this.displayName = displayName;
    this.color = color;
    this.createdBy = createdBy;
    this.createdAt = createdAt;
    this.members = new ArrayList<>();
    this.ranks = new HashMap<>();
    this.homes = new HashMap<>();
  }

  public boolean hasMember(UUID uuid) {
    return members.contains(uuid);
  }

  public int memberCount() {
    return members.size();
  }

  public boolean isLeader(UUID uuid) {
    return createdBy.equals(uuid);
  }

  public ClanRank rankOf(UUID uuid) {
    if (isLeader(uuid)) {
      return ClanRank.LEADER;
    }
    return ranks.getOrDefault(uuid, ClanRank.CIVILIAN);
  }

  /** Chat tag in the clan's colour, e.g. {@code <color:gold>[Knights]</color>}. */
  public String colouredTag() {
    return color.openTag() + "[" + Text.escape(displayName) + "]" + color.closeTag();
  }

  public String prefix() {
    return "[" + displayName + "]";
  }
}
