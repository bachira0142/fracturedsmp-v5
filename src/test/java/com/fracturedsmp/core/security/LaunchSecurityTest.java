package com.fracturedsmp.core.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class LaunchSecurityTest {
  private static final List<String> STAFF = List.of("Owner_1");

  @Test
  void refusesDifferentCaseCopies() {
    assertEquals(Optional.of("Owner_1"), NameGuard.requiredSpelling("OWNER_1", List.of(), STAFF));
    assertEquals(
        Optional.of("Steve"), NameGuard.requiredSpelling("steve", List.of("Steve"), List.of()));
  }

  @Test
  void allowsExactAndUnrelatedNames() {
    assertTrue(NameGuard.requiredSpelling("Owner_1", List.of(), STAFF).isEmpty());
    assertTrue(NameGuard.requiredSpelling("Steve", List.of("Steve"), List.of()).isEmpty());
    assertTrue(NameGuard.requiredSpelling("Alex", List.of(), STAFF).isEmpty());
  }

  @Test
  void detectsLoggedPasswords() {
    assertTrue(CredentialLines.containsPassword("a issued server command: /login hunter2"));
    assertTrue(
        CredentialLines.containsPassword("a issued server command: /fracturedsmp:REGISTER x x"));
    assertFalse(CredentialLines.containsPassword("a issued server command: /loginhelp"));
    assertFalse(CredentialLines.containsPassword("Auth: a used /login (details hidden)"));
  }
}
