package com.fracturedsmp.modules.clans;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fracturedsmp.modules.clans.ClanModule.ClanRank;
import org.junit.jupiter.api.Test;

class ClanCombatRulesTest {
  @Test
  void globalPvpOffBlocksAllPlayerDamage() {
    ClanCombatRules.Decision decision =
        ClanCombatRules.decide(
            false, true, true, false, ClanRank.COMMANDER, ClanRank.SOLDIER, true, true, false);
    assertFalse(decision.allowed());
  }

  @Test
  void soldierCannotHitCivilian() {
    ClanCombatRules.Decision decision =
        ClanCombatRules.decide(
            true, true, true, true, ClanRank.SOLDIER, ClanRank.CIVILIAN, true, true, false);
    assertFalse(decision.allowed());
  }

  @Test
  void lowerRanksCannotHitLeaderUntilTotemSpent() {
    ClanCombatRules.Decision safe =
        ClanCombatRules.decide(
            true, true, true, true, ClanRank.COMMANDER, ClanRank.LEADER, false, true, false);
    assertFalse(safe.allowed());
    ClanCombatRules.Decision vulnerable =
        ClanCombatRules.decide(
            true, true, true, true, ClanRank.COMMANDER, ClanRank.LEADER, false, true, true);
    assertTrue(vulnerable.allowed());
    ClanCombatRules.Decision civilian =
        ClanCombatRules.decide(
            true, true, true, true, ClanRank.CIVILIAN, ClanRank.LEADER, false, true, true);
    assertFalse(civilian.allowed());
  }

  @Test
  void militaryRanksOfDifferentClansNeedWarWhenConfigured() {
    assertFalse(
        ClanCombatRules.decide(
                true, true, true, false, ClanRank.SOLDIER, ClanRank.SOLDIER, false, true, false)
            .allowed());
    assertTrue(
        ClanCombatRules.decide(
                true, true, true, false, ClanRank.SOLDIER, ClanRank.SOLDIER, true, true, false)
            .allowed());
    assertTrue(
        ClanCombatRules.decide(
                true, true, true, false, ClanRank.SOLDIER, ClanRank.SOLDIER, false, false, false)
            .allowed());
  }

  @Test
  void sameClanMilitaryCanFightWhenGlobalPvpOn() {
    assertTrue(
        ClanCombatRules.decide(
                true, true, true, true, ClanRank.SOLDIER, ClanRank.COMMANDER, false, true, false)
            .allowed());
  }

  @Test
  void nonClanPlayersFollowGlobalPvpToggle() {
    assertTrue(
        ClanCombatRules.decide(true, false, false, false, null, null, false, true, false)
            .allowed());
    assertFalse(
        ClanCombatRules.decide(false, false, false, false, null, null, false, true, false)
            .allowed());
  }
}
