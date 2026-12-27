package com.fracturedsmp.modules.homes;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fracturedsmp.storage.SQLiteStorageProvider;
import com.fracturedsmp.storage.StorageProvider;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;
import org.bukkit.Location;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class HomeServiceTest {
  private StorageProvider storage;
  private HomeService homes;
  private UUID owner;

  @BeforeEach
  void setUp() throws Exception {
    storage = new SQLiteStorageProvider(Path.of(":memory:"), Logger.getAnonymousLogger());
    storage.initialize();
    homes = new HomeService(null, storage);
    owner = UUID.randomUUID();
  }

  @AfterEach
  void tearDown() {
    storage.close();
  }

  @Test
  void saveRespectsLimitAndUpdateDoesNotConsumeSlot() throws Exception {
    Location first = new Location(null, 1.0D, 64.0D, 2.0D);
    assertEquals(HomeService.SaveResult.CREATED, homes.save(owner, "base", first, 1).get());
    assertEquals(
        HomeService.SaveResult.UPDATED,
        homes.save(owner, "BASE", new Location(null, 3.0D, 65.0D, 4.0D), 1).get());
    assertEquals(HomeService.SaveResult.LIMIT_REACHED, homes.save(owner, "other", first, 1).get());
    assertEquals(1, homes.count(owner).get());
    List<HomeService.Home> list = homes.list(owner).get();
    assertEquals(1, list.size());
    assertEquals("BASE", list.getFirst().name());
    assertEquals(3.0D, list.getFirst().x());
  }

  @Test
  void deleteFreesSlotAndRemovesFindResult() throws Exception {
    Location location = new Location(null, 0.0D, 64.0D, 0.0D);
    assertEquals(HomeService.SaveResult.CREATED, homes.save(owner, "first", location, 1).get());
    assertTrue(homes.delete(owner, "FIRST").get());
    assertFalse(homes.delete(owner, "first").get());
    assertTrue(homes.find(owner, "first").get().isEmpty());
    assertEquals(HomeService.SaveResult.CREATED, homes.save(owner, "second", location, 1).get());
    assertEquals("second", homes.list(owner).get().getFirst().name());
  }
}
