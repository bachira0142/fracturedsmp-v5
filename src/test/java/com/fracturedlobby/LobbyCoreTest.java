package com.fracturedlobby;

import com.fracturedlobby.db.LeaderboardEntry;
import com.fracturedlobby.db.PlayerStats;
import com.fracturedlobby.npc.NpcAction;
import com.fracturedlobby.placeholder.PlaceholderResolver;
import com.fracturedlobby.util.ClanMemberParser;
import com.fracturedlobby.util.CooldownMap;
import com.fracturedlobby.util.SqlSanitizer;
import com.fracturedlobby.util.TextFormatter;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LobbyCoreTest {

    @Test
    void sqlSanitizerAcceptsValidAndRejectsInjection() {
        assertTrue(SqlSanitizer.isValidIdentifier("players"));
        assertTrue(SqlSanitizer.isValidIdentifier("balance_cents"));
        assertTrue(SqlSanitizer.isValidIdentifier("_custom_table_2"));

        assertFalse(SqlSanitizer.isValidIdentifier(null));
        assertFalse(SqlSanitizer.isValidIdentifier(""));
        assertFalse(SqlSanitizer.isValidIdentifier("1starts_with_digit"));
        assertFalse(SqlSanitizer.isValidIdentifier("players; DROP TABLE clans; --"));
        assertFalse(SqlSanitizer.isValidIdentifier("bad-column"));
        assertFalse(SqlSanitizer.isValidIdentifier("a".repeat(65)));

        assertEquals("`players`", SqlSanitizer.quoteIdentifier("players", true));
        assertEquals("\"players\"", SqlSanitizer.quoteIdentifier("players", false));
        assertThrows(IllegalArgumentException.class, () -> SqlSanitizer.quoteIdentifier("players; --", true));
    }

    @Test
    void clanMemberParserHandlesJsonCsvAndEmptyFormats() {
        String u1 = "11111111-1111-1111-1111-111111111111";
        String u2 = "22222222-2222-2222-2222-222222222222";
        String u3 = "33333333-3333-3333-3333-333333333333";

        assertEquals(0, ClanMemberParser.countMembers(null));
        assertEquals(0, ClanMemberParser.countMembers(""));
        assertEquals(0, ClanMemberParser.countMembers("[]"));
        assertEquals(0, ClanMemberParser.countMembers("null"));

        assertEquals(2, ClanMemberParser.countMembers("[\"" + u1 + "\", \"" + u2 + "\"]"));
        assertEquals(2, ClanMemberParser.countMembers("[{\"uuid\":\"" + u1 + "\"},{\"uuid\":\"" + u2 + "\"}]"));
        // Deduplicates duplicate UUIDs
        assertEquals(3, ClanMemberParser.countMembers(u1 + "," + u2 + ";" + u3 + "," + u1.toUpperCase()));
        // Handles non-UUID player name lists
        assertEquals(3, ClanMemberParser.countMembers("[\"Alice\", \"Bob\", \"Charlie\"]"));
    }

    @Test
    void textFormatterFormatsBalancePlaytimeAndPlaceholders() {
        assertEquals("$1,250.50", TextFormatter.formatValue(125050, 100.0, 2, "$", ""));
        assertEquals("1.5h", TextFormatter.formatValue(5400, 3600.0, 1, "", "h"));
        assertEquals("42", TextFormatter.formatValue(42, 1.0, 0, "", ""));

        String applied = TextFormatter.applyPlaceholders(
            "Online: {network_online} | SMP: {smp_online}",
            Map.of("{network_online}", "120", "{smp_online}", "88")
        );
        assertEquals("Online: 120 | SMP: 88", applied);
    }

    @Test
    void cooldownMapEnforcesTwoSecondAntiSpamWindow() {
        CooldownMap cooldowns = new CooldownMap();
        UUID playerId = UUID.randomUUID();
        long twoSeconds = 2000L;

        assertTrue(cooldowns.tryAcquire(playerId, twoSeconds, 10_000L));
        assertFalse(cooldowns.tryAcquire(playerId, twoSeconds, 10_500L));
        assertEquals(1500L, cooldowns.remainingMillis(playerId, twoSeconds, 10_500L));
        assertTrue(cooldowns.tryAcquire(playerId, twoSeconds, 12_000L));
        assertEquals(0L, cooldowns.remainingMillis(playerId, twoSeconds, 12_000L));
    }

    @Test
    void npcActionParsesSupportedActionTypes() {
        NpcAction server = NpcAction.parse("server:smp");
        assertNotNull(server);
        assertEquals(NpcAction.Type.SERVER, server.type());
        assertEquals("smp", server.value());

        NpcAction player = NpcAction.parse("player:/servers");
        assertNotNull(player);
        assertEquals(NpcAction.Type.PLAYER, player.type());
        assertEquals("servers", player.value());

        NpcAction console = NpcAction.parse("console:warp smp {player}");
        assertNotNull(console);
        assertEquals(NpcAction.Type.CONSOLE, console.type());
        assertEquals("warp smp {player}", console.value());

        assertNull(NpcAction.parse("invalid"));
        assertNull(NpcAction.parse("server:"));
        assertNull(NpcAction.parse("teleport:spawn"));
    }

    @Test
    void placeholderResolverHandlesTopPlayerAndOnlineKeys() {
        UUID uuid = UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa");
        PlayerStats stats = new PlayerStats(uuid, "Notch", 250000L, 75L, 15, 5, 7200L, "Fractured");

        LeaderboardEntry topKills = new LeaderboardEntry(1, "Alex", 99, "99");
        LeaderboardEntry topBalance = new LeaderboardEntry(1, "Steve", 500000, "$5,000.00");

        String r1 = PlaceholderResolver.resolve(
            "top_kills_name_1",
            stats,
            (board, rank) -> "kills".equals(board) && rank == 1 ? topKills : null,
            srv -> 0
        );
        assertEquals("Alex", r1);

        String r2 = PlaceholderResolver.resolve(
            "top_balance_value_1",
            stats,
            (board, rank) -> "balance".equals(board) && rank == 1 ? topBalance : null,
            srv -> 0
        );
        assertEquals("$5,000.00", r2);

        String missingRank = PlaceholderResolver.resolve(
            "top_kills_name_9",
            stats,
            (board, rank) -> null,
            srv -> 0
        );
        assertEquals("---", missingRank);

        assertEquals("$2,500.00", PlaceholderResolver.resolve("player_balance", stats, (b, r) -> null, s -> 0));
        assertEquals("2.0h", PlaceholderResolver.resolve("player_playtime", stats, (b, r) -> null, s -> 0));
        assertEquals("3.00", PlaceholderResolver.resolve("player_kdr", stats, (b, r) -> null, s -> 0));
        assertEquals("Fractured", PlaceholderResolver.resolve("player_clan", stats, (b, r) -> null, s -> 0));
        assertEquals("64", PlaceholderResolver.resolve("online_smp", stats, (b, r) -> null, s -> "smp".equals(s) ? 64 : 0));
    }
}
