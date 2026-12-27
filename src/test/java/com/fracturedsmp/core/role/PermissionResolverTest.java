package com.fracturedsmp.core.role;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.EnumMap;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class PermissionResolverTest {
  @Test
  void exactPermissionMatches() {
    assertTrue(
        PermissionResolver.matches(Set.of("fractured.staff.freeze"), "fractured.staff.freeze"));
  }

  @Test
  void starMatchesEverything() {
    assertTrue(PermissionResolver.matches(Set.of("*"), "fractured.anything.at.all"));
  }

  @Test
  void suffixWildcardMatchesPrefixOnly() {
    assertTrue(PermissionResolver.matches(Set.of("fractured.staff.*"), "fractured.staff.freeze"));
    assertFalse(PermissionResolver.matches(Set.of("fractured.staff.*"), "fractured.economy.admin"));
  }

  @Test
  void plainNodeIsNotAPrefixGrant() {
    assertFalse(PermissionResolver.matches(Set.of("fractured.staff"), "fractured.staff.freeze"));
  }

  @Test
  void nullInputsAreDenied() {
    assertFalse(PermissionResolver.matches(null, "x"));
    assertFalse(PermissionResolver.matches(Set.of("x"), null));
  }

  @Test
  void rolesAreAdditive() {
    Map<Role, RoleDefinition> definitions = new EnumMap<>(Role.class);
    definitions.put(Role.ADMIN, new RoleDefinition(Role.ADMIN, "Admin", 80, Set.of("a", "b")));
    definitions.put(Role.MEMBER, new RoleDefinition(Role.MEMBER, "Member", 20, Set.of("b", "c")));
    Set<String> union = PermissionResolver.union(Set.of(Role.ADMIN, Role.MEMBER), definitions);
    assertEquals(Set.of("a", "b", "c"), union);
  }

  @Test
  void leaderDefaultIsWildcard() {
    Map<Role, RoleDefinition> defaults = PermissionResolver.defaults();
    assertTrue(PermissionResolver.matches(defaults.get(Role.LEADER).permissions(), "any.node"));
  }

  @Test
  void roleAliasesAndStaffFlagsWork() {
    assertEquals(java.util.Optional.of(Role.CO_OWNER), Role.fromId("coowner"));
    assertEquals(java.util.Optional.of(Role.CO_OWNER), Role.fromId("co-owner"));
    assertEquals(java.util.Optional.of(Role.MODERATOR), Role.fromId("mod"));
    assertEquals(java.util.Optional.of(Role.HELPER), Role.fromId("helper"));
    assertEquals(java.util.Optional.of(Role.MEDIA), Role.fromId("yt"));
    assertTrue(Role.CO_OWNER.isStaff());
    assertTrue(Role.MODERATOR.isStaff());
    assertTrue(Role.HELPER.isStaff());
    assertFalse(Role.MEDIA.isStaff());
    assertFalse(Role.MEMBER.isStaff());
  }

  @Test
  void nametagTeamNamesSortHighestRoleFirstAndStayWithinLimit() {
    String leaderTeam = com.fracturedsmp.modules.nametags.NametagModule.sortedTeamName(Role.LEADER, 1);
    String coOwnerTeam =
        com.fracturedsmp.modules.nametags.NametagModule.sortedTeamName(Role.CO_OWNER, 2);
    String adminTeam = com.fracturedsmp.modules.nametags.NametagModule.sortedTeamName(Role.ADMIN, 3);
    String clanLeaderTeam =
        com.fracturedsmp.modules.nametags.NametagModule.sortedTeamName(Role.CLAN_LEADER, 5);
    String memberTeam =
        com.fracturedsmp.modules.nametags.NametagModule.sortedTeamName(Role.MEMBER, 8);
    assertTrue(leaderTeam.compareTo(coOwnerTeam) < 0);
    assertTrue(coOwnerTeam.compareTo(adminTeam) < 0);
    assertTrue(adminTeam.compareTo(clanLeaderTeam) < 0);
    assertTrue(clanLeaderTeam.compareTo(memberTeam) < 0);
    assertTrue(clanLeaderTeam.length() <= 16);
  }

  @Test
  void attachmentMapPreservesWildcards() {
    assertEquals(
        Map.of("fractured.staff.*", true, "fractured.staff.freeze", true),
        PermissionResolver.attachmentMap(Set.of("fractured.staff.*", "fractured.staff.freeze")));
  }
}
