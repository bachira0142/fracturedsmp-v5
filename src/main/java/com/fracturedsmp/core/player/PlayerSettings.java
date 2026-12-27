package com.fracturedsmp.core.player;

public record PlayerSettings(
    boolean scoreboard,
    boolean sounds,
    boolean privateMessages,
    boolean teleportRequests,
    boolean auctionNotifications,
    boolean showOtherChat) {

  public enum Toggle {
    SCOREBOARD,
    SOUNDS,
    PRIVATE_MESSAGES,
    TELEPORT_REQUESTS,
    AUCTION_NOTIFICATIONS,
    SHOW_OTHER_CHAT
  }

  public static PlayerSettings defaults() {
    return new PlayerSettings(true, true, true, true, true, true);
  }

  public boolean get(Toggle toggle) {
    return switch (toggle) {
      case SCOREBOARD -> scoreboard;
      case SOUNDS -> sounds;
      case PRIVATE_MESSAGES -> privateMessages;
      case TELEPORT_REQUESTS -> teleportRequests;
      case AUCTION_NOTIFICATIONS -> auctionNotifications;
      case SHOW_OTHER_CHAT -> showOtherChat;
    };
  }

  public PlayerSettings with(Toggle toggle, boolean value) {
    return switch (toggle) {
      case SCOREBOARD ->
          new PlayerSettings(
              value,
              sounds,
              privateMessages,
              teleportRequests,
              auctionNotifications,
              showOtherChat);
      case SOUNDS ->
          new PlayerSettings(
              scoreboard,
              value,
              privateMessages,
              teleportRequests,
              auctionNotifications,
              showOtherChat);
      case PRIVATE_MESSAGES ->
          new PlayerSettings(
              scoreboard, sounds, value, teleportRequests, auctionNotifications, showOtherChat);
      case TELEPORT_REQUESTS ->
          new PlayerSettings(
              scoreboard, sounds, privateMessages, value, auctionNotifications, showOtherChat);
      case AUCTION_NOTIFICATIONS ->
          new PlayerSettings(
              scoreboard, sounds, privateMessages, teleportRequests, value, showOtherChat);
      case SHOW_OTHER_CHAT ->
          new PlayerSettings(
              scoreboard, sounds, privateMessages, teleportRequests, auctionNotifications, value);
    };
  }
}
