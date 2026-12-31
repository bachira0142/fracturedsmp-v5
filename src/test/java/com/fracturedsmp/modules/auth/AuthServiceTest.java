package com.fracturedsmp.modules.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fracturedsmp.storage.SQLiteStorageProvider;
import com.fracturedsmp.storage.StorageProvider;
import java.nio.file.Path;
import java.util.Optional;
import java.util.UUID;
import java.util.logging.Logger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class AuthServiceTest {
  private StorageProvider storage;
  private AuthService auth;

  @BeforeEach
  void setUp() throws Exception {
    storage = new SQLiteStorageProvider(Path.of(":memory:"), Logger.getAnonymousLogger());
    storage.initialize();
    auth = new AuthService(storage);
  }

  @AfterEach
  void tearDown() {
    storage.close();
  }

  @Test
  void registerLoadVerifyAndRejectDuplicate() throws Exception {
    UUID uuid = UUID.randomUUID();
    Optional<AuthService.AuthRecord> registered =
        auth.register(uuid, "correct-horse", "127.0.0.1").get();
    assertTrue(registered.isPresent());
    assertEquals("127.0.0.1", registered.get().lastIp());

    Optional<AuthService.AuthRecord> loaded = auth.load(uuid).get();
    assertTrue(loaded.isPresent());
    assertTrue(auth.verifyAsync("correct-horse", loaded.get()).get());
    assertFalse(auth.verifyAsync("wrong-password", loaded.get()).get());

    assertTrue(auth.register(uuid, "another-password", "10.0.0.2").get().isEmpty());
    assertEquals(
        registered.get().passwordHash(), auth.load(uuid).get().orElseThrow().passwordHash());

    auth.recordLogin(uuid, "10.0.0.3").get();
    AuthService.AuthRecord updated = auth.load(uuid).get().orElseThrow();
    assertEquals("10.0.0.3", updated.lastIp());
    assertNotNull(updated.passwordHash());
  }
}
