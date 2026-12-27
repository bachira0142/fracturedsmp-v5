package com.fracturedsmp.util;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class RateLimiterTest {
  @Test
  void enforcesLimitAndRecoversAfterWindow() throws Exception {
    RateLimiter limiter = new RateLimiter();
    assertTrue(limiter.tryAcquire("pay:test", 2, 100L));
    assertTrue(limiter.tryAcquire("pay:test", 2, 100L));
    assertFalse(limiter.tryAcquire("pay:test", 2, 100L));
    assertTrue(limiter.tryAcquire("other:test", 2, 100L));
    Thread.sleep(150L);
    assertTrue(limiter.tryAcquire("pay:test", 2, 100L));
  }

  @Test
  void nonPositiveLimitOrWindowIsUnlimited() {
    RateLimiter limiter = new RateLimiter();
    assertTrue(limiter.tryAcquire("a", 0, 100L));
    assertTrue(limiter.tryAcquire("a", 1, 0L));
  }
}
