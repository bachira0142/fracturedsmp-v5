package com.fracturedsmp.modules.clans;

/** Tracks activation count for one clan leader totem. */
public final class LeaderTotemState {
  private final int maxUses;
  private int uses;

  public LeaderTotemState(int maxUses) {
    this.maxUses = Math.max(1, maxUses);
  }

  public int maxUses() {
    return maxUses;
  }

  public int uses() {
    return uses;
  }

  public int remaining() {
    return Math.max(0, maxUses - uses);
  }

  /** True when the totem still has an activation available. */
  public boolean canActivate() {
    return uses < maxUses;
  }

  /** Records one activation. Returns true when this activation was the last one. */
  public boolean activate() {
    if (!canActivate()) {
      return false;
    }
    uses++;
    return uses >= maxUses;
  }

  /** True after maxUses activations; the leader is then vulnerable to clan military ranks. */
  public boolean exhausted() {
    return uses >= maxUses;
  }
}
