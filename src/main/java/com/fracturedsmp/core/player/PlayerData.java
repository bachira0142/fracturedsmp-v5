package com.fracturedsmp.core.player;

import java.util.UUID;

/** Cached account and preference state. Source of truth remains the database. */
public final class PlayerData {
  private final UUID uuid;
  private volatile String name;
  private volatile long balanceCents;
  private volatile long shards;
  private volatile int kills;
  private volatile int deaths;
  private volatile boolean frozen;
  private volatile boolean vanished;
  private volatile PlayerSettings settings;
  private volatile long playtimeSeconds;
  private volatile long playtimeSyncedAt;

  public PlayerData(
      UUID uuid,
      String name,
      long balanceCents,
      long shards,
      int kills,
      int deaths,
      boolean frozen,
      boolean vanished,
      PlayerSettings settings) {
    this(uuid, name, balanceCents, shards, kills, deaths, frozen, vanished, settings, 0L);
  }

  public PlayerData(
      UUID uuid,
      String name,
      long balanceCents,
      long shards,
      int kills,
      int deaths,
      boolean frozen,
      boolean vanished,
      PlayerSettings settings,
      long playtimeSeconds) {
    this.uuid = uuid;
    this.name = name;
    this.balanceCents = balanceCents;
    this.shards = shards;
    this.kills = kills;
    this.deaths = deaths;
    this.frozen = frozen;
    this.vanished = vanished;
    this.settings = settings;
    this.playtimeSeconds = Math.max(0L, playtimeSeconds);
    this.playtimeSyncedAt = System.currentTimeMillis();
  }

  public UUID uuid() {
    return uuid;
  }

  public String name() {
    return name;
  }

  public void name(String name) {
    this.name = name;
  }

  public long balanceCents() {
    return balanceCents;
  }

  public void balanceCents(long balanceCents) {
    this.balanceCents = balanceCents;
  }

  public long shards() {
    return shards;
  }

  public void shards(long shards) {
    this.shards = shards;
  }

  public int kills() {
    return kills;
  }

  public void kills(int kills) {
    this.kills = kills;
  }

  public void incrementKills() {
    this.kills++;
  }

  public int deaths() {
    return deaths;
  }

  public void deaths(int deaths) {
    this.deaths = deaths;
  }

  public void incrementDeaths() {
    this.deaths++;
  }

  public boolean frozen() {
    return frozen;
  }

  public void frozen(boolean frozen) {
    this.frozen = frozen;
  }

  public boolean vanished() {
    return vanished;
  }

  public void vanished(boolean vanished) {
    this.vanished = vanished;
  }

  public PlayerSettings settings() {
    return settings;
  }

  public void settings(PlayerSettings settings) {
    this.settings = settings;
  }

  /** Total playtime including the current online session. */
  public long playtimeSeconds() {
    long elapsed = Math.max(0L, System.currentTimeMillis() - playtimeSyncedAt) / 1000L;
    return playtimeSeconds + elapsed;
  }

  /** Drains whole seconds since the last persistent sync so they can be added to the database. */
  public synchronized long drainPendingPlaytime() {
    long now = System.currentTimeMillis();
    long delta = Math.max(0L, now - playtimeSyncedAt) / 1000L;
    if (delta <= 0L) {
      return 0L;
    }
    playtimeSeconds += delta;
    playtimeSyncedAt += delta * 1000L;
    return delta;
  }

  /** Restores drained seconds when the database write failed. */
  public synchronized void rollbackPlaytime(long delta) {
    if (delta <= 0L) {
      return;
    }
    playtimeSeconds = Math.max(0L, playtimeSeconds - delta);
    playtimeSyncedAt += delta * 1000L;
  }
}
