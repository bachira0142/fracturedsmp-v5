package com.fracturedsmp.modules.clans;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ClanLimitTest {
  @Test
  void fourthClanIsBlockedWithDefaultCap() {
    assertTrue(ClanModule.canCreateClan(0, 3));
    assertTrue(ClanModule.canCreateClan(1, 3));
    assertTrue(ClanModule.canCreateClan(2, 3));
    assertFalse(ClanModule.canCreateClan(3, 3));
    assertFalse(ClanModule.canCreateClan(4, 3));
  }

  @Test
  void capNeverGoesAboveThree() {
    assertEquals(3, ClanModule.normalisedMaxClans(3));
    assertEquals(3, ClanModule.normalisedMaxClans(10));
    assertFalse(ClanModule.canCreateClan(3, 10));
    assertTrue(ClanModule.canCreateClan(2, 10));
  }

  @Test
  void capNeverGoesBelowOne() {
    assertEquals(1, ClanModule.normalisedMaxClans(0));
    assertEquals(1, ClanModule.normalisedMaxClans(-5));
    assertTrue(ClanModule.canCreateClan(0, 0));
    assertFalse(ClanModule.canCreateClan(1, 0));
  }
}
