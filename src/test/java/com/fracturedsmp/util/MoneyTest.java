package com.fracturedsmp.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class MoneyTest {
  @Test
  void parsesPlainAndDecimalAmounts() {
    assertEquals(1_000L, Money.parseCents("10"));
    assertEquals(1_234L, Money.parseCents("12.34"));
    assertEquals(105L, Money.parseCents("1.05"));
  }

  @Test
  void parsesSuffixes() {
    assertEquals(100_000L, Money.parseCents("1k"));
    assertEquals(150_000_000L, Money.parseCents("1.5M"));
    assertEquals(200_000_000_000L, Money.parseCents("2B"));
  }

  @Test
  void stripsCurrencyAndSeparators() {
    assertEquals(123_456L, Money.parseCents("$1,234.56"));
  }

  @Test
  void negativeInputIsRejected() {
    assertThrows(IllegalArgumentException.class, () -> Money.parseCents("-1"));
  }

  @Test
  void emptyAndMalformedInputAreRejected() {
    assertThrows(IllegalArgumentException.class, () -> Money.parseCents(""));
    assertThrows(IllegalArgumentException.class, () -> Money.parseCents("abc"));
  }

  @Test
  void positiveRequirementRejectsZero() {
    assertThrows(IllegalArgumentException.class, () -> Money.requirePositiveCents("0"));
    assertEquals(1L, Money.requirePositiveCents("0.01"));
  }

  @Test
  void formatsCommonValues() {
    assertEquals("$10", Money.format(1_000L, "$"));
    assertEquals("$10.50", Money.format(1_050L, "$"));
    assertEquals("$1.5K", Money.format(150_000L, "$"));
    assertEquals("$2M", Money.format(200_000_000L, "$"));
    assertEquals("-$5", Money.format(-500L, "$"));
  }

  @Test
  void parsesWholeShardAmounts() {
    assertEquals(1L, Money.parseWholeUnits("1"));
    assertEquals(10L, Money.parseWholeUnits("10"));
    assertEquals(0L, Money.parseWholeUnits("0"));
    assertThrows(IllegalArgumentException.class, () -> Money.parseWholeUnits("1.5"));
    assertThrows(IllegalArgumentException.class, () -> Money.parseWholeUnits("-1"));
  }

  @Test
  void canAddDetectsOverflow() {
    assertEquals(true, Money.canAdd(1L, 2L));
    assertEquals(false, Money.canAdd(Long.MAX_VALUE, 1L));
  }
}
