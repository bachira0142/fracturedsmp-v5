package com.fracturedbot;

import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;

public final class FracturedBotPlugin extends JavaPlugin {
  private BotManager botManager;

  @Override
  public void onEnable() {
    saveDefaultConfig();
    this.botManager = new BotManager(this);
    BotGui gui = new BotGui(botManager);
    BotCommand command = new BotCommand(this, botManager, gui);
    PluginCommand cmd = getCommand("fracturedbot");
    if (cmd != null) {
      cmd.setExecutor(command);
      cmd.setTabCompleter(command);
    }
    getServer().getPluginManager().registerEvents(new BotListener(this, botManager), this);
    getServer().getPluginManager().registerEvents(gui, this);
    botManager.start();
    getLogger().info("FracturedBot v2.1.0 enabled.");
  }

  @Override
  public void onDisable() {
    if (botManager != null) {
      botManager.shutdown();
    }
    getLogger().info("FracturedBot v2.1.0 disabled.");
  }

  public BotManager getBotManager() {
    return botManager;
  }
}
