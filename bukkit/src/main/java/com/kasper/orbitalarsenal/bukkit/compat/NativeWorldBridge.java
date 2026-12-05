package com.kasper.orbitalarsenal.bukkit.compat;

import java.util.logging.Logger;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.generator.BiomeProvider;
import org.bukkit.generator.ChunkGenerator;

/**
 * Native Bukkit {@link WorldCreator} world bridge requiring ZERO external world-management plugins.
 */
public final class NativeWorldBridge implements WorldBridgeAdapter {

    private final Logger logger;

    public NativeWorldBridge(Logger logger) {
        this.logger = logger;
    }

    @Override
    public String getName() {
        return "NativeBukkit";
    }

    @Override
    public World loadOrCreateSpaceWorld(
            String worldName,
            String mainSurvivalWorldName,
            String generatorId,
            ChunkGenerator fallbackGenerator,
            BiomeProvider biomeProvider,
            Runnable beforeWrongEnvironmentMigration
    ) {
        if (worldName == null || worldName.isBlank()) {
            return null;
        }
        World existing = Bukkit.getWorld(worldName);
        if (existing != null) {
            if (existing.getEnvironment() == World.Environment.THE_END) {
                return existing;
            }
            if (beforeWrongEnvironmentMigration != null) {
                beforeWrongEnvironmentMigration.run();
            }
            if (!Bukkit.unloadWorld(existing, true)) {
                return existing;
            }
        }
        try {
            WorldCreator creator = WorldCreator.name(worldName)
                    .environment(World.Environment.THE_END)
                    .generateStructures(false);
            if (fallbackGenerator != null) {
                creator.generator(fallbackGenerator);
            } else if (generatorId != null && !generatorId.isBlank()) {
                creator.generator(generatorId);
            }
            if (biomeProvider != null) {
                creator.biomeProvider(biomeProvider);
            }
            World created = Bukkit.createWorld(creator);
            if (created != null && logger != null) {
                logger.info("[SpaceOrbit] Loaded space frontier world '" + worldName + "' (THE_END) natively via Bukkit.");
            }
            return created;
        } catch (Throwable ex) {
            if (logger != null) {
                logger.severe("[SpaceOrbit] Failed to create native space world '" + worldName + "': " + ex.getMessage());
            }
            return null;
        }
    }

    @Override
    public boolean configureSpaceWorldProperties(World world, Location dockingSpawn, String generatorId) {
        if (world == null) {
            return false;
        }
        if (dockingSpawn != null) {
            world.setSpawnLocation(dockingSpawn);
        }
        return true;
    }
}
