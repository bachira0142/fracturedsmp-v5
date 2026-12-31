package com.fracturedsmp.core.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PlayerUuidTest {
  @Test
  void parsesDashedUndashedAndUppercaseUuids() {
    String dashed = "123e4567-e89b-12d3-a456-426614174000";
    UUID expected = UUID.fromString(dashed);
    assertEquals(Optional.of(expected), PlayerUuid.parse(dashed));
    assertEquals(Optional.of(expected), PlayerUuid.parse(dashed.replace("-", "").toUpperCase()));
    assertEquals(Optional.of(expected), PlayerUuid.parse("  " + dashed + "  "));
  }

  @Test
  void rejectsInvalidUuids() {
    assertTrue(PlayerUuid.parse(null).isEmpty());
    assertTrue(PlayerUuid.parse("").isEmpty());
    assertTrue(PlayerUuid.parse("not-a-uuid").isEmpty());
    assertTrue(PlayerUuid.parse("123e4567-e89b-12d3-a456-42661417400").isEmpty());
    assertTrue(PlayerUuid.parse("123e4567-e89b-12d3-a456-426614174000x").isEmpty());
  }

  @Test
  void offlineUuidIsStableAndFollowsMinecraftRule() {
    UUID first = PlayerUuid.offlineUuid("StaffMember");
    UUID second = PlayerUuid.offlineUuid("StaffMember");
    assertEquals(first, second);
    assertEquals(
        UUID.nameUUIDFromBytes("OfflinePlayer:StaffMember".getBytes(StandardCharsets.UTF_8)),
        first);
    assertNotEquals(first, PlayerUuid.offlineUuid("staffmember"));
  }

  @Test
  void validatesMinecraftNameShape() {
    assertTrue(PlayerUuid.validPlayerName("vsad_"));
    assertTrue(PlayerUuid.validPlayerName("A1_b2"));
    assertFalse(PlayerUuid.validPlayerName(""));
    assertFalse(PlayerUuid.validPlayerName("name-too-long-for-mc"));
    assertFalse(PlayerUuid.validPlayerName("bad name"));
    assertFalse(PlayerUuid.validPlayerName("bad:name"));
  }
}
