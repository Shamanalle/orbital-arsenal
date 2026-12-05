package com.kasper.orbitalarsenal.bukkit.compat;

import java.lang.reflect.Method;
import java.util.List;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

/**
 * Pure-reflection optional Essentials home classifier used to distinguish intra-orbit {@code /home}
 * teleports (free) from orbit-to-surface return teleports (charged unless bypassed).
 */
public final class EssentialsHomeAdapter {

    public enum HomeRoute {
        ALLOW_FREE,
        CHARGE_RETURN
    }

    public boolean isAvailable() {
        return Bukkit.getPluginManager().isPluginEnabled("Essentials");
    }

    @SuppressWarnings("unchecked")
    public HomeRoute classifyHomeCommand(Player player, String homeArg, String orbitWorldName) {
        if (player == null || !isAvailable()) {
            return HomeRoute.CHARGE_RETURN;
        }
        try {
            Plugin ess = Bukkit.getPluginManager().getPlugin("Essentials");
            if (ess == null || !ess.isEnabled()) {
                return HomeRoute.CHARGE_RETURN;
            }
            Method getUser = ess.getClass().getMethod("getUser", Player.class);
            Object user = getUser.invoke(ess, player);
            if (user == null) {
                return HomeRoute.CHARGE_RETURN;
            }
            Method getHome = user.getClass().getMethod("getHome", String.class);

            if (homeArg != null && !homeArg.isBlank()) {
                if (homeArg.contains(":") || "bed".equalsIgnoreCase(homeArg)) {
                    return HomeRoute.CHARGE_RETURN;
                }
                Object locObj = getHome.invoke(user, homeArg);
                if (!(locObj instanceof Location loc) || loc.getWorld() == null) {
                    return HomeRoute.ALLOW_FREE;
                }
                return loc.getWorld().getName().equalsIgnoreCase(orbitWorldName)
                        ? HomeRoute.ALLOW_FREE
                        : HomeRoute.CHARGE_RETURN;
            }

            Object homesObj = user.getClass().getMethod("getHomes").invoke(user);
            if (!(homesObj instanceof List<?> rawHomes) || rawHomes.isEmpty()) {
                return HomeRoute.ALLOW_FREE;
            }
            List<String> homes = (List<String>) rawHomes;
            if (homes.size() == 1) {
                Object locObj = getHome.invoke(user, homes.get(0));
                if (!(locObj instanceof Location only) || only.getWorld() == null) {
                    return HomeRoute.ALLOW_FREE;
                }
                return only.getWorld().getName().equalsIgnoreCase(orbitWorldName)
                        ? HomeRoute.ALLOW_FREE
                        : HomeRoute.CHARGE_RETURN;
            }

            Object defObj = getHome.invoke(user, "home");
            if (defObj instanceof Location defHome && defHome.getWorld() != null) {
                return defHome.getWorld().getName().equalsIgnoreCase(orbitWorldName)
                        ? HomeRoute.ALLOW_FREE
                        : HomeRoute.CHARGE_RETURN;
            }
            return HomeRoute.ALLOW_FREE;
        } catch (Throwable ignored) {
            return HomeRoute.CHARGE_RETURN;
        }
    }
}
