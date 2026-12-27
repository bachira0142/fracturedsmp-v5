package com.fracturedsmp.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class ChatGuardTest {
  @Test
  void lengthLimitBlocksOnlyLongMessages() {
    assertFalse(ChatGuard.tooLong("hello", 10));
    assertTrue(ChatGuard.tooLong("hello world", 10));
  }

  @Test
  void similarityDetectsRepeatedAndSimilarMessages() {
    assertEquals(1.0, ChatGuard.similarity("Hello!!", "hello"));
    assertTrue(ChatGuard.similarity("buying diamonds cheap", "buying diamonds cheep") > 0.85);
    assertTrue(ChatGuard.isRepeat(List.of("hello there", "selling iron"), "sellin iron", 0.85));
    assertFalse(ChatGuard.isRepeat(List.of("hello there"), "completely different", 0.85));
  }

  @Test
  void normaliseStripsPunctuationAndCase() {
    assertEquals("hello 123", ChatGuard.normalize("  HeLLo,  123!! "));
  }
}
