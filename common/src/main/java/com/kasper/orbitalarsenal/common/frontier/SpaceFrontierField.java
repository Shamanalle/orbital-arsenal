package com.kasper.orbitalarsenal.common.frontier;

import com.kasper.orbitalarsenal.common.model.Vec3;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.SplittableRandom;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Deterministic pure-Java projection of the 20,000 x 20,000 Open Space Frontier.
 * Bit-for-bit mirrors the macro-cell planetoid layout used by {@code SpaceFrontierChunkGenerator}
 * (256x256 cells, {@link #FRONTIER_SEED}) with O(1) chunkless queries for:
 * <ul>
 *   <li>5 cosmic Frontier biomes;</li>
 *   <li>0.22g lunar gravity wells around major planetoids ({@code R >= 22});</li>
 *   <li>analog direction-finder signal bearings (spoiler-free);</li>
 *   <li>deep-vacuum EVA cruise detection and deterministic comet dust streams.</li>
 * </ul>
 */
public final class SpaceFrontierField {

    public static final long FRONTIER_SEED = 0x4F52424954414C01L;
    public static final int CELL_SIZE = 256;
    public static final double HUB_SAFE_RADIUS = 385.0;
    public static final double ROCKY_END = 1100.0;
    public static final double RING_END = 2100.0;
    public static final double ABYSS_END = 3000.0;
    public static final double BORDER_LIMIT = 9950.0;

    public static final int BIOME_ROCKY = 0;
    public static final int BIOME_ICE = 1;
    public static final int BIOME_PYRO = 2;
    public static final int BIOME_ABYSS = 3;
    public static final int BIOME_FAR_REACH = 4;

    private static final int MAX_CELL_CACHE = 4096;
    private static final ConcurrentHashMap<Long, PlanetoidInfo[]> CELL_CACHE = new ConcurrentHashMap<>(512);

    private SpaceFrontierField() {
    }

    public enum FrontierBiome {
        ROCKY_ARCHIPELAGO("rocky_archipelago", BIOME_ROCKY),
        ICE_RING("ice_ring", BIOME_ICE),
        PYROCLASTIC_RIFT("pyroclastic_rift", BIOME_PYRO),
        DEEP_ABYSS("deep_abyss", BIOME_ABYSS),
        FAR_REACH("far_reach", BIOME_FAR_REACH);

        private final String id;
        private final int code;

        FrontierBiome(String id, int code) {
            this.id = id;
            this.code = code;
        }

        public String id() {
            return id;
        }

        public int code() {
            return code;
        }

        public static FrontierBiome fromCode(int code) {
            return switch (code) {
                case BIOME_ROCKY -> ROCKY_ARCHIPELAGO;
                case BIOME_ICE -> ICE_RING;
                case BIOME_PYRO -> PYROCLASTIC_RIFT;
                case BIOME_ABYSS -> DEEP_ABYSS;
                default -> FAR_REACH;
            };
        }

        public static FrontierBiome fromId(String raw) {
            if (raw == null || raw.isBlank()) {
                return null;
            }
            String norm = raw.trim().toLowerCase(Locale.ROOT).replace('-', '_');
            for (FrontierBiome b : values()) {
                if (b.id.equals(norm)) {
                    return b;
                }
            }
            return null;
        }
    }

    public record PlanetoidInfo(
            int cx, int cy, int cz,
            int radius,
            double sx, double sy, double sz,
            FrontierBiome biome,
            int subStyle,
            boolean major,
            boolean megaMoon,
            boolean hasArch,
            boolean hasStructure,
            boolean hasOasis,
            int cacheX, int cacheY, int cacheZ,
            int cache2X, int cache2Y, int cache2Z,
            boolean hasSecondCache,
            long seed,
            int minX, int maxX, int minY, int maxY, int minZ, int maxZ
    ) {
        public double maxScaleRadius() {
            return radius * Math.max(sx, Math.max(sy, sz));
        }
    }

    public record SignalBearing(
            double targetX,
            double targetY,
            double targetZ,
            double distance,
            double angleDeltaDeg,
            double strength,
            boolean megaSignal
    ) {
    }

    /**
     * Returns canonical Frontier biome at (x, z), or {@code null} inside the orbital hub ({@code R < 385}).
     */
    public static FrontierBiome getBiome(double x, double z) {
        int code = classifyBiomeCode(x, z);
        return (code < 0) ? null : FrontierBiome.fromCode(code);
    }

    /**
     * Checks whether a point lies inside a major planetoid gravity well ({@code R >= 22}, distance {@code <= radius + 10}).
     */
    public static PlanetoidInfo findGravityWell(double x, double y, double z) {
        if (Math.hypot(x, z) < HUB_SAFE_RADIUS - 16.0) {
            return null;
        }
        int cellX = Math.floorDiv((int) Math.floor(x), CELL_SIZE);
        int cellZ = Math.floorDiv((int) Math.floor(z), CELL_SIZE);

        PlanetoidInfo best = null;
        double bestDistSq = Double.MAX_VALUE;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                for (PlanetoidInfo p : getCellPlanetoids(cellX + dx, cellZ + dz)) {
                    if (!p.major || p.radius < 22) {
                        continue;
                    }
                    double wellR = p.radius + 10.0;
                    double rx = x - p.cx;
                    double ry = y - p.cy;
                    double rz = z - p.cz;
                    double dSq = rx * rx + ry * ry + rz * rz;
                    if (dSq <= wellR * wellR && dSq < bestDistSq) {
                        bestDistSq = dSq;
                        best = p;
                    }
                }
            }
        }
        return best;
    }

    /**
     * Finds the nearest major planetoid within {@code maxRange}.
     */
    public static PlanetoidInfo findNearestMajorPlanetoid(double x, double y, double z, double maxRange) {
        if (maxRange <= 0.0) {
            return null;
        }
        int cellX = Math.floorDiv((int) Math.floor(x), CELL_SIZE);
        int cellZ = Math.floorDiv((int) Math.floor(z), CELL_SIZE);
        int cellSpan = Math.max(1, (int) Math.ceil(maxRange / (double) CELL_SIZE) + 1);
        double maxSq = maxRange * maxRange;

        PlanetoidInfo best = null;
        double bestDistSq = maxSq;
        for (int dx = -cellSpan; dx <= cellSpan; dx++) {
            for (int dz = -cellSpan; dz <= cellSpan; dz++) {
                for (PlanetoidInfo p : getCellPlanetoids(cellX + dx, cellZ + dz)) {
                    if (!p.major) {
                        continue;
                    }
                    double rx = x - p.cx;
                    double ry = y - p.cy;
                    double rz = z - p.cz;
                    double dSq = rx * rx + ry * ry + rz * rz;
                    if (dSq <= bestDistSq) {
                        bestDistSq = dSq;
                        best = p;
                    }
                }
            }
        }
        return best;
    }

    /**
     * Returns {@code true} when outside the hub ({@code R >= 385}) and at least 32 blocks clear of any body.
     */
    public static boolean isDeepVacuum(double x, double y, double z) {
        if (Math.hypot(x, z) < HUB_SAFE_RADIUS) {
            return false;
        }
        int cellX = Math.floorDiv((int) Math.floor(x), CELL_SIZE);
        int cellZ = Math.floorDiv((int) Math.floor(z), CELL_SIZE);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                for (PlanetoidInfo p : getCellPlanetoids(cellX + dx, cellZ + dz)) {
                    double clearR = p.maxScaleRadius() * 1.15 + 32.0;
                    double rx = x - p.cx;
                    double ry = y - p.cy;
                    double rz = z - p.cz;
                    if (rx * rx + ry * ry + rz * rz < clearR * clearR) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    /**
     * Spoiler-free analog direction-finder: locates the strongest nearby planetoid/cache/Mega-Moon signal
     * within {@code maxRange} and computes view alignment angle and signal strength ({@code 0.05..1.0}).
     */
    public static SignalBearing findNearestSignal(Vec3 origin, Vec3 lookDir, double maxRange) {
        if (origin == null || maxRange <= 0.0) {
            return null;
        }
        double ox = origin.x();
        double oy = origin.y();
        double oz = origin.z();
        Vec3 look = (lookDir == null || lookDir.lengthSquared() < 1.0e-4)
                ? new Vec3(0.0, 0.0, 1.0)
                : lookDir.normalize();

        PlanetoidInfo localWell = findGravityWell(ox, oy, oz);
        if (localWell != null) {
            double c1x = localWell.cacheX + 0.5;
            double c1y = localWell.cacheY + 0.5;
            double c1z = localWell.cacheZ + 0.5;
            double d1 = dist3d(ox, oy, oz, c1x, c1y, c1z);

            double tx = c1x;
            double ty = c1y;
            double tz = c1z;
            double chosenDist = d1;
            if (localWell.hasSecondCache) {
                double c2x = localWell.cache2X + 0.5;
                double c2y = localWell.cache2Y + 0.5;
                double c2z = localWell.cache2Z + 0.5;
                double d2 = dist3d(ox, oy, oz, c2x, c2y, c2z);
                if (d2 > 6.0 && (chosenDist <= 6.0 || d2 < chosenDist)) {
                    tx = c2x;
                    ty = c2y;
                    tz = c2z;
                    chosenDist = d2;
                }
            }
            if (chosenDist > 6.0 && chosenDist <= maxRange) {
                return buildSignalBearing(ox, oy, oz, look, tx, ty, tz, chosenDist, maxRange, localWell.megaMoon);
            }
        }

        int cellX = Math.floorDiv((int) Math.floor(ox), CELL_SIZE);
        int cellZ = Math.floorDiv((int) Math.floor(oz), CELL_SIZE);
        int cellSpan = Math.max(1, (int) Math.ceil(maxRange / (double) CELL_SIZE) + 1);

        PlanetoidInfo best = null;
        double bestScore = Double.MAX_VALUE;
        double bestDist = Double.MAX_VALUE;

        for (int dx = -cellSpan; dx <= cellSpan; dx++) {
            for (int dz = -cellSpan; dz <= cellSpan; dz++) {
                for (PlanetoidInfo p : getCellPlanetoids(cellX + dx, cellZ + dz)) {
                    if (!p.major) {
                        continue;
                    }
                    if (localWell != null && p.cx == localWell.cx && p.cy == localWell.cy && p.cz == localWell.cz) {
                        continue;
                    }
                    double d = dist3d(ox, oy, oz, p.cx + 0.5, p.cy + 0.5, p.cz + 0.5);
                    if (d > maxRange || d < 8.0) {
                        continue;
                    }
                    double score = p.megaMoon ? (d * 0.72) : d;
                    if (score < bestScore) {
                        bestScore = score;
                        bestDist = d;
                        best = p;
                    }
                }
            }
        }
        if (best == null) {
            return null;
        }
        return buildSignalBearing(ox, oy, oz, look, best.cx + 0.5, best.cy + 0.5, best.cz + 0.5, bestDist, maxRange, best.megaMoon);
    }

    private static SignalBearing buildSignalBearing(
            double ox, double oy, double oz, Vec3 look,
            double tx, double ty, double tz, double dist, double maxRange, boolean megaSignal
    ) {
        Vec3 raw = new Vec3(tx - ox, ty - oy, tz - oz);
        Vec3 toTarget = raw.lengthSquared() > 1.0e-6 ? raw.normalize() : raw;
        double dot = Math.max(-1.0, Math.min(1.0, look.dot(toTarget)));
        double angleDeg = Math.toDegrees(Math.acos(dot));
        double alignFactor = Math.max(0.0, (dot + 0.25) / 1.25);
        double proxFactor = Math.max(0.0, Math.min(1.0, 1.0 - (dist / Math.max(1.0, maxRange))));
        double rawStrength = (0.18 + 0.82 * alignFactor * alignFactor) * (0.34 + 0.66 * proxFactor);
        if (megaSignal) {
            rawStrength = Math.min(1.0, rawStrength * 1.15);
        }
        double clampedStrength = Math.max(0.05, Math.min(1.0, rawStrength));
        return new SignalBearing(tx, ty, tz, dist, angleDeg, clampedStrength, megaSignal);
    }

    /**
     * Deterministic deep-vacuum comet dust streams (radial highways + belt-boundary rings).
     */
    public static Vec3 getCometStreamBoost(Vec3 pos) {
        if (pos == null) {
            return null;
        }
        double x = pos.x();
        double y = pos.y();
        double z = pos.z();
        double r = Math.hypot(x, z);
        if (r < 420.0 || r > BORDER_LIMIT - 80.0 || y < 118.0 || y > 176.0) {
            return null;
        }
        if (!isDeepVacuum(x, y, z)) {
            return null;
        }

        // 1. Four radial highway streams extending from the cardinal outer gates (N/S/E/W)
        if (x >= 420.0 && Math.abs(z + 24.0) <= 15.0 && Math.abs(y - 152.0) <= 14.0) {
            return new Vec3(0.24, (152.0 - y) * 0.015, (-24.0 - z) * 0.012);
        }
        if (x <= -420.0 && Math.abs(z + 32.0) <= 15.0 && Math.abs(y - 152.0) <= 14.0) {
            return new Vec3(-0.24, (152.0 - y) * 0.015, (-32.0 - z) * 0.012);
        }
        if (z >= 420.0 && Math.abs(x + 42.0) <= 15.0 && Math.abs(y - 164.0) <= 14.0) {
            return new Vec3((-42.0 - x) * 0.012, (164.0 - y) * 0.015, 0.24);
        }
        if (z <= -420.0 && Math.abs(x - 78.0) <= 15.0 && Math.abs(y - 166.0) <= 14.0) {
            return new Vec3((78.0 - x) * 0.012, (166.0 - y) * 0.015, -0.24);
        }

        // 2. Orbital ring streams along belt boundaries (R ~ 740, 1580, 2560, then every 1100 blocks)
        double[] ringRadii = {740.0, 1580.0, 2560.0};
        for (int i = 0; i < ringRadii.length; i++) {
            double rr = ringRadii[i];
            if (Math.abs(r - rr) <= 16.0 && Math.abs(y - 148.0) <= 15.0) {
                double dirSign = ((i & 1) == 0) ? 1.0 : -1.0;
                double tx = (-z / r) * dirSign;
                double tz = (x / r) * dirSign;
                return new Vec3(tx * 0.23, (148.0 - y) * 0.014, tz * 0.23);
            }
        }
        if (r >= 3400.0) {
            double bandPos = (r - 3400.0) % 1100.0;
            if (bandPos <= 30.0 && Math.abs(y - 148.0) <= 15.0) {
                double tx = -z / r;
                double tz = x / r;
                return new Vec3(tx * 0.23, (148.0 - y) * 0.014, tz * 0.23);
            }
        }
        return null;
    }

    public static PlanetoidInfo[] getCellPlanetoids(int cellX, int cellZ) {
        long key = (((long) cellX) << 32) ^ (cellZ & 0xFFFFFFFFL);
        PlanetoidInfo[] cached = CELL_CACHE.get(key);
        if (cached != null) {
            return cached;
        }
        PlanetoidInfo[] computed = generateCellPlanetoids(cellX, cellZ);
        if (CELL_CACHE.size() > MAX_CELL_CACHE) {
            CELL_CACHE.clear();
        }
        CELL_CACHE.put(key, computed);
        return computed;
    }

    public static PlanetoidInfo[] generateCellPlanetoids(int cellX, int cellZ) {
        double cellCenterR = Math.hypot((cellX + 0.5) * CELL_SIZE, (cellZ + 0.5) * CELL_SIZE);
        if (cellCenterR < HUB_SAFE_RADIUS - 200.0 || cellCenterR > BORDER_LIMIT + 300.0) {
            return new PlanetoidInfo[0];
        }

        long cellSeed = mix64(FRONTIER_SEED ^ (cellX * 0x9E3779B97F4A7C15L) ^ (cellZ * 0xBF58476D1CE4E5B9L));
        SplittableRandom rng = new SplittableRandom(cellSeed);

        int majorTarget = (rng.nextInt(100) < 62) ? 2 : 1;
        int minorTarget = 2 + rng.nextInt(2);
        List<PlanetoidInfo> out = new ArrayList<>(majorTarget + minorTarget);

        for (int m = 0; m < majorTarget; m++) {
            for (int attempt = 0; attempt < 8; attempt++) {
                int cx = cellX * CELL_SIZE + 26 + rng.nextInt(CELL_SIZE - 52);
                int cz = cellZ * CELL_SIZE + 26 + rng.nextInt(CELL_SIZE - 52);
                int biomeCode = classifyBiomeCode(cx, cz);
                if (biomeCode < 0) {
                    continue;
                }
                int subStyle = (biomeCode == BIOME_FAR_REACH) ? outerSubStyle(cx, cz) : biomeCode;
                boolean megaMoon = (biomeCode == BIOME_FAR_REACH && m == 0 && rng.nextInt(100) < 18);

                int radius;
                if (megaMoon) {
                    radius = 54 + rng.nextInt(15);
                } else {
                    radius = switch (biomeCode) {
                        case BIOME_ROCKY -> (m == 0) ? (30 + rng.nextInt(23)) : (22 + rng.nextInt(15));
                        case BIOME_ICE -> (m == 0) ? (34 + rng.nextInt(25)) : (28 + rng.nextInt(15));
                        case BIOME_PYRO -> (m == 0) ? (32 + rng.nextInt(25)) : (26 + rng.nextInt(15));
                        case BIOME_ABYSS -> (m == 0) ? (36 + rng.nextInt(27)) : (30 + rng.nextInt(16));
                        default -> (m == 0) ? (34 + rng.nextInt(25)) : (26 + rng.nextInt(16));
                    };
                }

                double sx = 0.90 + rng.nextDouble() * 0.22;
                double sy = 0.78 + rng.nextDouble() * 0.22;
                double sz = 0.90 + rng.nextDouble() * 0.22;
                int boundXZ = (int) Math.ceil(radius * Math.max(sx, sz) * 1.24) + 10;
                int boundY = (int) Math.ceil(radius * sy * 1.24) + 12;

                if (Math.hypot(cx, cz) - boundXZ < HUB_SAFE_RADIUS) {
                    continue;
                }
                if (Math.abs(cx) + boundXZ > BORDER_LIMIT || Math.abs(cz) + boundXZ > BORDER_LIMIT) {
                    continue;
                }

                int cy = 96 + rng.nextInt(96);
                cy = Math.max(20 + boundY, Math.min(245 - boundY, cy));

                if (!hasSpacing(out, cx, cy, cz, radius)) {
                    continue;
                }

                long bodySeed = rng.nextLong();
                boolean hasArch = (subStyle == BIOME_ROCKY && radius >= 34 && rng.nextInt(100) < 55);
                boolean hasStructure = (rng.nextInt(100) < 62);
                boolean hasOasis = (subStyle == BIOME_ABYSS && !megaMoon && radius >= 34 && rng.nextInt(100) < 35);

                int cacheX = cx;
                int cacheY = cy - 2;
                int cacheZ = cz;
                boolean hasSecondCache = false;
                int cache2X = cx;
                int cache2Y = cy;
                int cache2Z = cz;

                if (megaMoon) {
                    cacheX = cx - 2;
                    cacheY = cy - 2;
                    cacheZ = cz;
                    hasSecondCache = true;
                    cache2X = cx + 2;
                    cache2Y = cy - 2;
                    cache2Z = cz;
                } else if (hasStructure && subStyle == BIOME_ICE) {
                    hasSecondCache = true;
                    cache2X = cx + (int) (radius * 0.45);
                    cache2Y = cy + (int) (radius * sy * 0.48) + 1;
                    cache2Z = cz;
                } else if (hasStructure && subStyle == BIOME_ABYSS) {
                    hasSecondCache = true;
                    cache2X = cx - (int) (radius * 0.42);
                    cache2Y = cy + (int) (radius * sy * 0.42) + 1;
                    cache2Z = cz + 2;
                }

                out.add(new PlanetoidInfo(
                        cx, cy, cz, radius, sx, sy, sz,
                        FrontierBiome.fromCode(biomeCode), subStyle, true, megaMoon,
                        hasArch, hasStructure, hasOasis,
                        cacheX, cacheY, cacheZ,
                        cache2X, cache2Y, cache2Z, hasSecondCache,
                        bodySeed,
                        cx - boundXZ, cx + boundXZ, cy - boundY, cy + boundY, cz - boundXZ, cz + boundXZ
                ));
                break;
            }
        }

        for (int k = 0; k < minorTarget; k++) {
            for (int attempt = 0; attempt < 6; attempt++) {
                int cx = cellX * CELL_SIZE + 18 + rng.nextInt(CELL_SIZE - 36);
                int cz = cellZ * CELL_SIZE + 18 + rng.nextInt(CELL_SIZE - 36);
                int biomeCode = classifyBiomeCode(cx, cz);
                if (biomeCode < 0) {
                    continue;
                }
                int subStyle = (biomeCode == BIOME_FAR_REACH) ? outerSubStyle(cx, cz) : biomeCode;
                int radius = 7 + rng.nextInt(9);
                double sx = 0.88 + rng.nextDouble() * 0.28;
                double sy = 0.80 + rng.nextDouble() * 0.26;
                double sz = 0.88 + rng.nextDouble() * 0.28;
                int boundXZ = (int) Math.ceil(radius * Math.max(sx, sz) * 1.28) + 4;
                int boundY = (int) Math.ceil(radius * sy * 1.28) + 4;

                if (Math.hypot(cx, cz) - boundXZ < HUB_SAFE_RADIUS) {
                    continue;
                }
                if (Math.abs(cx) + boundXZ > BORDER_LIMIT || Math.abs(cz) + boundXZ > BORDER_LIMIT) {
                    continue;
                }

                int cy = 82 + rng.nextInt(126);
                if (!hasSpacing(out, cx, cy, cz, radius)) {
                    continue;
                }

                out.add(new PlanetoidInfo(
                        cx, cy, cz, radius, sx, sy, sz,
                        FrontierBiome.fromCode(biomeCode), subStyle, false, false,
                        false, false, false,
                        cx, cy, cz, cx, cy, cz, false,
                        rng.nextLong(),
                        cx - boundXZ, cx + boundXZ, cy - boundY, cy + boundY, cz - boundXZ, cz + boundXZ
                ));
                break;
            }
        }

        return out.toArray(new PlanetoidInfo[0]);
    }

    private static boolean hasSpacing(List<PlanetoidInfo> existing, int cx, int cy, int cz, int radius) {
        for (PlanetoidInfo o : existing) {
            double minDist = (radius + o.radius) * 1.32 + 16.0;
            double dx = cx - o.cx;
            double dy = cy - o.cy;
            double dz = cz - o.cz;
            if (dx * dx + dy * dy + dz * dz < minDist * minDist) {
                return false;
            }
        }
        return true;
    }

    public static int classifyBiomeCode(double x, double z) {
        double r = Math.hypot(x, z);
        if (r < HUB_SAFE_RADIUS) {
            return -1;
        }
        if (r < ROCKY_END) {
            return BIOME_ROCKY;
        }
        if (r < RING_END) {
            return (x + z < 0.0) ? BIOME_ICE : BIOME_PYRO;
        }
        if (r < ABYSS_END) {
            return BIOME_ABYSS;
        }
        return BIOME_FAR_REACH;
    }

    public static int outerSubStyle(double x, double z) {
        double nA = valueNoise3D(x * 0.0014, 0.5, z * 0.0014, FRONTIER_SEED ^ 0xA5A5A5A55A5A5A5AL);
        double nB = valueNoise3D(x * 0.0014 + 17.3, 1.5, z * 0.0014 - 11.9, FRONTIER_SEED ^ 0x5A5A5A5AA5A5A5A5L);
        if (nA < 0.5) {
            return (nB < 0.5) ? BIOME_ROCKY : BIOME_ICE;
        }
        return (nB < 0.5) ? BIOME_PYRO : BIOME_ABYSS;
    }

    public static double valueNoise3D(double x, double y, double z, long seed) {
        int ix = fastFloor(x);
        int iy = fastFloor(y);
        int iz = fastFloor(z);
        double fx = x - ix;
        double fy = y - iy;
        double fz = z - iz;
        double ux = fx * fx * (3.0 - 2.0 * fx);
        double uy = fy * fy * (3.0 - 2.0 * fy);
        double uz = fz * fz * (3.0 - 2.0 * fz);

        double c000 = hash01(ix, iy, iz, seed);
        double c100 = hash01(ix + 1, iy, iz, seed);
        double c010 = hash01(ix, iy + 1, iz, seed);
        double c110 = hash01(ix + 1, iy + 1, iz, seed);
        double c001 = hash01(ix, iy, iz + 1, seed);
        double c101 = hash01(ix + 1, iy, iz + 1, seed);
        double c011 = hash01(ix, iy + 1, iz + 1, seed);
        double c111 = hash01(ix + 1, iy + 1, iz + 1, seed);

        double x00 = c000 + (c100 - c000) * ux;
        double x10 = c010 + (c110 - c010) * ux;
        double x01 = c001 + (c101 - c001) * ux;
        double x11 = c011 + (c111 - c011) * ux;
        double y0 = x00 + (x10 - x00) * uy;
        double y1 = x01 + (x11 - x01) * uy;
        return y0 + (y1 - y0) * uz;
    }

    private static double hash01(int x, int y, int z, long seed) {
        long h = mix64((x * 0x9E3779B97F4A7C15L) ^ (y * 0xBF58476D1CE4E5B9L) ^ (z * 0x94D049BB133111EBL) ^ seed);
        return ((h >>> 11) * 0x1.0p-53);
    }

    private static int fastFloor(double v) {
        int i = (int) v;
        return (v < i) ? (i - 1) : i;
    }

    public static long mix64(long z) {
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    private static double dist3d(double ax, double ay, double az, double bx, double by, double bz) {
        double dx = ax - bx;
        double dy = ay - by;
        double dz = az - bz;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }
}
