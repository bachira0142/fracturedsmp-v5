package com.fracturedsmp;

import com.fracturedsmp.core.cache.CacheService;
import com.fracturedsmp.core.integrations.DiscordBridge;
import com.fracturedsmp.core.perf.TimingRegistry;
import com.fracturedsmp.core.security.RateLimiter;
import com.fracturedsmp.core.security.SecurityMonitor;
import com.fracturedsmp.economy.MoneyUtil;
import com.fracturedsmp.modules.cosmetics.CosmeticsService;
import com.fracturedsmp.modules.teleport.PlayerWarpService;
import com.fracturedsmp.modules.areas.Area;
import com.fracturedsmp.modules.auth.AuthService;
import com.fracturedsmp.modules.teams.TeamService;
import com.fracturedsmp.modules.crates.CratesService;
import com.fracturedsmp.modules.votes.VotePartyService;
import com.fracturedsmp.modules.world.WorldTeleportService;
import com.fracturedsmp.modules.zones.ZoneService;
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
    void testPlayerWarpNames() {

        assertTrue(PlayerWarpService.isValidName("void_shop"));
        assertTrue(PlayerWarpService.isValidName("pvp-pit1"));
        assertFalse(PlayerWarpService.isValidName("ab"));
        assertFalse(PlayerWarpService.isValidName("bad warp!"));
    }

    @Test
    void testAuthPbkdf2HashingAndVerification() {
        AuthService auth = new AuthService(null);
        String salt = auth.newSaltHex();
        String hash = auth.hash("FracturedPass123", salt);
        AuthService.AuthRecord record = new AuthService.AuthRecord(hash, salt, 1000L, "127.0.0.1", 1000L);
        assertTrue(auth.verify("FracturedPass123", record));
        assertFalse(auth.verify("WrongPassword", record));
        assertFalse(auth.verify("", record));
    }

    @Test
    void testCuboidAreaContainmentAndSizing() {
        Area lobby = new Area("spawn_lobby", Area.Type.LOBBY, "world", -10, 60, -10, 10, 100, 10, 1000L);
        assertTrue(lobby.contains("world", 0, 70, 0));
        assertTrue(lobby.contains("WORLD", -10, 60, 10));
        assertFalse(lobby.contains("world", 11, 70, 0));
        assertFalse(lobby.contains("world_nether", 0, 70, 0));
        assertEquals(21, lobby.sizeX());
        assertEquals(41, lobby.sizeY());
        assertEquals(21, lobby.sizeZ());
        assertEquals(Area.Type.LOBBY, Area.Type.fromString("lobby").orElseThrow());
        assertEquals(Area.Type.WORLD, Area.Type.fromString("WORLD").orElseThrow());
        assertTrue(Area.Type.fromString("unknown").isEmpty());
    }

    @Test
    void testClanInfoXpScalingAndDisplayTag() {
        UUID leader = UUID.randomUUID();
        TeamService.TeamInfo clan = new TeamService.TeamInfo(
                "ShadowVanguard", leader, 50_000L, 0L, 0, 0, 0,
                "VOID", TeamService.ClanColor.GOLD, "Top Unstable Clan", 120L, 3,
                java.util.List.of(leader), java.util.Map.of(leader, "LEADER")
        );
        assertEquals("VOID", clan.displayTag());
        assertEquals(1500L, clan.xpNeededForNextLevel());
        assertEquals("LEADER", clan.roleOf(leader));
        assertEquals("MEMBER", clan.roleOf(UUID.randomUUID()));
    }

    @Test
    void testCrateWeightedRollAndVoteUrlValidation() {
        CratesService.CrateReward common = new CratesService.CrateReward(
                "c1", "Common", CratesService.Rarity.COMMON, 80.0, CratesService.RewardType.CASH,
                org.bukkit.Material.SUNFLOWER, org.bukkit.Material.SUNFLOWER, 1, 10_000L, 0L, 0L,
                "", "", "", 60, "", "", false);
        CratesService.CrateReward nuke = new CratesService.CrateReward(
                "nuke", "Orbital Nuke", CratesService.Rarity.MYTHIC, 20.0, CratesService.RewardType.UNSTABLE,
                org.bukkit.Material.TNT, org.bukkit.Material.TNT, 1, 0L, 0L, 0L,
                "orbital_nuke", "", "", 60, "", "", true);
        CratesService.CrateDef crate = new CratesService.CrateDef(
                "unstable", "Unstable", org.bukkit.Material.BEACON, "Test",
                java.util.List.of(common, nuke), 100.0);

        assertEquals(20.0, crate.chancePercent(nuke), 0.01);
        assertEquals("c1", CratesService.rollWeighted(crate, 0.10).id());
        assertEquals("nuke", CratesService.rollWeighted(crate, 0.90).id());

        assertTrue(VotePartyService.isValidVoteUrl("https://minecraft-mp.com/server-s12345"));
        assertFalse(VotePartyService.isValidVoteUrl("not-a-url"));
        assertFalse(VotePartyService.isValidVoteUrl("https://bad url.com"));
    }

    @Test
    void testTimingRegistryAndSecurityMonitorVelocity() {
        TimingRegistry tr = new TimingRegistry();
        tr.record("cmd:orders", 2_500_000L);
        tr.record("cmd:orders", 7_500_000L);
        assertEquals(1, tr.snapshots().size());
        assertEquals(2L, tr.snapshots().getFirst().count());
        assertEquals(5.0, tr.snapshots().getFirst().averageMillis(), 0.01);
        assertEquals(7.5, tr.snapshots().getFirst().maxMillis(), 0.01);

        SecurityMonitor sm = new SecurityMonitor(null, null, null);
        UUID uid = UUID.randomUUID();
        assertFalse(sm.recordCreditAt(uid, "Tester", 50_000L, "test", 1000L, 250_000L, 60_000L, 3));
        assertFalse(sm.recordCreditAt(uid, "Tester", 50_000L, "test", 2000L, 250_000L, 60_000L, 3));
        assertTrue(sm.recordCreditAt(uid, "Tester", 50_000L, "test", 3000L, 250_000L, 60_000L, 3));
        assertEquals(1L, sm.getFlaggedSpikes());
    }

    @Test
    void testWorldAliasNormalization() {
        assertEquals("world", WorldTeleportService.normalizeWorldAlias("", "world"));
        assertEquals("world", WorldTeleportService.normalizeWorldAlias("overworld", "world"));
        assertEquals("world_nether", WorldTeleportService.normalizeWorldAlias("nether", "world"));
        assertEquals("world_the_end", WorldTeleportService.normalizeWorldAlias("end", "world"));
        assertEquals("__spawn__", WorldTeleportService.normalizeWorldAlias("spawn", "world"));
        assertEquals("custom_pvp", WorldTeleportService.normalizeWorldAlias("custom_pvp", "world"));
    }

    @Test
    void testAllBundledYamlResourcesParseCleanly() throws Exception {
        try (java.io.InputStream in = getClass().getClassLoader().getResourceAsStream("plugin.yml")) {
            assertNotNull(in, "plugin.yml must be present on classpath");
            org.bukkit.plugin.PluginDescriptionFile pdf = new org.bukkit.plugin.PluginDescriptionFile(in);
            assertEquals("FracturedSMP", pdf.getName());
            assertEquals("6.2.0", pdf.getVersion());
            assertFalse(pdf.getCommands().isEmpty());
        }
        String[] configs = {
                "auth.yml", "config.yml", "crates.yml", "discord.yml", "donations.yml",
                "factions.yml", "kits.yml", "messages.yml", "patchnotes.yml",
                "roles.yml", "sounds.yml", "tags.yml", "unstable.yml", "votes.yml"
        };
        for (String name : configs) {
            try (java.io.InputStream in = getClass().getClassLoader().getResourceAsStream(name)) {
                assertNotNull(in, name + " must exist");
                org.bukkit.configuration.file.YamlConfiguration yml = new org.bukkit.configuration.file.YamlConfiguration();
                yml.load(new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8));
                assertFalse(yml.getKeys(false).isEmpty(), name + " must not be empty");
            }
        }
    }
}
