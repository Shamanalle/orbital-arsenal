package com.kasper.orbitalarsenal.bukkit.compat;

import org.bukkit.entity.Player;

/**
 * Zero-dependency fallback economy adapter used when Vault is not installed.
 */
public final class NoopEconomyAdapter implements EconomyAdapter {

    @Override
    public boolean isAvailable() {
        return false;
    }

    @Override
    public double getBalance(Player player) {
        return 0.0;
    }

    @Override
    public boolean has(Player player, double amount) {
        return Double.isFinite(amount) && amount <= 0.0;
    }

    @Override
    public boolean withdraw(Player player, double amount) {
        return Double.isFinite(amount) && amount <= 0.0;
    }

    @Override
    public boolean deposit(Player player, double amount) {
        return false;
    }

    @Override
    public String getProviderName() {
        return "none";
    }
}
