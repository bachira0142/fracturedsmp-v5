package com.fracturedsmp.modules.homes;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class HomeLimitsTest {
  @Test
  void fallbackAppliesWithoutPermissions() {
    assertEquals(1, HomeLimits.resolve(false, false, false, 1));
    assertEquals(2, HomeLimits.resolve(false, false, false, 2));
  }

  @Test
  void highestGrantedTierWins() {
    assertEquals(3, HomeLimits.resolve(true, false, false, 1));
    assertEquals(5, HomeLimits.resolve(true, true, false, 1));
    assertEquals(10, HomeLimits.resolve(true, true, true, 1));
  }

  @Test
  void lowerTierNeverReducesLimit() {
    assertEquals(10, HomeLimits.resolve(false, false, true, 1));
    assertEquals(10, HomeLimits.resolve(true, false, true, 1));
  }

  @Test
  void fallbackIsAtLeastOne() {
    assertEquals(1, HomeLimits.resolve(false, false, false, 0));
    assertEquals(1, HomeLimits.resolve(false, false, false, -5));
  }

  @Test
  void tierOrderIsAscending() {
    assertEquals(3, HomeLimits.TIERS[0]);
    assertEquals(5, HomeLimits.TIERS[1]);
    assertEquals(10, HomeLimits.TIERS[2]);
  }
}
