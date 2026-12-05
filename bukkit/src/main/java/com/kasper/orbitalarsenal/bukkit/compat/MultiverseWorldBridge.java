package com.kasper.orbitalarsenal.bukkit.compat;

import java.io.File;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.logging.Logger;
import org.bukkit.Bukkit;
import org.bukkit.Difficulty;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.SpawnCategory;
import org.bukkit.generator.BiomeProvider;
import org.bukkit.generator.ChunkGenerator;

/**
 * Pure-reflection optional bridge for Multiverse-Core 5.x with seamless fallback to {@link NativeWorldBridge}.
 * Holds ZERO compile-time imports against Multiverse-Core.
 */
public final class MultiverseWorldBridge implements WorldBridgeAdapter {

    private final Logger logger;
    private final NativeWorldBridge nativeFallback;

    public MultiverseWorldBridge(Logger logger, NativeWorldBridge nativeFallback) {
        this.logger = logger;
        this.nativeFallback = nativeFallback;
    }

    @Override
    public String getName() {
        return "Multiverse-Core (Reflection)";
    }

    public static boolean isMultiverseEnabled() {
        return Bukkit.getPluginManager().isPluginEnabled("Multiverse-Core");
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
        if (!isMultiverseEnabled()) {
            return nativeFallback.loadOrCreateSpaceWorld(
                    worldName, mainSurvivalWorldName, generatorId, fallbackGenerator, biomeProvider, beforeWrongEnvironmentMigration);
        }
        try {
            World mvWorld = tryMultiverseLoadOrCreate(
                    worldName, mainSurvivalWorldName, generatorId, beforeWrongEnvironmentMigration);
            if (mvWorld != null) {
                return mvWorld;
            }
        } catch (Throwable ex) {
            if (logger != null) {
                logger.warning("[SpaceOrbit] Multiverse-Core reflection bridge skipped for '" + worldName
                        + "', falling back to native Bukkit: " + ex.getMessage());
            }
        }
        return nativeFallback.loadOrCreateSpaceWorld(
                worldName, mainSurvivalWorldName, generatorId, fallbackGenerator, biomeProvider, beforeWrongEnvironmentMigration);
    }

    @Override
    public boolean configureSpaceWorldProperties(World world, Location dockingSpawn, String generatorId) {
        if (world == null) {
            return false;
        }
        if (!isMultiverseEnabled()) {
            return nativeFallback.configureSpaceWorldProperties(world, dockingSpawn, generatorId);
        }
        try {
            Object wm = resolveWorldManager();
            if (wm == null) {
                return nativeFallback.configureSpaceWorldProperties(world, dockingSpawn, generatorId);
            }
            Object loadedOpt = wm.getClass().getMethod("getLoadedWorld", String.class).invoke(wm, world.getName());
            if (isOptionDefined(loadedOpt)) {
                Object mvw = unwrapOption(loadedOpt);
                configureMultiverseWorld(mvw, dockingSpawn, generatorId);
                invokeNoArgs(wm, "saveWorldsConfig");
                return true;
            }
        } catch (Throwable ignored) {
        }
        return nativeFallback.configureSpaceWorldProperties(world, dockingSpawn, generatorId);
    }

    private World tryMultiverseLoadOrCreate(
            String worldName,
            String mainSurvivalWorldName,
            String generatorId,
            Runnable beforeWrongEnvironmentMigration
    ) throws Exception {
        Object wm = resolveWorldManager();
        if (wm == null) {
            return null;
        }

        World world = Bukkit.getWorld(worldName);
        Object mvwRef = null;
        boolean dirty = false;

        if (world != null && world.getEnvironment() != World.Environment.THE_END) {
            if (beforeWrongEnvironmentMigration != null) {
                beforeWrongEnvironmentMigration.run();
            }
            Object loadedOpt = wm.getClass().getMethod("getLoadedWorld", String.class).invoke(wm, worldName);
            if (isOptionDefined(loadedOpt)) {
                Object loadedMv = unwrapOption(loadedOpt);
                invokeUnloadAndRemove(wm, loadedMv, true);
            } else {
                Object anyOpt = wm.getClass().getMethod("getWorld", String.class).invoke(wm, worldName);
                if (isOptionDefined(anyOpt)) {
                    invokeRemoveOnly(wm, unwrapOption(anyOpt), true);
                }
            }
            World still = Bukkit.getWorld(worldName);
            if (still != null) {
                Bukkit.unloadWorld(still, true);
            }
            world = null;
            dirty = true;
        }

        if (world == null) {
            Object unloadedOpt = wm.getClass().getMethod("getUnloadedWorld", String.class).invoke(wm, worldName);
            if (isOptionDefined(unloadedOpt)) {
                Object unloadedMv = unwrapOption(unloadedOpt);
                Object env = invokeNoArgs(unloadedMv, "getEnvironment");
                if (env != World.Environment.THE_END) {
                    invokeRemoveOnly(wm, unloadedMv, false);
                    dirty = true;
                } else {
                    Class<?> loadOptsCls = Class.forName("org.mvplugins.multiverse.core.world.options.LoadWorldOptions");
                    Object loadOpts = findSingleArgStatic(loadOptsCls, "world", unloadedMv);
                    Object loadRes = invokeSingleArg(wm, "loadWorld", loadOpts);
                    if (isAttemptSuccess(loadRes)) {
                        mvwRef = invokeNoArgs(loadRes, "get");
                        world = extractBukkitWorld(mvwRef);
                    }
                }
            }

            boolean isKnownWorld = Boolean.TRUE.equals(
                    wm.getClass().getMethod("isWorld", String.class).invoke(wm, worldName));
            if (world == null && !isKnownWorld) {
                if (hasExistingOrbitDataOnDisk(mainSurvivalWorldName, worldName)) {
                    Class<?> importOptsCls = Class.forName("org.mvplugins.multiverse.core.world.options.ImportWorldOptions");
                    Object importOpts = importOptsCls.getMethod("worldName", String.class).invoke(null, worldName);
                    importOpts = invokeFluent(importOpts, "environment", World.Environment.class, World.Environment.THE_END);
                    importOpts = invokeFluent(importOpts, "useSpawnAdjust", boolean.class, false);
                    importOpts = invokeFluent(importOpts, "doFolderCheck", boolean.class, false);
                    if (generatorId != null && !generatorId.isBlank()) {
                        importOpts = invokeFluent(importOpts, "generator", String.class, generatorId);
                    }
                    Object res = invokeSingleArg(wm, "importWorld", importOpts);
                    if (isAttemptSuccess(res)) {
                        mvwRef = invokeNoArgs(res, "get");
                        world = extractBukkitWorld(mvwRef);
                        dirty = true;
                    }
                }
                if (world == null) {
                    Class<?> createOptsCls = Class.forName("org.mvplugins.multiverse.core.world.options.CreateWorldOptions");
                    Object createOpts = createOptsCls.getMethod("worldName", String.class).invoke(null, worldName);
                    createOpts = invokeFluent(createOpts, "environment", World.Environment.class, World.Environment.THE_END);
                    createOpts = invokeFluent(createOpts, "useSpawnAdjust", boolean.class, false);
                    createOpts = invokeFluent(createOpts, "generateStructures", boolean.class, false);
                    if (generatorId != null && !generatorId.isBlank()) {
                        createOpts = invokeFluent(createOpts, "generator", String.class, generatorId);
                    }
                    Object res = invokeSingleArg(wm, "createWorld", createOpts);
                    if (isAttemptSuccess(res)) {
                        mvwRef = invokeNoArgs(res, "get");
                        world = extractBukkitWorld(mvwRef);
                        dirty = true;
                    }
                }
            } else if (world == null) {
                Object loadedOpt = wm.getClass().getMethod("getLoadedWorld", String.class).invoke(wm, worldName);
                if (isOptionDefined(loadedOpt)) {
                    mvwRef = unwrapOption(loadedOpt);
                    world = extractBukkitWorld(mvwRef);
                }
            }
        } else {
            Object loadedOpt = wm.getClass().getMethod("getLoadedWorld", String.class).invoke(wm, worldName);
            if (isOptionDefined(loadedOpt)) {
                mvwRef = unwrapOption(loadedOpt);
            }
        }

        if (mvwRef != null && world != null) {
            configureMultiverseWorld(mvwRef, null, generatorId);
            dirty = true;
        }
        if (dirty) {
            try {
                invokeNoArgs(wm, "saveWorldsConfig");
            } catch (Throwable ignored) {
            }
        }
        return world;
    }

    private static Object resolveWorldManager() throws Exception {
        Class<?> apiCls = Class.forName("org.mvplugins.multiverse.core.MultiverseCoreApi");
        boolean loaded = Boolean.TRUE.equals(apiCls.getMethod("isLoaded").invoke(null));
        if (!loaded) {
            return null;
        }
        Object api = apiCls.getMethod("get").invoke(null);
        return api != null ? api.getClass().getMethod("getWorldManager").invoke(api) : null;
    }

    private static void invokeUnloadAndRemove(Object wm, Object loadedMv, boolean save) {
        try {
            Class<?> unloadCls = Class.forName("org.mvplugins.multiverse.core.world.options.UnloadWorldOptions");
            Object unloadOpts = findSingleArgStatic(unloadCls, "world", loadedMv);
            unloadOpts = invokeFluent(unloadOpts, "unloadBukkitWorld", boolean.class, true);
            unloadOpts = invokeFluent(unloadOpts, "saveBukkitWorld", boolean.class, save);
            invokeSingleArg(wm, "unloadWorld", unloadOpts);
        } catch (Throwable ignored) {
        }
        invokeRemoveOnly(wm, loadedMv, save);
    }

    private static void invokeRemoveOnly(Object wm, Object mvWorld, boolean save) {
        try {
            Class<?> removeCls = Class.forName("org.mvplugins.multiverse.core.world.options.RemoveWorldOptions");
            Object removeOpts = findSingleArgStatic(removeCls, "world", mvWorld);
            removeOpts = invokeFluent(removeOpts, "unloadBukkitWorld", boolean.class, save);
            removeOpts = invokeFluent(removeOpts, "saveBukkitWorld", boolean.class, save);
            invokeSingleArg(wm, "removeWorld", removeOpts);
        } catch (Throwable ignored) {
        }
    }

    private static void configureMultiverseWorld(Object mvw, Location dockingSpawn, String generatorId) {
        if (mvw == null) {
            return;
        }
        trySet(mvw, "setHidden", boolean.class, true);
        trySet(mvw, "setDifficulty", Difficulty.class, Difficulty.PEACEFUL);
        trySet(mvw, "setPvp", boolean.class, false);
        trySet(mvw, "setAllowWeather", boolean.class, false);
        trySet(mvw, "setAdjustSpawn", boolean.class, false);
        trySet(mvw, "setAllowAdvancementGrant", boolean.class, false);
        trySet(mvw, "setAutoLoad", boolean.class, true);
        trySet(mvw, "setBedRespawn", boolean.class, false);
        trySet(mvw, "setAnchorSpawn", boolean.class, false);
        trySet(mvw, "setKeepSpawnInMemory", boolean.class, false);
        trySet(mvw, "setAutoHeal", boolean.class, true);
        trySet(mvw, "setHunger", boolean.class, false);
        if (dockingSpawn != null) {
            trySet(mvw, "setSpawnLocation", Location.class, dockingSpawn);
        }
        if (generatorId != null && !generatorId.isBlank()) {
            try {
                Object curGen = invokeNoArgs(mvw, "getGenerator");
                if (curGen == null || !generatorId.equalsIgnoreCase(String.valueOf(curGen))) {
                    Object handle = invokeNoArgs(mvw, "getStringPropertyHandle");
                    if (handle != null) {
                        handle.getClass().getMethod("setPropertyString", String.class, String.class)
                                .invoke(handle, "generator", generatorId);
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        try {
            Object spawnCfg = invokeNoArgs(mvw, "getEntitySpawnConfig");
            if (spawnCfg != null) {
                Method getCat = spawnCfg.getClass().getMethod("getSpawnCategoryConfig", SpawnCategory.class);
                boolean changed = false;
                for (SpawnCategory cat : SpawnCategory.values()) {
                    Object scc = getCat.invoke(spawnCfg, cat);
                    if (scc == null) {
                        continue;
                    }
                    boolean want = (cat == SpawnCategory.MISC);
                    boolean cur = Boolean.TRUE.equals(invokeNoArgs(scc, "isSpawn"));
                    if (cur != want) {
                        trySet(scc, "setSpawn", boolean.class, want);
                        changed = true;
                    }
                }
                if (changed) {
                    invokeNoArgs(spawnCfg, "applyConfigToWorld");
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private static boolean hasExistingOrbitDataOnDisk(String mainSurvivalWorldName, String worldName) {
        try {
            File container = Bukkit.getWorldContainer();
            if (container == null) {
                return false;
            }
            String mainName = (mainSurvivalWorldName != null && !mainSurvivalWorldName.isBlank())
                    ? mainSurvivalWorldName : "world";
            Path root = container.toPath();
            Path modernDim = root.resolve(mainName).resolve("dimensions").resolve("minecraft")
                    .resolve(worldName.toLowerCase(Locale.ROOT));
            if (Files.isDirectory(modernDim.resolve("region")) || Files.isDirectory(modernDim.resolve("data"))) {
                return true;
            }
            Path legacyDir = root.resolve(worldName);
            return Files.isDirectory(legacyDir.resolve("region"))
                    || Files.isDirectory(legacyDir.resolve("DIM1").resolve("region"))
                    || Files.isRegularFile(legacyDir.resolve("level.dat"));
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static World extractBukkitWorld(Object mvw) {
        if (mvw == null) {
            return null;
        }
        try {
            Object opt = invokeNoArgs(mvw, "getBukkitWorld");
            if (opt == null) {
                return null;
            }
            if (opt instanceof World w) {
                return w;
            }
            Object raw = invokeNoArgs(opt, "getOrNull");
            return raw instanceof World w ? w : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static boolean isOptionDefined(Object opt) {
        if (opt == null) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(invokeNoArgs(opt, "isDefined"));
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static Object unwrapOption(Object opt) throws Exception {
        return invokeNoArgs(opt, "get");
    }

    private static boolean isAttemptSuccess(Object attempt) {
        if (attempt == null) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(invokeNoArgs(attempt, "isSuccess"));
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static Object invokeNoArgs(Object target, String name) throws Exception {
        return target.getClass().getMethod(name).invoke(target);
    }

    private static Object invokeFluent(Object target, String name, Class<?> paramType, Object arg) throws Exception {
        return target.getClass().getMethod(name, paramType).invoke(target, arg);
    }

    private static Object invokeSingleArg(Object target, String name, Object arg) throws Exception {
        for (Method m : target.getClass().getMethods()) {
            if (m.getName().equals(name) && m.getParameterCount() == 1
                    && (arg == null || m.getParameterTypes()[0].isInstance(arg))) {
                return m.invoke(target, arg);
            }
        }
        throw new NoSuchMethodException(target.getClass().getName() + "#" + name);
    }

    private static Object findSingleArgStatic(Class<?> cls, String name, Object arg) throws Exception {
        for (Method m : cls.getMethods()) {
            if (m.getName().equals(name) && m.getParameterCount() == 1
                    && (arg == null || m.getParameterTypes()[0].isInstance(arg))) {
                return m.invoke(null, arg);
            }
        }
        throw new NoSuchMethodException(cls.getName() + "#" + name);
    }

    private static void trySet(Object target, String name, Class<?> paramType, Object arg) {
        try {
            target.getClass().getMethod(name, paramType).invoke(target, arg);
        } catch (Throwable ignored) {
        }
    }
}
