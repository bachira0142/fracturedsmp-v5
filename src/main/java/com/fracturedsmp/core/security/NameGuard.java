package com.fracturedsmp.core.security;

import java.util.Collection;
import java.util.Optional;

/**
 * In offline mode "Steve" and "steve" are different accounts. This decides whether a joining name
 * is a different-case copy of an account or staff name that already exists.
 */
public final class NameGuard {
  private NameGuard() {}

  /**
   * Returns the spelling the player must use, or empty when the name may join.
   *
   * @param joining name the client is connecting with
   * @param knownAccounts stored account names that equal {@code joining} ignoring case
   * @param staffNames names listed in roles.yml
   */
  public static Optional<String> requiredSpelling(
      String joining, Collection<String> knownAccounts, Collection<String> staffNames) {
    if (!knownAccounts.isEmpty()) {
      return knownAccounts.contains(joining)
          ? Optional.empty()
          : knownAccounts.stream().findFirst();
    }
    if (staffNames.contains(joining)) {
      return Optional.empty();
    }
    return staffNames.stream().filter(name -> name.equalsIgnoreCase(joining)).findFirst();
  }
}
