package com.fracturedsmp.modules.sell;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class SellFilterTest {
  @Test
  void plainValueMultipliesPriceAndAmount() {
    assertEquals(1000L, SellModule.plainValue(250L, 4));
    assertEquals(0L, SellModule.plainValue(0L, 4));
    assertEquals(0L, SellModule.plainValue(250L, 0));
    assertEquals(0L, SellModule.plainValue(250L, -1));
  }

  @Test
  void plainValueGuardsOverflow() {
    assertEquals(0L, SellModule.plainValue(Long.MAX_VALUE / 2L, 3));
  }

  @Test
  void priceParsingRejectsBadValues() {
    assertEquals(50L, SellModule.parsePriceCents("0.5"));
    assertEquals(1000L, SellModule.parsePriceCents(10));
    assertEquals(0L, SellModule.parsePriceCents("-1"));
    assertEquals(0L, SellModule.parsePriceCents("not-a-price"));
    assertEquals(0L, SellModule.parsePriceCents(null));
    assertEquals(0L, SellModule.parsePriceCents("  "));
  }
}
