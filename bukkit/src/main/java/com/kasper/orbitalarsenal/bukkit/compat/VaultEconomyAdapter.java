package com.kasper.orbitalarsenal.bukkit.compat;

import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.plugin.RegisteredServiceProvider;

/**
 * Optional Vault economy adapter instantiated only when Vault is enabled on the server.
 */
public final class VaultEconomyAdapter implements EconomyAdapter {

    private Economy resolve() {
        if (!Bukkit.getPluginManager().isPluginEnabled("Vault")) {
            return null;
        }
        RegisteredServiceProvider<Economy> rsp = Bukkit.getServicesManager().getRegistration(Economy.class);
        return rsp != null ? rsp.getProvider() : null;
    }

    @Override
    public boolean isAvailable() {
        try {
            return resolve() != null;
        } catch (Throwable ignored) {
            return false;
        }
    }

    @Override
    public double getBalance(Player player) {
        if (player == null) {
            return 0.0;
        }
        try {
            Economy eco = resolve();
            if (eco == null) {
                return 0.0;
            }
            double bal = eco.getBalance((OfflinePlayer) player);
            return Double.isFinite(bal) ? Math.max(0.0, bal) : 0.0;
        } catch (Throwable ignored) {
            return 0.0;
        }
    }

    @Override
    public boolean has(Player player, double amount) {
        if (player == null || !Double.isFinite(amount) || amount < 0.0) {
            return false;
        }
        if (amount <= 0.0) {
            return true;
        }
        try {
            Economy eco = resolve();
            return eco != null && eco.has((OfflinePlayer) player, amount);
        } catch (Throwable ignored) {
            return false;
        }
    }

    @Override
    public boolean withdraw(Player player, double amount) {
        if (player == null || !Double.isFinite(amount) || amount < 0.0) {
            return false;
        }
        if (amount <= 0.0) {
            return true;
        }
        try {
            Economy eco = resolve();
            if (eco == null || !eco.has((OfflinePlayer) player, amount)) {
                return false;
            }
            EconomyResponse resp = eco.withdrawPlayer((OfflinePlayer) player, amount);
            return resp != null && resp.transactionSuccess();
        } catch (Throwable ignored) {
            return false;
        }
    }

    @Override
    public boolean deposit(Player player, double amount) {
        if (player == null || !Double.isFinite(amount) || amount <= 0.0) {
            return false;
        }
        try {
            Economy eco = resolve();
            if (eco == null) {
                return false;
            }
            EconomyResponse resp = eco.depositPlayer((OfflinePlayer) player, amount);
            return resp != null && resp.transactionSuccess();
        } catch (Throwable ignored) {
            return false;
        }
    }

    @Override
    public String getProviderName() {
        try {
            Economy eco = resolve();
            return eco != null ? eco.getName() : "Vault (no provider)";
        } catch (Throwable ignored) {
            return "Vault";
        }
    }
}
