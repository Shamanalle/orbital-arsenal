package com.kasper.orbitalarsenal.bukkit.compat;

import org.bukkit.entity.Player;

/**
 * Optional economy abstraction backed by Vault when installed or {@link NoopEconomyAdapter} on bare Paper.
 */
public interface EconomyAdapter {

    boolean isAvailable();

    double getBalance(Player player);

    boolean has(Player player, double amount);

    boolean withdraw(Player player, double amount);

    boolean deposit(Player player, double amount);

    String getProviderName();
}
