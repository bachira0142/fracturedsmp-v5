package com.fracturedsmp.lobby;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class LobbyCoreTest {
    @Test
    void moneyDurationAndKdrFormattingWork() {
        assertEquals("$1,234.56", LeaderboardService.money("$", 123_456L));
        assertEquals("$0.05", LeaderboardService.money("$", 5L));
        assertEquals("-$12.50", LeaderboardService.money("$", -1_250L));
        assertEquals("45m", LeaderboardService.duration(2_700L));
        assertEquals("2h 30m", LeaderboardService.duration(9_000L));
        assertEquals("1d 2h", LeaderboardService.duration(93_600L));
        assertEquals("2.50", LeaderboardService.formatKdr(5L, 2L));
        assertEquals("4.00", LeaderboardService.formatKdr(4L, 0L));
        assertEquals("0.00", LeaderboardService.formatKdr(0L, 0L));
    }

    @Test
    void visibleOnlineRespectsVanishCountAndNeverGoesNegative() {
        assertEquals(8, LeaderboardService.visibleOnline(10, 2));
        assertEquals(0, LeaderboardService.visibleOnline(1, 3));
        assertEquals(5, LeaderboardService.visibleOnline(5, 0));
    }

    @Test
    void clanMemberParsingMatchesFracturedSmpCsvFormat() {
        assertEquals(List.of(), LeaderboardService.parseMemberUuids(""));
        assertEquals(List.of(), LeaderboardService.parseMemberUuids(null));
        assertEquals(
                List.of("uuid-1", "uuid-2", "uuid-3"),
                LeaderboardService.parseMemberUuids("uuid-1, uuid-2 ,uuid-3,"));
    }

    @Test
    void rolePriorityDisplayAndTeamSortingMatchFracturedSmp400() {
        assertEquals("Leader", LeaderboardService.displayRole("owner"));
        assertEquals("Co-Owner", LeaderboardService.displayRole("co_owner"));
        assertEquals("Moderator", LeaderboardService.displayRole("mod"));
        assertEquals("Helper", LeaderboardService.displayRole("helper"));
        assertEquals("Media", LeaderboardService.displayRole("yt"));
        assertEquals("Member", LeaderboardService.displayRole(null));
        assertEquals(100, LeaderboardService.rolePriority("leader"));
        assertEquals(90, LeaderboardService.rolePriority("co_owner"));
        assertEquals(70, LeaderboardService.rolePriority("moderator"));
        assertEquals(50, LeaderboardService.rolePriority("helper"));
        assertEquals(40, LeaderboardService.rolePriority("media"));

        List<LeaderboardService.RoleMeta> ordered = LeaderboardService.allRolesOrdered();
        assertEquals(8, ordered.size());
        assertEquals("leader", ordered.getFirst().id());
        assertEquals("member", ordered.getLast().id());
        for (int i = 0; i < ordered.size() - 1; i++) {
            String left = LeaderboardService.sortedTeamName(ordered.get(i));
            String right = LeaderboardService.sortedTeamName(ordered.get(i + 1));
            assertTrue(left.length() <= 16);
            assertTrue(left.compareTo(right) < 0);
        }
    }

    @Test
    void boardsResolveCorrectly() {
        assertNotNull(LeaderboardService.Board.byId("balance"));
        assertNotNull(LeaderboardService.Board.byId("kills"));
        assertNotNull(LeaderboardService.Board.byId("deaths"));
        assertNotNull(LeaderboardService.Board.byId("playtime"));
        assertNotNull(LeaderboardService.Board.byId("shards"));
        assertNotNull(LeaderboardService.Board.byId("clans"));
        assertNull(LeaderboardService.Board.byId("bounty"));
    }
}
