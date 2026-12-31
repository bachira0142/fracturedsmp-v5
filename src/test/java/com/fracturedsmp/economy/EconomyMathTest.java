package com.fracturedsmp.economy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class EconomyMathTest {
  @Test
  void feeIsFlooredBasisPoints() {
    assertEquals(25L, EconomyMath.fee(1_000L, 250, 0L));
    assertEquals(2L, EconomyMath.fee(101L, 250, 0L));
  }

  @Test
  void feeHonoursMinimum() {
    assertEquals(50L, EconomyMath.fee(1_000L, 100, 50L));
  }

  @Test
  void feeNeverConsumesWholeAmount() {
    assertEquals(99L, EconomyMath.fee(100L, 10_000, 500L));
  }

  @Test
  void netIsAmountMinusFee() {
    assertEquals(975L, EconomyMath.net(1_000L, 250, 0L));
  }

  @Test
  void zeroRateMeansNoFee() {
    assertEquals(0L, EconomyMath.fee(1_000L, 0, 0L));
  }

  @Test
  void nonPositiveAmountIsRejected() {
    assertThrows(IllegalArgumentException.class, () -> EconomyMath.fee(0L, 100, 0L));
    assertThrows(IllegalArgumentException.class, () -> EconomyMath.fee(-5L, 100, 0L));
  }

  @Test
  void appearsWithinRange() {
    assertTrue(EconomyMath.within(100L, 100L, 200L));
    assertTrue(EconomyMath.within(200L, 100L, 200L));
  }

  @Test
  void pageCountIsAtLeastOne() {
    assertEquals(1, EconomyMath.pageCount(0, 45));
    assertEquals(2, EconomyMath.pageCount(46, 45));
    assertEquals(2, EconomyMath.pageCount(90, 45));
    assertEquals(3, EconomyMath.pageCount(91, 45));
    assertEquals(1, EconomyMath.pageCount(10, 0));
  }

  @Test
  void clampKeepsValueInRange() {
    assertEquals(5L, EconomyMath.clamp(9L, 1L, 5L));
    assertEquals(1L, EconomyMath.clamp(0L, 1L, 5L));
    assertEquals(3L, EconomyMath.clamp(3L, 1L, 5L));
  }
}
