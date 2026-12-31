package com.fracturedsmp.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fracturedsmp.core.permission.PermissionNodes;
import com.fracturedsmp.core.role.PermissionResolver;
import com.fracturedsmp.core.role.Role;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

class ConfigDefaultsTest {
  private YamlConfiguration load(String name) {
    try (var stream = getClass().getResourceAsStream("/" + name)) {
      assertNotNull(stream, name);
      return YamlConfiguration.loadConfiguration(
          new InputStreamReader(stream, StandardCharsets.UTF_8));
    } catch (Exception exception) {
      throw new AssertionError(exception);
    }
  }

  @Test
  void configHasDocumentedFeatureDefaults() {
    YamlConfiguration config = load("config.yml");
    YamlConfiguration lobby = load("lobby.yml");
    YamlConfiguration clans = load("clans.yml");
    YamlConfiguration dimensions = load("dimensions.yml");
    assertTrue(config.getBoolean("combat.global-pvp"));
    assertEquals("lobby", lobby.getString("lobby.world-path"));
    assertTrue(lobby.getBoolean("lobby.no-block-break"));
    assertTrue(lobby.getBoolean("lobby.bypass.staff.enabled"));
    assertEquals("fractured.lobby.bypass", lobby.getString("lobby.bypass.permission"));
    assertEquals(3, clans.getInt("clans.max-clans"));
    assertEquals(0, clans.getInt("clans.war.kills-to-win"));
    assertEquals(1000, clans.getInt("clans.leader-totem.max-uses"));
    assertFalse(clans.getBoolean("clans.cross-dimension.allow-army-travel"));
    assertEquals("Vsaders", dimensions.getString("dimensions.overworld.clan"));
    assertEquals("Arcs", dimensions.getString("dimensions.nether.clan"));
    assertEquals("Voidborn", dimensions.getString("dimensions.end.clan"));
    assertTrue(config.getInt("chat.max-length") > 0);
    assertTrue(config.getInt("chat.repeat.history-size") > 0);
    assertTrue(config.getDouble("chat.repeat.similarity-threshold") > 0.0);
    assertTrue(config.getLong("world-border.overworld.default-size") > 0);
    assertTrue(config.getLong("world-border.nether.default-size") > 0);
    assertTrue(config.getLong("world-border.end.default-size") > 0);
    assertTrue(config.getInt("performance.redstone.max-events-per-second") > 0);
    assertTrue(config.getInt("performance.block-updates.max-per-player-per-second") > 0);
    assertTrue(config.getInt("performance.entities.max-per-chunk") > 0);
    assertNotNull(config.getConfigurationSection("performance.notifications"));
    assertTrue(config.getBoolean("modules.lobby.enabled"));
    assertEquals(null, config.getConfigurationSection("areas"));
  }

  @Test
  void rolesGiveClanLeaderCreateAndMemberCannotCreate() {
    YamlConfiguration roles = load("roles.yml");
    assertTrue(
        roles.getStringList("roles.clan_leader.permissions").contains("fractured.clan.create"));
    assertFalse(roles.getStringList("roles.member.permissions").contains("fractured.clan.create"));
    assertTrue(roles.getStringList("roles.admin.permissions").contains("fractured.border.admin"));
    assertTrue(roles.getStringList("roles.admin.permissions").contains("lightbans.mute"));
    assertTrue(roles.getStringList("roles.admin.permissions").contains("lightbans.unmute"));
  }

  @Test
  void roleDefaultsMatchNewPermissions() {
    var defaults = PermissionResolver.defaults();
    assertFalse(
        PermissionResolver.matches(
            defaults.get(Role.MEMBER).permissions(), PermissionNodes.CLAN_CREATE));
    assertTrue(
        PermissionResolver.matches(
            defaults.get(Role.CLAN_LEADER).permissions(), PermissionNodes.CLAN_CREATE));
    assertTrue(
        PermissionResolver.matches(
            defaults.get(Role.ADMIN).permissions(), PermissionNodes.LOBBY_ADMIN));
    assertTrue(
        PermissionResolver.matches(
            defaults.get(Role.ADMIN).permissions(), PermissionNodes.PERFORMANCE_BYPASS));
  }

  @Test
  void messagesContainNewFeatureKeys() {
    YamlConfiguration messages = load("messages.yml");
    assertNotNull(messages.getString("lobby.set"));
    assertNotNull(messages.getString("clan.selected"));
    assertNotNull(messages.getString("clan.cannot-leave"));
    assertNotNull(messages.getString("clan.teleport-yes"));
    assertNotNull(messages.getString("clan.rtp-disabled"));
    assertNotNull(messages.getString("clan.totem-given"));
    assertNotNull(messages.getString("border.updated"));
    assertNotNull(messages.getString("chat.too-long"));
    assertNotNull(messages.getString("performance.redstone-log"));
    assertNotNull(messages.getString("clan.menu.title"));
    assertNotNull(messages.getString("clan.menu.select.name"));
    assertFalse(messages.contains("lobbybeautify"));
    assertFalse(load("config.yml").contains("modules.lobbybeautify"));
  }

  @Test
  void lobbyProtectionDefaultsBlockInteraction() {
    YamlConfiguration lobby = load("lobby.yml");
    assertTrue(lobby.getBoolean("lobby.no-interact"));
    assertTrue(lobby.getBoolean("lobby.bypass.staff.interact"));
  }

  @Test
  void addedRolesRoleKitsAndPermissionsAreConfigured() {
    YamlConfiguration roles = load("roles.yml");
    for (String roleId : java.util.List.of("co_owner", "moderator", "helper", "media")) {
      assertNotNull(roles.getConfigurationSection("roles." + roleId), roleId);
    }
    assertTrue(
        roles.getStringList("roles.co_owner.permissions").contains(PermissionNodes.ROLE_MANAGE));
    assertTrue(
        roles.getStringList("roles.co_owner.permissions").contains(PermissionNodes.KITS_CO_OWNER));
    assertTrue(
        roles.getStringList("roles.admin.permissions").contains(PermissionNodes.KITS_ADMIN));
    assertTrue(
        roles
            .getStringList("roles.moderator.permissions")
            .contains(PermissionNodes.KITS_MODERATOR));
    assertTrue(
        roles.getStringList("roles.helper.permissions").contains(PermissionNodes.KITS_HELPER));
    assertTrue(roles.getStringList("roles.media.permissions").contains(PermissionNodes.KITS_MEDIA));

    YamlConfiguration kits = load("kits.yml");
    for (String kitId : java.util.List.of("co_owner", "admin", "moderator", "helper", "media")) {
      assertNotNull(kits.getConfigurationSection("kits." + kitId), kitId);
    }
    YamlConfiguration messages = load("messages.yml");
    assertNotNull(messages.getString("kits.status-locked"));
    assertNotNull(messages.getString("kits.preview-title"));
    assertNotNull(messages.getString("kits.preview-hint"));
  }
}
