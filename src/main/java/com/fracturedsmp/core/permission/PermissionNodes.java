package com.fracturedsmp.core.permission;

import java.util.List;
import java.util.Set;

/** All permission nodes used by the plugin, in one audit-friendly place. */
public final class PermissionNodes {
  public static final String STAFF = "fractured.staff";
  public static final String STAFF_ALERT = "fractured.staff.alert";
  public static final String ADMIN = "fractured.admin";
  public static final String CORE_RELOAD = "fractured.core.reload";
  public static final String ROLE_MANAGE = "fractured.role.manage";
  public static final String ROLE_LIST = "fractured.role.list";
  public static final String AUDIT_VIEW = "fractured.audit.view";

  public static final String ECONOMY_BALANCE = "fractured.economy.balance";
  public static final String ECONOMY_BALANCE_OTHERS = "fractured.economy.balance.others";
  public static final String ECONOMY_PAY = "fractured.economy.pay";
  public static final String ECONOMY_BALTOP = "fractured.economy.baltop";
  public static final String ECONOMY_ADMIN = "fractured.economy.admin";

  public static final String AUCTION_USE = "fractured.auction.use";
  public static final String ORDERS_USE = "fractured.orders.use";
  public static final String SELL_USE = "fractured.sell.use";
  public static final String WARPS_USE = "fractured.warps.use";
  public static final String WARPS_CREATE = "fractured.warps.create";
  public static final String WARPS_DELETE = "fractured.warps.delete";
  public static final String HOMES_USE = "fractured.homes.use";
  public static final String HOMES_SET = "fractured.homes.set";
  public static final String KITS_USE = "fractured.kits.use";
  public static final String KITS_CO_OWNER = "fractured.kits.co_owner";
  public static final String KITS_ADMIN = "fractured.kits.admin";
  public static final String KITS_MODERATOR = "fractured.kits.moderator";
  public static final String KITS_HELPER = "fractured.kits.helper";
  public static final String KITS_MEDIA = "fractured.kits.media";
  public static final String SHARDS_USE = "fractured.shards.use";
  public static final String SHARDS_ADMIN = "fractured.shards.admin";
  public static final String SETTINGS_USE = "fractured.settings.use";
  public static final String SETTINGS_MSG = "fractured.settings.msg";
  public static final String TELEPORT_REQUEST = "fractured.teleport.request";
  public static final String MAILBOX_USE = "fractured.mailbox.use";

  public static final String AUTH_LOGIN = "fractured.auth.login";
  public static final String AUTH_REGISTER = "fractured.auth.register";

  public static final String STAFF_MENU = "fractured.staff.menu";
  public static final String CLAN_USE = "fractured.clan.use";
  public static final String CLAN_CREATE = "fractured.clan.create";
  public static final String CLAN_DELETE = "fractured.clan.delete";
  public static final String CLAN_TRANSFER = "fractured.clan.transfer";
  public static final String CLAN_JOIN = "fractured.clan.join";
  public static final String CLAN_LEAVE = "fractured.clan.leave";
  public static final String CLAN_STATS = "fractured.clan.stats";
  public static final String CLAN_SIZE = "fractured.clan.size";
  public static final String CLAN_HOME = "fractured.clan.home";
  public static final String CLAN_SETHOME = "fractured.clan.sethome";
  public static final String CLAN_DELHOME = "fractured.clan.delhome";
  public static final String CLAN_ANNOUNCE = "fractured.clan.announce";
  public static final String CLAN_RECRUIT = "fractured.clan.recruit";
  public static final String CLAN_RANK = "fractured.clan.rank";
  public static final String CLAN_COLOUR = "fractured.clan.colour";
  public static final String CLAN_SETCAPITAL = "fractured.clan.setcapital";
  public static final String CLAN_CHAT = "fractured.clan.chat";
  public static final String CLAN_RTP = "fractured.clan.rtp";
  public static final String CLAN_WAR_ADMIN = "fractured.clan.war.admin";
  public static final String CLAN_GLOBAL = "fractured.clanglobal";
  public static final String LEADER_TOTEM = "fractured.leader.totem";
  public static final String LEADER_DIMENSION_TELEPORT = "fractured.leader.dimension-teleport";
  public static final String LOBBY_USE = "fractured.lobby.use";
  public static final String LOBBY_ADMIN = "fractured.lobby.admin";
  public static final String LOBBY_BYPASS = "fractured.lobby.bypass";
  public static final String BORDER_ADMIN = "fractured.border.admin";
  public static final String PVP_ADMIN = "fractured.pvp.admin";
  public static final String CHAT_MUTE = "fractured.chat.mute";
  public static final String CHAT_MUTE_EXEMPT = "fractured.chat.mute.exempt";
  public static final String PERFORMANCE_BYPASS = "fractured.performance.bypass";
  public static final String STAFF_FREEZE = "fractured.staff.freeze";
  public static final String STAFF_VANISH = "fractured.staff.vanish";
  public static final String STAFF_VANISH_SEE = "fractured.staff.vanish.see";
  public static final String STAFF_GAMEMODE = "fractured.staff.gamemode";
  public static final String STAFF_GAMEMODE_OTHERS = "fractured.staff.gamemode.others";
  public static final String STAFF_BROADCAST = "fractured.staff.broadcast";
  public static final String STAFF_TELEPORT = "fractured.staff.teleport";
  public static final String STAFF_FLY = "fractured.staff.fly";
  public static final String STAFF_HEAL = "fractured.staff.heal";
  public static final String STAFF_FEED = "fractured.staff.feed";
  public static final String STAFF_INVSEE = "fractured.staff.invsee";
  public static final String STAFF_ENDERSEE = "fractured.staff.endersee";
  public static final String STAFF_CHAT = "fractured.staff.chat";
  public static final String STAFF_CLEARCHAT = "fractured.staff.clearchat";
  public static final String STAFF_GOD = "fractured.staff.god";
  public static final String STAFF_KICK = "fractured.staff.kick";
  public static final String STAFF_TPS = "fractured.staff.tps";
  public static final String STAFF_MSPT = "fractured.staff.mspt";
  public static final String STAFF_LAGREPORT = "fractured.staff.lagreport";
  public static final String STAFF_STATUS = "fractured.staff.status";
  public static final String STAFF_MAINTENANCE = "fractured.staff.maintenance";
  public static final String STAFF_MAINTENANCE_BYPASS = "fractured.staff.maintenance.bypass";

  public static final String HOMES_LIMIT_3 = "homes.limit.3";
  public static final String HOMES_LIMIT_5 = "homes.limit.5";
  public static final String HOMES_LIMIT_10 = "homes.limit.10";

  public static final Set<String> PUBLIC =
      Set.of(
          ECONOMY_BALANCE,
          ECONOMY_BALANCE_OTHERS,
          ECONOMY_PAY,
          ECONOMY_BALTOP,
          AUCTION_USE,
          ORDERS_USE,
          SELL_USE,
          WARPS_USE,
          HOMES_USE,
          HOMES_SET,
          KITS_USE,
          SHARDS_USE,
          SETTINGS_USE,
          SETTINGS_MSG,
          TELEPORT_REQUEST,
          MAILBOX_USE,
          AUTH_LOGIN,
          AUTH_REGISTER,
          ROLE_LIST,
          CLAN_USE,
          CLAN_CHAT,
          CLAN_RTP,
          LOBBY_USE);

  public static final List<String> ALL =
      List.of(
          STAFF,
          STAFF_ALERT,
          ADMIN,
          CORE_RELOAD,
          ROLE_MANAGE,
          ROLE_LIST,
          AUDIT_VIEW,
          ECONOMY_BALANCE,
          ECONOMY_BALANCE_OTHERS,
          ECONOMY_PAY,
          ECONOMY_BALTOP,
          ECONOMY_ADMIN,
          AUCTION_USE,
          ORDERS_USE,
          SELL_USE,
          WARPS_USE,
          WARPS_CREATE,
          WARPS_DELETE,
          HOMES_USE,
          HOMES_SET,
          KITS_USE,
          KITS_CO_OWNER,
          KITS_ADMIN,
          KITS_MODERATOR,
          KITS_HELPER,
          KITS_MEDIA,
          SHARDS_USE,
          SHARDS_ADMIN,
          SETTINGS_USE,
          SETTINGS_MSG,
          TELEPORT_REQUEST,
          MAILBOX_USE,
          AUTH_LOGIN,
          AUTH_REGISTER,
          STAFF_MENU,
          STAFF_FREEZE,
          STAFF_VANISH,
          STAFF_VANISH_SEE,
          STAFF_GAMEMODE,
          STAFF_GAMEMODE_OTHERS,
          STAFF_BROADCAST,
          STAFF_TELEPORT,
          STAFF_FLY,
          STAFF_HEAL,
          STAFF_FEED,
          STAFF_INVSEE,
          STAFF_ENDERSEE,
          STAFF_CHAT,
          STAFF_CLEARCHAT,
          STAFF_GOD,
          STAFF_KICK,
          STAFF_TPS,
          STAFF_MSPT,
          STAFF_LAGREPORT,
          STAFF_STATUS,
          STAFF_MAINTENANCE,
          STAFF_MAINTENANCE_BYPASS,
          HOMES_LIMIT_3,
          HOMES_LIMIT_5,
          HOMES_LIMIT_10,
          CLAN_USE,
          CLAN_CREATE,
          CLAN_DELETE,
          CLAN_TRANSFER,
          CLAN_JOIN,
          CLAN_LEAVE,
          CLAN_STATS,
          CLAN_SIZE,
          CLAN_HOME,
          CLAN_SETHOME,
          CLAN_DELHOME,
          CLAN_ANNOUNCE,
          CLAN_RECRUIT,
          CLAN_RANK,
          CLAN_COLOUR,
          CLAN_SETCAPITAL,
          CLAN_CHAT,
          CLAN_RTP,
          CLAN_WAR_ADMIN,
          CLAN_GLOBAL,
          LEADER_TOTEM,
          LEADER_DIMENSION_TELEPORT,
          LOBBY_USE,
          LOBBY_ADMIN,
          LOBBY_BYPASS,
          BORDER_ADMIN,
          PVP_ADMIN,
          CHAT_MUTE,
          CHAT_MUTE_EXEMPT,
          PERFORMANCE_BYPASS);

  private PermissionNodes() {}
}
