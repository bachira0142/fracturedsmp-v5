package com.fracturedsmp.core.player;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Read-only player lookup abstraction used by role, economy and audit services. */
public interface PlayerDirectory {
  CompletableFuture<Optional<UUID>> findByName(String name);

  /** Case-sensitive lookup, for anything that grants power by name. */
  CompletableFuture<Optional<UUID>> findByExactName(String name);

  CompletableFuture<Optional<String>> findName(UUID uuid);
}
