package com.fracturedsmp.core.player;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Read-only player lookup abstraction used by role, economy and audit services. */
public interface PlayerDirectory {
  CompletableFuture<Optional<UUID>> findByName(String name);

  CompletableFuture<Optional<String>> findName(UUID uuid);
}
