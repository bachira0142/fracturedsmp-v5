package com.fracturedsmp.core.role;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * Server roles ordered by default priority. Legacy ids (owner, coowner, mod, creator, yt) are
 * accepted so older configs and databases keep working.
 */
public enum Role {
  LEADER("leader", "Leader", 100, true),
  CO_OWNER("co_owner", "Co-Owner", 90, true),
  ADMIN("admin", "Admin", 80, true),
  MODERATOR("moderator", "Moderator", 70, true),
  CLAN_LEADER("clan_leader", "Clan Leader", 60, false),
  HELPER("helper", "Helper", 50, true),
  MEDIA("media", "Media", 40, false),
  MEMBER("member", "Member", 20, false);

  private final String id;
  private final String defaultDisplay;
  private final int defaultPriority;
  private final boolean staff;

  Role(String id, String defaultDisplay, int defaultPriority, boolean staff) {
    this.id = id;
    this.defaultDisplay = defaultDisplay;
    this.defaultPriority = defaultPriority;
    this.staff = staff;
  }

  public String id() {
    return id;
  }

  public String defaultDisplay() {
    return defaultDisplay;
  }

  public int defaultPriority() {
    return defaultPriority;
  }

  public boolean isStaff() {
    return staff;
  }

  public static Optional<Role> fromId(String id) {
    if (id == null) {
      return Optional.empty();
    }
    String normalized = id.trim().toLowerCase(Locale.ROOT);
    switch (normalized) {
      case "owner" -> {
        return Optional.of(LEADER);
      }
      case "coowner", "co-owner", "co_owner" -> {
        return Optional.of(CO_OWNER);
      }
      case "mod", "moderator" -> {
        return Optional.of(MODERATOR);
      }
      case "helper" -> {
        return Optional.of(HELPER);
      }
      case "media", "creator", "yt", "youtube" -> {
        return Optional.of(MEDIA);
      }
      case "member", "default" -> {
        return Optional.of(MEMBER);
      }
      default -> {
        return Arrays.stream(values()).filter(role -> role.id.equals(normalized)).findFirst();
      }
    }
  }

  /** Returns the highest role in a set, or MEMBER when the set is empty. */
  public static Role highest(Set<Role> roles) {
    Role best = MEMBER;
    if (roles == null) {
      return best;
    }
    for (Role role : roles) {
      if (role.defaultPriority > best.defaultPriority) {
        best = role;
      }
    }
    return best;
  }
}
