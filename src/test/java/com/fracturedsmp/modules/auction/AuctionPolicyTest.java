package com.fracturedsmp.modules.auction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class AuctionPolicyTest {
  @Test
  void expiryAddsWholeHours() {
    long now = 1_700_000_000_000L;
    assertEquals(now + 48L * AuctionPolicy.HOUR_MILLIS, AuctionPolicy.expiresAt(now, 48));
  }

  @Test
  void durationIsAtLeastOneHour() {
    long now = 1_000L;
    assertEquals(now + AuctionPolicy.HOUR_MILLIS, AuctionPolicy.expiresAt(now, 0));
    assertEquals(now + AuctionPolicy.HOUR_MILLIS, AuctionPolicy.expiresAt(now, -3));
  }

  @Test
  void negativeTimestampIsRejected() {
    assertThrows(IllegalArgumentException.class, () -> AuctionPolicy.expiresAt(-1L, 1));
  }

  @Test
  void overflowIsRejected() {
    assertThrows(ArithmeticException.class, () -> AuctionPolicy.expiresAt(Long.MAX_VALUE - 1, 1));
  }

  @Test
  void dueAtOrAfterExpiry() {
    long expires = 5_000L;
    assertFalse(AuctionPolicy.isDue(expires, 4_999L));
    assertTrue(AuctionPolicy.isDue(expires, 5_000L));
    assertTrue(AuctionPolicy.isDue(expires, 5_001L));
  }
}
