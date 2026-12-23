package com.fracturedsmp;

import com.fracturedsmp.core.cache.CacheService;
import com.fracturedsmp.core.integrations.DiscordBridge;
import com.fracturedsmp.core.security.RateLimiter;
import com.fracturedsmp.economy.MoneyUtil;
import com.fracturedsmp.modules.cosmetics.CosmeticsService;
import com.fracturedsmp.modules.enchants.QoLEnchantService;
import com.fracturedsmp.modules.teleport.PlayerWarpService;
import com.fracturedsmp.modules.zones.ZoneService;
import org.bukkit.Material;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class ApexCoreTest {

    @Test
    void testMoneyParserAndFormatting() {
        assertEquals(50_000L, MoneyUtil.parseCents("500.00"));
        assertEquals(150_000L, MoneyUtil.parseCents("1.5K"));
        assertEquals(250_000_000L, MoneyUtil.parseCents("$2.5M"));
        assertEquals(100_000_000_000L, MoneyUtil.parseCents("1B"));
        assertEquals(-1L, MoneyUtil.parseCents("-500"));
        assertEquals(-1L, MoneyUtil.parseCents("invalid"));

        assertEquals("$1,250.50", MoneyUtil.format("$", 125_050L));
        assertEquals("$2.50M", MoneyUtil.formatCompact("$", 250_000_000L));
    }

    @Test
    void testRateLimiterSlidingWindow() {
        RateLimiter rl = new RateLimiter(3, 1_000L);
        UUID id = UUID.randomUUID();
        assertTrue(rl.allowAt(id, 1000L));
        assertTrue(rl.allowAt(id, 1200L));
        assertTrue(rl.allowAt(id, 1500L));
        assertFalse(rl.allowAt(id, 1800L));
        assertTrue(rl.allowAt(id, 2100L));
    }

    @Test
    void testZoneContainmentMath() {
        ZoneService.Zone safe = new ZoneService.Zone("spawn", ZoneService.ZoneType.SAFEZONE, "world", 0.0, 0.0, 32.0);
        assertTrue(safe.contains("world", 0.0, 0.0));
        assertTrue(safe.contains("world", 20.0, 20.0));
        assertFalse(safe.contains("world", 30.0, 30.0));
        assertFalse(safe.contains("world_nether", 0.0, 0.0));
    }

    @Test
    void testCustomTagSanitizer() {
        assertNotNull(CosmeticsService.sanitizeCustomTag("<#38bdf8>VoidKing</#38bdf8>", 14));
        assertNotNull(CosmeticsService.sanitizeCustomTag("<gradient:#ef4444:#fbbf24>Fractured</gradient>", 14));
        assertNull(CosmeticsService.sanitizeCustomTag("a", 14));
        assertNull(CosmeticsService.sanitizeCustomTag("ThisTagIsWayTooLongForChat", 14));
        assertNull(CosmeticsService.sanitizeCustomTag("<click:run_command:/op me>Hack</click>", 14));
        assertNull(CosmeticsService.sanitizeCustomTag("<obfuscated>Glitch</obfuscated>", 14));
    }

    @Test
    void testCaffeineCacheService() {
        CacheService cache = new CacheService(500, 10);
        UUID id = UUID.randomUUID();
        assertNull(cache.getBalance(id));
        cache.putBalance(id, 75_000L);
        assertEquals(75_000L, cache.getBalance(id));
        cache.invalidateBalance(id);
        assertNull(cache.getBalance(id));
    }

    @Test
    void testDiscordEmbedJsonEscaping() {
        String json = DiscordBridge.buildEmbedJson("FracturedSMP", "War \"Alpha\"", "Line1\nLine2", 15158332);
        assertTrue(json.contains("\\\"Alpha\\\""));
        assertTrue(json.contains("Line1\\nLine2"));
        assertTrue(json.contains("\"color\":15158332"));
    }

    @Test
    void testQoLEnchantCompatibilityAndPlayerWarpNames() {
        assertTrue(QoLEnchantService.isCompatible(Material.NETHERITE_PICKAXE, QoLEnchantService.QoLEnchant.AUTO_SMELT));
        assertFalse(QoLEnchantService.isCompatible(Material.DIAMOND_SWORD, QoLEnchantService.QoLEnchant.AUTO_SMELT));
        assertTrue(QoLEnchantService.isCompatible(Material.DIAMOND_AXE, QoLEnchantService.QoLEnchant.TIMBER));
        assertTrue(QoLEnchantService.isCompatible(Material.NETHERITE_BOOTS, QoLEnchantService.QoLEnchant.MAGNET));

        assertTrue(PlayerWarpService.isValidName("void_shop"));
        assertTrue(PlayerWarpService.isValidName("pvp-pit1"));
        assertFalse(PlayerWarpService.isValidName("ab"));
        assertFalse(PlayerWarpService.isValidName("bad warp!"));
    }
}
