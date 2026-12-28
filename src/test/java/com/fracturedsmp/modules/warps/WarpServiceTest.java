package com.fracturedsmp.modules.warps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fracturedsmp.storage.SQLiteStorageProvider;
import com.fracturedsmp.storage.StorageProvider;
import java.nio.file.Path;
import java.util.logging.Logger;
import org.bukkit.Location;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class WarpServiceTest {
  private StorageProvider storage;
  private WarpService warps;

  @BeforeEach
  void setUp() throws Exception {
    storage = new SQLiteStorageProvider(Path.of(":memory:"), Logger.getAnonymousLogger());
    storage.initialize();
    warps = new WarpService(null, storage);
  }

  @AfterEach
  void tearDown() {
    storage.close();
  }

  @Test
  void createListFindDeleteAreCaseInsensitive() throws Exception {
    Location location = new Location(null, 1.5D, 70.0D, -3.5D, 90.0F, 10.0F);
    assertTrue(warps.create("spawn", location, 250L, 30, "Spawn", "tester").get());
    assertFalse(warps.create("SPAWN", location, 0L, 0, null, "tester").get());
    assertTrue(warps.find("Spawn").get().isPresent());
    WarpService.Warp warp = warps.find("SPAWN").get().orElseThrow();
    assertEquals("spawn", warp.name());
    assertEquals("world", warp.world());
    assertEquals(250L, warp.costCents());
    assertEquals(30, warp.cooldownSeconds());
    assertEquals(1.5D, warp.x());
    assertEquals(-3.5D, warp.z());
    assertEquals(1, warps.list().get().size());

    assertTrue(warps.delete("SPAWN").get());
    assertFalse(warps.delete("spawn").get());
    assertTrue(warps.find("spawn").get().isEmpty());
  }
}
