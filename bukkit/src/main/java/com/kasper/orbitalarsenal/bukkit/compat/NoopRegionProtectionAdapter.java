package com.kasper.orbitalarsenal.bukkit.compat;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

/**
 * Zero-dependency fallback region adapter used when WorldGuard is not installed.
 */
public final class NoopRegionProtectionAdapter implements RegionProtectionAdapter {

    @Override
    public boolean isAvailable() {
        return false;
    }

    @Override
    public boolean canBuildAt(Player player, Location location) {
        return true;
    }

    @Override
    public boolean canModifyBlock(World world, int x, int y, int z, Player initiator, boolean adminDestroyOverride) {
        return true;
    }

    @Override
    public boolean isPlayerProtected(Player player) {
        return false;
    }

    @Override
    public boolean applyOrbitWorldFlags(Plugin plugin, World orbitWorld, int hubProtectRadius) {
        return false;
    }
}
