package com.fracturedbot;

import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

public final class BotGui implements Listener {
  private final BotManager manager;

  private record GuiHolder(Player owner) implements InventoryHolder {
    @Override
    public Inventory getInventory() {
      return null;
    }
  }

  public BotGui(BotManager manager) {
    this.manager = manager;
  }

  public void open(Player player) {
    Inventory inv =
        Bukkit.createInventory(
            new GuiHolder(player), 27, Component.text("FracturedBot Control Panel", NamedTextColor.AQUA));
    ItemStack filler = item(Material.GRAY_STAINED_GLASS_PANE, Component.text(" "), List.of());
    for (int i = 0; i < 27; i++) {
      inv.setItem(i, filler);
    }

    int count = manager.getBotsOf(player.getUniqueId()).size();
    BotMode mode = manager.getPrimaryMode(player.getUniqueId());
    FormationType formation = manager.getFormation(player.getUniqueId());
    boolean glowing = manager.isSquadGlowing(player.getUniqueId());

    inv.setItem(
        10,
        item(
            Material.ARMOR_STAND,
            Component.text("Spawn Bot (+1)", NamedTextColor.GREEN),
            List.of(Component.text("Active bots: " + count, NamedTextColor.GRAY))));
    inv.setItem(
        11,
        item(
            Material.IRON_SWORD,
            Component.text("Mode: " + mode.name(), NamedTextColor.GOLD),
            List.of(Component.text("Click to cycle AI mode.", NamedTextColor.GRAY))));
    inv.setItem(
        12,
        item(
            Material.COMPASS,
            Component.text("Formation: " + formation.name(), NamedTextColor.AQUA),
            List.of(Component.text("Click to cycle formation.", NamedTextColor.GRAY))));
    inv.setItem(
        13,
        item(
            Material.DIAMOND_CHESTPLATE,
            Component.text("Copy All Gear", NamedTextColor.LIGHT_PURPLE),
            List.of(Component.text("Copies your weapon + armor to bots.", NamedTextColor.GRAY))));
    inv.setItem(
        14,
        item(
            glowing ? Material.GLOWSTONE : Material.COAL_BLOCK,
            Component.text("Glow: " + (glowing ? "ON" : "OFF"), NamedTextColor.YELLOW),
            List.of(Component.text("Click to toggle bot glow outline.", NamedTextColor.GRAY))));
    inv.setItem(
        15,
        item(
            Material.PLAYER_HEAD,
            Component.text("Copy My Skin", NamedTextColor.AQUA),
            List.of(Component.text("Applies your skin to all your bots.", NamedTextColor.GRAY))));
    inv.setItem(
        16,
        item(
            Material.ENDER_PEARL,
            Component.text("Teleport & Heal", NamedTextColor.BLUE),
            List.of(Component.text("Summons and heals your whole squad.", NamedTextColor.GRAY))));
    inv.setItem(
        22,
        item(
            Material.BARRIER,
            Component.text("Dismiss All Bots", NamedTextColor.RED),
            List.of(Component.text("Removes all your active bots.", NamedTextColor.GRAY))));

    player.openInventory(inv);
  }

  @EventHandler
  public void onClick(InventoryClickEvent event) {
    if (!(event.getInventory().getHolder() instanceof GuiHolder)) {
      return;
    }
    event.setCancelled(true);
    if (!(event.getWhoClicked() instanceof Player player)) {
      return;
    }
    int slot = event.getRawSlot();
    if (slot < 0 || slot >= 27) {
      return;
    }
    switch (slot) {
      case 10 -> {
        if (!player.hasPermission("fracturedbot.spawn")) {
          player.sendMessage(Component.text("No permission to spawn bots.", NamedTextColor.RED));
          return;
        }
        int spawned = manager.spawnBots(player, 1, null, null);
        if (spawned < 0) {
          player.sendMessage(Component.text("FracturedBot cannot be spawned in this world.", NamedTextColor.RED));
        } else if (spawned > 0) {
          player.sendMessage(Component.text("Spawned 1 glowing FracturedBot.", NamedTextColor.GREEN));
        } else {
          player.sendMessage(Component.text("Bot limit reached.", NamedTextColor.RED));
        }
        open(player);
      }
      case 11 -> {
        BotMode next = manager.getPrimaryMode(player.getUniqueId()).next();
        manager.setMode(player, next, null);
        player.sendMessage(Component.text("Squad mode: " + next.name(), NamedTextColor.GOLD));
        open(player);
      }
      case 12 -> {
        FormationType next = manager.getFormation(player.getUniqueId()).next();
        manager.setFormation(player.getUniqueId(), next);
        player.sendMessage(Component.text("Formation: " + next.name(), NamedTextColor.AQUA));
        open(player);
      }
      case 13 -> {
        int updated = manager.syncGear(player, "all");
        player.sendMessage(
            Component.text("Copied gear to " + updated + " bot(s).", NamedTextColor.LIGHT_PURPLE));
        player.closeInventory();
      }
      case 14 -> {
        boolean nextGlow = !manager.isSquadGlowing(player.getUniqueId());
        manager.setGlow(player, nextGlow);
        player.sendMessage(
            Component.text("Squad glow: " + (nextGlow ? "ON" : "OFF"), NamedTextColor.YELLOW));
        open(player);
      }
      case 15 -> {
        int count = manager.setSkinForSquad(player, "owner");
        player.sendMessage(
            Component.text("Applied your skin to " + count + " bot(s).", NamedTextColor.AQUA));
        open(player);
      }
      case 16 -> {
        int count = manager.teleportBots(player);
        if (count < 0) {
          player.sendMessage(Component.text("Cannot teleport bots into this world.", NamedTextColor.RED));
        } else {
          manager.healBots(player);
          player.sendMessage(
              Component.text("Teleported and healed " + count + " bot(s).", NamedTextColor.BLUE));
        }
        player.closeInventory();
      }
      case 22 -> {
        int removed = manager.removeBots(player, "all");
        player.sendMessage(Component.text("Removed " + removed + " bot(s).", NamedTextColor.RED));
        open(player);
      }
      default -> {
        // filler
      }
    }
  }

  private ItemStack item(Material mat, Component name, List<Component> lore) {
    ItemStack stack = new ItemStack(mat);
    ItemMeta meta = stack.getItemMeta();
    if (meta != null) {
      meta.displayName(name);
      if (!lore.isEmpty()) {
        meta.lore(lore);
      }
      stack.setItemMeta(meta);
    }
    return stack;
  }
}
