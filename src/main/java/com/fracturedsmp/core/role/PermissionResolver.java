package com.fracturedsmp.core.role;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Pure role/interface resolution helpers, kept Bukkit-free for unit testing. */
public final class PermissionResolver {
  private PermissionResolver() {}

  public static boolean matches(Set<String> granted, String node) {
    if (granted == null || node == null) {
      return false;
    }
    for (String permission : granted) {
      if (permission.equals("*") || permission.equals(node)) {
        return true;
      }
      if (permission.endsWith("*")) {
        String prefix = permission.substring(0, permission.length() - 1);
        if (node.startsWith(prefix)) {
          return true;
        }
      }
    }
    return false;
  }

  public static Set<String> union(Set<Role> roles, Map<Role, RoleDefinition> definitions) {
    Set<String> result = new HashSet<>();
    if (roles == null) {
      return result;
    }
    for (Role role : roles) {
      RoleDefinition definition = definitions.get(role);
      if (definition != null) {
        result.addAll(definition.permissions());
      }
    }
    return result;
  }

  public static Map<Role, RoleDefinition> defaults() {
    Map<Role, RoleDefinition> definitions = new EnumMap<>(Role.class);
    for (Role role : Role.values()) {
      definitions.put(
          role,
          new RoleDefinition(
              role,
              role.defaultDisplay(),
              role.defaultPriority(),
              defaultPermissions(role),
              defaultPrefix(role),
              "",
              defaultColor(role)));
    }
    return definitions;
  }

  private static Set<String> defaultPermissions(Role role) {
    return switch (role) {
      case LEADER -> Set.of("*");
      case CO_OWNER ->
          Set.of(
              "fractured.admin",
              "fractured.core.reload",
              "fractured.role.manage",
              "fractured.staff",
              "fractured.staff.alert",
              "fractured.staff.*",
              "fractured.audit.view",
              "fractured.economy.admin",
              "fractured.economy.balance.others",
              "fractured.warps.create",
              "fractured.warps.delete",
              "fractured.shards.admin",
              "fractured.teleport.request",
              "fractured.clan.use",
              "fractured.clan.create",
              "fractured.clan.delete",
              "fractured.clan.setcapital",
              "fractured.clan.chat",
              "fractured.clan.rtp",
              "fractured.clan.war.admin",
              "fractured.clanglobal",
              "fractured.leader.totem",
              "fractured.lobby.admin",
              "fractured.lobby.bypass",
              "fractured.border.admin",
              "fractured.pvp.admin",
              "fractured.chat.mute",
              "fractured.chat.mute.exempt",
              "fractured.performance.bypass",
              "fractured.kits.co_owner",
              "fractured.kits.admin",
              "fractured.kits.moderator",
              "fractured.kits.helper",
              "fractured.kits.media",
              "homes.limit.10");
      case ADMIN ->
          Set.of(
              "fractured.admin",
              "fractured.core.reload",
              "fractured.staff",
              "fractured.staff.alert",
              "fractured.staff.*",
              "fractured.audit.view",
              "fractured.economy.admin",
              "fractured.economy.balance.others",
              "fractured.warps.create",
              "fractured.warps.delete",
              "fractured.shards.admin",
              "fractured.teleport.request",
              "fractured.clan.use",
              "fractured.clan.create",
              "fractured.clan.delete",
              "fractured.clan.setcapital",
              "fractured.clan.chat",
              "fractured.clan.rtp",
              "fractured.clan.war.admin",
              "fractured.clanglobal",
              "fractured.leader.totem",
              "fractured.lobby.admin",
              "fractured.lobby.bypass",
              "fractured.border.admin",
              "fractured.pvp.admin",
              "fractured.chat.mute",
              "fractured.chat.mute.exempt",
              "fractured.performance.bypass",
              "fractured.kits.admin",
              "homes.limit.10");
      case MODERATOR ->
          Set.of(
              "fractured.staff",
              "fractured.staff.alert",
              "fractured.staff.menu",
              "fractured.staff.freeze",
              "fractured.staff.vanish",
              "fractured.staff.teleport",
              "fractured.staff.fly",
              "fractured.staff.tps",
              "fractured.staff.mspt",
              "fractured.staff.status",
              "fractured.staff.maintenance.bypass",
              "fractured.audit.view",
              "fractured.chat.mute",
              "fractured.chat.mute.exempt",
              "fractured.lobby.bypass",
              "fractured.kits.moderator",
              "homes.limit.5");
      case CLAN_LEADER ->
          Set.of(
              "fractured.clan.use",
              "fractured.clan.create",
              "fractured.clan.delete",
              "fractured.clan.join",
              "fractured.clan.stats",
              "fractured.clan.size",
              "fractured.clan.home",
              "fractured.clan.sethome",
              "fractured.clan.delhome",
              "fractured.clan.announce",
              "fractured.clan.recruit",
              "fractured.clan.rank",
              "fractured.clan.colour",
              "fractured.clan.setcapital",
              "fractured.clan.chat",
              "fractured.clan.rtp",
              "homes.limit.5");
      case HELPER ->
          Set.of(
              "fractured.staff",
              "fractured.staff.alert",
              "fractured.staff.freeze",
              "fractured.staff.status",
              "fractured.staff.maintenance.bypass",
              "fractured.chat.mute",
              "fractured.chat.mute.exempt",
              "fractured.kits.helper",
              "homes.limit.5");
      case MEDIA -> Set.of("fractured.kits.media", "homes.limit.5");
      case MEMBER ->
          Set.of(
              "fractured.economy.balance",
              "fractured.economy.pay",
              "fractured.economy.baltop",
              "fractured.economy.balance.others",
              "fractured.auction.use",
              "fractured.orders.use",
              "fractured.sell.use",
              "fractured.warps.use",
              "fractured.homes.use",
              "fractured.homes.set",
              "fractured.kits.use",
              "fractured.shards.use",
              "fractured.settings.use",
              "fractured.settings.msg",
              "fractured.teleport.request",
              "fractured.mailbox.use",
              "fractured.role.list",
              "fractured.clan.use",
              "fractured.clan.join",
              "fractured.clan.leave",
              "fractured.clan.stats",
              "fractured.clan.size",
              "fractured.clan.home",
              "fractured.lobby.use",
              "homes.limit.3");
    };
  }

  private static String defaultPrefix(Role role) {
    return switch (role) {
      case LEADER -> "<gradient:#ffd700:#ff8c00>★ Leader</gradient>";
      case CO_OWNER -> "<gradient:#ff4d4d:#ffd700>★ Co-Owner</gradient>";
      case ADMIN -> "<red>✦ Admin</red>";
      case MODERATOR -> "<blue>🛡 Mod</blue>";
      case CLAN_LEADER -> "<aqua>⚔ Clan Leader</aqua>";
      case HELPER -> "<green>✦ Helper</green>";
      case MEDIA -> "<light_purple>▶ Media</light_purple>";
      case MEMBER -> "<gray>• Member</gray>";
    };
  }

  private static String defaultColor(Role role) {
    return switch (role) {
      case LEADER -> "gold";
      case CO_OWNER -> "light_purple";
      case ADMIN -> "red";
      case MODERATOR -> "blue";
      case CLAN_LEADER -> "aqua";
      case HELPER -> "green";
      case MEDIA -> "light_purple";
      case MEMBER -> "white";
    };
  }

  public static Map<String, Boolean> attachmentMap(Set<String> permissions) {
    Map<String, Boolean> result = new HashMap<>();
    for (String permission : permissions) {
      result.put(permission, true);
    }
    return result;
  }
}
