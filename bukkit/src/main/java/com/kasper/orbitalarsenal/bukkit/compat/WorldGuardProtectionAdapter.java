package com.kasper.orbitalarsenal.bukkit.compat;

import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldguard.LocalPlayer;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.bukkit.WorldGuardPlugin;
import com.sk89q.worldguard.protection.ApplicableRegionSet;
import com.sk89q.worldguard.protection.flags.Flag;
import com.sk89q.worldguard.protection.flags.Flags;
import com.sk89q.worldguard.protection.flags.StateFlag;
import com.sk89q.worldguard.protection.flags.StringFlag;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.GlobalProtectedRegion;
import com.sk89q.worldguard.protection.regions.ProtectedCuboidRegion;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import com.sk89q.worldguard.protection.regions.RegionContainer;
import com.sk89q.worldguard.protection.regions.RegionQuery;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

/**
 * Optional WorldGuard region protection adapter instantiated only when WorldGuard is enabled.
 */
public final class WorldGuardProtectionAdapter implements RegionProtectionAdapter {

    public static final String ORBIT_HUB_REGION_ID = "space_orbit_hub";

    @Override
    public boolean isAvailable() {
        return Bukkit.getPluginManager().isPluginEnabled("WorldGuard");
    }

    @Override
    public boolean canBuildAt(Player player, Location location) {
        if (!isAvailable() || player == null || location == null || location.getWorld() == null) {
            return true;
        }
        try {
            com.sk89q.worldedit.util.Location wgLoc = BukkitAdapter.adapt(location);
            LocalPlayer lp = WorldGuardPlugin.inst().wrapPlayer(player);
            if (WorldGuard.getInstance().getPlatform().getSessionManager()
                    .hasBypass(lp, BukkitAdapter.adapt(location.getWorld()))) {
                return true;
            }
            RegionQuery query = WorldGuard.getInstance().getPlatform().getRegionContainer().createQuery();
            return query.testBuild(wgLoc, lp, Flags.BUILD, Flags.BLOCK_PLACE);
        } catch (Throwable ignored) {
            return false;
        }
    }

    @Override
    public boolean canModifyBlock(World world, int x, int y, int z, Player initiator, boolean adminDestroyOverride) {
        if (!isAvailable() || world == null) {
            return true;
        }
        try {
            RegionContainer container = WorldGuard.getInstance().getPlatform().getRegionContainer();
            if (container == null) {
                return true;
            }
            RegionManager rm = container.get(BukkitAdapter.adapt(world));
            if (rm == null) {
                return true;
            }
            ApplicableRegionSet set = rm.getApplicableRegions(BlockVector3.at(x, y, z));
            boolean hasPlayerRegion = false;
            for (ProtectedRegion r : set.getRegions()) {
                if (!ProtectedRegion.GLOBAL_REGION.equalsIgnoreCase(r.getId())) {
                    hasPlayerRegion = true;
                    break;
                }
            }
            if (!hasPlayerRegion || adminDestroyOverride) {
                return true;
            }
            if (initiator == null) {
                return false;
            }
            LocalPlayer lp = WorldGuardPlugin.inst().wrapPlayer(initiator);
            return set.isMemberOfAll(lp) || set.isOwnerOfAll(lp);
        } catch (Throwable ignored) {
            return false;
        }
    }

    @Override
    public boolean isPlayerProtected(Player player) {
        if (!isAvailable() || player == null || player.getWorld() == null) {
            return false;
        }
        try {
            Location loc = player.getLocation();
            LocalPlayer lp = WorldGuardPlugin.inst().wrapPlayer(player);
            ApplicableRegionSet set = WorldGuard.getInstance().getPlatform().getRegionContainer()
                    .createQuery().getApplicableRegions(BukkitAdapter.adapt(loc));
            if (set.testState(lp, Flags.INVINCIBILITY)) {
                return true;
            }
            return !set.testState(lp, Flags.PVP);
        } catch (Throwable ignored) {
            return false;
        }
    }

    @Override
    public boolean applyOrbitWorldFlags(Plugin plugin, World orbitWorld, int hubProtectRadius) {
        if (!isAvailable() || orbitWorld == null) {
            return false;
        }
        try {
            RegionContainer container = WorldGuard.getInstance().getPlatform().getRegionContainer();
            if (container == null) {
                return false;
            }
            RegionManager rm = container.get(BukkitAdapter.adapt(orbitWorld));
            if (rm == null) {
                return false;
            }
            ProtectedRegion global = rm.getRegion(ProtectedRegion.GLOBAL_REGION);
            if (global == null) {
                global = new GlobalProtectedRegion(ProtectedRegion.GLOBAL_REGION);
                rm.addRegion(global);
            }
            StateFlag.State allow = StateFlag.State.ALLOW;
            StateFlag.State deny = StateFlag.State.DENY;

            // Leave outer frontier open for survival mining and player claims
            global.setFlag(Flags.BUILD, null);
            global.setFlag(Flags.BLOCK_BREAK, null);
            global.setFlag(Flags.BLOCK_PLACE, null);
            global.setFlag(Flags.USE, null);
            global.setFlag(Flags.INTERACT, null);
            global.setFlag(Flags.CHEST_ACCESS, null);
            global.setFlag(Flags.PASSTHROUGH, null);
            global.setFlag(Flags.INVINCIBILITY, null);
            Flag<?> denyMsgFlag = WorldGuard.getInstance().getFlagRegistry().get("deny-message");
            if (denyMsgFlag instanceof StringFlag sf) {
                global.setFlag(sf, null);
            }

            global.setFlag(Flags.PVP, deny);
            global.setFlag(Flags.FALL_DAMAGE, deny);
            global.setFlag(Flags.MOB_SPAWNING, deny);
            global.setFlag(Flags.TNT, deny);
            global.setFlag(Flags.CREEPER_EXPLOSION, deny);
            global.setFlag(Flags.OTHER_EXPLOSION, deny);
            global.setFlag(Flags.GHAST_FIREBALL, deny);
            global.setFlag(Flags.ENDERDRAGON_BLOCK_DAMAGE, deny);
            global.setFlag(Flags.WITHER_DAMAGE, deny);
            global.setFlag(Flags.FIRE_SPREAD, deny);
            global.setFlag(Flags.LAVA_FIRE, deny);
            global.setFlag(Flags.LEAF_DECAY, deny);
            global.setFlag(Flags.ENDERPEARL, deny);
            global.setFlag(Flags.CHORUS_TELEPORT, deny);

            int rad = Math.max(64, hubProtectRadius);
            int hubMinY = Math.min(-64, orbitWorld.getMinHeight());
            int hubMaxY = Math.max(384, orbitWorld.getMaxHeight());
            BlockVector3 min = BlockVector3.at(-rad, hubMinY, -rad);
            BlockVector3 max = BlockVector3.at(rad, hubMaxY, rad);
            ProtectedRegion existingHub = rm.getRegion(ORBIT_HUB_REGION_ID);
            if (!(existingHub instanceof ProtectedCuboidRegion)
                    || !min.equals(existingHub.getMinimumPoint())
                    || !max.equals(existingHub.getMaximumPoint())) {
                existingHub = new ProtectedCuboidRegion(ORBIT_HUB_REGION_ID, min, max);
                rm.addRegion(existingHub);
            }
            existingHub.setPriority(20);
            existingHub.setFlag(Flags.BUILD, deny);
            existingHub.setFlag(Flags.BLOCK_BREAK, deny);
            existingHub.setFlag(Flags.BLOCK_PLACE, deny);
            existingHub.setFlag(Flags.PASSTHROUGH, deny);
            existingHub.setFlag(Flags.INVINCIBILITY, allow);
            existingHub.setFlag(Flags.USE, allow);
            existingHub.setFlag(Flags.INTERACT, allow);
            if (denyMsgFlag instanceof StringFlag sf) {
                existingHub.setFlag(sf, "");
            }
            rm.save();
            return true;
        } catch (Throwable ex) {
            if (plugin != null) {
                plugin.getLogger().warning("[WorldGuard] Failed to apply orbital flags: " + ex.getMessage());
            }
            return false;
        }
    }
}
