package com.fracturedsmp.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class TextTest {
  @Test
  void areaNamesAllowWordsButNotInvalidCharacters() {
    assertTrue(Text.isValidAreaName("lobby 1", 24));
    assertTrue(Text.isValidAreaName("world", 24));
    assertFalse(Text.isValidIdentifier("lobby 1", 24));
    assertFalse(Text.isValidAreaName(" lobby", 24));
    assertFalse(Text.isValidAreaName("lobby  1", 24));
    assertFalse(Text.isValidAreaName("lobby/1", 24));
    assertFalse(Text.isValidAreaName("", 24));
    assertFalse(Text.isValidAreaName("toolongname", 4));
  }

  @Test
  void sanitizePlainStripsControlCharactersAndCapsLength() {
    assertEquals("hello world", Text.sanitizePlain("  hello\u0000 world  ", 32));
    assertEquals("abc", Text.sanitizePlain("abcdef", 3));
    assertEquals("", Text.sanitizePlain(null, 10));
  }
}
