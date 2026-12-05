package com.kasper.orbitalarsenal.bukkit.compat;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.generator.BiomeProvider;
import org.bukkit.generator.ChunkGenerator;

/**
 * Abstraction for loading/creating the Orbital Frontier {@code THE_END} world either natively
 * via {@link NativeWorldBridge} or via optional {@link MultiverseWorldBridge} reflection.
 */
public interface WorldBridgeAdapter {

    String getName();

    World loadOrCreateSpaceWorld(
            String worldName,
            String mainSurvivalWorldName,
            String generatorId,
            ChunkGenerator fallbackGenerator,
            BiomeProvider biomeProvider,
            Runnable beforeWrongEnvironmentMigration
    );

    boolean configureSpaceWorldProperties(World world, Location dockingSpawn, String generatorId);
}
