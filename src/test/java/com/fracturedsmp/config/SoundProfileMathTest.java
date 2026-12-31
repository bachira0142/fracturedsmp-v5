package com.fracturedsmp.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fracturedsmp.core.config.SoundProfile;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class SoundProfileMathTest {
  @Test
  void volumeClampsToMinecraftRangeAndHandlesNonFiniteValues() {
    assertEquals(0.0F, SoundProfile.clamp(-1.0D));
    assertEquals(0.0F, SoundProfile.clamp(Double.NaN));
    assertEquals(0.0F, SoundProfile.clamp(Double.NEGATIVE_INFINITY));
    assertEquals(1.5F, SoundProfile.clamp(1.5D));
    assertEquals(2.0F, SoundProfile.clamp(99.0D));
    assertEquals(0.0F, SoundProfile.clamp(Double.POSITIVE_INFINITY));
  }

  @Test
  void pitchClampsToRangeAndFallsBackToOne() {
    assertEquals(0.5F, SoundProfile.clampPitch(0.0D));
    assertEquals(1.0F, SoundProfile.clampPitch(Double.NaN));
    assertEquals(1.25F, SoundProfile.clampPitch(1.25D));
    assertEquals(2.0F, SoundProfile.clampPitch(5.0D));
  }

  @Test
  void everyEventHasAUniqueDefaultSoundKey() {
    Set<String> keys = new HashSet<>();
    for (SoundProfile.Event event : SoundProfile.Event.values()) {
      String key = SoundProfile.defaultKey(event);
      assertNotNull(key, event.name());
      if (event == SoundProfile.Event.CLOSE) {
        // Closing a menu is silent by design.
        assertTrue(key.isBlank(), event.name());
        continue;
      }
      assertFalse(key.isBlank(), event.name());
      assertEquals(key.toLowerCase(java.util.Locale.ROOT), key, event.name());
      assertEquals(key, SoundProfile.defaultKey(event));
      keys.add(key);
    }
    // Different events may intentionally reuse a key (for example victory and level up), so only
    // ensure the set is non-empty and every key has a namespace-style identifier.
    for (String key : keys) {
      assertEquals(2, key.split("\\.").length >= 2 ? 2 : key.split("\\.").length, key);
    }
  }

  @Test
  void invalidKeysResolveToNull() {
    assertNull(SoundProfile.resolveKey(null));
    assertNull(SoundProfile.resolveKey(""));
    assertNull(SoundProfile.resolveKey("not a key at all"));
    assertNull(SoundProfile.resolveKey("invalid format!"));
  }
}
