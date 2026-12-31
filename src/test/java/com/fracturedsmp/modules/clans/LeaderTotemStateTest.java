package com.fracturedsmp.modules.clans;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class LeaderTotemStateTest {
  @Test
  void totemBecomesExhaustedAfterConfiguredActivations() {
    LeaderTotemState state = new LeaderTotemState(3);
    assertFalse(state.exhausted());
    assertFalse(state.activate());
    assertFalse(state.activate());
    assertTrue(state.activate());
    assertTrue(state.exhausted());
    assertFalse(state.canActivate());
    assertEquals(0, state.remaining());
  }

  @Test
  void defaultMaxUsesIsOneThousand() {
    LeaderTotemState state = new LeaderTotemState(1000);
    assertEquals(1000, state.remaining());
    assertFalse(state.exhausted());
  }
}
