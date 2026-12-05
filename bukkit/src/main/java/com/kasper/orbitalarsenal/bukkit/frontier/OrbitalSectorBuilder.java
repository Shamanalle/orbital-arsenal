package com.kasper.orbitalarsenal.bukkit.frontier;

import com.kasper.orbitalarsenal.bukkit.OrbitalArsenalPlugin;
import com.kasper.orbitalarsenal.common.frontier.SpaceFrontierField;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

/**
 * Asynchronous, tick-throttled procedural builder for the inner Orbital Hub sector ({@code 800x800}):
 * <ul>
 *   <li>Three-deck configurable Orbital Station ({@code (0, 140, 0)}) with Docking Bay, Drop Pod Bay,
 *       Cargo Terminal, Atlas Terminal, East EVA Airlock, Lower Helios Reactor &amp; Astro-Forge Deck,
 *       and Upper Command Bridge with Hologlobe;</li>
 *   <li>Colossal planetary vista: Ringed Giant Saturn ({@code (0, 196, -310)}), icy moon Europa,
 *       and volcanic moonlet Io;</li>
 *   <li>9 explorable orbital mega-landmarks (Great Crystal Geode, Crater-7 Drill Base, Kryos Ice Comet,
 *       Void Shard Anomaly, Apollo EVA Proving Ground, Eden-9 Biodome, Zarya Cruiser Wreck,
 *       Echo Monolith Temple, Mirror Observatory);</li>
 *   <li>60 procedural belt asteroids (16 meteorite shard druses), 10 Apollo EVA race rings,
 *       and 18 gravity catapult / outer Frontier gateway coordinates.</li>
 * </ul>
 */
public final class OrbitalSectorBuilder {

    public static final int ORBIT_BUILD_VERSION = 6;
    public static final int BLOCKS_PER_TICK = 4000;
    public static final String HUB_REGION_ID = "space_orbit_hub";
    public static final int HUB_PROTECT_RADIUS = 385;

    public static final int STATION_X = 0;
    public static final int STATION_Y = 140;
    public static final int STATION_Z = 0;

    // Main Deck (Y = 140)
    public static final double DOCKING_SPAWN_X = 0.5;
    public static final double DOCKING_SPAWN_Y = 140.0;
    public static final double DOCKING_SPAWN_Z = 16.5;
    public static final float DOCKING_SPAWN_YAW = 180.0f;

    public static final double AIRLOCK_RETURN_X = 14.5;
    public static final double AIRLOCK_RETURN_Y = 140.0;
    public static final double AIRLOCK_RETURN_Z = 0.5;
    public static final float AIRLOCK_RETURN_YAW = -90.0f;

    public static final double CONSOLE_DISPLAY_X = 0.5;
    public static final double CONSOLE_DISPLAY_Y = 142.35;
    public static final double CONSOLE_DISPLAY_Z = 22.05;

    public static final double AIRLOCK_SIGN_X = 16.45;
    public static final double AIRLOCK_SIGN_Y = 143.15;
    public static final double AIRLOCK_SIGN_Z = 0.5;

    public static final double TRANSIT_SIGN_X = -10.15;
    public static final double TRANSIT_SIGN_Y = 142.35;
    public static final double TRANSIT_SIGN_Z = 0.5;

    public static final double ATLAS_TERMINAL_X = 3.5;
    public static final double ATLAS_TERMINAL_Y = 140.0;
    public static final double ATLAS_TERMINAL_Z = 12.5;

    public static final double CARGO_TERMINAL_X = 0.5;
    public static final double CARGO_TERMINAL_Y = 140.0;
    public static final double CARGO_TERMINAL_Z = -22.5;

    // Lower Engineering Deck (Y = 132)
    public static final double REACTOR_CORE_X = -8.5;
    public static final double REACTOR_CORE_Y = 133.75;
    public static final double REACTOR_CORE_Z = 10.5;

    public static final double ASTRO_FORGE_X = -8.5;
    public static final double ASTRO_FORGE_Y = 132.0;
    public static final double ASTRO_FORGE_Z = 0.5;

    // Upper Command Bridge (Y = 146)
    public static final double HOLOGLOBE_X = 0.5;
    public static final double HOLOGLOBE_Y = 147.55;
    public static final double HOLOGLOBE_Z = -15.5;

    public static final double BRIDGE_CONSOLE_X = 0.5;
    public static final double BRIDGE_CONSOLE_Y = 146.0;
    public static final double BRIDGE_CONSOLE_Z = -19.5;

    // Planetary Vista
    public static final int SATURN_X = 0;
    public static final int SATURN_Y = 196;
    public static final int SATURN_Z = -310;

    public static final int EUROPA_X = -245;
    public static final int EUROPA_Y = 194;
    public static final int EUROPA_Z = -175;

    public static final int IO_X = 235;
    public static final int IO_Y = 178;
    public static final int IO_Z = 190;

    // Inner-ring Mega-Landmarks (1..5)
    public static final int GEODE_X = 95;
    public static final int GEODE_Y = 146;
    public static final int GEODE_Z = -68;
    public static final double GEODE_CORE_X = 95.5;
    public static final double GEODE_CORE_Y = 140.0;
    public static final double GEODE_CORE_Z = -67.5;

    public static final int CRATER7_X = -118;
    public static final int CRATER7_Y = 138;
    public static final int CRATER7_Z = -82;
    public static final double DRILL_BEAM_X = -117.5;
    public static final double DRILL_BEAM_TOP_Y = 158.5;
    public static final double DRILL_BEAM_BOTTOM_Y = 135.5;
    public static final double DRILL_BEAM_Z = -81.5;
    public static final double DRILL_CONSOLE_X = -113.5;
    public static final double DRILL_CONSOLE_Y = 148.0;
    public static final double DRILL_CONSOLE_Z = -81.5;

    public static final int KRYOS_X = -96;
    public static final int KRYOS_Y = 158;
    public static final int KRYOS_Z = 108;
    public static final double CRYO_BEACON_X = -98.5;
    public static final double CRYO_BEACON_Y = 173.0;
    public static final double CRYO_BEACON_Z = 108.5;
    public static final double PROBE_CONSOLE_X = -92.5;
    public static final double PROBE_CONSOLE_Y = 173.0;
    public static final double PROBE_CONSOLE_Z = 108.5;

    public static final int VOID_ANOMALY_X = 116;
    public static final int VOID_ANOMALY_Y = 156;
    public static final int VOID_ANOMALY_Z = 102;
    public static final double ANOMALY_CORE_X = 116.5;
    public static final double ANOMALY_CORE_Y = 156.5;
    public static final double ANOMALY_CORE_Z = 102.5;
    public static final double ANOMALY_CONSOLE_X = 112.5;
    public static final double ANOMALY_CONSOLE_Y = 155.0;
    public static final double ANOMALY_CONSOLE_Z = 111.5;

    public static final int APOLLO_X = 155;
    public static final int APOLLO_Y = 144;
    public static final int APOLLO_Z = 6;
    public static final double APOLLO_FINISH_X = 146.5;
    public static final double APOLLO_FINISH_Y = 148.5;
    public static final double APOLLO_FINISH_Z = 6.5;
    public static final double APOLLO_BOARD_X = 162.45;
    public static final double APOLLO_BOARD_Y = 147.6;
    public static final double APOLLO_BOARD_Z = 6.5;
    public static final double APOLLO_RETURN_CONSOLE_X = 161.5;
    public static final double APOLLO_RETURN_CONSOLE_Y = 145.0;
    public static final double APOLLO_RETURN_CONSOLE_Z = 10.5;

    // Deep-hub Mega-Landmarks (6..9)
    public static final int EDEN_X = -215;
    public static final int EDEN_Y = 148;
    public static final int EDEN_Z = 22;
    public static final double EDEN_CONSOLE_X = -214.5;
    public static final double EDEN_CONSOLE_Y = 148.0;
    public static final double EDEN_CONSOLE_Z = 30.5;

    public static final int ZARYA_X = 215;
    public static final int ZARYA_Y = 160;
    public static final int ZARYA_Z = -145;
    public static final double ZARYA_BREAKER1_X = 206.5;
    public static final double ZARYA_BREAKER1_Y = 158.0;
    public static final double ZARYA_BREAKER1_Z = -146.5;
    public static final double ZARYA_BREAKER2_X = 228.5;
    public static final double ZARYA_BREAKER2_Y = 158.0;
    public static final double ZARYA_BREAKER2_Z = -144.5;
    public static final double ZARYA_VAULT_X = 198.5;
    public static final double ZARYA_VAULT_Y = 158.0;
    public static final double ZARYA_VAULT_Z = -144.5;
    public static final double ZARYA_ENGINE_X = 238.5;
    public static final double ZARYA_ENGINE_Y = 160.5;
    public static final double ZARYA_ENGINE_Z = -144.5;

    public static final int ECHO_X = 18;
    public static final int ECHO_Y = 174;
    public static final int ECHO_Z = 238;
    public static final double ECHO_MONOLITH_X = 18.5;
    public static final double ECHO_MONOLITH_Y = 179.5;
    public static final double ECHO_MONOLITH_Z = 238.5;
    public static final double ECHO_ALTAR_X = 18.5;
    public static final double ECHO_ALTAR_Y = 175.0;
    public static final double ECHO_ALTAR_Z = 233.5;

    public static final int MIRROR_X = -168;
    public static final int MIRROR_Y = 176;
    public static final int MIRROR_Z = -210;
    public static final double MIRROR_EYEPIECE_X = -171.5;
    public static final double MIRROR_EYEPIECE_Y = 177.0;
    public static final double MIRROR_EYEPIECE_Z = -206.5;

    public static final int ASTEROID_COUNT = 60;
    public static final int BELT_DRUSE_COUNT = 16;

    private static final long BELT_SEED = 0x4F5242495442454CL;

    private static final long COORD_OFFSET_XZ = 1_048_576L;
    private static final long COORD_OFFSET_Y = 1_024L;
    private static final long MASK_21 = (1L << 21) - 1L;
    private static final long MASK_12 = (1L << 12) - 1L;

    public record AsteroidSpec(String id, int x, int y, int z, int radius) {
        public Location toLocation(World world) {
            return new Location(world, x + 0.5, y, z + 0.5);
        }
    }

    public record PoiNodeSpec(String id, int x, int y, int z, String label) {
        public int blockX() { return x; }
        public int blockY() { return y; }
        public int blockZ() { return z; }

        public int nodeIndex() {
            if (id == null) {
                return 0;
            }
            return switch (id) {
                case "geode_res_1", "kryos_box_1" -> 1;
                case "geode_res_2", "kryos_box_2" -> 2;
                case "geode_res_3", "kryos_box_3" -> 3;
                case "echo_obelisk_gold" -> 0;
                case "echo_obelisk_cyan" -> 1;
                case "echo_obelisk_emerald" -> 2;
                case "echo_obelisk_amethyst" -> 3;
                default -> 0;
            };
        }

        public Location toLocation(World world) {
            return new Location(world, x + 0.5, y, z + 0.5);
        }
    }

    public record BoostRingSpec(int index, double x, double y, double z, double dirX, double dirY, double dirZ) {
        public int blockX() { return (int) Math.floor(x); }
        public int blockY() { return (int) Math.floor(y); }
        public int blockZ() { return (int) Math.floor(z); }
        public boolean planeZY() { return Math.abs(dirX) >= Math.abs(dirZ); }
        public Location toCenterLocation(World world) {
            return new Location(world, x, y, z);
        }
    }

    public record CatapultSpec(
            String id,
            double x,
            double y,
            double z,
            double targetX,
            double targetY,
            double targetZ,
            String label
    ) {
        public int blockX() { return (int) Math.floor(x); }
        public int blockY() { return (int) Math.floor(y); }
        public int blockZ() { return (int) Math.floor(z); }

        public double corridorLength() {
            double dx = targetX - x;
            double dy = targetY - y;
            double dz = targetZ - z;
            return Math.max(0.001, Math.sqrt(dx * dx + dy * dy + dz * dz));
        }

        public double dirX() { return (targetX - x) / corridorLength(); }
        public double dirY() { return (targetY - y) / corridorLength(); }
        public double dirZ() { return (targetZ - z) / corridorLength(); }
        public boolean planeZY() { return Math.abs(dirX()) >= Math.abs(dirZ()); }

        public Location toCenterLocation(World world) {
            return new Location(world, x, y, z);
        }

        public boolean isFrontierGateway() {
            return id != null && id.startsWith("cat_frontier_");
        }

        public boolean targetsStation() {
            return id != null && id.endsWith("_st");
        }
    }

    public record DropPodBaySpec(int podNumber, double x, double y, double z, float yawDeg) {
        public int index() { return podNumber; }
        public float yaw() { return yawDeg; }

        public Location toLocation(World world) {
            return new Location(world, x, y, z, yawDeg, 0.0f);
        }
    }

    /**
     * Full procedural metadata for a hub belt asteroid (including meteorite druse coordinates).
     */
    public record AsteroidPlacement(
            int index,
            int cx,
            int cy,
            int cz,
            int radius,
            double scaleX,
            double scaleY,
            double scaleZ,
            long seed,
            boolean hasDruse,
            String nodeId,
            int druseX,
            int druseY,
            int druseZ,
            int minShards,
            int maxShards,
            boolean geodeCore
    ) {
        public Location toDruseLocation(World world) {
            return new Location(world, druseX + 0.5, druseY, druseZ + 0.5);
        }

        public AsteroidSpec toSpec() {
            return new AsteroidSpec(
                    nodeId != null ? nodeId : ("belt_asteroid_" + index),
                    cx,
                    cy,
                    cz,
                    radius
            );
        }
    }

    private static final List<DropPodBaySpec> DROP_POD_BAYS = List.of(
            new DropPodBaySpec(1, -4.5, 139.2, -18.5, 0.0f),
            new DropPodBaySpec(2, 5.5, 139.2, -18.5, 0.0f)
    );

    private static final List<PoiNodeSpec> GEODE_RESONATORS = List.of(
            new PoiNodeSpec("geode_res_1", 95, 140, -76, "Resonator I · Note C"),
            new PoiNodeSpec("geode_res_2", 103, 140, -68, "Resonator II · Note E"),
            new PoiNodeSpec("geode_res_3", 97, 140, -60, "Resonator III · Note G")
    );

    private static final List<PoiNodeSpec> KRYOS_BLACK_BOXES = List.of(
            new PoiNodeSpec("kryos_box_1", -89, 157, 101, "Black Box #1 · Entry Telemetry"),
            new PoiNodeSpec("kryos_box_2", -96, 157, 108, "Black Box #2 · Crystal Grotto"),
            new PoiNodeSpec("kryos_box_3", -96, 157, 116, "Black Box #3 · Southern Rift")
    );

    private static final List<PoiNodeSpec> ECHO_OBELISKS = List.of(
            new PoiNodeSpec("echo_obelisk_gold", 18, 175, 229, "Gold Obelisk · Note C"),
            new PoiNodeSpec("echo_obelisk_cyan", 27, 175, 238, "Cyan Obelisk · Note E"),
            new PoiNodeSpec("echo_obelisk_emerald", 18, 175, 247, "Emerald Obelisk · Note G"),
            new PoiNodeSpec("echo_obelisk_amethyst", 9, 175, 238, "Amethyst Obelisk · Note B")
    );

    private static final List<BoostRingSpec> RACE_RINGS = buildRaceRingSpecs();
    private static final List<CatapultSpec> CATAPULTS = buildCatapultSpecs();
    private static final List<AsteroidPlacement> ASTEROID_PLACEMENTS = generateAsteroidPlacements(CATAPULTS);
    private static final List<AsteroidSpec> ASTEROIDS = buildPublicAsteroidSpecs(ASTEROID_PLACEMENTS);
    private static final List<AsteroidPlacement> FEATURED_METEOR_NODES = buildHarvestableNodes(ASTEROID_PLACEMENTS);

    private final OrbitalArsenalPlugin plugin;
    private final AtomicBoolean building = new AtomicBoolean(false);
    private volatile BukkitTask activeTask;

    public OrbitalSectorBuilder(OrbitalArsenalPlugin plugin) {
        this.plugin = plugin;
    }

    public static List<DropPodBaySpec> getDropPodBays() {
        return DROP_POD_BAYS;
    }

    public static List<PoiNodeSpec> getGeodeResonators() {
        return GEODE_RESONATORS;
    }

    public static List<PoiNodeSpec> getKryosBlackBoxes() {
        return KRYOS_BLACK_BOXES;
    }

    public static List<PoiNodeSpec> getEchoObelisks() {
        return ECHO_OBELISKS;
    }

    public static List<BoostRingSpec> getRaceRings() {
        return RACE_RINGS;
    }

    public static List<CatapultSpec> getCatapults() {
        return CATAPULTS;
    }

    public static List<AsteroidSpec> getAsteroids() {
        return ASTEROIDS;
    }

    public static List<AsteroidPlacement> getFeaturedMeteorNodes() {
        return FEATURED_METEOR_NODES;
    }

    public boolean isBuilding() {
        return building.get();
    }

    public void cancelBuild() {
        BukkitTask task = this.activeTask;
        this.activeTask = null;
        if (task != null) {
            try {
                task.cancel();
            } catch (Throwable ignored) {
            }
        }
        building.set(false);
    }

    public void buildSector(World world, boolean clearBeforeBuild, Runnable onComplete) {
        if (world == null) {
            return;
        }
        if (!building.compareAndSet(false, true)) {
            return;
        }

        String station = plugin != null ? plugin.getStationName() : "Vanguard-1";
        if (plugin != null) {
            plugin.getLogger().info("[SpaceOrbit] Generating orbital hub blueprint v" + ORBIT_BUILD_VERSION
                    + " (" + station + " station, planetary vista, 9 mega-landmarks, "
                    + ASTEROID_PLACEMENTS.size() + " belt asteroids, "
                    + RACE_RINGS.size() + " EVA race rings, " + CATAPULTS.size() + " catapults)...");
        }
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                Blueprint blueprint = compileBlueprint(clearBeforeBuild);
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (!plugin.isEnabled()) {
                        building.set(false);
                        return;
                    }
                    pasteBlueprintThrottled(world, blueprint, onComplete);
                });
            } catch (Throwable ex) {
                building.set(false);
                plugin.getLogger().log(Level.SEVERE, "[SpaceOrbit] Failed to compile orbital sector blueprint", ex);
            }
        });
    }

    public static void applyWorldGuardFlags(Plugin plugin, World orbitWorld) {
        if (plugin instanceof OrbitalArsenalPlugin oa && orbitWorld != null) {
            oa.getRegionProtectionAdapter().applyOrbitWorldFlags(plugin, orbitWorld, HUB_PROTECT_RADIUS);
        }
    }

    private void pasteBlueprintThrottled(World world, Blueprint bp, Runnable onComplete) {
        int paletteSize = bp.palette.length;
        BlockData[] resolved = new BlockData[paletteSize];
        boolean[] attachable = new boolean[paletteSize];
        boolean[] physicsRequired = new boolean[paletteSize];

        for (int i = 0; i < paletteSize; i++) {
            String raw = bp.palette[i];
            attachable[i] = isSecondPassBlock(raw);
            physicsRequired[i] = needsPhysicsUpdate(raw);
            try {
                resolved[i] = Bukkit.createBlockData(raw);
            } catch (IllegalArgumentException ex) {
                plugin.getLogger().warning("[SpaceOrbit] Invalid BlockData in blueprint: " + raw);
                resolved[i] = Bukkit.createBlockData(Material.POLISHED_DEEPSLATE);
            }
        }

        final int total = bp.count;
        final int[] pass = {0};
        final int[] cursor = {0};
        final int[] placed = {0};

        plugin.getLogger().info("[SpaceOrbit] Pasting orbital hub v" + ORBIT_BUILD_VERSION + ": "
                + total + " block operations (up to " + BLOCKS_PER_TICK + " blocks/tick)...");

        this.activeTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            try {
                if (!plugin.isEnabled()) {
                    cancelBuild();
                    return;
                }
                int opsThisTick = 0;
                while (opsThisTick < BLOCKS_PER_TICK && cursor[0] < total) {
                    int idx = cursor[0]++;
                    int pid = bp.palIds[idx] & 0xFFFF;
                    boolean second = attachable[pid];
                    if ((pass[0] == 0 && second) || (pass[0] == 1 && !second)) {
                        continue;
                    }
                    int wx = bp.xs[idx];
                    int wy = bp.ys[idx];
                    int wz = bp.zs[idx];
                    if (wy < world.getMinHeight() || wy >= world.getMaxHeight()) {
                        continue;
                    }
                    Chunk ch = world.getChunkAt(wx >> 4, wz >> 4);
                    if (!ch.isLoaded()) {
                        ch.load(true);
                    }
                    Block block = ch.getBlock(wx & 15, wy, wz & 15);
                    block.setBlockData(resolved[pid], physicsRequired[pid]);
                    opsThisTick++;
                    placed[0]++;
                }

                if (cursor[0] >= total) {
                    if (pass[0] == 0) {
                        pass[0] = 1;
                        cursor[0] = 0;
                    } else {
                        cancelBuild();
                        applyWorldGuardFlags(plugin, world);
                        try {
                            world.save();
                        } catch (Throwable ignored) {
                        }
                        plugin.getLogger().info("[SpaceOrbit] Orbital hub '" + plugin.getStationName()
                                + "' v" + ORBIT_BUILD_VERSION + " built (" + placed[0] + " blocks, 9 landmarks, "
                                + ASTEROID_PLACEMENTS.size() + " asteroids, " + RACE_RINGS.size()
                                + " Apollo rings, " + CATAPULTS.size() + " catapults).");
                        if (onComplete != null) {
                            onComplete.run();
                        }
                    }
                }
            } catch (Throwable ex) {
                cancelBuild();
                plugin.getLogger().log(Level.SEVERE, "[SpaceOrbit] Error during throttled orbital sector build", ex);
            }
        }, 1L, 1L);
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // Full 3D Blueprint Compilation (800x800 Orbital Hub)
    // ═══════════════════════════════════════════════════════════════════════════

    private static Blueprint compileBlueprint(boolean clearExistingSector) {
        VoxelCanvas canvas = new VoxelCanvas();

        if (clearExistingSector) {
            clearPreviousStructures(canvas);
        }

        // 1. Three-deck Orbital Station
        buildCentralObservationRotunda(canvas);
        buildDockingBayWing(canvas);
        buildDropPodReturnBay(canvas);
        buildWestSolarWing(canvas);
        buildEastAirlockAndSolarWing(canvas);
        buildLowerReactorDeck(canvas);
        buildUpperCommandBridge(canvas);
        carveStationDoorways(canvas);

        // 2. Planetary Vista (Saturn R=24 + rings 35..64, Europa R=12, Io R=10)
        buildSaturnVista(canvas, SATURN_X, SATURN_Y, SATURN_Z, 24.0, 21.8, 35.0, 64.0, 47.5, 51.2, false);
        buildEuropaMoon(canvas, EUROPA_X, EUROPA_Y, EUROPA_Z, 12.0, 9.8, false);
        buildIoMoonlet(canvas, IO_X, IO_Y, IO_Z, 10.0, 7.8, false);

        // 3. Inner-ring Mega-Landmarks (1..5)
        buildGreatCrystalGeode(canvas);
        buildCrater7MiningBase(canvas);
        buildKryosIceComet(canvas);
        buildVoidShardAnomaly(canvas);
        buildApolloProvingGround(canvas);

        // 4. Deep-hub Mega-Landmarks (6..9)
        buildEden9Biodome(canvas);
        buildZaryaCruiserWreck(canvas);
        buildEchoMonolithTemple(canvas);
        buildMirrorObservatory(canvas);

        // 5. 60 Belt Asteroids (16 meteorite druses) + 10 Apollo EVA Race Rings
        for (AsteroidPlacement asteroid : ASTEROID_PLACEMENTS) {
            buildAsteroid(canvas, asteroid);
        }
        buildEvaRaceRings(canvas);

        return canvas.bake();
    }

    private static void clearPreviousStructures(VoxelCanvas c) {
        // Station envelope
        clearBox(c, -16, 129, -25, 18, 157, 25);
        clearBox(c, -36, 138, -13, -16, 145, 13);
        clearBox(c, 17, 138, -13, 36, 145, 13);

        // Planetary vista shells
        buildSaturnVista(c, SATURN_X, SATURN_Y, SATURN_Z, 24.0, 21.8, 35.0, 64.0, 47.5, 51.2, true);
        buildEuropaMoon(c, EUROPA_X, EUROPA_Y, EUROPA_Z, 12.0, 9.8, true);
        buildIoMoonlet(c, IO_X, IO_Y, IO_Z, 10.0, 7.8, true);

        // Current belt asteroids and race rings
        for (AsteroidPlacement a : ASTEROID_PLACEMENTS) {
            int limX = (int) Math.ceil(a.radius * a.scaleX * 1.45) + 1;
            int limY = (int) Math.ceil(a.radius * a.scaleY * 1.45) + 2;
            int limZ = (int) Math.ceil(a.radius * a.scaleZ * 1.45) + 1;
            for (int dx = -limX; dx <= limX; dx++) {
                for (int dy = -limY; dy <= limY; dy++) {
                    for (int dz = -limZ; dz <= limZ; dz++) {
                        if (isInsideAsteroid(dx, dy, dz, a.radius, a.scaleX, a.scaleY, a.scaleZ, a.seed)) {
                            c.set(a.cx + dx, a.cy + dy, a.cz + dz, "minecraft:air");
                        }
                    }
                }
            }
            if (a.hasDruse) {
                int topY = a.druseY - 1;
                for (int px = -1; px <= 1; px++) {
                    for (int pz = -1; pz <= 1; pz++) {
                        if (Math.abs(px) + Math.abs(pz) <= 1) {
                            c.set(a.druseX + px, topY, a.druseZ + pz, "minecraft:air");
                            c.set(a.druseX + px, topY + 1, a.druseZ + pz, "minecraft:air");
                        }
                    }
                }
            }
        }
        for (BoostRingSpec ring : RACE_RINGS) {
            int rx = ring.blockX();
            int ry = ring.blockY();
            int rz = ring.blockZ();
            clearBox(c, rx - 3, ry - 3, rz - 3, rx + 3, ry + 3, rz + 3);
        }
    }

    private static void clearBox(VoxelCanvas c, int x1, int y1, int z1, int x2, int y2, int z2) {
        for (int x = x1; x <= x2; x++) {
            for (int y = y1; y <= y2; y++) {
                for (int z = z1; z <= z2; z++) {
                    c.set(x, y, z, "minecraft:air");
                }
            }
        }
    }

    // ─────────────────────────────────────────────────────────────────────
    // 1. Three-Deck Orbital Station
    // ─────────────────────────────────────────────────────────────────────

    private static void buildCentralObservationRotunda(VoxelCanvas c) {
        final double outerR = 11.2;
        final double wallInnerR = 9.75;

        for (int dx = -12; dx <= 12; dx++) {
            for (int dz = -12; dz <= 12; dz++) {
                double r = Math.hypot(dx, dz);
                if (r > outerR) {
                    continue;
                }
                int absX = Math.abs(dx);
                int absZ = Math.abs(dz);
                boolean isCardinal = (dx == 0 || dz == 0);
                boolean isDiagonal = (absX == absZ);
                boolean isOctantRib = isCardinal || isDiagonal;

                if (r <= wallInnerR) {
                    for (int y = 140; y <= 149; y++) {
                        c.set(dx, y, dz, "minecraft:air");
                    }
                }

                if (r > 4.55) {
                    String subMat;
                    if (r <= 5.55) {
                        subMat = isOctantRib ? "minecraft:sea_lantern" : "minecraft:polished_deepslate";
                    } else if (r >= 9.75) {
                        subMat = isOctantRib ? "minecraft:waxed_cut_copper" : "minecraft:polished_deepslate";
                    } else if (isOctantRib) {
                        subMat = "minecraft:iron_block";
                    } else {
                        subMat = "minecraft:polished_deepslate";
                    }
                    c.set(dx, 138, dz, subMat);
                } else {
                    c.set(dx, 138, dz, "minecraft:air");
                }

                String floorMat;
                if (dx == 0 && dz == 0) {
                    floorMat = "minecraft:sea_lantern";
                } else if (r <= 1.5) {
                    floorMat = "minecraft:cyan_stained_glass";
                } else if (r <= 4.55) {
                    floorMat = (isCardinal || isDiagonal)
                            ? "minecraft:light_blue_stained_glass"
                            : "minecraft:glass";
                } else if (r <= 5.55) {
                    floorMat = (((absX + absZ) & 1) == 0)
                            ? "minecraft:sea_lantern"
                            : "minecraft:polished_deepslate";
                } else if (r <= 9.6) {
                    if (absX <= 1 || absZ <= 1) {
                        if (isCardinal && (((absX + absZ) % 2) == 0)) {
                            floorMat = "minecraft:sea_lantern";
                        } else if (absX == 1 || absZ == 1) {
                            floorMat = "minecraft:iron_block";
                        } else {
                            floorMat = "minecraft:smooth_quartz";
                        }
                    } else if (isDiagonal) {
                        floorMat = "minecraft:waxed_cut_copper";
                    } else {
                        floorMat = (((dx + dz) & 1) == 0)
                                ? "minecraft:polished_deepslate"
                                : "minecraft:smooth_quartz";
                    }
                } else {
                    floorMat = isOctantRib ? "minecraft:waxed_cut_copper" : "minecraft:polished_deepslate";
                }
                c.set(dx, 139, dz, floorMat);

                if (r > wallInnerR) {
                    boolean heavyColumn = (Math.abs(absX - absZ) <= 1)
                            || (absX == 3 && dz > 0)
                            || (absX == 4 && dz < 0)
                            || (absZ == 3 && absX > 8);

                    c.set(dx, 140, dz, heavyColumn ? "minecraft:waxed_cut_copper" : "minecraft:polished_deepslate");
                    for (int y = 141; y <= 143; y++) {
                        if (heavyColumn) {
                            c.set(dx, y, dz, (y == 142) ? "minecraft:iron_block" : "minecraft:polished_deepslate");
                        } else {
                            c.set(dx, y, dz, (y == 142) ? "minecraft:glass" : "minecraft:light_blue_stained_glass");
                        }
                    }
                    c.set(dx, 144, dz, isOctantRib
                            ? "minecraft:sea_lantern"
                            : (heavyColumn ? "minecraft:waxed_cut_copper" : "minecraft:polished_deepslate"));
                }
            }
        }

        int[][] domeHeight = new int[25][25];
        for (int dx = -12; dx <= 12; dx++) {
            for (int dz = -12; dz <= 12; dz++) {
                double r = Math.hypot(dx, dz);
                if (r > outerR) {
                    domeHeight[dx + 12][dz + 12] = -1;
                } else {
                    double norm = Math.min(1.0, r / outerR);
                    double h = 144.3 + 5.75 * Math.sqrt(Math.max(0.0, 1.0 - norm * norm));
                    domeHeight[dx + 12][dz + 12] = Math.min(150, Math.max(145, (int) Math.round(h)));
                }
            }
        }

        for (int dx = -11; dx <= 11; dx++) {
            for (int dz = -11; dz <= 11; dz++) {
                int yTop = domeHeight[dx + 12][dz + 12];
                if (yTop < 0) {
                    continue;
                }
                int yMin = yTop;
                for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                    int nh = domeHeight[dx + d[0] + 12][dz + d[1] + 12];
                    if (nh >= 145 && nh < yMin) {
                        yMin = nh;
                    }
                }
                if (yMin < yTop) {
                    yMin = Math.max(145, yMin + 1);
                }
                double r = Math.hypot(dx, dz);
                boolean isRib = (dx == 0 || dz == 0 || Math.abs(dx) == Math.abs(dz));

                for (int y = yMin; y <= yTop; y++) {
                    String domeMat;
                    if (dx == 0 && dz == 0 && y == 150) {
                        domeMat = "minecraft:sea_lantern";
                    } else if ((Math.abs(dx) == 2 && dz == 0) || (dx == 0 && Math.abs(dz) == 2)) {
                        domeMat = "minecraft:sea_lantern";
                    } else if (isRib) {
                        if (y <= 146) {
                            domeMat = "minecraft:polished_deepslate";
                        } else if (y <= 148) {
                            domeMat = "minecraft:iron_block";
                        } else {
                            domeMat = "minecraft:waxed_cut_copper";
                        }
                    } else if (r >= 5.2) {
                        domeMat = "minecraft:tinted_glass";
                    } else if (r >= 2.4) {
                        domeMat = "minecraft:light_blue_stained_glass";
                    } else {
                        domeMat = "minecraft:glass";
                    }
                    c.set(dx, y, dz, domeMat);
                }
            }
        }

        int[][] diagPosts = {{6, 6}, {6, -6}, {-6, 6}, {-6, -6}};
        for (int[] p : diagPosts) {
            c.set(p[0], 139, p[1], "minecraft:sea_lantern");
            c.set(p[0], 140, p[1], "minecraft:polished_deepslate");
            c.set(p[0], 141, p[1], "minecraft:daylight_detector[inverted=true]");
        }
        int[][] lightPillars = {{9, 4}, {9, -4}, {-9, 4}, {-9, -4}, {4, 9}, {-4, 9}, {4, -9}, {-4, -9}};
        for (int[] lp : lightPillars) {
            c.set(lp[0], 140, lp[1], "minecraft:polished_deepslate");
            c.set(lp[0], 141, lp[1], "minecraft:end_rod[facing=up]");
            c.set(lp[0], 142, lp[1], "minecraft:end_rod[facing=up]");
        }

        c.set(0, 151, 0, "minecraft:waxed_copper_block");
        c.set(0, 152, 0, "minecraft:iron_block");
        c.set(0, 153, 0, "minecraft:iron_bars");
        c.set(0, 154, 0, "minecraft:end_rod[facing=up]");
        c.set(0, 155, 0, "minecraft:end_rod[facing=up]");
        c.set(0, 156, 0, "minecraft:sea_lantern");

        int[][] keelSpikes = {{7, 7}, {7, -7}, {-7, -7}};
        for (int[] k : keelSpikes) {
            c.set(k[0], 137, k[1], "minecraft:polished_deepslate");
            c.set(k[0], 136, k[1], "minecraft:waxed_cut_copper");
            c.set(k[0], 135, k[1], "minecraft:end_rod[facing=down]");
            c.set(k[0], 134, k[1], "minecraft:lightning_rod[facing=down]");
        }
    }

    private static void buildDockingBayWing(VoxelCanvas c) {
        for (int z = 10; z <= 24; z++) {
            for (int x = -6; x <= 6; x++) {
                int absX = Math.abs(x);
                boolean isSideWall = (absX == 6);
                boolean isBackWall = (z == 24);
                boolean isRib = (z == 12 || z == 16 || z == 20 || z == 24);

                if (!isSideWall && !isBackWall && z >= 11) {
                    for (int y = 140; y <= 144; y++) {
                        c.set(x, y, z, "minecraft:air");
                    }
                }

                double padDist = Math.hypot(x, z - 16.0);
                String subMat;
                if (padDist <= 2.1) {
                    subMat = "minecraft:sea_lantern";
                } else if (isSideWall || isBackWall || isRib) {
                    subMat = "minecraft:waxed_cut_copper";
                } else {
                    subMat = "minecraft:polished_deepslate";
                }
                c.set(x, 138, z, subMat);

                String floorMat;
                if (x == 0 && z == 16) {
                    floorMat = "minecraft:gold_block";
                } else if (padDist <= 1.65) {
                    floorMat = "minecraft:cyan_stained_glass";
                } else if (padDist <= 2.45) {
                    floorMat = "minecraft:polished_deepslate";
                } else if (padDist <= 3.55) {
                    floorMat = (((x + z) & 1) == 0) ? "minecraft:gold_block" : "minecraft:sea_lantern";
                } else if (absX == 4 && z >= 11 && z <= 21) {
                    floorMat = ((z & 1) == 0) ? "minecraft:sea_lantern" : "minecraft:iron_block";
                } else if (isSideWall || isBackWall) {
                    floorMat = "minecraft:polished_deepslate";
                } else {
                    floorMat = (((x + z) & 1) == 0) ? "minecraft:polished_deepslate" : "minecraft:deepslate_tiles";
                }
                c.set(x, 139, z, floorMat);

                if (isSideWall || isBackWall) {
                    boolean frame = isRib || (isBackWall && (absX >= 5 || absX == 2));
                    c.set(x, 140, z, frame ? "minecraft:waxed_cut_copper" : "minecraft:polished_deepslate");
                    for (int y = 141; y <= 143; y++) {
                        if (frame) {
                            c.set(x, y, z, (y == 142) ? "minecraft:iron_block" : "minecraft:polished_deepslate");
                        } else {
                            c.set(x, y, z, (y == 142) ? "minecraft:glass" : "minecraft:light_blue_stained_glass");
                        }
                    }
                    c.set(x, 144, z, frame ? "minecraft:waxed_cut_copper" : "minecraft:polished_deepslate");
                }

                if (absX <= 5 && z >= 11) {
                    if (absX == 5) {
                        c.set(x, 144, z, isRib ? "minecraft:sea_lantern" : "minecraft:polished_deepslate");
                        c.set(x, 145, z, "minecraft:polished_deepslate");
                    } else {
                        String roofMat;
                        if (isRib) {
                            roofMat = (x == 0) ? "minecraft:sea_lantern" : "minecraft:polished_deepslate";
                        } else if (absX <= 3) {
                            roofMat = "minecraft:tinted_glass";
                        } else {
                            roofMat = "minecraft:iron_block";
                        }
                        c.set(x, 145, z, roofMat);
                    }
                }
            }
        }

        for (int z : new int[]{12, 16, 20}) {
            c.set(-5, 140, z, "minecraft:end_rod[facing=up]");
            c.set(5, 140, z, "minecraft:end_rod[facing=up]");
        }

        // Docking dispatch console (Z = 22)
        c.set(-2, 140, 22, "minecraft:polished_deepslate");
        c.set(-1, 140, 22, "minecraft:waxed_cut_copper");
        c.set(0, 140, 22, "minecraft:sea_lantern");
        c.set(1, 140, 22, "minecraft:waxed_cut_copper");
        c.set(2, 140, 22, "minecraft:polished_deepslate");
        c.set(-1, 141, 22, "minecraft:daylight_detector[inverted=true]");
        c.set(0, 141, 22, "minecraft:daylight_detector[inverted=true]");
        c.set(1, 141, 22, "minecraft:daylight_detector[inverted=true]");

        // Orbit Atlas & Scanner terminal (3, 140, 12)
        c.set(3, 139, 12, "minecraft:sea_lantern");
        c.set(3, 140, 12, "minecraft:waxed_cut_copper");
        c.set(3, 141, 12, "minecraft:daylight_detector[inverted=true]");
    }

    private static void buildDropPodReturnBay(VoxelCanvas c) {
        for (int z = -24; z <= -10; z++) {
            for (int x = -8; x <= 8; x++) {
                int absX = Math.abs(x);
                boolean isSideWall = (absX == 8);
                boolean isBackWall = (z == -24);
                boolean isRib = (z == -12 || z == -16 || z == -20 || z == -24);

                if (!isSideWall && !isBackWall && z <= -11) {
                    for (int y = 140; y <= 144; y++) {
                        c.set(x, y, z, "minecraft:air");
                    }
                }

                c.set(x, 138, z, (isSideWall || isBackWall || isRib)
                        ? "minecraft:waxed_cut_copper"
                        : "minecraft:polished_deepslate");

                String floorMat;
                if (isSideWall || isBackWall) {
                    floorMat = "minecraft:polished_deepslate";
                } else if (x == 0 && z >= -22) {
                    floorMat = ((z & 1) == 0) ? "minecraft:sea_lantern" : "minecraft:iron_block";
                } else if (absX <= 2) {
                    floorMat = "minecraft:smooth_quartz";
                } else {
                    floorMat = (((x + z) & 1) == 0) ? "minecraft:polished_deepslate" : "minecraft:deepslate_tiles";
                }
                c.set(x, 139, z, floorMat);

                if (isSideWall || isBackWall) {
                    boolean frame = isRib || (isBackWall && (absX >= 7 || absX == 3));
                    c.set(x, 140, z, frame ? "minecraft:waxed_cut_copper" : "minecraft:polished_deepslate");
                    for (int y = 141; y <= 143; y++) {
                        if (frame) {
                            c.set(x, y, z, (y == 142) ? "minecraft:iron_block" : "minecraft:polished_deepslate");
                        } else {
                            c.set(x, y, z, (y == 142) ? "minecraft:glass" : "minecraft:light_blue_stained_glass");
                        }
                    }
                    c.set(x, 144, z, frame ? "minecraft:waxed_cut_copper" : "minecraft:polished_deepslate");
                }

                if (absX <= 7 && z <= -11) {
                    if (absX == 7) {
                        c.set(x, 144, z, isRib ? "minecraft:sea_lantern" : "minecraft:polished_deepslate");
                        c.set(x, 145, z, "minecraft:polished_deepslate");
                    } else {
                        String roofMat;
                        if (isRib) {
                            roofMat = (absX == 5 || x == 0) ? "minecraft:sea_lantern" : "minecraft:polished_deepslate";
                        } else if (absX <= 5) {
                            roofMat = "minecraft:tinted_glass";
                        } else {
                            roofMat = "minecraft:iron_block";
                        }
                        c.set(x, 145, z, roofMat);
                    }
                }
            }
        }

        int[] podCentersX = {-5, 5};
        final int podZ = -19;
        for (int px : podCentersX) {
            for (int dx = -2; dx <= 2; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    int wx = px + dx;
                    int wz = podZ + dz;
                    int adx = Math.abs(dx);
                    int adz = Math.abs(dz);

                    if (adx == 2 || adz == 2) {
                        boolean yellow = (((dx + dz) & 1) == 0);
                        c.set(wx, 139, wz, yellow ? "minecraft:yellow_concrete" : "minecraft:black_concrete");
                        c.set(wx, 138, wz, "minecraft:polished_deepslate");
                    } else {
                        c.set(wx, 139, wz, "minecraft:air");
                        if (dx == 0 && dz == 0) {
                            c.set(wx, 138, wz, "minecraft:iron_block");
                        } else if (adx == 1 && adz == 1) {
                            c.set(wx, 138, wz, "minecraft:sea_lantern");
                        } else {
                            c.set(wx, 138, wz, "minecraft:tinted_glass");
                        }
                        c.set(wx, 137, wz, "minecraft:tinted_glass");
                    }
                }
            }

            c.set(px, 145, podZ, "minecraft:sea_lantern");
            for (int dx : new int[]{-2, 2}) {
                for (int dz : new int[]{-2, 2}) {
                    c.set(px + dx, 144, podZ + dz, "minecraft:waxed_cut_copper");
                    c.set(px + dx, 143, podZ + dz, "minecraft:iron_bars");
                }
            }
        }

        // Cargo Pod Terminal (-Z bulkhead)
        c.set(-1, 139, -23, "minecraft:yellow_concrete");
        c.set(0, 139, -23, "minecraft:sea_lantern");
        c.set(1, 139, -23, "minecraft:yellow_concrete");
        c.set(-1, 140, -23, "minecraft:waxed_cut_copper");
        c.set(0, 140, -23, "minecraft:gold_block");
        c.set(1, 140, -23, "minecraft:waxed_cut_copper");
        c.set(0, 141, -23, "minecraft:daylight_detector[inverted=true]");
    }

    private static void buildWestSolarWing(VoxelCanvas c) {
        for (int x = -15; x <= -10; x++) {
            for (int z = -3; z <= 3; z++) {
                int absZ = Math.abs(z);
                boolean isSideWall = (absZ == 3);
                boolean isEndWall = (x == -15);
                if (!isSideWall && !isEndWall && x <= -11) {
                    for (int y = 140; y <= 143; y++) {
                        c.set(x, y, z, "minecraft:air");
                    }
                }
                c.set(x, 138, z, (isSideWall || isEndWall) ? "minecraft:waxed_cut_copper" : "minecraft:polished_deepslate");
                c.set(x, 139, z, (z == 0 && ((x & 1) == 0))
                        ? "minecraft:sea_lantern"
                        : (absZ <= 1 ? "minecraft:smooth_quartz" : "minecraft:polished_deepslate"));
                if (isSideWall || isEndWall) {
                    boolean frame = (x == -15 && absZ >= 2) || (x == -12 && isSideWall);
                    c.set(x, 140, z, frame ? "minecraft:waxed_cut_copper" : "minecraft:polished_deepslate");
                    for (int y = 141; y <= 143; y++) {
                        c.set(x, y, z, frame ? "minecraft:iron_block" : "minecraft:glass");
                    }
                }
                c.set(x, 144, z, (absZ <= 1 && !isEndWall) ? "minecraft:tinted_glass" : "minecraft:polished_deepslate");
            }
        }

        for (int x = -34; x <= -16; x++) {
            boolean rib = ((x - (-16)) % 4 == 0);
            c.set(x, 140, 0, ((x & 1) == 0) ? "minecraft:waxed_cut_copper" : "minecraft:iron_block");
            c.set(x, 139, 0, rib ? "minecraft:polished_deepslate" : "minecraft:iron_bars");
            c.set(x, 141, 0, rib ? "minecraft:polished_deepslate" : "minecraft:iron_bars");
            if (rib) {
                for (int dz : new int[]{-1, 1}) {
                    c.set(x, 140, dz, "minecraft:iron_block");
                    c.set(x, 139, dz, "minecraft:iron_bars");
                    c.set(x, 141, dz, "minecraft:iron_bars");
                }
            }
        }

        buildSolarArrayPanel(c, -33, -17, -11, -3, -1);
        buildSolarArrayPanel(c, -33, -17, 3, 11, 1);

        placeWingtipBeacon(c, -34, 140, 0, "west");
        placeWingtipBeacon(c, -34, 142, -11, "west");
        placeWingtipBeacon(c, -34, 142, 11, "west");
    }

    private static void buildEastAirlockAndSolarWing(VoxelCanvas c) {
        for (int x = 10; x <= 17; x++) {
            for (int z = -3; z <= 3; z++) {
                int absZ = Math.abs(z);
                boolean isSideWall = (absZ == 3);
                boolean isBulkhead = (x == 17);

                if (!isSideWall && !isBulkhead && x >= 11) {
                    for (int y = 140; y <= 143; y++) {
                        c.set(x, y, z, "minecraft:air");
                    }
                }

                c.set(x, 138, z, (isSideWall || isBulkhead)
                        ? "minecraft:waxed_cut_copper"
                        : "minecraft:polished_deepslate");

                String floorMat;
                if (x >= 16 && absZ <= 2) {
                    floorMat = (((x + z) & 1) == 0) ? "minecraft:yellow_concrete" : "minecraft:black_concrete";
                } else if (absZ == 2) {
                    floorMat = ((x & 1) == 0) ? "minecraft:sea_lantern" : "minecraft:polished_deepslate";
                } else if (z == 0) {
                    floorMat = "minecraft:iron_block";
                } else {
                    floorMat = "minecraft:polished_deepslate";
                }
                c.set(x, 139, z, floorMat);

                if (isSideWall) {
                    boolean frame = (x == 12 || x == 15 || x == 17);
                    c.set(x, 140, z, frame ? "minecraft:waxed_cut_copper" : "minecraft:polished_deepslate");
                    for (int y = 141; y <= 143; y++) {
                        c.set(x, y, z, frame ? "minecraft:iron_block" : "minecraft:light_blue_stained_glass");
                    }
                }

                if (isBulkhead && !isSideWall) {
                    if (absZ == 2) {
                        c.set(x, 140, z, "minecraft:cyan_stained_glass_pane");
                        c.set(x, 141, z, "minecraft:cyan_stained_glass_pane");
                        c.set(x, 142, z, "minecraft:cyan_stained_glass_pane");
                        c.set(x, 143, z, "minecraft:waxed_cut_copper");
                    } else {
                        c.set(x, 140, z, "minecraft:air");
                        c.set(x, 141, z, "minecraft:air");
                        c.set(x, 142, z, "minecraft:air");
                        c.set(x, 143, z, (z == 0) ? "minecraft:sea_lantern" : "minecraft:waxed_cut_copper");
                    }
                }

                c.set(x, 144, z, (absZ <= 1 && !isBulkhead)
                        ? "minecraft:tinted_glass"
                        : (isBulkhead ? "minecraft:waxed_cut_copper" : "minecraft:polished_deepslate"));
            }
        }

        for (int x = 18; x <= 25; x++) {
            for (int z = -2; z <= 2; z++) {
                int absZ = Math.abs(z);
                for (int y = 140; y <= 145; y++) {
                    c.set(x, y, z, "minecraft:air");
                }
                if (z == 0 && x <= 24) {
                    c.set(x, 138, z, ((x & 1) == 0) ? "minecraft:sea_lantern" : "minecraft:polished_deepslate");
                    c.set(x, 139, z, "minecraft:iron_trapdoor[facing=east,half=top,open=false,powered=false,waterlogged=false]");
                } else if (x == 25) {
                    if (absZ == 2) {
                        c.set(x, 139, z, "minecraft:sea_lantern");
                    } else {
                        c.set(x, 139, z, (((x + z) & 1) == 0) ? "minecraft:yellow_concrete" : "minecraft:black_concrete");
                    }
                } else if (absZ == 2) {
                    c.set(x, 139, z, (x == 19 || x == 22) ? "minecraft:waxed_cut_copper" : "minecraft:polished_deepslate");
                } else {
                    c.set(x, 139, z, "minecraft:iron_block");
                }
            }
            if (x == 19 || x == 22 || x == 25) {
                c.set(x, 140, -2, "minecraft:end_rod[facing=up]");
                c.set(x, 140, 2, "minecraft:end_rod[facing=up]");
            } else if (x < 25) {
                c.set(x, 140, -2, "minecraft:iron_bars");
                c.set(x, 140, 2, "minecraft:iron_bars");
            }
        }

        for (int side : new int[]{-1, 1}) {
            int boomZ = side * 4;
            c.set(15, 140, side * 3, "minecraft:waxed_cut_copper");
            c.set(16, 140, side * 3, "minecraft:iron_block");
            for (int x = 16; x <= 34; x++) {
                boolean rib = ((x - 16) % 4 == 0);
                c.set(x, 140, boomZ, ((x & 1) == 0) ? "minecraft:waxed_cut_copper" : "minecraft:iron_block");
                c.set(x, 139, boomZ, rib ? "minecraft:polished_deepslate" : "minecraft:iron_bars");
                c.set(x, 141, boomZ, rib ? "minecraft:polished_deepslate" : "minecraft:iron_bars");
            }
            if (side < 0) {
                buildSolarArrayPanel(c, 18, 33, -12, -5, -1);
            } else {
                buildSolarArrayPanel(c, 18, 33, 5, 12, 1);
            }
            placeWingtipBeacon(c, 34, 140, boomZ, "east");
            placeWingtipBeacon(c, 34, 142, side * 12, "east");
        }
    }

    private static void buildLowerReactorDeck(VoxelCanvas c) {
        for (int x = -15; x <= -6; x++) {
            for (int z = -3; z <= 15; z++) {
                boolean isOuterWall = (x == -15 || x == -6 || z == -3 || z == 15);
                boolean isRib = (z == -3 || z == 1 || z == 5 || z == 9 || z == 13 || z == 15);

                c.set(x, 130, z, isRib ? "minecraft:waxed_cut_copper" : "minecraft:polished_deepslate");
                String floorMat;
                if (isOuterWall) {
                    floorMat = "minecraft:polished_deepslate";
                } else if (x == -9 && (z % 2 == 0)) {
                    floorMat = "minecraft:sea_lantern";
                } else if (x >= -10 && x <= -8) {
                    floorMat = "minecraft:smooth_quartz";
                } else {
                    floorMat = (((x + z) & 1) == 0) ? "minecraft:polished_deepslate" : "minecraft:deepslate_tiles";
                }
                c.set(x, 131, z, floorMat);

                if (isOuterWall) {
                    boolean frame = isRib || (x == -15 && z >= 3 && z <= 12) || ((z == -3 || z == 15) && (x == -12 || x == -9));
                    c.set(x, 132, z, frame ? "minecraft:waxed_cut_copper" : "minecraft:polished_deepslate");
                    for (int y = 133; y <= 135; y++) {
                        if (frame) {
                            c.set(x, y, z, (y == 134) ? "minecraft:iron_block" : "minecraft:polished_deepslate");
                        } else if (x == -6) {
                            c.set(x, y, z, "minecraft:glass");
                        } else {
                            c.set(x, y, z, "minecraft:light_blue_stained_glass");
                        }
                    }
                    c.set(x, 136, z, frame ? "minecraft:waxed_cut_copper" : "minecraft:polished_deepslate");
                } else {
                    for (int y = 132; y <= 136; y++) {
                        c.set(x, y, z, "minecraft:air");
                    }
                }

                String ceilMat;
                if (isOuterWall || isRib) {
                    ceilMat = (x == -9 && isRib) ? "minecraft:sea_lantern" : "minecraft:polished_deepslate";
                } else {
                    ceilMat = "minecraft:tinted_glass";
                }
                c.set(x, 137, z, ceilMat);
            }
        }

        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                int wx = -9 + dx;
                int wz = 10 + dz;
                int adx = Math.abs(dx);
                int adz = Math.abs(dz);
                if (adx == 2 || adz == 2) {
                    c.set(wx, 131, wz, (((dx + dz) & 1) == 0) ? "minecraft:waxed_cut_copper" : "minecraft:iron_block");
                } else {
                    c.set(wx, 131, wz, (dx == 0 && dz == 0) ? "minecraft:sea_lantern" : "minecraft:cyan_stained_glass");
                    c.set(wx, 130, wz, "minecraft:sea_lantern");
                }
            }
        }
        c.set(-9, 136, 10, "minecraft:sea_lantern");
        c.set(-9, 135, 10, "minecraft:end_rod[facing=down]");
        for (int[] corner : new int[][]{{-11, 8}, {-7, 8}, {-11, 12}, {-7, 12}}) {
            c.set(corner[0], 132, corner[1], "minecraft:waxed_cut_copper");
            c.set(corner[0], 133, corner[1], "minecraft:iron_bars");
            c.set(corner[0], 134, corner[1], "minecraft:iron_bars");
            c.set(corner[0], 135, corner[1], "minecraft:iron_bars");
            c.set(corner[0], 136, corner[1], "minecraft:waxed_cut_copper");
        }

        // Astro-Forge pedestal
        c.set(-10, 131, 0, "minecraft:gilded_blackstone");
        c.set(-9, 131, 0, "minecraft:sea_lantern");
        c.set(-8, 131, 0, "minecraft:gilded_blackstone");
        c.set(-9, 132, 0, "minecraft:amethyst_block");
        c.set(-10, 132, -2, "minecraft:polished_deepslate");
        c.set(-9, 132, -2, "minecraft:waxed_cut_copper");
        c.set(-8, 132, -2, "minecraft:polished_deepslate");
        c.set(-10, 133, -2, "minecraft:end_rod[facing=up]");
        c.set(-8, 133, -2, "minecraft:end_rod[facing=up]");

        // Glazed staircase down from West Gallery (X = -15..-11, Z = 3..11)
        for (int x = -14; x <= -12; x++) {
            c.set(x, 139, 3, "minecraft:smooth_quartz");
            for (int y = 140; y <= 143; y++) {
                c.set(x, y, 3, "minecraft:air");
            }
            c.set(x, 144, 3, "minecraft:polished_deepslate");
        }

        for (int z = 4; z <= 11; z++) {
            int stepY = 139 - (z - 4);
            int roofY = stepY + 5;

            for (int x = -14; x <= -12; x++) {
                c.set(x, stepY - 1, z, "minecraft:polished_deepslate");
                c.set(x, stepY, z, "minecraft:smooth_quartz_stairs[facing=north,half=bottom,shape=straight,waterlogged=false]");
                for (int y = stepY + 1; y < roofY; y++) {
                    c.set(x, y, z, "minecraft:air");
                }
                c.set(x, roofY, z, (x == -13) ? "minecraft:tinted_glass" : "minecraft:polished_deepslate");
            }

            boolean rib = ((z & 1) == 0);
            for (int y = Math.max(138, stepY); y <= roofY; y++) {
                String wallMat = (y == stepY || y == roofY || rib)
                        ? "minecraft:waxed_cut_copper"
                        : "minecraft:light_blue_stained_glass";
                c.set(-15, y, z, wallMat);
                c.set(-11, y, z, wallMat);
            }
            if (stepY + 1 <= 136) {
                c.set(-11, stepY + 1, z, rib ? "minecraft:end_rod[facing=up]" : "minecraft:cyan_stained_glass_pane");
            }
        }
    }

    private static void buildUpperCommandBridge(VoxelCanvas c) {
        for (int x = -14; x <= -12; x++) {
            c.set(x, 139, -3, "minecraft:smooth_quartz");
            for (int y = 140; y <= 144; y++) {
                c.set(x, y, -3, "minecraft:air");
            }
            c.set(x, 145, -3, "minecraft:polished_deepslate");
        }
        c.set(-15, 144, -3, "minecraft:waxed_cut_copper");
        c.set(-15, 145, -3, "minecraft:polished_deepslate");
        c.set(-11, 144, -3, "minecraft:waxed_cut_copper");
        c.set(-11, 145, -3, "minecraft:polished_deepslate");

        for (int z = -4; z >= -9; z--) {
            int stepY = 140 + (-4 - z);
            int roofY = stepY + 5;

            for (int x = -14; x <= -12; x++) {
                c.set(x, stepY - 1, z, "minecraft:polished_deepslate");
                c.set(x, stepY, z, "minecraft:smooth_quartz_stairs[facing=north,half=bottom,shape=straight,waterlogged=false]");
                for (int y = stepY + 1; y < roofY; y++) {
                    c.set(x, y, z, "minecraft:air");
                }
                c.set(x, roofY, z, (x == -13) ? "minecraft:tinted_glass" : "minecraft:polished_deepslate");
            }

            boolean rib = ((z & 1) == 0);
            for (int y = stepY - 1; y <= roofY; y++) {
                String wallMat = (y <= stepY || y == roofY || rib)
                        ? "minecraft:waxed_cut_copper"
                        : "minecraft:light_blue_stained_glass";
                c.set(-15, y, z, wallMat);
                c.set(-11, y, z, wallMat);
            }
        }

        for (int x = -15; x <= -6; x++) {
            for (int z = -13; z <= -10; z++) {
                boolean isWall = (x == -15 || z == -13 || (z == -10 && x >= -11));
                if (x <= -9) {
                    c.set(x, 144, z, "minecraft:polished_deepslate");
                }
                c.set(x, 145, z, ((x + z) % 2 == 0) ? "minecraft:smooth_quartz" : "minecraft:polished_deepslate");
                if (isWall) {
                    c.set(x, 146, z, "minecraft:waxed_cut_copper");
                    for (int y = 147; y <= 149; y++) {
                        c.set(x, y, z, (x == -15 || z == -13) ? "minecraft:light_blue_stained_glass" : "minecraft:polished_deepslate");
                    }
                } else {
                    for (int y = 146; y <= 149; y++) {
                        c.set(x, y, z, "minecraft:air");
                    }
                }
                c.set(x, 150, z, "minecraft:polished_deepslate");
            }
        }

        for (int z = -22; z <= -11; z++) {
            for (int x = -6; x <= 6; x++) {
                int absX = Math.abs(x);
                boolean isSideWall = (absX == 6);
                boolean isFrontNose = (z == -22);
                boolean isSouthWall = (z == -11);
                boolean isRib = (z == -11 || z == -15 || z == -19 || z == -22);

                String floorMat;
                if (isSideWall || isFrontNose || isSouthWall) {
                    floorMat = "minecraft:polished_deepslate";
                } else if (x == 0 && (z % 2 == 0)) {
                    floorMat = "minecraft:sea_lantern";
                } else if (absX <= 2) {
                    floorMat = "minecraft:smooth_quartz";
                } else if (absX == 4 && z <= -13 && z >= -20) {
                    floorMat = "minecraft:tinted_glass";
                } else {
                    floorMat = (((x + z) & 1) == 0) ? "minecraft:polished_deepslate" : "minecraft:deepslate_tiles";
                }
                c.set(x, 145, z, floorMat);

                boolean entranceFromFoyer = (x == -6 && z >= -12 && z <= -11);
                if (entranceFromFoyer) {
                    for (int y = 146; y <= 149; y++) {
                        c.set(x, y, z, "minecraft:air");
                    }
                    c.set(x, 150, z, "minecraft:waxed_cut_copper");
                } else if (isSideWall || isFrontNose || isSouthWall) {
                    boolean frame = (isSideWall && isRib)
                            || (isFrontNose && (absX == 6 || absX == 3))
                            || (isSouthWall && absX >= 4);
                    c.set(x, 146, z, frame ? "minecraft:waxed_cut_copper" : "minecraft:polished_deepslate");
                    for (int y = 147; y <= 150; y++) {
                        if (isSouthWall && y == 150) {
                            c.set(x, y, z, "minecraft:polished_deepslate");
                        } else if (frame) {
                            c.set(x, y, z, (y == 148) ? "minecraft:iron_block" : "minecraft:polished_deepslate");
                        } else if (isFrontNose || isSouthWall) {
                            c.set(x, y, z, "minecraft:glass");
                        } else {
                            c.set(x, y, z, (y == 148 || y == 149) ? "minecraft:glass" : "minecraft:light_blue_stained_glass");
                        }
                    }
                } else {
                    for (int y = 146; y <= 150; y++) {
                        c.set(x, y, z, "minecraft:air");
                    }
                }

                if (absX == 6 || isFrontNose || isSouthWall) {
                    c.set(x, 151, z, isRib ? "minecraft:waxed_cut_copper" : "minecraft:polished_deepslate");
                } else if (absX == 5) {
                    c.set(x, 151, z, isRib ? "minecraft:sea_lantern" : "minecraft:polished_deepslate");
                } else {
                    c.set(x, 151, z, "minecraft:air");
                    String domeMat = isRib
                            ? ((x == 0) ? "minecraft:sea_lantern" : "minecraft:iron_block")
                            : "minecraft:tinted_glass";
                    c.set(x, 152, z, domeMat);
                }
            }
        }
        for (int x = -5; x <= 5; x++) {
            c.set(x, 152, -22, (Math.abs(x) <= 2) ? "minecraft:waxed_cut_copper" : "minecraft:polished_deepslate");
            c.set(x, 152, -11, "minecraft:polished_deepslate");
        }

        // Hologlobe table & Bridge console
        c.set(0, 145, -16, "minecraft:sea_lantern");
        c.set(0, 146, -16, "minecraft:polished_deepslate");
        c.set(-1, 146, -16, "minecraft:cyan_stained_glass_pane");
        c.set(1, 146, -16, "minecraft:cyan_stained_glass_pane");
        c.set(0, 146, -15, "minecraft:cyan_stained_glass_pane");
        c.set(0, 146, -17, "minecraft:cyan_stained_glass_pane");

        c.set(-1, 146, -20, "minecraft:waxed_cut_copper");
        c.set(0, 146, -20, "minecraft:gold_block");
        c.set(1, 146, -20, "minecraft:waxed_cut_copper");
        c.set(-1, 147, -20, "minecraft:daylight_detector[inverted=true]");
        c.set(0, 147, -20, "minecraft:daylight_detector[inverted=true]");
        c.set(1, 147, -20, "minecraft:daylight_detector[inverted=true]");
    }

    private static void buildSolarArrayPanel(VoxelCanvas c, int minX, int maxX, int minZ, int maxZ, int zDir) {
        int innerZ = (zDir > 0) ? minZ : maxZ;
        int midX = (minX + maxX) / 2;
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                int span = Math.abs(z - innerZ);
                int y = 140 + Math.min(2, span / 3);
                boolean isBorder = (x == minX || x == maxX || z == minZ || z == maxZ || x == midX);

                if (isBorder) {
                    boolean copperJoint = ((x == minX || x == maxX || x == midX) && (z == minZ || z == maxZ));
                    c.set(x, y, z, copperJoint ? "minecraft:waxed_cut_copper" : "minecraft:iron_block");
                } else {
                    boolean cellStrip = (((x + span) & 1) == 0);
                    c.set(x, y, z, cellStrip ? "minecraft:lapis_block" : "minecraft:blue_stained_glass");
                    if (cellStrip && ((x & 1) == 0)) {
                        c.set(x, y + 1, z, "minecraft:daylight_detector[inverted=true]");
                    }
                }
            }
        }
    }

    private static void placeWingtipBeacon(VoxelCanvas c, int x, int y, int z, String facing) {
        int innerX = "east".equals(facing) ? (x - 1) : (x + 1);
        int tipX = "east".equals(facing) ? (x + 1) : (x - 1);
        c.set(innerX, y, z, "minecraft:redstone_block");
        c.set(x, y, z, "minecraft:redstone_lamp[lit=true]");
        c.set(tipX, y, z, "minecraft:end_rod[facing=" + facing + "]");
    }

    private static void carveStationDoorways(VoxelCanvas c) {
        for (int x = -2; x <= 2; x++) {
            for (int z = 8; z <= 12; z++) {
                for (int y = 140; y <= 143; y++) {
                    c.set(x, y, z, "minecraft:air");
                }
            }
        }
        for (int x = -3; x <= 3; x++) {
            for (int z = -12; z <= -8; z++) {
                for (int y = 140; y <= 143; y++) {
                    c.set(x, y, z, "minecraft:air");
                }
            }
        }
        for (int x = 8; x <= 12; x++) {
            for (int z = -2; z <= 2; z++) {
                for (int y = 140; y <= 143; y++) {
                    c.set(x, y, z, "minecraft:air");
                }
            }
        }
        for (int x = -12; x <= -8; x++) {
            for (int z = -2; z <= 2; z++) {
                for (int y = 140; y <= 143; y++) {
                    c.set(x, y, z, "minecraft:air");
                }
            }
        }
        for (int x = -7; x <= -5; x++) {
            for (int z = -12; z <= -11; z++) {
                for (int y = 146; y <= 149; y++) {
                    c.set(x, y, z, "minecraft:air");
                }
            }
        }
    }

    // ─────────────────────────────────────────────────────────────────────
    // 2. Planetary Vista (Ringed Giant Saturn + Europa + Io)
    // ─────────────────────────────────────────────────────────────────────

    private static void buildSaturnVista(
            VoxelCanvas c,
            int cx, int cy, int cz,
            double outerR, double innerHollowR,
            double ringInner, double ringOuter,
            double cassiniMin, double cassiniMax,
            boolean clearOnly
    ) {
        int lim = (int) Math.ceil(outerR);
        for (int dx = -lim; dx <= lim; dx++) {
            for (int dy = -lim; dy <= lim; dy++) {
                for (int dz = -lim; dz <= lim; dz++) {
                    double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
                    if (d > outerR || d < innerHollowR) {
                        continue;
                    }
                    if (clearOnly) {
                        c.set(cx + dx, cy + dy, cz + dz, "minecraft:air");
                        continue;
                    }
                    double wave = 0.85 * Math.sin(dx * 0.24 + dz * 0.16) + 0.55 * Math.cos(dz * 0.29 - dx * 0.13);
                    double lat = Math.abs(dy + wave) * (15.5 / outerR);
                    long h = SpaceFrontierField.mix64((dx * 73428767L) ^ (dy * 912931L) ^ (dz * 42317861L));
                    int roll = (int) (Math.abs(h) % 100);

                    String mat;
                    if (lat <= 1.8) {
                        mat = (roll < 24) ? "minecraft:ochre_froglight[axis=y]"
                                : ((roll < 60) ? "minecraft:gold_block" : "minecraft:smooth_sandstone");
                    } else if (lat <= 4.6) {
                        mat = (roll < 50) ? "minecraft:smooth_sandstone" : "minecraft:cut_sandstone";
                    } else if (lat <= 7.4) {
                        mat = (roll < 18) ? "minecraft:ochre_froglight[axis=y]"
                                : ((roll < 62) ? "minecraft:yellow_terracotta" : "minecraft:orange_terracotta");
                    } else if (lat <= 10.6) {
                        mat = (roll < 55) ? "minecraft:orange_terracotta" : "minecraft:terracotta";
                    } else if (lat <= 13.4) {
                        mat = (roll < 15) ? "minecraft:ochre_froglight[axis=y]"
                                : ((roll < 60) ? "minecraft:smooth_sandstone" : "minecraft:yellow_terracotta");
                    } else {
                        mat = (roll < 30) ? "minecraft:gold_block" : "minecraft:terracotta";
                    }
                    c.set(cx + dx, cy + dy, cz + dz, mat);
                }
            }
        }

        double tiltX = Math.toRadians(20.0);
        double tiltZ = Math.toRadians(9.0);
        double cosX = Math.cos(tiltX);
        double sinX = Math.sin(tiltX);
        double cosZ = Math.cos(tiltZ);
        double sinZ = Math.sin(tiltZ);
        double step = 0.48;
        double span = ringOuter + 0.5;

        for (double u = -span; u <= span; u += step) {
            for (double v = -span; v <= span; v += step) {
                double r = Math.hypot(u, v);
                if (r < ringInner || r > ringOuter) {
                    continue;
                }
                if (r > cassiniMin && r < cassiniMax) {
                    continue;
                }

                double x1 = u * cosZ;
                double y1 = u * sinZ;
                double rx = x1;
                double ry = y1 * cosX - v * sinX;
                double rz = y1 * sinX + v * cosX;

                int wx = cx + (int) Math.round(rx);
                int wy = cy + (int) Math.round(ry);
                int wz = cz + (int) Math.round(rz);

                if (clearOnly) {
                    c.set(wx, wy, wz, "minecraft:air");
                    continue;
                }

                long h = SpaceFrontierField.mix64((wx * 341873128712L) ^ (wy * 132897987541L) ^ (wz * 42317861L));
                int roll = (int) (Math.abs(h) % 100);
                double normR = (r - ringInner) / Math.max(1.0, ringOuter - ringInner);

                String ringMat;
                if (roll < 5) {
                    ringMat = "minecraft:glowstone";
                } else if (roll == 5) {
                    ringMat = "minecraft:end_rod[facing=up]";
                } else if (normR < 0.16) {
                    ringMat = (roll < 55) ? "minecraft:white_stained_glass" : "minecraft:orange_stained_glass";
                } else if (normR < 0.36) {
                    ringMat = (roll < 42)
                            ? "minecraft:smooth_quartz_slab[type=bottom,waterlogged=false]"
                            : "minecraft:yellow_stained_glass";
                } else if (r <= cassiniMin) {
                    ringMat = (roll < 60) ? "minecraft:orange_stained_glass" : "minecraft:yellow_stained_glass";
                } else if (normR < 0.80) {
                    ringMat = (roll < 52)
                            ? "minecraft:yellow_stained_glass"
                            : ((roll < 80) ? "minecraft:white_stained_glass" : "minecraft:smooth_quartz_slab[type=bottom,waterlogged=false]");
                } else {
                    ringMat = (roll < 55) ? "minecraft:orange_stained_glass" : "minecraft:white_stained_glass";
                }
                c.set(wx, wy, wz, ringMat);
            }
        }
    }

    private static void buildEuropaMoon(VoxelCanvas c, int cx, int cy, int cz, double outerR, double innerR, boolean clearOnly) {
        int lim = (int) Math.ceil(outerR);
        for (int dx = -lim; dx <= lim; dx++) {
            for (int dy = -lim; dy <= lim; dy++) {
                for (int dz = -lim; dz <= lim; dz++) {
                    double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
                    if (d > outerR || d < innerR) {
                        continue;
                    }
                    if (clearOnly) {
                        c.set(cx + dx, cy + dy, cz + dz, "minecraft:air");
                        continue;
                    }
                    double fissureA = Math.abs(Math.sin(dx * 0.30 + dy * 0.22 - dz * 0.26));
                    double fissureB = Math.abs(Math.cos(dz * 0.32 - dy * 0.27));
                    long h = SpaceFrontierField.mix64((dx * 918273L) ^ (dy * 192837L) ^ (dz * 817263L));
                    int roll = (int) (Math.abs(h) % 100);

                    String mat;
                    if (fissureA < 0.11 || fissureB < 0.09) {
                        mat = (roll < 45) ? "minecraft:sea_lantern" : "minecraft:blue_ice";
                    } else if (roll < 46) {
                        mat = "minecraft:packed_ice";
                    } else if (roll < 78) {
                        mat = "minecraft:snow_block";
                    } else {
                        mat = "minecraft:blue_ice";
                    }
                    c.set(cx + dx, cy + dy, cz + dz, mat);
                }
            }
        }
    }

    private static void buildIoMoonlet(VoxelCanvas c, int cx, int cy, int cz, double outerR, double innerR, boolean clearOnly) {
        int lim = (int) Math.ceil(outerR);
        for (int dx = -lim; dx <= lim; dx++) {
            for (int dy = -lim; dy <= lim; dy++) {
                for (int dz = -lim; dz <= lim; dz++) {
                    double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
                    if (d > outerR || d < innerR) {
                        continue;
                    }
                    if (clearOnly) {
                        c.set(cx + dx, cy + dy, cz + dz, "minecraft:air");
                        continue;
                    }
                    long h = SpaceFrontierField.mix64((dx * 551923L) ^ (dy * 771829L) ^ (dz * 339187L));
                    int roll = (int) (Math.abs(h) % 100);

                    String mat;
                    if (roll < 15) {
                        mat = "minecraft:shroomlight";
                    } else if (roll < 42) {
                        mat = "minecraft:magma_block";
                    } else if (roll < 72) {
                        mat = "minecraft:yellow_terracotta";
                    } else {
                        mat = "minecraft:blackstone";
                    }
                    c.set(cx + dx, cy + dy, cz + dz, mat);
                }
            }
        }
    }

    // ─────────────────────────────────────────────────────────────────────
    // 3. Nine Explorable Mega-Landmarks
    // ─────────────────────────────────────────────────────────────────────

    private static void buildGreatCrystalGeode(VoxelCanvas c) {
        double entX = -0.74;
        double entY = 0.0;
        double entZ = 0.67;

        for (int dx = -18; dx <= 18; dx++) {
            for (int dy = -18; dy <= 18; dy++) {
                for (int dz = -18; dz <= 18; dz++) {
                    double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
                    if (d < 0.001) {
                        continue;
                    }
                    double noise = 0.10 * Math.sin(dx * 0.34) * Math.cos(dy * 0.38)
                            + 0.08 * Math.cos(dz * 0.32 + dx * 0.24);
                    double maxR = 16.0 * (1.0 + noise);
                    if (d > maxR) {
                        continue;
                    }

                    double dot = (dx * entX + dy * entY + dz * entZ) / d;
                    if (dot > 0.72 && dy >= -5 && dy <= 7) {
                        c.set(GEODE_X + dx, GEODE_Y + dy, GEODE_Z + dz, "minecraft:air");
                        continue;
                    }
                    if (d <= 10.2) {
                        continue;
                    }
                    if (d > 12.4 && d < 13.5) {
                        continue;
                    }

                    long h = SpaceFrontierField.mix64((dx * 812371L) ^ (dy * 291823L) ^ (dz * 651923L));
                    int roll = (int) (Math.abs(h) % 100);

                    String mat;
                    if (d <= 11.4) {
                        if (roll < 11) {
                            mat = "minecraft:sea_lantern";
                        } else if (roll < 36) {
                            mat = "minecraft:budding_amethyst";
                        } else {
                            mat = "minecraft:amethyst_block";
                        }
                    } else if (d <= 12.4) {
                        mat = "minecraft:calcite";
                    } else {
                        mat = (roll < 52) ? "minecraft:smooth_basalt"
                                : ((roll < 80) ? "minecraft:tuff" : "minecraft:cobbled_deepslate");
                    }
                    c.set(GEODE_X + dx, GEODE_Y + dy, GEODE_Z + dz, mat);
                }
            }
        }

        for (int dx = -4; dx <= 4; dx++) {
            for (int dz = -4; dz <= 4; dz++) {
                double r = Math.hypot(dx, dz);
                if (r <= 4.3) {
                    c.set(GEODE_X + dx, 138, GEODE_Z + dz, "minecraft:amethyst_block");
                    String topMat;
                    if (dx == 0 && dz == 0) {
                        topMat = "minecraft:gold_block";
                    } else if (r <= 1.6) {
                        topMat = "minecraft:budding_amethyst";
                    } else if (((dx + dz) & 1) == 0 && r <= 3.1) {
                        topMat = "minecraft:sea_lantern";
                    } else {
                        topMat = "minecraft:polished_deepslate";
                    }
                    c.set(GEODE_X + dx, 139, GEODE_Z + dz, topMat);
                    for (int y = 140; y <= 145; y++) {
                        c.set(GEODE_X + dx, y, GEODE_Z + dz, "minecraft:air");
                    }
                }
            }
        }

        for (PoiNodeSpec res : GEODE_RESONATORS) {
            int steps = 10;
            for (int s = 0; s <= steps; s++) {
                double t = s / (double) steps;
                int bx = (int) Math.round(GEODE_X + (res.x - GEODE_X) * t);
                int bz = (int) Math.round(GEODE_Z + (res.z - GEODE_Z) * t);
                for (int ox = -1; ox <= 1; ox++) {
                    for (int oz = -1; oz <= 1; oz++) {
                        if (Math.abs(ox) + Math.abs(oz) <= 1) {
                            c.set(bx + ox, 139, bz + oz,
                                    (ox == 0 && oz == 0 && (s % 2 == 0)) ? "minecraft:sea_lantern" : "minecraft:smooth_quartz");
                            for (int y = 140; y <= 144; y++) {
                                c.set(bx + ox, y, bz + oz, "minecraft:air");
                            }
                        }
                    }
                }
            }
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    c.set(res.x + dx, 139, res.z + dz,
                            (dx == 0 && dz == 0) ? "minecraft:budding_amethyst" : "minecraft:amethyst_block");
                    for (int y = 140; y <= 145; y++) {
                        c.set(res.x + dx, y, res.z + dz, "minecraft:air");
                    }
                }
            }
        }
    }

    private static void buildCrater7MiningBase(VoxelCanvas c) {
        final double rx = 18.0;
        final double ry = 13.0;
        final double rz = 18.0;

        for (int dx = -19; dx <= 19; dx++) {
            for (int dy = -14; dy <= 14; dy++) {
                for (int dz = -19; dz <= 19; dz++) {
                    double hDist = Math.hypot(dx, dz);
                    double noise = 0.08 * Math.sin(dx * 0.28 + dz * 0.19) + 0.06 * Math.cos(dy * 0.35 - dx * 0.22);
                    double ed = Math.sqrt((dx / rx) * (dx / rx) + (dy / ry) * (dy / ry) + (dz / rz) * (dz / rz));
                    if (ed > 1.0 + noise) {
                        continue;
                    }
                    int wy = CRATER7_Y + dy;
                    if (hDist <= 11.5 && wy > 147) {
                        continue;
                    }
                    if (hDist > 11.5 && wy > 151) {
                        continue;
                    }
                    if (ed < 0.76 && wy < 145 && hDist > 3.5) {
                        continue;
                    }

                    long h = SpaceFrontierField.mix64((dx * 391823L) ^ (dy * 718293L) ^ (dz * 192837L));
                    int roll = (int) (Math.abs(h) % 100);
                    String mat;
                    if (roll < 7) {
                        mat = "minecraft:deepslate_iron_ore";
                    } else if (roll < 12) {
                        mat = "minecraft:deepslate_gold_ore";
                    } else if (roll < 15) {
                        mat = "minecraft:raw_gold_block";
                    } else if (roll < 46) {
                        mat = "minecraft:cobbled_deepslate";
                    } else if (roll < 70) {
                        mat = "minecraft:basalt[axis=y]";
                    } else if (roll < 86) {
                        mat = "minecraft:blackstone";
                    } else {
                        mat = "minecraft:tuff";
                    }
                    c.set(CRATER7_X + dx, wy, CRATER7_Z + dz, mat);
                }
            }
        }

        for (int dx = -11; dx <= 11; dx++) {
            for (int dz = -11; dz <= 11; dz++) {
                double r = Math.hypot(dx, dz);
                if (r > 11.2) {
                    continue;
                }
                c.set(CRATER7_X + dx, 146, CRATER7_Z + dz, "minecraft:polished_deepslate");
                String deckMat = (r <= 7.5)
                        ? ((((dx + dz) & 1) == 0) ? "minecraft:polished_deepslate" : "minecraft:deepslate_tiles")
                        : "minecraft:cobbled_deepslate";
                c.set(CRATER7_X + dx, 147, CRATER7_Z + dz, deckMat);
                for (int y = 148; y <= 163; y++) {
                    c.set(CRATER7_X + dx, y, CRATER7_Z + dz, "minecraft:air");
                }
            }
        }

        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                int adx = Math.abs(dx);
                int adz = Math.abs(dz);
                if (adx == 2 || adz == 2) {
                    c.set(CRATER7_X + dx, 147, CRATER7_Z + dz,
                            (((dx + dz) & 1) == 0) ? "minecraft:yellow_concrete" : "minecraft:black_concrete");
                    for (int y = 132; y <= 146; y++) {
                        c.set(CRATER7_X + dx, y, CRATER7_Z + dz,
                                (y % 4 == 0) ? "minecraft:magma_block" : "minecraft:obsidian");
                    }
                } else {
                    c.set(CRATER7_X + dx, 132, CRATER7_Z + dz, "minecraft:obsidian");
                    c.set(CRATER7_X + dx, 133, CRATER7_Z + dz,
                            (dx == 0 && dz == 0) ? "minecraft:gold_block" : "minecraft:magma_block");
                    for (int y = 134; y <= 147; y++) {
                        c.set(CRATER7_X + dx, y, CRATER7_Z + dz, "minecraft:air");
                    }
                }
            }
        }

        for (int[] leg : new int[][]{{-3, -3}, {3, -3}, {-3, 3}, {3, 3}}) {
            for (int y = 148; y <= 160; y++) {
                String legMat = (y % 3 == 0) ? "minecraft:waxed_cut_copper" : "minecraft:polished_deepslate";
                c.set(CRATER7_X + leg[0], y, CRATER7_Z + leg[1], legMat);
            }
        }
        for (int k = -3; k <= 3; k++) {
            c.set(CRATER7_X + k, 154, CRATER7_Z - 3, "minecraft:iron_bars");
            c.set(CRATER7_X + k, 154, CRATER7_Z + 3, "minecraft:iron_bars");
            c.set(CRATER7_X - 3, 154, CRATER7_Z + k, "minecraft:iron_bars");
            c.set(CRATER7_X + 3, 154, CRATER7_Z + k, "minecraft:iron_bars");
            c.set(CRATER7_X + k, 160, CRATER7_Z - 3, "minecraft:iron_block");
            c.set(CRATER7_X + k, 160, CRATER7_Z + 3, "minecraft:iron_block");
            c.set(CRATER7_X - 3, 160, CRATER7_Z + k, "minecraft:iron_block");
            c.set(CRATER7_X + 3, 160, CRATER7_Z + k, "minecraft:iron_block");
        }
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                if (Math.abs(dx) <= 1 && Math.abs(dz) <= 1) {
                    c.set(CRATER7_X + dx, 161, CRATER7_Z + dz,
                            (dx == 0 && dz == 0) ? "minecraft:sea_lantern" : "minecraft:gold_block");
                } else if (dx == 0 || dz == 0) {
                    c.set(CRATER7_X + dx, 160, CRATER7_Z + dz, "minecraft:waxed_cut_copper");
                }
            }
        }
        c.set(CRATER7_X, 160, CRATER7_Z, "minecraft:end_rod[facing=down]");
        c.set(CRATER7_X, 162, CRATER7_Z, "minecraft:lightning_rod[facing=up]");

        c.set(CRATER7_X + 4, 147, CRATER7_Z, "minecraft:sea_lantern");
        c.set(CRATER7_X + 4, 148, CRATER7_Z, "minecraft:gold_block");
        c.set(CRATER7_X + 4, 148, CRATER7_Z - 1, "minecraft:waxed_cut_copper");
        c.set(CRATER7_X + 4, 148, CRATER7_Z + 1, "minecraft:waxed_cut_copper");
        c.set(CRATER7_X + 4, 149, CRATER7_Z, "minecraft:daylight_detector[inverted=true]");

        int domeX = CRATER7_X + 8;
        int domeZ = CRATER7_Z + 6;
        for (int dx = -4; dx <= 4; dx++) {
            for (int dz = -4; dz <= 4; dz++) {
                double r = Math.hypot(dx, dz);
                if (r > 4.2) continue;
                c.set(domeX + dx, 147, domeZ + dz, (r <= 1.2) ? "minecraft:sea_lantern" : "minecraft:smooth_quartz");
                for (int dy = 1; dy <= 4; dy++) {
                    double sd = Math.sqrt(dx * dx + dy * dy + dz * dz);
                    if (sd <= 3.1) {
                        c.set(domeX + dx, 147 + dy, domeZ + dz, "minecraft:air");
                    } else if (sd <= 4.3) {
                        if (dx <= -2 && Math.abs(dz) <= 1 && dy <= 2) {
                            c.set(domeX + dx, 147 + dy, domeZ + dz, "minecraft:air");
                        } else {
                            c.set(domeX + dx, 147 + dy, domeZ + dz,
                                    (dy == 1 && (Math.abs(dx) == Math.abs(dz))) ? "minecraft:waxed_cut_copper" : "minecraft:light_blue_stained_glass");
                        }
                    }
                }
            }
        }

        int rvX = CRATER7_X - 7;
        int rvZ = CRATER7_Z + 1;
        for (int[] w : new int[][]{{-1, -2}, {1, -2}, {-1, 1}, {1, 1}}) {
            c.set(rvX + w[0], 148, rvZ + w[1], "minecraft:black_concrete");
        }
        for (int dz = -2; dz <= 1; dz++) {
            c.set(rvX, 148, rvZ + dz, "minecraft:iron_block");
            c.set(rvX, 149, rvZ + dz, (dz == -2) ? "minecraft:cyan_stained_glass" : "minecraft:yellow_concrete");
        }
        c.set(rvX - 1, 149, rvZ - 1, "minecraft:yellow_concrete");
        c.set(rvX + 1, 149, rvZ - 1, "minecraft:yellow_concrete");
        c.set(rvX, 150, rvZ + 1, "minecraft:end_rod[facing=up]");
    }

    private static void buildKryosIceComet(VoxelCanvas c) {
        for (int dx = -18; dx <= 18; dx++) {
            for (int dy = -16; dy <= 16; dy++) {
                for (int dz = -18; dz <= 18; dz++) {
                    double d = Math.sqrt(dx * dx + (dy * 1.08) * (dy * 1.08) + dz * dz);
                    double noise = 0.09 * Math.sin(dx * 0.31) * Math.cos(dz * 0.29) + 0.07 * Math.cos(dy * 0.36);
                    double maxR = 16.8 * (1.0 + noise);
                    if (d > maxR || d < 13.4) {
                        continue;
                    }
                    long h = SpaceFrontierField.mix64((dx * 612317L) ^ (dy * 128391L) ^ (dz * 991231L));
                    int roll = (int) (Math.abs(h) % 100);
                    String mat;
                    if (roll < 10) {
                        mat = "minecraft:sea_lantern";
                    } else if (roll < 42) {
                        mat = "minecraft:packed_ice";
                    } else if (roll < 72) {
                        mat = "minecraft:blue_ice";
                    } else if (roll < 90) {
                        mat = "minecraft:snow_block";
                    } else {
                        mat = "minecraft:calcite";
                    }
                    c.set(KRYOS_X + dx, KRYOS_Y + dy, KRYOS_Z + dz, mat);
                }
            }
        }

        int[][] waypoints = {
                {KRYOS_X + 16, KRYOS_Y, KRYOS_Z - 16},
                {KRYOS_X + 7, KRYOS_Y, KRYOS_Z - 7},
                {KRYOS_X, KRYOS_Y, KRYOS_Z},
                {KRYOS_X, KRYOS_Y, KRYOS_Z + 9},
                {KRYOS_X, KRYOS_Y, KRYOS_Z + 18}
        };
        for (int seg = 0; seg < waypoints.length - 1; seg++) {
            carveIceTunnelSegment(c, waypoints[seg], waypoints[seg + 1], 2.8, 4.3, false);
        }
        carveIceTunnelSegment(c, new int[]{KRYOS_X, KRYOS_Y, KRYOS_Z}, new int[]{KRYOS_X, 173, KRYOS_Z}, 2.2, 3.6, false);

        for (int seg = 0; seg < waypoints.length - 1; seg++) {
            carveIceTunnelSegment(c, waypoints[seg], waypoints[seg + 1], 2.8, 4.3, true);
        }
        carveIceTunnelSegment(c, new int[]{KRYOS_X, KRYOS_Y, KRYOS_Z}, new int[]{KRYOS_X, 173, KRYOS_Z}, 2.2, 3.6, true);

        for (int dx = -6; dx <= 6; dx++) {
            for (int dz = -4; dz <= 4; dz++) {
                if (dx * dx + dz * dz <= 40) {
                    if (Math.abs(dx) <= 1 && Math.abs(dz) <= 1) {
                        for (int y = 171; y <= 179; y++) {
                            c.set(KRYOS_X + dx, y, KRYOS_Z + dz, "minecraft:air");
                        }
                        continue;
                    }
                    c.set(KRYOS_X + dx, 171, KRYOS_Z + dz, "minecraft:packed_ice");
                    c.set(KRYOS_X + dx, 172, KRYOS_Z + dz,
                            (((dx + dz) & 1) == 0) ? "minecraft:blue_ice" : "minecraft:snow_block");
                    for (int y = 173; y <= 179; y++) {
                        c.set(KRYOS_X + dx, y, KRYOS_Z + dz, "minecraft:air");
                    }
                }
            }
        }

        int bx = KRYOS_X - 3;
        int bz = KRYOS_Z;
        c.set(bx, 172, bz, "minecraft:sea_lantern");
        c.set(bx, 173, bz, "minecraft:blue_ice");
        c.set(bx, 174, bz, "minecraft:sea_lantern");
        c.set(bx, 175, bz, "minecraft:end_rod[facing=up]");
        c.set(bx, 176, bz, "minecraft:end_rod[facing=up]");

        int px = KRYOS_X + 3;
        int pz = KRYOS_Z;
        for (int[] leg : new int[][]{{-1, -1}, {1, -1}, {-1, 1}, {1, 1}}) {
            c.set(px + leg[0], 173, pz + leg[1], "minecraft:iron_bars");
        }
        c.set(px, 173, pz, "minecraft:gold_block");
        c.set(px, 174, pz, "minecraft:waxed_cut_copper");
        c.set(px, 175, pz, "minecraft:quartz_block");
        c.set(px + 1, 175, pz, "minecraft:smooth_quartz_slab[type=bottom,waterlogged=false]");
        c.set(px - 1, 175, pz, "minecraft:smooth_quartz_slab[type=bottom,waterlogged=false]");
        c.set(px, 175, pz + 1, "minecraft:smooth_quartz_slab[type=bottom,waterlogged=false]");
        c.set(px, 175, pz - 1, "minecraft:smooth_quartz_slab[type=bottom,waterlogged=false]");
        c.set(px, 176, pz, "minecraft:end_rod[facing=up]");
        c.set(px + 1, 174, pz, "minecraft:redstone_block");
        c.set(px + 2, 174, pz, "minecraft:redstone_lamp[lit=true]");

        for (PoiNodeSpec box : KRYOS_BLACK_BOXES) {
            c.set(box.x, box.y - 1, box.z, "minecraft:gold_block");
            for (int y = box.y; y <= box.y + 3; y++) {
                c.set(box.x, y, box.z, "minecraft:air");
            }
        }

        SplittableRandom tailRng = new SplittableRandom(0x4B52594F53544149L);
        for (int step = 0; step < 32; step++) {
            double frac = step / 31.0;
            double tx = KRYOS_X - 11.0 - step * 0.95;
            double ty = KRYOS_Y + 2.0 + step * 0.24 + Math.sin(step * 0.35) * 1.4;
            double tz = KRYOS_Z + 11.0 + step * 0.95;
            double spread = 2.0 + frac * 4.5;
            int shards = Math.max(2, (int) Math.round(7 - frac * 4.5));
            for (int k = 0; k < shards; k++) {
                int sx = (int) Math.round(tx + (tailRng.nextDouble() - 0.5) * spread * 2.0);
                int sy = (int) Math.round(ty + (tailRng.nextDouble() - 0.5) * spread * 1.4);
                int sz = (int) Math.round(tz + (tailRng.nextDouble() - 0.5) * spread * 2.0);
                int roll = tailRng.nextInt(100);
                String mat;
                if (roll < 12) {
                    mat = "minecraft:end_rod[facing=up]";
                } else if (roll < 35) {
                    mat = "minecraft:light_blue_stained_glass";
                } else if (roll < 62) {
                    mat = "minecraft:white_stained_glass";
                } else if (roll < 82) {
                    mat = "minecraft:blue_ice";
                } else {
                    mat = "minecraft:packed_ice";
                }
                c.set(sx, sy, sz, mat);
            }
        }
    }

    private static void carveIceTunnelSegment(VoxelCanvas c, int[] a, int[] b, double innerR, double wallR, boolean carveAirPass) {
        double dist = Math.sqrt(Math.pow(b[0] - a[0], 2) + Math.pow(b[1] - a[1], 2) + Math.pow(b[2] - a[2], 2));
        int steps = Math.max(4, (int) Math.ceil(dist * 1.5));
        int lim = (int) Math.ceil(carveAirPass ? innerR : wallR);
        for (int s = 0; s <= steps; s++) {
            double t = s / (double) steps;
            int cx = (int) Math.round(a[0] + (b[0] - a[0]) * t);
            int cy = (int) Math.round(a[1] + (b[1] - a[1]) * t);
            int cz = (int) Math.round(a[2] + (b[2] - a[2]) * t);
            for (int dx = -lim; dx <= lim; dx++) {
                for (int dy = -lim; dy <= lim; dy++) {
                    for (int dz = -lim; dz <= lim; dz++) {
                        double r = Math.sqrt(dx * dx + dy * dy + dz * dz);
                        if (!carveAirPass) {
                            if (r > innerR && r <= wallR) {
                                boolean glow = (((cx + dx + cz + dz) % 7) == 0) && dy <= 0;
                                String mat = glow ? "minecraft:sea_lantern"
                                        : ((((dx + dy + dz) & 1) == 0) ? "minecraft:blue_ice" : "minecraft:packed_ice");
                                c.set(cx + dx, cy + dy, cz + dz, mat);
                            }
                        } else if (r <= innerR) {
                            c.set(cx + dx, cy + dy, cz + dz, "minecraft:air");
                        }
                    }
                }
            }
        }
    }

    private static void buildVoidShardAnomaly(VoxelCanvas c) {
        int[][] chunks = {
                {107, 159, 94, 6},
                {126, 157, 104, 6},
                {112, 149, 111, 6}
        };
        long[] seeds = {0x564F494431L, 0x564F494432L, 0x564F494433L};

        for (int i = 0; i < chunks.length; i++) {
            int cx = chunks[i][0];
            int cy = chunks[i][1];
            int cz = chunks[i][2];
            int rad = chunks[i][3];
            for (int dx = -8; dx <= 8; dx++) {
                for (int dy = -8; dy <= 8; dy++) {
                    for (int dz = -8; dz <= 8; dz++) {
                        if (!isInsideAsteroid(dx, dy, dz, rad, 1.05, 0.95, 1.05, seeds[i])) {
                            continue;
                        }
                        int wx = cx + dx;
                        int wy = cy + dy;
                        int wz = cz + dz;
                        if (Math.sqrt(Math.pow(wx - VOID_ANOMALY_X, 2) + Math.pow(wy - VOID_ANOMALY_Y, 2) + Math.pow(wz - VOID_ANOMALY_Z, 2)) < 7.2) {
                            continue;
                        }
                        long h = SpaceFrontierField.mix64(seeds[i] ^ (wx * 34187L) ^ (wy * 81923L) ^ (wz * 19237L));
                        int roll = (int) (Math.abs(h) % 100);
                        String mat;
                        if (roll < 26) {
                            mat = "minecraft:obsidian";
                        } else if (roll < 52) {
                            mat = "minecraft:crying_obsidian";
                        } else if (roll < 70) {
                            mat = "minecraft:blackstone";
                        } else if (roll < 86) {
                            mat = "minecraft:magma_block";
                        } else {
                            mat = "minecraft:amethyst_block";
                        }
                        c.set(wx, wy, wz, mat);
                    }
                }
            }
        }

        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                c.set(112 + dx, 154, 111 + dz,
                        (dx == 0 && dz == 0) ? "minecraft:gold_block"
                                : ((((dx + dz) & 1) == 0) ? "minecraft:polished_deepslate" : "minecraft:crying_obsidian"));
                for (int y = 155; y <= 160; y++) {
                    c.set(112 + dx, y, 111 + dz, "minecraft:air");
                }
            }
        }
        c.set(112, 155, 111, "minecraft:waxed_cut_copper");
        c.set(112, 156, 111, "minecraft:daylight_detector[inverted=true]");
        c.set(110, 155, 109, "minecraft:end_rod[facing=up]");
        c.set(114, 155, 109, "minecraft:end_rod[facing=up]");
    }

    private static void buildApolloProvingGround(VoxelCanvas c) {
        for (int dx = -16; dx <= 16; dx++) {
            for (int dy = -12; dy <= 0; dy++) {
                for (int dz = -16; dz <= 16; dz++) {
                    double ed = Math.sqrt((dx / 15.2) * (dx / 15.2) + (dy / 11.0) * (dy / 11.0) + (dz / 15.2) * (dz / 15.2));
                    double noise = 0.08 * Math.sin(dx * 0.32) * Math.cos(dz * 0.28);
                    if (ed > 1.0 + noise) {
                        continue;
                    }
                    if (ed < 0.72 && dy < -2) {
                        continue;
                    }
                    long h = SpaceFrontierField.mix64((dx * 829173L) ^ (dy * 291823L) ^ (dz * 172635L));
                    int roll = (int) (Math.abs(h) % 100);
                    String mat = (roll < 45) ? "minecraft:cobbled_deepslate"
                            : ((roll < 75) ? "minecraft:basalt[axis=y]" : "minecraft:tuff");
                    c.set(APOLLO_X + dx, APOLLO_Y + dy, APOLLO_Z + dz, mat);
                }
            }
        }

        for (int dx = -13; dx <= 13; dx++) {
            for (int dz = -13; dz <= 13; dz++) {
                double r = Math.hypot(dx, dz);
                if (r > 13.2) {
                    continue;
                }
                String mat;
                if (Math.abs(dz) == 5 && dx >= -10 && dx <= 10) {
                    mat = ((dx & 1) == 0) ? "minecraft:yellow_concrete" : "minecraft:black_concrete";
                } else if (dz == 0 && dx >= -10 && dx <= 8) {
                    mat = ((dx & 1) == 0) ? "minecraft:sea_lantern" : "minecraft:gold_block";
                } else if (Math.abs(dz) <= 4 && dx >= -10 && dx <= 9) {
                    mat = "minecraft:smooth_quartz";
                } else if (r >= 11.8) {
                    mat = "minecraft:waxed_cut_copper";
                } else {
                    mat = (((dx + dz) & 1) == 0) ? "minecraft:polished_deepslate" : "minecraft:deepslate_tiles";
                }
                c.set(APOLLO_X + dx, APOLLO_Y, APOLLO_Z + dz, mat);
                for (int y = APOLLO_Y + 1; y <= APOLLO_Y + 11; y++) {
                    c.set(APOLLO_X + dx, y, APOLLO_Z + dz, "minecraft:air");
                }
            }
        }

        int archX = 146;
        for (int z = 1; z <= 11; z++) {
            for (int y = 145; y <= 153; y++) {
                boolean isPillar = (z == 1 || z == 11);
                boolean isCrown = (y == 153);
                boolean isInnerTrim = (z == 2 || z == 10 || y == 152) && !(z == 1 || z == 11 || y == 153);
                if (isPillar || isCrown) {
                    String m = ((y + z) % 2 == 0) ? "minecraft:gold_block" : "minecraft:sea_lantern";
                    c.set(archX, y, z, m);
                } else if (isInnerTrim && ((z == 2 || z == 10) && y >= 150 || y == 152 && (z <= 3 || z >= 9))) {
                    c.set(archX, y, z, "minecraft:cyan_stained_glass");
                } else {
                    c.set(archX, y, z, "minecraft:air");
                }
            }
        }
        c.set(archX, 154, 1, "minecraft:end_rod[facing=up]");
        c.set(archX, 154, 11, "minecraft:end_rod[facing=up]");
        c.set(archX, 154, 6, "minecraft:sea_lantern");

        for (int z = 3; z <= 9; z++) {
            c.set(163, 145, z, "minecraft:polished_deepslate");
            c.set(163, 146, z, (z == 3 || z == 9) ? "minecraft:waxed_cut_copper" : "minecraft:polished_deepslate");
            c.set(163, 147, z, (z == 3 || z == 9) ? "minecraft:iron_block" : "minecraft:deepslate_tiles");
            c.set(163, 148, z, (z == 3 || z == 9) ? "minecraft:waxed_cut_copper" : "minecraft:polished_deepslate");
            c.set(163, 149, z, (z == 6) ? "minecraft:sea_lantern" : "minecraft:gold_block");
        }
        c.set(161, 145, 10, "minecraft:waxed_cut_copper");
        c.set(161, 146, 10, "minecraft:daylight_detector[inverted=true]");
    }

    private static void buildEden9Biodome(VoxelCanvas c) {
        for (int dx = -20; dx <= 20; dx++) {
            for (int dz = -20; dz <= 20; dz++) {
                double r = Math.hypot(dx, dz);
                if (r > 20.2) {
                    continue;
                }
                for (int y = 141; y <= 146; y++) {
                    double allowedR = 10.0 + (y - 141) * 1.95;
                    if (r > allowedR) {
                        continue;
                    }
                    if (y < 146 && r < allowedR - 2.2 && r > 3.0) {
                        continue;
                    }
                    String hullMat;
                    if (y == 141 && r <= 3.5) {
                        hullMat = "minecraft:sea_lantern";
                    } else if (y % 2 == 0 && Math.abs(r - allowedR) <= 1.2) {
                        hullMat = "minecraft:waxed_cut_copper";
                    } else {
                        hullMat = (((dx + dz) & 1) == 0) ? "minecraft:polished_deepslate" : "minecraft:deepslate_tiles";
                    }
                    c.set(EDEN_X + dx, y, EDEN_Z + dz, hullMat);
                }

                if (r >= 16.0) {
                    String walkMat = (r >= 19.2) ? "minecraft:waxed_cut_copper"
                            : ((((dx + dz) & 1) == 0) ? "minecraft:polished_deepslate" : "minecraft:smooth_quartz");
                    c.set(EDEN_X + dx, 147, EDEN_Z + dz, walkMat);
                    if (r >= 19.2 && (Math.abs(dx) > 3 || dz < 14)) {
                        c.set(EDEN_X + dx, 148, EDEN_Z + dz,
                                ((dx == 0 || dz == 0) ? "minecraft:sea_lantern" : "minecraft:iron_bars"));
                    }
                } else if (r > 5.5) {
                    long h = SpaceFrontierField.mix64((dx * 82913L) ^ (dz * 19283L));
                    int roll = (int) (Math.abs(h) % 100);
                    String gardenMat;
                    if (Math.abs(dx) <= 1 && dz >= 4) {
                        gardenMat = (dx == 0 && (dz % 2 == 0)) ? "minecraft:sea_lantern" : "minecraft:smooth_quartz";
                    } else if (Math.abs(dz) <= 1 || Math.abs(dx) <= 1) {
                        gardenMat = "minecraft:cherry_planks";
                    } else if (roll < 55) {
                        gardenMat = "minecraft:moss_block";
                    } else if (roll < 85) {
                        gardenMat = "minecraft:grass_block";
                    } else {
                        gardenMat = "minecraft:rooted_dirt";
                    }
                    c.set(EDEN_X + dx, 147, EDEN_Z + dz, gardenMat);
                    if (r >= 11.5 && r <= 14.4 && !(Math.abs(dx) <= 3 && dz > 8) && !(Math.abs(dx) <= 3 && dz < -8)) {
                        c.set(EDEN_X + dx, 148, EDEN_Z + dz, (roll < 60) ? "minecraft:moss_block" : "minecraft:grass_block");
                        if (roll < 18) {
                            c.set(EDEN_X + dx, 149, EDEN_Z + dz, "minecraft:flowering_azalea_leaves[persistent=true]");
                        } else if (roll < 26) {
                            c.set(EDEN_X + dx, 149, EDEN_Z + dz, "minecraft:shroomlight");
                        }
                    }
                } else {
                    c.set(EDEN_X + dx, 146, EDEN_Z + dz,
                            ((((dx + dz) & 1) == 0) && r <= 4.5) ? "minecraft:sea_lantern" : "minecraft:prismarine_bricks");
                    if (r <= 2.4) {
                        c.set(EDEN_X + dx, 147, EDEN_Z + dz, (r <= 1.2) ? "minecraft:moss_block" : "minecraft:grass_block");
                    } else if (Math.abs(dx) <= 1 || Math.abs(dz) <= 1) {
                        c.set(EDEN_X + dx, 147, EDEN_Z + dz, "minecraft:cherry_planks");
                    } else {
                        c.set(EDEN_X + dx, 147, EDEN_Z + dz, "minecraft:water[level=0]");
                    }
                }
            }
        }

        for (int dx = -17; dx <= 17; dx++) {
            for (int dy = 0; dy <= 17; dy++) {
                for (int dz = -17; dz <= 17; dz++) {
                    double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
                    if (d > 16.45) {
                        continue;
                    }
                    if (d < 15.15) {
                        if (dy >= 2) {
                            c.set(EDEN_X + dx, EDEN_Y + dy, EDEN_Z + dz, "minecraft:air");
                        }
                        continue;
                    }
                    if (Math.abs(dx) <= 2 && dy <= 3 && dz >= 13) {
                        c.set(EDEN_X + dx, EDEN_Y + dy, EDEN_Z + dz, "minecraft:air");
                        continue;
                    }
                    boolean isRib = (dx == 0 || dz == 0 || Math.abs(dx) == Math.abs(dz));
                    String domeMat;
                    if (dy == 0) {
                        domeMat = "minecraft:waxed_cut_copper";
                    } else if (dy == 16 && Math.hypot(dx, dz) <= 2.5) {
                        domeMat = "minecraft:sea_lantern";
                    } else if (isRib) {
                        domeMat = (dy % 4 == 0) ? "minecraft:sea_lantern" : "minecraft:smooth_quartz";
                    } else {
                        domeMat = (((dx + dy + dz) & 1) == 0) ? "minecraft:white_stained_glass" : "minecraft:light_blue_stained_glass";
                    }
                    c.set(EDEN_X + dx, EDEN_Y + dy, EDEN_Z + dz, domeMat);
                }
            }
        }

        for (int dz = 14; dz <= 23; dz++) {
            for (int dx = -3; dx <= 3; dx++) {
                c.set(EDEN_X + dx, 146, EDEN_Z + dz, "minecraft:polished_deepslate");
                c.set(EDEN_X + dx, 147, EDEN_Z + dz,
                        (Math.abs(dx) == 3) ? "minecraft:waxed_cut_copper"
                                : ((dx == 0 && (dz % 2 == 0)) ? "minecraft:sea_lantern" : "minecraft:smooth_quartz"));
                for (int dy = 0; dy <= 4; dy++) {
                    boolean wall = (Math.abs(dx) == 3 || dy == 4);
                    if (wall) {
                        String m = (dz == 23 || dz == 16) ? "minecraft:waxed_cut_copper"
                                : ((dy == 4 && dx == 0) ? "minecraft:sea_lantern" : "minecraft:light_blue_stained_glass");
                        c.set(EDEN_X + dx, 148 + dy, EDEN_Z + dz, m);
                    } else {
                        c.set(EDEN_X + dx, 148 + dy, EDEN_Z + dz, "minecraft:air");
                    }
                }
            }
        }

        for (int y = 148; y <= 156; y++) {
            c.set(EDEN_X, y, EDEN_Z, "minecraft:cherry_log[axis=y]");
            if (y <= 151) {
                c.set(EDEN_X + 1, y, EDEN_Z, "minecraft:cherry_log[axis=y]");
                c.set(EDEN_X, y, EDEN_Z + 1, "minecraft:cherry_log[axis=y]");
            }
        }
        int[][] branches = {{3, 155, 0}, {-3, 156, 0}, {0, 155, 3}, {0, 156, -3}, {2, 157, 2}, {-2, 157, -2}};
        for (int[] br : branches) {
            for (int s = 1; s <= 3; s++) {
                int bx = EDEN_X + (br[0] * s) / 3;
                int by = 154 + ((br[1] - 154) * s) / 3;
                int bz = EDEN_Z + (br[2] * s) / 3;
                c.set(bx, by, bz, "minecraft:cherry_log[axis=y]");
            }
        }
        for (int dx = -6; dx <= 6; dx++) {
            for (int dy = 0; dy <= 5; dy++) {
                for (int dz = -6; dz <= 6; dz++) {
                    double r = Math.sqrt((dx / 6.2) * (dx / 6.2) + ((dy - 1.8) / 3.4) * ((dy - 1.8) / 3.4) + (dz / 6.2) * (dz / 6.2));
                    if (r > 1.0) {
                        continue;
                    }
                    int wx = EDEN_X + dx;
                    int wy = 155 + dy;
                    int wz = EDEN_Z + dz;
                    if (dx == 0 && dz == 0 && wy <= 156) {
                        continue;
                    }
                    long h = SpaceFrontierField.mix64((dx * 91823L) ^ (dy * 19237L) ^ (dz * 45193L));
                    int roll = (int) (Math.abs(h) % 100);
                    String leafMat;
                    if (roll < 8) {
                        leafMat = "minecraft:shroomlight";
                    } else if (roll < 72) {
                        leafMat = "minecraft:cherry_leaves[persistent=true]";
                    } else {
                        leafMat = "minecraft:flowering_azalea_leaves[persistent=true]";
                    }
                    c.set(wx, wy, wz, leafMat);
                }
            }
        }
        for (int[] sp : new int[][]{{3, 154, 1}, {-3, 154, -1}, {1, 154, -3}, {-1, 154, 3}}) {
            c.set(EDEN_X + sp[0], sp[1] + 1, EDEN_Z + sp[2], "minecraft:moss_block");
            c.set(EDEN_X + sp[0], sp[1], EDEN_Z + sp[2], "minecraft:spore_blossom");
        }
        for (int[] ln : new int[][]{{4, 154, 0}, {-4, 154, 0}, {0, 154, 4}, {0, 154, -4}}) {
            c.set(EDEN_X + ln[0], ln[1] + 1, EDEN_Z + ln[2], "minecraft:cherry_log[axis=y]");
            c.set(EDEN_X + ln[0], ln[1], EDEN_Z + ln[2], "minecraft:lantern[hanging=true,waterlogged=false]");
        }

        int wfZ = EDEN_Z - 11;
        for (int dx = -2; dx <= 2; dx++) {
            for (int y = 148; y <= 155; y++) {
                c.set(EDEN_X + dx, y, wfZ - 1, (y == 155 && dx == 0) ? "minecraft:sea_lantern" : "minecraft:mossy_stone_bricks");
            }
            if (Math.abs(dx) == 1) {
                for (int y = 148; y <= 155; y++) {
                    c.set(EDEN_X + dx, y, wfZ, ((y & 1) == 0) ? "minecraft:mossy_stone_bricks" : "minecraft:moss_block");
                }
            } else if (Math.abs(dx) == 2) {
                for (int y = 148; y <= 152; y++) {
                    c.set(EDEN_X + dx, y, wfZ, "minecraft:moss_block");
                }
            }
        }
        c.set(EDEN_X, 155, wfZ + 1, "minecraft:moss_block");
        c.set(EDEN_X, 155, wfZ, "minecraft:water[level=0]");
        for (int y = 148; y <= 154; y++) {
            c.set(EDEN_X, y, wfZ, "minecraft:water[level=8]");
        }
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = 0; dz <= 2; dz++) {
                c.set(EDEN_X + dx, 146, wfZ + dz, "minecraft:sea_lantern");
                c.set(EDEN_X + dx, 147, wfZ + dz, "minecraft:water[level=0]");
            }
        }

        c.set(EDEN_X, 147, EDEN_Z + 8, "minecraft:sea_lantern");
        c.set(EDEN_X, 148, EDEN_Z + 8, "minecraft:emerald_block");
        c.set(EDEN_X, 149, EDEN_Z + 8, "minecraft:daylight_detector[inverted=true]");
        for (int y = 150; y <= 154; y++) {
            c.set(EDEN_X, y, EDEN_Z + 8, "minecraft:air");
        }
    }

    private static void buildZaryaCruiserWreck(VoxelCanvas c) {
        for (int x = 193; x <= 212; x++) {
            double noseFactor = Math.min(1.0, (x - 192.0) / 8.0);
            int halfW = Math.max(2, (int) Math.round(2.0 + noseFactor * 4.5));
            int halfH = Math.max(2, (int) Math.round(2.0 + noseFactor * 3.0));
            for (int dz = -halfW; dz <= halfW; dz++) {
                for (int dy = -halfH; dy <= halfH; dy++) {
                    boolean shell = (Math.abs(dz) == halfW || Math.abs(dy) == halfH || x == 193);
                    if (x == 212 && Math.abs(dz) <= 3 && dy >= -2 && dy <= 2) {
                        c.set(x, ZARYA_Y + dy, ZARYA_Z + dz, "minecraft:air");
                        continue;
                    }
                    if (!shell) {
                        c.set(x, ZARYA_Y + dy, ZARYA_Z + dz, "minecraft:air");
                        continue;
                    }
                    String mat;
                    if (x <= 198 && dy >= 0 && dy <= 2 && Math.abs(dz) <= halfW - 1) {
                        mat = "minecraft:cyan_stained_glass";
                    } else if (dy == 0 && Math.abs(dz) == halfW) {
                        mat = (x % 4 == 0) ? "minecraft:sea_lantern" : "minecraft:waxed_cut_copper";
                    } else if (Math.abs(dz) == halfW || dy == halfH) {
                        mat = (((x + dz) & 1) == 0) ? "minecraft:light_gray_concrete" : "minecraft:iron_block";
                    } else {
                        mat = "minecraft:polished_deepslate";
                    }
                    c.set(x, ZARYA_Y + dy, ZARYA_Z + dz, mat);
                }
            }
        }
        for (int x = 197; x <= 212; x++) {
            for (int dz = -3; dz <= 3; dz++) {
                c.set(x, 157, ZARYA_Z + dz, (dz == 0 && x % 3 == 0) ? "minecraft:sea_lantern" : "minecraft:polished_deepslate");
                for (int y = 158; y <= 162; y++) {
                    c.set(x, y, ZARYA_Z + dz, "minecraft:air");
                }
            }
        }
        for (int x = 203; x <= 206; x++) {
            for (int dz = -1; dz <= 1; dz++) {
                for (int y = 163; y <= 166; y++) {
                    c.set(x, y, ZARYA_Z + dz, "minecraft:air");
                }
            }
        }

        for (int x = 213; x <= 218; x++) {
            for (int dz = -3; dz <= 3; dz++) {
                for (int y = 157; y <= 163; y++) {
                    c.set(x, y, ZARYA_Z + dz, "minecraft:air");
                }
            }
        }
        int[][] debris = {
                {214, 165, -150}, {215, 165, -149}, {216, 156, -150}, {217, 156, -149},
                {214, 156, -140}, {215, 164, -140}, {216, 165, -141}, {217, 157, -140}
        };
        for (int i = 0; i < debris.length; i++) {
            c.set(debris[i][0], debris[i][1], debris[i][2], (i % 3 == 0) ? "minecraft:magma_block" : "minecraft:waxed_cut_copper");
            c.set(debris[i][0], debris[i][1] + 1, debris[i][2], "minecraft:iron_bars");
        }

        for (int x = 219; x <= 236; x++) {
            int halfW = (x >= 225) ? 7 : 6;
            int halfH = 5;
            for (int dz = -halfW; dz <= halfW; dz++) {
                for (int dy = -halfH; dy <= halfH; dy++) {
                    boolean shell = (Math.abs(dz) == halfW || Math.abs(dy) == halfH || x == 236);
                    if (x == 219 && Math.abs(dz) <= 3 && dy >= -2 && dy <= 2) {
                        c.set(x, ZARYA_Y + dy, ZARYA_Z + dz, "minecraft:air");
                        continue;
                    }
                    if (!shell) {
                        c.set(x, ZARYA_Y + dy, ZARYA_Z + dz, "minecraft:air");
                        continue;
                    }
                    String mat;
                    if (dy == 0 && Math.abs(dz) == halfW) {
                        mat = (x % 4 == 0) ? "minecraft:redstone_lamp[lit=true]" : "minecraft:waxed_cut_copper";
                    } else if (x == 236) {
                        mat = "minecraft:netherite_block";
                    } else if (Math.abs(dz) == halfW) {
                        mat = (((x + dy) & 1) == 0) ? "minecraft:polished_deepslate" : "minecraft:iron_block";
                    } else {
                        mat = "minecraft:deepslate_tiles";
                    }
                    c.set(x, ZARYA_Y + dy, ZARYA_Z + dz, mat);
                }
            }
        }
        for (int x = 219; x <= 234; x++) {
            for (int dz = -4; dz <= 4; dz++) {
                c.set(x, 157, ZARYA_Z + dz, (dz == 0 && x % 3 == 0) ? "minecraft:sea_lantern" : "minecraft:polished_deepslate");
                for (int y = 158; y <= 162; y++) {
                    c.set(x, y, ZARYA_Z + dz, "minecraft:air");
                }
            }
            if (x == 224 || x == 231) {
                for (int y = 158; y <= 162; y++) {
                    c.set(x, y, ZARYA_Z - 4, (y == 160) ? "minecraft:magma_block" : "minecraft:orange_stained_glass");
                    c.set(x, y, ZARYA_Z + 4, (y == 160) ? "minecraft:magma_block" : "minecraft:orange_stained_glass");
                }
            }
        }
        for (int nozzleZ : new int[]{ZARYA_Z - 4, ZARYA_Z, ZARYA_Z + 4}) {
            for (int x = 236; x <= 239; x++) {
                for (int dy = -2; dy <= 2; dy++) {
                    for (int dz = -2; dz <= 2; dz++) {
                        double r = Math.hypot(dy, dz);
                        if (r > 2.3) continue;
                        if (r >= 1.45) {
                            c.set(x, ZARYA_Y + dy, nozzleZ + dz, (x == 239) ? "minecraft:waxed_cut_copper" : "minecraft:obsidian");
                        } else if (x == 236) {
                            c.set(x, ZARYA_Y + dy, nozzleZ + dz, "minecraft:sea_lantern");
                        } else if (x == 237) {
                            c.set(x, ZARYA_Y + dy, nozzleZ + dz, "minecraft:light_blue_stained_glass");
                        } else {
                            c.set(x, ZARYA_Y + dy, nozzleZ + dz, "minecraft:air");
                        }
                    }
                }
            }
        }

        c.set(206, 158, -147, "minecraft:gold_block");
        c.set(206, 159, -147, "minecraft:daylight_detector[inverted=true]");
        c.set(198, 158, -145, "minecraft:netherite_block");
        c.set(198, 159, -145, "minecraft:daylight_detector[inverted=true]");
        c.set(228, 158, -145, "minecraft:waxed_cut_copper");
        c.set(228, 159, -145, "minecraft:daylight_detector[inverted=true]");
    }

    private static void buildEchoMonolithTemple(VoxelCanvas c) {
        for (int dx = -18; dx <= 18; dx++) {
            for (int dz = -18; dz <= 18; dz++) {
                double r = Math.hypot(dx, dz);
                if (r > 18.2) {
                    continue;
                }
                for (int y = 165; y <= 173; y++) {
                    double allowedR = 4.0 + (y - 165) * 1.72;
                    if (r > allowedR) {
                        continue;
                    }
                    if (y < 173 && r < allowedR - 2.2) {
                        continue;
                    }
                    long h = SpaceFrontierField.mix64((dx * 55123L) ^ (y * 91823L) ^ (dz * 37129L));
                    int roll = (int) (Math.abs(h) % 100);
                    String mat;
                    if (roll < 18) {
                        mat = "minecraft:gilded_blackstone";
                    } else if (roll < 36) {
                        mat = "minecraft:crying_obsidian";
                    } else if (roll < 70) {
                        mat = "minecraft:polished_blackstone";
                    } else {
                        mat = "minecraft:basalt[axis=y]";
                    }
                    c.set(ECHO_X + dx, y, ECHO_Z + dz, mat);
                }

                if (r <= 16.5) {
                    String floorMat;
                    if (Math.abs(r - 9.0) <= 0.65 || Math.abs(r - 15.5) <= 0.75) {
                        floorMat = "minecraft:gilded_blackstone";
                    } else if (dx == 0 || dz == 0) {
                        floorMat = ((((int) Math.round(r)) & 1) == 0) ? "minecraft:amethyst_block" : "minecraft:polished_blackstone_bricks";
                    } else if (Math.abs(r - 4.5) <= 0.6) {
                        floorMat = "minecraft:ochre_froglight[axis=y]";
                    } else {
                        floorMat = (((dx + dz) & 1) == 0) ? "minecraft:polished_blackstone_bricks" : "minecraft:polished_blackstone";
                    }
                    c.set(ECHO_X + dx, ECHO_Y, ECHO_Z + dz, floorMat);
                    for (int y = ECHO_Y + 1; y <= ECHO_Y + 24; y++) {
                        c.set(ECHO_X + dx, y, ECHO_Z + dz, "minecraft:air");
                    }
                }
            }
        }

        for (int[] diag : new int[][]{{1, 1}, {1, -1}, {-1, 1}, {-1, -1}}) {
            for (int step = 0; step <= 16; step++) {
                double frac = step / 16.0;
                double dist = 14.5 - frac * 5.8;
                int ax = ECHO_X + (int) Math.round(diag[0] * dist * 0.7071);
                int az = ECHO_Z + (int) Math.round(diag[1] * dist * 0.7071);
                int ay = ECHO_Y + 1 + step;
                for (int ox = -1; ox <= 1; ox++) {
                    for (int oz = -1; oz <= 1; oz++) {
                        if (Math.abs(ox) + Math.abs(oz) <= 1) {
                            String archMat;
                            if (step == 16) {
                                archMat = "minecraft:ochre_froglight[axis=y]";
                            } else if (ox == 0 && oz == 0 && step % 3 == 0) {
                                archMat = "minecraft:crying_obsidian";
                            } else if (step % 4 == 0) {
                                archMat = "minecraft:gilded_blackstone";
                            } else {
                                archMat = "minecraft:polished_blackstone";
                            }
                            c.set(ax + ox, ay, az + oz, archMat);
                        }
                    }
                }
            }
        }

        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                if (Math.hypot(dx, dz) <= 2.4) {
                    c.set(ECHO_X + dx, ECHO_Y + 1, ECHO_Z + dz,
                            (dx == 0 && dz == 0) ? "minecraft:sea_lantern"
                                    : ((Math.abs(dx) <= 1 && Math.abs(dz) <= 1) ? "minecraft:gold_block" : "minecraft:crying_obsidian"));
                }
            }
        }

        c.set(ECHO_X, ECHO_Y + 1, ECHO_Z - 5, "minecraft:gilded_blackstone");
        c.set(ECHO_X, ECHO_Y + 2, ECHO_Z - 5, "minecraft:daylight_detector[inverted=true]");

        String[] pillarMats = {"minecraft:gold_block", "minecraft:diamond_block", "minecraft:emerald_block", "minecraft:amethyst_block"};
        String[] capMats = {"minecraft:ochre_froglight[axis=y]", "minecraft:sea_lantern", "minecraft:verdant_froglight[axis=y]", "minecraft:pearlescent_froglight[axis=y]"};
        for (PoiNodeSpec ob : ECHO_OBELISKS) {
            int idx = Math.max(0, Math.min(3, ob.nodeIndex()));
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (Math.abs(dx) + Math.abs(dz) == 1) {
                        c.set(ob.x + dx, ob.y, ob.z + dz, "minecraft:polished_blackstone");
                    }
                }
            }
            for (int y = ob.y; y <= ob.y + 3; y++) {
                c.set(ob.x, y, ob.z, pillarMats[idx]);
            }
            c.set(ob.x, ob.y + 4, ob.z, capMats[idx]);
            for (int y = ob.y + 5; y <= ob.y + 9; y++) {
                c.set(ob.x, y, ob.z, "minecraft:air");
            }
        }
    }

    private static void buildMirrorObservatory(VoxelCanvas c) {
        double svx = SATURN_X - MIRROR_X;
        double svy = SATURN_Y - (MIRROR_Y + 4.0);
        double svz = SATURN_Z - MIRROR_Z;
        double svLen = Math.sqrt(svx * svx + svy * svy + svz * svz);
        double ux = svx / svLen;
        double uy = svy / svLen;
        double uz = svz / svLen;

        for (int dx = -16; dx <= 16; dx++) {
            for (int dz = -16; dz <= 16; dz++) {
                double r = Math.hypot(dx, dz);
                if (r > 16.2) {
                    continue;
                }
                for (int y = 167; y <= 175; y++) {
                    double allowedR = 4.5 + (y - 167) * 1.45;
                    if (r > allowedR) {
                        continue;
                    }
                    if (y < 175 && r < allowedR - 2.0) {
                        continue;
                    }
                    String hullMat = (y % 3 == 0 && Math.abs(r - allowedR) <= 1.2) ? "minecraft:waxed_cut_copper"
                            : ((y >= 173) ? "minecraft:smooth_quartz" : "minecraft:polished_deepslate");
                    c.set(MIRROR_X + dx, y, MIRROR_Z + dz, hullMat);
                }

                if (r <= 14.8) {
                    String deckMat;
                    if (r >= 13.8) {
                        deckMat = "minecraft:waxed_cut_copper";
                    } else if (dx == 0 || dz == 0) {
                        deckMat = ((((int) Math.round(r)) % 3) == 0) ? "minecraft:sea_lantern" : "minecraft:polished_deepslate";
                    } else if (r <= 4.5) {
                        deckMat = "minecraft:polished_deepslate";
                    } else {
                        deckMat = "minecraft:smooth_quartz";
                    }
                    c.set(MIRROR_X + dx, MIRROR_Y, MIRROR_Z + dz, deckMat);
                    for (int y = MIRROR_Y + 1; y <= MIRROR_Y + 20; y++) {
                        c.set(MIRROR_X + dx, y, MIRROR_Z + dz, "minecraft:air");
                    }
                    if (r >= 13.8 && (dx * ux + dz * uz > 2.0)) {
                        c.set(MIRROR_X + dx, MIRROR_Y + 1, MIRROR_Z + dz,
                                ((dx + dz) % 4 == 0) ? "minecraft:end_rod[facing=up]" : "minecraft:light_blue_stained_glass_pane");
                    }
                }
            }
        }

        for (int dx = -14; dx <= 14; dx++) {
            for (int dy = 1; dy <= 14; dy++) {
                for (int dz = -14; dz <= 14; dz++) {
                    double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
                    if (d < 12.1 || d > 13.3) {
                        continue;
                    }
                    double forwardProj = dx * ux + dz * uz;
                    if (forwardProj > 1.5) {
                        continue;
                    }
                    if (dz >= 10 && Math.abs(dx) <= 2 && dy <= 4) {
                        continue;
                    }
                    boolean isRib = (Math.abs(forwardProj - 1.0) <= 0.9 || dx == 0 || dz == 0);
                    String domeMat = isRib
                            ? ((dy % 4 == 0) ? "minecraft:sea_lantern" : "minecraft:waxed_cut_copper")
                            : ((dy <= 2) ? "minecraft:smooth_quartz" : "minecraft:tinted_glass");
                    c.set(MIRROR_X + dx, MIRROR_Y + dy, MIRROR_Z + dz, domeMat);
                }
            }
        }

        for (int y = MIRROR_Y + 1; y <= MIRROR_Y + 4; y++) {
            for (int ox = -1; ox <= 1; ox++) {
                for (int oz = -1; oz <= 1; oz++) {
                    if (Math.abs(ox) + Math.abs(oz) <= 1) {
                        c.set(MIRROR_X + ox, y, MIRROR_Z + oz,
                                (y == MIRROR_Y + 4) ? "minecraft:gold_block" : "minecraft:waxed_cut_copper");
                    }
                }
            }
        }
        double bx0 = MIRROR_X;
        double by0 = MIRROR_Y + 5.0;
        double bz0 = MIRROR_Z;
        double rx = -uz;
        double rz = ux;
        double rLen = Math.hypot(rx, rz);
        rx /= rLen;
        rz /= rLen;
        double vx = -uy * rz;
        double vy = ux * rz - uz * rx;
        double vz = uy * rx;

        for (double t = 0.0; t <= 15.0; t += 0.5) {
            double cx = bx0 + ux * t;
            double cy = by0 + uy * t;
            double cz = bz0 + uz * t;
            double tubeR = (t > 12.5) ? 2.45 : 2.10;
            for (double a = 0.0; a < Math.PI * 2.0; a += Math.PI / 10.0) {
                double cosA = Math.cos(a);
                double sinA = Math.sin(a);
                int wx = (int) Math.round(cx + (rx * cosA + vx * sinA) * tubeR);
                int wy = (int) Math.round(cy + (vy * sinA) * tubeR);
                int wz = (int) Math.round(cz + (rz * cosA + vz * sinA) * tubeR);
                String mat;
                if (t < 1.0 || Math.abs(t - 7.5) < 0.6 || t > 14.0) {
                    mat = "minecraft:gold_block";
                } else if (t > 12.5) {
                    mat = "minecraft:waxed_cut_copper";
                } else {
                    mat = "minecraft:smooth_quartz";
                }
                c.set(wx, wy, wz, mat);
            }
            if (Math.abs(t - 14.0) < 0.3) {
                for (double rad = 0.0; rad <= 1.5; rad += 0.5) {
                    for (double a = 0.0; a < Math.PI * 2.0; a += Math.PI / 6.0) {
                        int lx = (int) Math.round(cx + (rx * Math.cos(a) + vx * Math.sin(a)) * rad);
                        int ly = (int) Math.round(cy + (vy * Math.sin(a)) * rad);
                        int lz = (int) Math.round(cz + (rz * Math.cos(a) + vz * Math.sin(a)) * rad);
                        c.set(lx, ly, lz, (rad < 0.7) ? "minecraft:sea_lantern" : "minecraft:light_blue_stained_glass");
                    }
                }
            }
        }

        c.set(MIRROR_X - 4, MIRROR_Y, MIRROR_Z + 3, "minecraft:sea_lantern");
        c.set(MIRROR_X - 4, MIRROR_Y + 1, MIRROR_Z + 3, "minecraft:gold_block");
        c.set(MIRROR_X - 4, MIRROR_Y + 2, MIRROR_Z + 3, "minecraft:daylight_detector[inverted=true]");
        for (int y = MIRROR_Y + 3; y <= MIRROR_Y + 7; y++) {
            c.set(MIRROR_X - 4, y, MIRROR_Z + 3, "minecraft:air");
        }
    }

    // ─────────────────────────────────────────────────────────────────────
    // 4. Belt Asteroids (60), Apollo EVA Race Rings (10), Gravity Catapults (18)
    // ─────────────────────────────────────────────────────────────────────

    private static List<BoostRingSpec> buildRaceRingSpecs() {
        int[][] pts = {
                {34, 141, -3},
                {46, 143, -12},
                {58, 146, -24},
                {70, 149, -38},
                {83, 152, -52},
                {100, 156, -48},
                {114, 154, -36},
                {125, 151, -22},
                {134, 149, -9},
                {140, 148, 0}
        };
        List<BoostRingSpec> list = new ArrayList<>(pts.length);
        for (int i = 0; i < pts.length; i++) {
            int[] cur = pts[i];
            int[] next = (i + 1 < pts.length)
                    ? pts[i + 1]
                    : new int[]{(int) APOLLO_FINISH_X, (int) APOLLO_FINISH_Y, (int) APOLLO_FINISH_Z};
            double vx = next[0] - cur[0];
            double vy = next[1] - cur[1];
            double vz = next[2] - cur[2];
            double len = Math.max(0.001, Math.sqrt(vx * vx + vy * vy + vz * vz));
            list.add(new BoostRingSpec(i + 1, cur[0] + 0.5, cur[1] + 0.5, cur[2] + 0.5, vx / len, vy / len, vz / len));
        }
        return Collections.unmodifiableList(list);
    }

    private static List<CatapultSpec> buildCatapultSpecs() {
        return List.of(
                makeCatapult("cat_st_crater7", "Crater-7 Drill", -25, 148, -18, -100, 152, -70),
                makeCatapult("cat_crater7_st", "{station} Station", -95, 153, -68, -18, 148, -14),
                makeCatapult("cat_st_kryos", "Kryos Comet", -22, 148, 24, -78, 165, 90),
                makeCatapult("cat_kryos_st", "{station} Station", -74, 165, 86, -16, 148, 18),
                makeCatapult("cat_st_anomaly", "Void Anomaly", 24, 148, 22, 96, 158, 88),
                makeCatapult("cat_anomaly_st", "{station} Station", 92, 159, 84, 18, 148, 16),
                makeCatapult("cat_st_eden", "Eden-9 Biodome", -40, 149, 8, -188, 152, 22),
                makeCatapult("cat_eden_st", "{station} Station", -186, 152, 34, -36, 149, 12),
                makeCatapult("cat_st_zarya", "Zarya Cruiser", 18, 168, -32, 190, 168, -142),
                makeCatapult("cat_zarya_st", "{station} Station", 186, 170, -138, 22, 166, -28),
                makeCatapult("cat_crater7_mirror", "Mirror Observatory", -128, 156, -104, -162, 179, -188),
                makeCatapult("cat_mirror_crater7", "Crater-7 Drill", -158, 179, -184, -124, 156, -100),
                makeCatapult("cat_kryos_echo", "Echo Monolith", -76, 164, 128, 4, 178, 218),
                makeCatapult("cat_echo_kryos", "Kryos Comet", 0, 178, 214, -74, 164, 130),
                makeCatapult("cat_frontier_east", "Outer Frontier · East", 275, 152, -24, 455, 152, -24),
                makeCatapult("cat_frontier_west", "Outer Frontier · West", -275, 152, -32, -455, 152, -32),
                makeCatapult("cat_frontier_south", "Outer Frontier · South", -42, 164, 278, -42, 164, 458),
                makeCatapult("cat_frontier_north", "Outer Frontier · North", 78, 166, -276, 78, 166, -456)
        );
    }

    private static CatapultSpec makeCatapult(String id, String label, int bx, int by, int bz, int tx, int ty, int tz) {
        return new CatapultSpec(id, bx + 0.5, by + 0.5, bz + 0.5, tx + 0.5, ty + 0.5, tz + 0.5, label);
    }

    private static void buildEvaRaceRings(VoxelCanvas c) {
        for (BoostRingSpec ring : RACE_RINGS) {
            buildWideApertureRing(c, ring.blockX(), ring.blockY(), ring.blockZ(), ring.planeZY(),
                    "minecraft:gold_block", "minecraft:cyan_stained_glass");
        }
    }

    private static void buildWideApertureRing(
            VoxelCanvas c, int rx, int ry, int rz, boolean planeZY, String accentA, String accentB
    ) {
        for (int u = -3; u <= 3; u++) {
            for (int v = -3; v <= 3; v++) {
                int au = Math.abs(u);
                int av = Math.abs(v);
                if (au + av >= 5) {
                    continue;
                }
                int wx = planeZY ? rx : (rx + u);
                int wy = ry + v;
                int wz = planeZY ? (rz + u) : rz;

                boolean onBorder = (au == 3 || av == 3 || (au == 2 && av == 2));
                if (!onBorder) {
                    c.set(wx, wy, wz, "minecraft:air");
                } else {
                    String mat;
                    if (u == 0 || v == 0) {
                        mat = "minecraft:sea_lantern";
                    } else if (((u + v) & 1) == 0) {
                        mat = accentA;
                    } else {
                        mat = accentB;
                    }
                    c.set(wx, wy, wz, mat);
                }
            }
        }
    }

    private static List<AsteroidPlacement> generateAsteroidPlacements(List<CatapultSpec> activeCatapults) {
        SplittableRandom rng = new SplittableRandom(BELT_SEED);
        List<AsteroidPlacement> list = new ArrayList<>(ASTEROID_COUNT);

        boolean[] featured = new boolean[ASTEROID_COUNT];
        int[] featuredIndices = {0, 3, 7, 11, 15, 19, 23, 27, 31, 35, 39, 43, 47, 51, 55, 58};
        for (int idx : featuredIndices) {
            featured[idx] = true;
        }

        int[][] megaObstacles = {
                {GEODE_X, GEODE_Y, GEODE_Z, 30},
                {CRATER7_X, CRATER7_Y, CRATER7_Z, 32},
                {KRYOS_X, KRYOS_Y, KRYOS_Z, 32},
                {KRYOS_X - 24, KRYOS_Y + 6, KRYOS_Z + 24, 22},
                {VOID_ANOMALY_X, VOID_ANOMALY_Y, VOID_ANOMALY_Z, 30},
                {APOLLO_X, APOLLO_Y, APOLLO_Z, 30},
                {EDEN_X, EDEN_Y, EDEN_Z, 36},
                {ZARYA_X - 10, ZARYA_Y, ZARYA_Z, 28},
                {ZARYA_X + 12, ZARYA_Y, ZARYA_Z, 28},
                {ECHO_X, ECHO_Y, ECHO_Z, 34},
                {MIRROR_X, MIRROR_Y, MIRROR_Z, 34},
                {SATURN_X, SATURN_Y, SATURN_Z, 72},
                {EUROPA_X, EUROPA_Y, EUROPA_Z, 24},
                {IO_X, IO_Y, IO_Z, 22}
        };

        int druseSeq = 0;
        for (int i = 0; i < ASTEROID_COUNT; i++) {
            long astSeed = rng.nextLong();
            boolean isFeatured = featured[i];
            int radius = (i == 0) ? 6 : (isFeatured ? (4 + rng.nextInt(4)) : (3 + rng.nextInt(5)));

            double baseAngle = (2.0 * Math.PI * i) / ASTEROID_COUNT;
            int cx = 62;
            int cy = 142;
            int cz = 0;

            for (int attempt = 0; attempt < 42; attempt++) {
                double angle = baseAngle + (rng.nextDouble() - 0.5) * 0.16 + attempt * 0.11;
                double dist;
                if (i == 0 && attempt == 0) {
                    dist = 58.0;
                    angle = 0.24;
                } else {
                    int band = (i + attempt) % 4;
                    dist = switch (band) {
                        case 0 -> 54.0 + rng.nextDouble() * 44.0;
                        case 1 -> 104.0 + rng.nextDouble() * 58.0;
                        case 2 -> 166.0 + rng.nextDouble() * 64.0;
                        default -> 232.0 + rng.nextDouble() * 62.0;
                    };
                }
                int candX = (int) Math.round(Math.cos(angle) * dist);
                int candZ = (int) Math.round(Math.sin(angle) * dist);
                int candY = (i == 0 && attempt == 0) ? 142 : (124 + rng.nextInt(64));

                if (hasClearanceCustom(candX, candY, candZ, radius, megaObstacles, activeCatapults, list)) {
                    cx = candX;
                    cy = candY;
                    cz = candZ;
                    break;
                }
            }

            double sx = 0.88 + rng.nextDouble() * 0.34;
            double sy = 0.82 + rng.nextDouble() * 0.30;
            double sz = 0.88 + rng.nextDouble() * 0.34;

            int topDy = findTopSurfaceDy(radius, sx, sy, sz, astSeed);
            String nodeId = isFeatured ? ("meteor_druse_" + (++druseSeq)) : null;

            list.add(new AsteroidPlacement(
                    i + 1, cx, cy, cz, radius, sx, sy, sz, astSeed,
                    isFeatured, nodeId, cx, cy + topDy + 1, cz,
                    1, 1, false
            ));
        }
        return Collections.unmodifiableList(list);
    }

    private static List<AsteroidSpec> buildPublicAsteroidSpecs(List<AsteroidPlacement> placements) {
        List<AsteroidSpec> out = new ArrayList<>(placements.size());
        for (AsteroidPlacement p : placements) {
            out.add(p.toSpec());
        }
        return Collections.unmodifiableList(out);
    }

    private static List<AsteroidPlacement> buildHarvestableNodes(List<AsteroidPlacement> placements) {
        List<AsteroidPlacement> nodes = new ArrayList<>(BELT_DRUSE_COUNT);
        for (AsteroidPlacement a : placements) {
            if (a.hasDruse()) {
                nodes.add(a);
            }
        }
        return Collections.unmodifiableList(nodes);
    }

    private static boolean hasClearanceCustom(
            int cx, int cy, int cz, int rad, int[][] megaObstacles, List<CatapultSpec> catapults, List<AsteroidPlacement> placed
    ) {
        if (Math.hypot(cx, cz) < 48.0) {
            return false;
        }
        for (int[] obs : megaObstacles) {
            double d = Math.sqrt(Math.pow(cx - obs[0], 2) + Math.pow(cy - obs[1], 2) + Math.pow(cz - obs[2], 2));
            if (d < obs[3] + rad) {
                return false;
            }
        }
        for (int i = 0; i < RACE_RINGS.size(); i++) {
            BoostRingSpec ring = RACE_RINGS.get(i);
            double d = Math.sqrt(Math.pow(cx - ring.x(), 2) + Math.pow(cy - ring.y(), 2) + Math.pow(cz - ring.z(), 2));
            if (d < rad + 13.0) {
                return false;
            }
            double nextX = (i + 1 < RACE_RINGS.size()) ? RACE_RINGS.get(i + 1).x() : APOLLO_FINISH_X;
            double nextY = (i + 1 < RACE_RINGS.size()) ? RACE_RINGS.get(i + 1).y() : APOLLO_FINISH_Y;
            double nextZ = (i + 1 < RACE_RINGS.size()) ? RACE_RINGS.get(i + 1).z() : APOLLO_FINISH_Z;
            if (pointToSegmentDistance(cx, cy, cz, ring.x(), ring.y(), ring.z(), nextX, nextY, nextZ) < rad + 8.5) {
                return false;
            }
        }
        for (CatapultSpec cat : catapults) {
            double d = Math.sqrt(Math.pow(cx - cat.x(), 2) + Math.pow(cy - cat.y(), 2) + Math.pow(cz - cat.z(), 2));
            if (d < rad + 14.0) {
                return false;
            }
            double rayLen = Math.max(85.0, cat.corridorLength());
            double rayEndX = cat.x() + cat.dirX() * rayLen;
            double rayEndY = cat.y() + cat.dirY() * rayLen;
            double rayEndZ = cat.z() + cat.dirZ() * rayLen;
            if (pointToSegmentDistance(cx, cy, cz, cat.x(), cat.y(), cat.z(), rayEndX, rayEndY, rayEndZ) < rad + 10.0) {
                return false;
            }
        }
        for (AsteroidPlacement prev : placed) {
            double d = Math.sqrt(Math.pow(cx - prev.cx, 2) + Math.pow(cy - prev.cy, 2) + Math.pow(cz - prev.cz, 2));
            if (d < rad + prev.radius + 10.0) {
                return false;
            }
        }
        return true;
    }

    private static double pointToSegmentDistance(
            double px, double py, double pz,
            double ax, double ay, double az,
            double bx, double by, double bz
    ) {
        double abx = bx - ax;
        double aby = by - ay;
        double abz = bz - az;
        double abLenSq = abx * abx + aby * aby + abz * abz;
        if (abLenSq < 1.0e-6) {
            return Math.sqrt(Math.pow(px - ax, 2) + Math.pow(py - ay, 2) + Math.pow(pz - az, 2));
        }
        double t = ((px - ax) * abx + (py - ay) * aby + (pz - az) * abz) / abLenSq;
        t = Math.max(0.0, Math.min(1.0, t));
        double qx = ax + abx * t;
        double qy = ay + aby * t;
        double qz = az + abz * t;
        return Math.sqrt(Math.pow(px - qx, 2) + Math.pow(py - qy, 2) + Math.pow(pz - qz, 2));
    }

    private static boolean isInsideAsteroid(int dx, int dy, int dz, int radius, double sx, double sy, double sz, long seed) {
        double nx = dx / sx;
        double ny = dy / sy;
        double nz = dz / sz;
        double d = Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (d <= radius * 0.55) {
            return true;
        }
        if (d > radius * 1.45) {
            return false;
        }
        double p1 = ((seed & 0xFF) / 255.0) * Math.PI * 2.0;
        double p2 = (((seed >> 8) & 0xFF) / 255.0) * Math.PI * 2.0;
        double p3 = (((seed >> 16) & 0xFF) / 255.0) * Math.PI * 2.0;
        double p4 = (((seed >> 24) & 0xFF) / 255.0) * Math.PI * 2.0;

        double noise = 0.21 * Math.sin(dx * 0.58 + p1) * Math.cos(dy * 0.62 + p2)
                + 0.17 * Math.sin(dz * 0.55 + p3) * Math.cos((dx - dz) * 0.43 + p4)
                + 0.11 * Math.cos((dx + dy + dz) * 0.72 + p1);
        return d <= radius * (1.0 + noise);
    }

    private static int findTopSurfaceDy(int radius, double sx, double sy, double sz, long seed) {
        int maxScan = (int) Math.ceil(radius * sy * 1.5) + 2;
        for (int dy = maxScan; dy >= -radius; dy--) {
            if (isInsideAsteroid(0, dy, 0, radius, sx, sy, sz, seed)) {
                return dy;
            }
        }
        return radius;
    }

    private static void buildAsteroid(VoxelCanvas c, AsteroidPlacement a) {
        int limX = (int) Math.ceil(a.radius * a.scaleX * 1.45) + 1;
        int limY = (int) Math.ceil(a.radius * a.scaleY * 1.45) + 1;
        int limZ = (int) Math.ceil(a.radius * a.scaleZ * 1.45) + 1;

        for (int dx = -limX; dx <= limX; dx++) {
            for (int dy = -limY; dy <= limY; dy++) {
                for (int dz = -limZ; dz <= limZ; dz++) {
                    if (!isInsideAsteroid(dx, dy, dz, a.radius, a.scaleX, a.scaleY, a.scaleZ, a.seed)) {
                        continue;
                    }
                    int wx = a.cx + dx;
                    int wy = a.cy + dy;
                    int wz = a.cz + dz;

                    long h = SpaceFrontierField.mix64(a.seed ^ (wx * 341873128712L) ^ (wy * 132897987541L) ^ (wz * 42317861L));
                    int roll = (int) (Math.abs(h) % 100);

                    String mat;
                    if (a.hasDruse && roll < 15) {
                        mat = switch (roll % 4) {
                            case 0 -> "minecraft:amethyst_block";
                            case 1 -> "minecraft:gilded_blackstone";
                            case 2 -> "minecraft:raw_gold_block";
                            default -> "minecraft:glowstone";
                        };
                    } else if (!a.hasDruse && roll < 9) {
                        mat = switch (roll % 4) {
                            case 0 -> "minecraft:gilded_blackstone";
                            case 1 -> "minecraft:amethyst_block";
                            case 2 -> "minecraft:raw_gold_block";
                            default -> "minecraft:glowstone";
                        };
                    } else if (roll < 36) {
                        mat = "minecraft:cobbled_deepslate";
                    } else if (roll < 56) {
                        mat = "minecraft:basalt[axis=y]";
                    } else if (roll < 72) {
                        mat = "minecraft:tuff";
                    } else if (roll < 86) {
                        mat = "minecraft:blackstone";
                    } else if (roll < 95) {
                        mat = "minecraft:obsidian";
                    } else {
                        mat = "minecraft:crying_obsidian";
                    }
                    c.set(wx, wy, wz, mat);
                }
            }
        }

        if (a.hasDruse) {
            int baseY = a.druseY - 1;
            c.set(a.druseX, baseY, a.druseZ, "minecraft:budding_amethyst");
            for (int[] off : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                c.set(a.druseX + off[0], baseY, a.druseZ + off[1], "minecraft:amethyst_block");
            }
            for (int y = a.druseY; y <= a.druseY + 2; y++) {
                c.set(a.druseX, y, a.druseZ, "minecraft:air");
            }
        }
    }

    private static boolean isSecondPassBlock(String raw) {
        return raw.contains("daylight_detector")
                || raw.contains("end_rod")
                || raw.contains("lightning_rod")
                || raw.contains("trapdoor")
                || raw.contains("redstone_lamp")
                || raw.contains("amethyst_cluster")
                || raw.contains("iron_bars")
                || raw.contains("glass_pane")
                || raw.contains("spore_blossom")
                || raw.contains("lantern")
                || raw.contains("_stairs")
                || raw.contains("_slab");
    }

    private static boolean needsPhysicsUpdate(String raw) {
        return raw.contains("redstone_lamp")
                || raw.contains("iron_bars")
                || raw.contains("glass_pane");
    }

    private static final class VoxelCanvas {
        private final Map<String, Short> paletteIndex = new HashMap<>();
        private final List<String> paletteList = new ArrayList<>();
        private final Map<Long, Short> voxels = new HashMap<>(196608);

        void set(int x, int y, int z, String blockData) {
            Short pid = paletteIndex.get(blockData);
            if (pid == null) {
                pid = (short) paletteList.size();
                paletteList.add(blockData);
                paletteIndex.put(blockData, pid);
            }
            voxels.put(pack(x, y, z), pid);
        }

        Blueprint bake() {
            int count = voxels.size();
            int[] xs = new int[count];
            int[] ys = new int[count];
            int[] zs = new int[count];
            short[] palIds = new short[count];
            int i = 0;
            for (Map.Entry<Long, Short> entry : voxels.entrySet()) {
                long k = entry.getKey();
                xs[i] = unpackX(k);
                ys[i] = unpackY(k);
                zs[i] = unpackZ(k);
                palIds[i] = entry.getValue();
                i++;
            }
            return new Blueprint(paletteList.toArray(new String[0]), xs, ys, zs, palIds, count);
        }

        private static long pack(int x, int y, int z) {
            long px = (x + COORD_OFFSET_XZ) & MASK_21;
            long pz = (z + COORD_OFFSET_XZ) & MASK_21;
            long py = (y + COORD_OFFSET_Y) & MASK_12;
            return (px << 33) | (pz << 12) | py;
        }

        private static int unpackX(long packed) {
            return (int) (((packed >>> 33) & MASK_21) - COORD_OFFSET_XZ);
        }

        private static int unpackZ(long packed) {
            return (int) (((packed >>> 12) & MASK_21) - COORD_OFFSET_XZ);
        }

        private static int unpackY(long packed) {
            return (int) ((packed & MASK_12) - COORD_OFFSET_Y);
        }
    }

    private record Blueprint(String[] palette, int[] xs, int[] ys, int[] zs, short[] palIds, int count) {
    }
}
