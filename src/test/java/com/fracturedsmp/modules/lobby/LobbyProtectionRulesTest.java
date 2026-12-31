package com.fracturedsmp.modules.lobby;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class LobbyProtectionRulesTest {
  @Test
  void doorsTrapdoorsGatesButtonsAndLeversAreProtected() {
    assertTrue(LobbyProtectionRules.isProtectedInteractionBlock("OAK_DOOR"));
    assertTrue(LobbyProtectionRules.isProtectedInteractionBlock("IRON_DOOR"));
    assertTrue(LobbyProtectionRules.isProtectedInteractionBlock("OAK_TRAPDOOR"));
    assertTrue(LobbyProtectionRules.isProtectedInteractionBlock("IRON_TRAPDOOR"));
    assertTrue(LobbyProtectionRules.isProtectedInteractionBlock("OAK_FENCE_GATE"));
    assertTrue(LobbyProtectionRules.isProtectedInteractionBlock("oak_button"));
    assertTrue(LobbyProtectionRules.isProtectedInteractionBlock(" STONE_BUTTON "));
    assertTrue(LobbyProtectionRules.isProtectedInteractionBlock("LEVER"));
  }

  @Test
  void pvpFollowsOnlyNoPvpAndOtherDamageFollowsOnlyNoDamage() {
    assertTrue(LobbyProtectionRules.shouldBlockDamage(true, true, true, false));
    assertTrue(LobbyProtectionRules.shouldBlockDamage(true, false, true, false));
    assertFalse(LobbyProtectionRules.shouldBlockDamage(false, true, true, false));
    assertFalse(LobbyProtectionRules.shouldBlockDamage(false, false, true, false));

    assertTrue(LobbyProtectionRules.shouldBlockDamage(true, true, false, false));
    assertTrue(LobbyProtectionRules.shouldBlockDamage(false, true, false, false));
    assertFalse(LobbyProtectionRules.shouldBlockDamage(true, false, false, false));
    assertFalse(LobbyProtectionRules.shouldBlockDamage(true, true, true, true));
    assertFalse(LobbyProtectionRules.shouldBlockDamage(true, true, false, true));
  }

  @Test
  void pressurePlatesAndDecorativeBlocksStayUsable() {
    assertFalse(LobbyProtectionRules.isProtectedInteractionBlock("STONE_PRESSURE_PLATE"));
    assertFalse(LobbyProtectionRules.isProtectedInteractionBlock("LIGHT_WEIGHTED_PRESSURE_PLATE"));
    assertFalse(LobbyProtectionRules.isProtectedInteractionBlock("HEAVY_WEIGHTED_PRESSURE_PLATE"));
    assertFalse(LobbyProtectionRules.isProtectedInteractionBlock("GRASS_BLOCK"));
    assertFalse(LobbyProtectionRules.isProtectedInteractionBlock(null));
    assertFalse(LobbyProtectionRules.isProtectedInteractionBlock(""));
  }
}
