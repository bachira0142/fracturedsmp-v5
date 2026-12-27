package com.fracturedsmp.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.fracturedsmp.modules.auction.AuctionService.Status;
import org.junit.jupiter.api.Test;

/**
 * Integration-style tests for the auction system. Tests AuctionService status values and
 * config-independent methods.
 */
public class AuctionIntegrationTest {

  @Test
  void auctionStatusValues() {
    // Verify all AuctionService Status values are accessible
    assertEquals(Status.SUCCESS.ordinal(), 0);
    assertEquals(Status.OWN_LISTING.ordinal(), 1);
    assertEquals(Status.NOT_FOUND.ordinal(), 2);
    assertEquals(Status.LIMIT_REACHED.ordinal(), 3);
    assertEquals(Status.INSUFFICIENT_FUNDS.ordinal(), 4);
  }

  @Test
  void auctionPageCountMath() {
    // Test EconomyMath.pageCount which is used by auction browsing
    assertEquals(1, com.fracturedsmp.economy.EconomyMath.pageCount(0, 45));
    assertEquals(2, com.fracturedsmp.economy.EconomyMath.pageCount(46, 45));
    assertEquals(2, com.fracturedsmp.economy.EconomyMath.pageCount(90, 45));
    assertEquals(3, com.fracturedsmp.economy.EconomyMath.pageCount(91, 45));
  }
}
