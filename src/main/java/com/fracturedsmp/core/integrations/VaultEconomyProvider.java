package com.fracturedsmp.core.integrations;

import com.fracturedsmp.economy.EconomyService;
import com.fracturedsmp.economy.MoneyUtil;
import net.milkbowl.vault.economy.AbstractEconomy;
import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.ServicePriority;

import java.util.Collections;
import java.util.List;

@SuppressWarnings("deprecation")
public final class VaultEconomyProvider extends AbstractEconomy {
    private final Plugin plugin;
    private final EconomyService economy;

    public VaultEconomyProvider(Plugin plugin, EconomyService economy) {
        this.plugin = plugin;
        this.economy = economy;
    }

    public static VaultEconomyProvider registerIfPresent(Plugin plugin, EconomyService economy) {
        if (!plugin.getConfig().getBoolean("optionalPlugins.vault", true)) return null;
        if (!Bukkit.getPluginManager().isPluginEnabled("Vault")
                && !Bukkit.getPluginManager().isPluginEnabled("VaultUnlocked")) {
            return null;
        }
        try {
            VaultEconomyProvider provider = new VaultEconomyProvider(plugin, economy);
            Bukkit.getServicesManager().register(Economy.class, provider, plugin, ServicePriority.High);
            plugin.getLogger().info("Registered FracturedSMP as the active Vault/VaultUnlocked Economy Provider!");
            return provider;
        } catch (Throwable t) {
            plugin.getLogger().warning("Vault Economy registration skipped: " + t.getMessage());
            return null;
        }
    }

    public void unregister() {
        try {
            Bukkit.getServicesManager().unregister(Economy.class, this);
        } catch (Throwable ignored) {}
    }

    private OfflinePlayer resolve(String name) {
        return Bukkit.getOfflinePlayer(name);
    }

    private long toCents(double amount) {
        return Math.round(amount * 100.0);
    }

    @Override public boolean isEnabled() { return plugin.isEnabled(); }
    @Override public String getName() { return "FracturedSMP"; }
    @Override public boolean hasBankSupport() { return false; }
    @Override public int fractionalDigits() { return 2; }
    @Override public String format(double amount) { return MoneyUtil.format(economy.symbol(), toCents(amount)); }
    @Override public String currencyNamePlural() { return "Dollars"; }
    @Override public String currencyNameSingular() { return "Dollar"; }

    @Override public boolean hasAccount(OfflinePlayer player) { return player != null; }
    @Override public boolean hasAccount(OfflinePlayer player, String worldName) { return hasAccount(player); }
    @Override public boolean hasAccount(String playerName) { return playerName != null && !playerName.isBlank(); }
    @Override public boolean hasAccount(String playerName, String worldName) { return hasAccount(playerName); }

    @Override public double getBalance(OfflinePlayer player) { return player == null ? 0.0 : economy.getBalance(player.getUniqueId()) / 100.0; }
    @Override public double getBalance(OfflinePlayer player, String world) { return getBalance(player); }
    @Override public double getBalance(String playerName) { return getBalance(resolve(playerName)); }
    @Override public double getBalance(String playerName, String world) { return getBalance(playerName); }

    @Override public boolean has(OfflinePlayer player, double amount) { return player != null && amount >= 0 && economy.getBalance(player.getUniqueId()) >= toCents(amount); }
    @Override public boolean has(OfflinePlayer player, String worldName, double amount) { return has(player, amount); }
    @Override public boolean has(String playerName, double amount) { return has(resolve(playerName), amount); }
    @Override public boolean has(String playerName, String worldName, double amount) { return has(playerName, amount); }

    @Override
    public EconomyResponse withdrawPlayer(OfflinePlayer player, double amount) {
        if (player == null || amount < 0) {
            return new EconomyResponse(0, 0, EconomyResponse.ResponseType.FAILURE, "Invalid player or amount");
        }
        long cents = toCents(amount);
        if (cents == 0) {
            return new EconomyResponse(0, getBalance(player), EconomyResponse.ResponseType.SUCCESS, "");
        }
        boolean ok = economy.withdraw(player.getUniqueId(), cents, "vault:withdraw");
        double bal = getBalance(player);
        return ok
                ? new EconomyResponse(amount, bal, EconomyResponse.ResponseType.SUCCESS, "")
                : new EconomyResponse(0, bal, EconomyResponse.ResponseType.FAILURE, "Insufficient funds");
    }

    @Override public EconomyResponse withdrawPlayer(OfflinePlayer player, String worldName, double amount) { return withdrawPlayer(player, amount); }
    @Override public EconomyResponse withdrawPlayer(String playerName, double amount) { return withdrawPlayer(resolve(playerName), amount); }
    @Override public EconomyResponse withdrawPlayer(String playerName, String worldName, double amount) { return withdrawPlayer(playerName, amount); }

    @Override
    public EconomyResponse depositPlayer(OfflinePlayer player, double amount) {
        if (player == null || amount < 0) {
            return new EconomyResponse(0, 0, EconomyResponse.ResponseType.FAILURE, "Invalid player or amount");
        }
        long cents = toCents(amount);
        if (cents == 0) {
            return new EconomyResponse(0, getBalance(player), EconomyResponse.ResponseType.SUCCESS, "");
        }
        boolean ok = economy.deposit(player.getUniqueId(), cents, "vault:deposit");
        double bal = getBalance(player);
        return ok
                ? new EconomyResponse(amount, bal, EconomyResponse.ResponseType.SUCCESS, "")
                : new EconomyResponse(0, bal, EconomyResponse.ResponseType.FAILURE, "Deposit failed");
    }

    @Override public EconomyResponse depositPlayer(OfflinePlayer player, String worldName, double amount) { return depositPlayer(player, amount); }
    @Override public EconomyResponse depositPlayer(String playerName, double amount) { return depositPlayer(resolve(playerName), amount); }
    @Override public EconomyResponse depositPlayer(String playerName, String worldName, double amount) { return depositPlayer(playerName, amount); }

    @Override public boolean createPlayerAccount(OfflinePlayer player) {
        if (player == null) return false;
        economy.ensureAccount(player.getUniqueId(), player.getName());
        return true;
    }
    @Override public boolean createPlayerAccount(OfflinePlayer player, String worldName) { return createPlayerAccount(player); }
    @Override public boolean createPlayerAccount(String playerName) { return createPlayerAccount(resolve(playerName)); }
    @Override public boolean createPlayerAccount(String playerName, String worldName) { return createPlayerAccount(playerName); }

    @Override public EconomyResponse createBank(String name, String player) { return new EconomyResponse(0, 0, EconomyResponse.ResponseType.NOT_IMPLEMENTED, "Use /team bank"); }
    @Override public EconomyResponse deleteBank(String name) { return new EconomyResponse(0, 0, EconomyResponse.ResponseType.NOT_IMPLEMENTED, "Use /team bank"); }
    @Override public EconomyResponse bankBalance(String name) { return new EconomyResponse(0, 0, EconomyResponse.ResponseType.NOT_IMPLEMENTED, "Use /team bank"); }
    @Override public EconomyResponse bankHas(String name, double amount) { return new EconomyResponse(0, 0, EconomyResponse.ResponseType.NOT_IMPLEMENTED, "Use /team bank"); }
    @Override public EconomyResponse bankWithdraw(String name, double amount) { return new EconomyResponse(0, 0, EconomyResponse.ResponseType.NOT_IMPLEMENTED, "Use /team bank"); }
    @Override public EconomyResponse bankDeposit(String name, double amount) { return new EconomyResponse(0, 0, EconomyResponse.ResponseType.NOT_IMPLEMENTED, "Use /team bank"); }
    @Override public EconomyResponse isBankOwner(String name, String playerName) { return new EconomyResponse(0, 0, EconomyResponse.ResponseType.NOT_IMPLEMENTED, "Use /team bank"); }
    @Override public EconomyResponse isBankMember(String name, String playerName) { return new EconomyResponse(0, 0, EconomyResponse.ResponseType.NOT_IMPLEMENTED, "Use /team bank"); }
    @Override public List<String> getBanks() { return Collections.emptyList(); }
}
