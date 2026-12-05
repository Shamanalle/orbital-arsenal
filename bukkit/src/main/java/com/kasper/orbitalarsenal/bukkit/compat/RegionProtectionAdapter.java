package com.kasper.orbitalarsenal.bukkit.compat;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

/**
 * Optional region-protection adapter backed by WorldGuard when installed or {@link NoopRegionProtectionAdapter}.
 */
public interface RegionProtectionAdapter {

    boolean isAvailable();

    boolean canBuildAt(Player player, Location location);

    boolean canModifyBlock(World world, int x, int y, int z, Player initiator, boolean adminDestroyOverride);

    boolean isPlayerProtected(Player player);

    boolean applyOrbitWorldFlags(Plugin plugin, World orbitWorld, int hubProtectRadius);
}
