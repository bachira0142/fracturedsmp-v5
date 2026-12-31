package com.fracturedsmp.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fracturedsmp.core.config.YamlConfigFiles;
import java.io.InputStream;
import java.util.List;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

class GuiResourcesTest {
  private static final List<String> GUI_FILES =
      List.of(
          "homes",
          "auction",
          "orders",
          "kits",
          "warps",
          "settings",
          "mailbox",
          "sell",
          "confirm",
          "freeze",
          "serverstatus",
          "staff",
          "clanselection",
          "clanteleport",
          "clanwars",
          "clan");

  private YamlConfiguration load(String resource) throws Exception {
    try (InputStream stream = getClass().getResourceAsStream("/" + resource)) {
      assertNotNull(stream, resource);
      return YamlConfigFiles.loadDefaults(stream);
    }
  }

  @Test
  void everyBundledGuiFileIsStrictValidYamlWithSchemaAndLayout() throws Exception {
    for (String name : GUI_FILES) {
      YamlConfiguration yaml = load("GUI/" + name + ".yml");
      assertEquals(
          YamlConfigFiles.CURRENT_SCHEMA_VERSION,
          YamlConfigFiles.schemaVersion(yaml),
          name + ".yml config-version");
      assertFalse(yaml.getString("title", "").isBlank(), name + ".yml title");
      int size = yaml.getInt("size");
      assertTrue(size >= 9 && size <= 54 && size % 9 == 0, name + ".yml size " + size);
      assertValidMaterial(yaml.getString("filler"), name + ".yml filler");
      for (String sectionName : List.of("buttons", "navigation")) {
        ConfigurationSection section = yaml.getConfigurationSection(sectionName);
        if (section == null) {
          continue;
        }
        for (String button : section.getKeys(false)) {
          ConfigurationSection entry = section.getConfigurationSection(button);
          assertNotNull(entry, name + "." + sectionName + "." + button);
          if (entry.contains("slot")) {
            int slot = entry.getInt("slot");
            assertTrue(
                (slot >= 0 && slot < size) || (slot < 0 && slot >= -size),
                name + "." + button + " slot " + slot);
          }
          if (entry.contains("material")) {
            assertValidMaterial(entry.getString("material"), name + "." + button + ".material");
          }
        }
      }
    }
  }

  @Test
  void clanMenuDefinesInfoAndActionButtons() throws Exception {
    YamlConfiguration clan = load("GUI/clan.yml");
    assertEquals(45, clan.getInt("size"));
    ConfigurationSection buttons = clan.getConfigurationSection("buttons");
    assertNotNull(buttons);
    for (String button :
        List.of("info", "select", "list", "home", "stats", "capital", "rtp", "wars")) {
      ConfigurationSection entry = buttons.getConfigurationSection(button);
      assertNotNull(entry, "GUI/clan.yml buttons." + button);
      assertTrue(entry.contains("slot"), "GUI/clan.yml buttons." + button + ".slot");
      assertTrue(entry.contains("material"), "GUI/clan.yml buttons." + button + ".material");
    }
  }

  @Test
  void supportFilesHaveSchemaVersionAndAreStrictYaml() throws Exception {
    for (String resource :
        List.of(
            "config.yml",
            "messages.yml",
            "roles.yml",
            "kits.yml",
            "auth.yml",
            "lobby.yml",
            "scoreboard.yml",
            "clans.yml",
            "dimensions.yml",
            "sell.yml")) {
      YamlConfiguration yaml = load(resource);
      assertEquals(
          YamlConfigFiles.CURRENT_SCHEMA_VERSION,
          YamlConfigFiles.schemaVersion(yaml),
          resource + " config-version");
    }
  }

  private void assertValidMaterial(String raw, String where) {
    assertNotNull(raw, where);
    // Material enum lookup requires a live Paper server; validate the identifier shape instead.
    // GuiConfigStore/GuiLayout resolve invalid material names to safe theme fallbacks at runtime.
    assertTrue(
        raw.trim().matches("[A-Z][A-Z0-9_]*"),
        where + " = " + raw + " (expected an uppercase Material name)");
  }
}
