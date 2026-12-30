package com.fracturedbot;

import java.util.UUID;
import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;

public final class Bot {
  private final UUID id;
  private final UUID owner;
  private String name;
  private String skinName;
  private final LivingEntity entity;
  private BotMode mode;
  private boolean glowing;
  private UUID chargeTarget;
  private Location patrolAnchor;
  private double patrolAngle;
  private long lastAttackTick;
  private long lastCombatMillis;

  public Bot(
      UUID id,
      UUID owner,
      String name,
      String skinName,
      LivingEntity entity,
      BotMode mode,
      boolean glowing) {
    this.id = id;
    this.owner = owner;
    this.name = name;
    this.skinName = skinName;
    this.entity = entity;
    this.mode = mode;
    this.glowing = glowing;
    this.patrolAnchor = entity.getLocation().clone();
    this.patrolAngle = 0.0;
    this.lastAttackTick = 0L;
    this.lastCombatMillis = 0L;
  }

  public UUID getId() {
    return id;
  }

  public UUID getOwner() {
    return owner;
  }

  public String getName() {
    return name;
  }

  public void setName(String name) {
    this.name = name;
  }

  public String getSkinName() {
    return skinName;
  }

  public void setSkinName(String skinName) {
    this.skinName = skinName;
  }

  public LivingEntity getEntity() {
    return entity;
  }

  public BotMode getMode() {
    return mode;
  }

  public void setMode(BotMode mode) {
    this.mode = mode;
  }

  public boolean isGlowing() {
    return glowing;
  }

  public void setGlowing(boolean glowing) {
    this.glowing = glowing;
  }

  public UUID getChargeTarget() {
    return chargeTarget;
  }

  public void setChargeTarget(UUID chargeTarget) {
    this.chargeTarget = chargeTarget;
  }

  public Location getPatrolAnchor() {
    return patrolAnchor;
  }

  public void setPatrolAnchor(Location patrolAnchor) {
    this.patrolAnchor = patrolAnchor == null ? null : patrolAnchor.clone();
  }

  public double getPatrolAngle() {
    return patrolAngle;
  }

  public void setPatrolAngle(double patrolAngle) {
    this.patrolAngle = patrolAngle;
  }

  public long getLastAttackTick() {
    return lastAttackTick;
  }

  public void setLastAttackTick(long lastAttackTick) {
    this.lastAttackTick = lastAttackTick;
  }

  public long getLastCombatMillis() {
    return lastCombatMillis;
  }

  public void markCombat() {
    this.lastCombatMillis = System.currentTimeMillis();
  }
}
