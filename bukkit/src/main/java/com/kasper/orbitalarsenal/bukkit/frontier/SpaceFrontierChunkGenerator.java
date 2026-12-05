package com.kasper.orbitalarsenal.bukkit.frontier;

import com.kasper.orbitalarsenal.common.frontier.SpaceFrontierField;
import com.kasper.orbitalarsenal.common.frontier.SpaceFrontierField.PlanetoidInfo;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Biome;
import org.bukkit.block.data.BlockData;
import org.bukkit.generator.BiomeProvider;
import org.bukkit.generator.ChunkGenerator;
import org.bukkit.generator.WorldInfo;

/**
 * Built-in async off-main-thread Open-World Space Frontier {@link ChunkGenerator} (20,000 x 20,000).
 * <p>
 * Consumes {@link SpaceFrontierField#getCellPlanetoids(int, int)},
 * {@link SpaceFrontierField#valueNoise3D(double, double, double, long)}, and
 * {@link SpaceFrontierField#mix64(long)} directly from {@code :common} so generated terrain,
 * gravity wells, analog direction-finder bearings, and biome boundaries are 100% bitwise-aligned.
 */
public final class SpaceFrontierChunkGenerator extends ChunkGenerator {

    public static final BiomeProvider VOID_BIOME_PROVIDER = new BiomeProvider() {
        private volatile List<Biome> cachedBiomes;

        @Override
        public Biome getBiome(WorldInfo worldInfo, int x, int y, int z) {
            return Biome.THE_VOID;
        }

        @Override
        public List<Biome> getBiomes(WorldInfo worldInfo) {
            List<Biome> list = cachedBiomes;
            if (list == null) {
                list = List.of(Biome.THE_VOID);
                cachedBiomes = list;
            }
            return list;
        }
    };

    private volatile boolean blockDataReady = false;
    private BlockData bdCopperBulbLit;
    private BlockData bdAmethystClusterUp;
    private BlockData bdAzaleaLeavesPersistent;
    private BlockData bdEndRodUp;
    private BlockData bdWaterSource;

    private void ensureBlockData() {
        if (blockDataReady) {
            return;
        }
        synchronized (this) {
            if (blockDataReady) {
                return;
            }
            bdCopperBulbLit = safeData("minecraft:copper_bulb[lit=true,powered=false]", Material.SEA_LANTERN);
            bdAmethystClusterUp = safeData("minecraft:amethyst_cluster[facing=up,waterlogged=false]", Material.AMETHYST_BLOCK);
            bdAzaleaLeavesPersistent = safeData("minecraft:flowering_azalea_leaves[persistent=true,waterlogged=false]", Material.MOSS_BLOCK);
            bdEndRodUp = safeData("minecraft:end_rod[facing=up]", Material.END_ROD);
            bdWaterSource = safeData("minecraft:water[level=0]", Material.WATER);
            blockDataReady = true;
        }
    }

    private static BlockData safeData(String raw, Material fallback) {
        try {
            return Bukkit.createBlockData(raw);
        } catch (Throwable ignored) {
            try {
                return Bukkit.createBlockData(fallback);
            } catch (Throwable ignored2) {
                return null;
            }
        }
    }

    @Override
    public void generateNoise(WorldInfo worldInfo, Random random, int chunkX, int chunkZ, ChunkData chunkData) {
        int baseX = chunkX << 4;
        int baseZ = chunkZ << 4;

        // Fast O(1) hub rejection: Inner Hub (R < 385) is strictly void (owned by OrbitalSectorBuilder).
        double maxCornerR = Math.hypot(
                Math.max(Math.abs(baseX), Math.abs(baseX + 15)),
                Math.max(Math.abs(baseZ), Math.abs(baseZ + 15))
        );
        if (maxCornerR < SpaceFrontierField.HUB_SAFE_RADIUS) {
            return;
        }
        double minCornerR = Math.hypot(
                Math.min(Math.abs(baseX), Math.abs(baseX + 15)),
                Math.min(Math.abs(baseZ), Math.abs(baseZ + 15))
        );
        if (minCornerR > SpaceFrontierField.BORDER_LIMIT + 64.0) {
            return;
        }

        int cellX = Math.floorDiv(baseX + 8, SpaceFrontierField.CELL_SIZE);
        int cellZ = Math.floorDiv(baseZ + 8, SpaceFrontierField.CELL_SIZE);

        // Fast 3x3 macro-cell spatial lookup via shared :common SpaceFrontierField; O(1) exit on empty void chunks.
        List<PlanetoidInfo> hitting = null;
        int cMinX = baseX;
        int cMaxX = baseX + 15;
        int cMinZ = baseZ;
        int cMaxZ = baseZ + 15;

        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                PlanetoidInfo[] bodies = SpaceFrontierField.getCellPlanetoids(cellX + dx, cellZ + dz);
                for (PlanetoidInfo p : bodies) {
                    if (p.maxX() >= cMinX && p.minX() <= cMaxX && p.maxZ() >= cMinZ && p.minZ() <= cMaxZ) {
                        if (hitting == null) {
                            hitting = new ArrayList<>(2);
                        }
                        hitting.add(p);
                    }
                }
            }
        }

        if (hitting == null) {
            return;
        }

        ensureBlockData();
        int worldMinY = Math.max(chunkData.getMinHeight() + 1, 16);
        int worldMaxY = Math.min(chunkData.getMaxHeight() - 2, 245);

        for (PlanetoidInfo p : hitting) {
            rasterizePlanetoid(chunkData, baseX, baseZ, worldMinY, worldMaxY, p);
        }
    }

    private static void setBlockSafe(ChunkData chunkData, int lx, int wy, int lz, int minY, int maxY, Material mat) {
        if (wy >= minY && wy <= maxY) {
            chunkData.setBlock(lx, wy, lz, mat);
        }
    }

    private static void setBlockSafe(ChunkData chunkData, int lx, int wy, int lz, int minY, int maxY, BlockData data) {
        if (data != null && wy >= minY && wy <= maxY) {
            chunkData.setBlock(lx, wy, lz, data);
        }
    }

    private void rasterizePlanetoid(
            ChunkData chunkData, int baseX, int baseZ, int worldMinY, int worldMaxY, PlanetoidInfo p
    ) {
        int x0 = Math.max(baseX, p.minX());
        int x1 = Math.min(baseX + 15, p.maxX());
        int z0 = Math.max(baseZ, p.minZ());
        int z1 = Math.min(baseZ + 15, p.maxZ());
        int y0 = Math.max(worldMinY, p.minY());
        int y1 = Math.min(worldMaxY, p.maxY());

        double invRx = 1.0 / (p.radius() * p.sx());
        double invRy = 1.0 / (p.radius() * p.sy());
        double invRz = 1.0 / (p.radius() * p.sz());
        long hubSafeSq = (long) (SpaceFrontierField.HUB_SAFE_RADIUS * SpaceFrontierField.HUB_SAFE_RADIUS);

        // 1. Primary sculpted body, craters, tunnels, chambers, ore veins, and contained lava pockets
        for (int wx = x0; wx <= x1; wx++) {
            int lx = wx - baseX;
            int dx = wx - p.cx();
            for (int wz = z0; wz <= z1; wz++) {
                int lz = wz - baseZ;
                int dz = wz - p.cz();
                double hNormSq = (dx * invRx) * (dx * invRx) + (dz * invRz) * (dz * invRz);
                if (hNormSq > 1.72) {
                    continue;
                }
                if (wx * (long) wx + wz * (long) wz < hubSafeSq) {
                    continue;
                }

                for (int wy = y0; wy <= y1; wy++) {
                    int dy = wy - p.cy();
                    double normDist = evalBodyNormDist(wx, wy, wz, dx, dy, dz, invRx, invRy, invRz, p);
                    boolean inArch = p.hasArch() && isInsideNaturalArch(dx, dy, dz, p);

                    if (normDist <= 1.0 || inArch) {
                        if (p.major() && !inArch && isCarvedVoid(wx, wy, wz, dx, dy, dz, normDist, p)) {
                            if ((p.subStyle() == SpaceFrontierField.BIOME_ROCKY
                                    || p.subStyle() == SpaceFrontierField.BIOME_ICE)
                                    && normDist < 0.78
                                    && !isCarvedVoid(wx, wy - 1, wz, dx, dy - 1, dz,
                                    evalBodyNormDist(wx, wy - 1, wz, dx, dy - 1, dz, invRx, invRy, invRz, p), p)) {
                                long ch = SpaceFrontierField.mix64((wx * 41231L) ^ (wy * 91813L) ^ (wz * 71933L) ^ p.seed());
                                if ((ch & 31L) == 0L && bdAmethystClusterUp != null) {
                                    chunkData.setBlock(lx, wy, lz, bdAmethystClusterUp);
                                }
                            }
                            continue;
                        }

                        Material mat = pickVoxelMaterial(wx, wy, wz, dx, dy, dz, normDist, inArch, p);
                        if (mat != null && mat != Material.AIR) {
                            chunkData.setBlock(lx, wy, lz, mat);
                        }
                    }
                }
            }
        }

        // 2. Natural Quartz Oasis dome (Deep Abyss rare feature)
        if (p.hasOasis()) {
            rasterizeQuartzOasis(chunkData, baseX, baseZ, worldMinY, worldMaxY, p);
        }

        // 3. Subtle unlabelled landmark structures (surveyor mast, frozen wreck ribs, charred derrick, derelict hull)
        if (p.hasStructure() && p.major()) {
            rasterizeLandmarkStructure(chunkData, baseX, baseZ, worldMinY, worldMaxY, p);
        }

        // 4. Mega-Moon Sealed Ancient Vault chamber framing
        if (p.megaMoon()) {
            rasterizeAncientVault(chunkData, baseX, baseZ, worldMinY, worldMaxY, p);
        }

        // 5. Physical hidden loot containers (BARREL / CHEST) on major planetoids with guaranteed floor + air clearance
        if (p.major()) {
            placePhysicalCache(chunkData, baseX, baseZ, worldMinY, worldMaxY, p.cacheX(), p.cacheY(), p.cacheZ(),
                    (p.megaMoon() || p.subStyle() == SpaceFrontierField.BIOME_ABYSS) ? Material.CHEST : Material.BARREL);
            if (p.hasSecondCache()) {
                placePhysicalCache(chunkData, baseX, baseZ, worldMinY, worldMaxY, p.cache2X(), p.cache2Y(), p.cache2Z(),
                        p.megaMoon() ? Material.CHEST : Material.BARREL);
            }
        }
    }

    private void placePhysicalCache(
            ChunkData chunkData, int baseX, int baseZ, int minY, int maxY, int tx, int ty, int tz, Material containerMat
    ) {
        for (int ox = -1; ox <= 1; ox++) {
            int wx = tx + ox;
            if (wx < baseX || wx > baseX + 15) {
                continue;
            }
            int lx = wx - baseX;
            for (int oz = -1; oz <= 1; oz++) {
                int wz = tz + oz;
                if (wz < baseZ || wz > baseZ + 15) {
                    continue;
                }
                int lz = wz - baseZ;
                setBlockSafe(chunkData, lx, ty - 1, lz, minY, maxY, Material.POLISHED_DEEPSLATE);
                if (ox == 0 && oz == 0) {
                    setBlockSafe(chunkData, lx, ty, lz, minY, maxY, containerMat);
                } else {
                    setBlockSafe(chunkData, lx, ty, lz, minY, maxY, Material.AIR);
                }
                setBlockSafe(chunkData, lx, ty + 1, lz, minY, maxY, Material.AIR);
                setBlockSafe(chunkData, lx, ty + 2, lz, minY, maxY, Material.AIR);
            }
        }
    }

    private void rasterizeAncientVault(
            ChunkData chunkData, int baseX, int baseZ, int minY, int maxY, PlanetoidInfo p
    ) {
        int vx = p.cx();
        int vy = p.cy() - 2;
        int vz = p.cz();
        for (int ox = -4; ox <= 4; ox++) {
            int wx = vx + ox;
            if (wx < baseX || wx > baseX + 15) {
                continue;
            }
            int lx = wx - baseX;
            for (int oz = -4; oz <= 4; oz++) {
                int wz = vz + oz;
                if (wz < baseZ || wz > baseZ + 15) {
                    continue;
                }
                int lz = wz - baseZ;
                for (int oy = -1; oy <= 5; oy++) {
                    int wy = vy + oy;
                    boolean wall = (Math.abs(ox) == 4 || Math.abs(oz) == 4 || oy == -1 || oy == 5);
                    if (wall) {
                        if (ox == 4 && Math.abs(oz) <= 1 && oy >= 0 && oy <= 3) {
                            setBlockSafe(chunkData, lx, wy, lz, minY, maxY, Material.AIR);
                        } else if (oy == -1 && (ox == 0 || oz == 0)) {
                            setBlockSafe(chunkData, lx, wy, lz, minY, maxY, Material.GILDED_BLACKSTONE);
                        } else if (oy == 5 && Math.abs(ox) <= 1 && Math.abs(oz) <= 1) {
                            setBlockSafe(chunkData, lx, wy, lz, minY, maxY, Material.SEA_LANTERN);
                        } else if (((ox + oy + oz) & 7) == 0) {
                            setBlockSafe(chunkData, lx, wy, lz, minY, maxY, Material.GILDED_BLACKSTONE);
                        } else {
                            setBlockSafe(chunkData, lx, wy, lz, minY, maxY, Material.OBSIDIAN);
                        }
                    } else {
                        setBlockSafe(chunkData, lx, wy, lz, minY, maxY, Material.AIR);
                    }
                }
            }
        }
        int[][] relics = {{-3, 0, -3}, {3, 0, -3}, {-3, 0, 3}, {3, 0, 3}};
        for (int i = 0; i < relics.length; i++) {
            int wx = vx + relics[i][0];
            int wz = vz + relics[i][2];
            if (wx >= baseX && wx <= baseX + 15 && wz >= baseZ && wz <= baseZ + 15) {
                setBlockSafe(chunkData, wx - baseX, vy, wz - baseZ, minY, maxY,
                        (i == 0) ? Material.ANCIENT_DEBRIS : Material.DEEPSLATE_DIAMOND_ORE);
            }
        }
    }

    private void rasterizeQuartzOasis(
            ChunkData chunkData, int baseX, int baseZ, int minY, int maxY, PlanetoidInfo p
    ) {
        int ox = p.cx();
        int oz = p.cz();
        int floorY = p.cy() + (int) Math.round(p.radius() * p.sy() * 0.78);
        int domeR = 7;

        for (int dx = -domeR; dx <= domeR; dx++) {
            int wx = ox + dx;
            if (wx < baseX || wx > baseX + 15) {
                continue;
            }
            int lx = wx - baseX;
            for (int dz = -domeR; dz <= domeR; dz++) {
                int wz = oz + dz;
                if (wz < baseZ || wz > baseZ + 15) {
                    continue;
                }
                int lz = wz - baseZ;
                double hr = Math.hypot(dx, dz);
                if (hr > domeR + 0.4) {
                    continue;
                }

                setBlockSafe(chunkData, lx, floorY - 2, lz, minY, maxY, Material.POLISHED_DEEPSLATE);
                if (Math.abs(dx) <= 1 && Math.abs(dz) <= 1) {
                    if (bdWaterSource != null) {
                        setBlockSafe(chunkData, lx, floorY - 1, lz, minY, maxY, bdWaterSource);
                    } else {
                        setBlockSafe(chunkData, lx, floorY - 1, lz, minY, maxY, Material.WATER);
                    }
                    setBlockSafe(chunkData, lx, floorY, lz, minY, maxY, Material.AIR);
                } else {
                    setBlockSafe(chunkData, lx, floorY - 1, lz, minY, maxY, Material.MOSS_BLOCK);
                    setBlockSafe(chunkData, lx, floorY, lz, minY, maxY, Material.AIR);
                }

                for (int dy = 1; dy <= domeR; dy++) {
                    int wy = floorY + dy;
                    double sr = Math.sqrt(dx * dx + dy * dy + dz * dz);
                    if (sr <= domeR - 0.65) {
                        setBlockSafe(chunkData, lx, wy, lz, minY, maxY, Material.AIR);
                    } else if (sr <= domeR + 0.45) {
                        boolean rib = (dx == 0 || dz == 0 || dy == 1);
                        setBlockSafe(chunkData, lx, wy, lz, minY, maxY, rib ? Material.TINTED_GLASS : Material.GLASS);
                    }
                }

                if (dx == 3 && dz == 2) {
                    setBlockSafe(chunkData, lx, floorY, lz, minY, maxY, Material.OAK_LOG);
                    setBlockSafe(chunkData, lx, floorY + 1, lz, minY, maxY, Material.SHROOMLIGHT);
                    setBlockSafe(chunkData, lx, floorY + 2, lz, minY, maxY, bdAzaleaLeavesPersistent);
                } else if (Math.abs(dx - 3) <= 1 && Math.abs(dz - 2) <= 1 && !(dx == 3 && dz == 2)) {
                    setBlockSafe(chunkData, lx, floorY + 1, lz, minY, maxY, bdAzaleaLeavesPersistent);
                }
            }
        }
    }

    private void rasterizeLandmarkStructure(
            ChunkData chunkData, int baseX, int baseZ, int minY, int maxY, PlanetoidInfo p
    ) {
        int topY = p.cy() + (int) Math.round(p.radius() * p.sy() * 0.88);
        if (p.subStyle() == SpaceFrontierField.BIOME_ROCKY) {
            int mx = p.cx() + 4;
            int mz = p.cz() - 3;
            if (mx >= baseX && mx <= baseX + 15 && mz >= baseZ && mz <= baseZ + 15) {
                int lx = mx - baseX;
                int lz = mz - baseZ;
                for (int y = topY - 4; y <= topY; y++) {
                    setBlockSafe(chunkData, lx, y, lz, minY, maxY, Material.WAXED_OXIDIZED_COPPER);
                }
                setBlockSafe(chunkData, lx, topY + 1, lz, minY, maxY, Material.IRON_BARS);
                setBlockSafe(chunkData, lx, topY + 2, lz, minY, maxY, Material.IRON_BARS);
                setBlockSafe(chunkData, lx, topY + 3, lz, minY, maxY, Material.IRON_BARS);
                if (bdCopperBulbLit != null) {
                    setBlockSafe(chunkData, lx, topY + 4, lz, minY, maxY, bdCopperBulbLit);
                } else {
                    setBlockSafe(chunkData, lx, topY + 4, lz, minY, maxY, Material.SEA_LANTERN);
                }
                setBlockSafe(chunkData, lx, topY + 5, lz, minY, maxY, Material.LIGHTNING_ROD);
            }
        } else if (p.subStyle() == SpaceFrontierField.BIOME_ICE) {
            int rx = p.cx() + (int) (p.radius() * 0.45);
            int ry = p.cy() + (int) (p.radius() * p.sy() * 0.48);
            int rz = p.cz();
            for (int i = -4; i <= 4; i++) {
                int wx = rx + i;
                if (wx < baseX || wx > baseX + 15) {
                    continue;
                }
                int lx = wx - baseX;
                for (int oz = -3; oz <= 3; oz++) {
                    int wz = rz + oz;
                    if (wz < baseZ || wz > baseZ + 15) {
                        continue;
                    }
                    int lz = wz - baseZ;
                    boolean rib = (Math.abs(i) % 3 == 0) && (Math.abs(oz) == 3 || Math.abs(oz) == 2);
                    if (oz == 0) {
                        setBlockSafe(chunkData, lx, ry, lz, minY, maxY, Material.DEEPSLATE_TILES);
                    }
                    if (rib) {
                        setBlockSafe(chunkData, lx, ry + 1, lz, minY, maxY, Material.OXIDIZED_COPPER);
                        setBlockSafe(chunkData, lx, ry + 2, lz, minY, maxY, Material.WEATHERED_CUT_COPPER);
                        if (Math.abs(oz) == 2) {
                            setBlockSafe(chunkData, lx, ry + 3, lz, minY, maxY, Material.IRON_BARS);
                        }
                    }
                }
            }
        } else if (p.subStyle() == SpaceFrontierField.BIOME_PYRO) {
            int dx0 = p.cx() - 3;
            int dz0 = p.cz() + 3;
            for (int ox = -2; ox <= 2; ox++) {
                int wx = dx0 + ox;
                if (wx < baseX || wx > baseX + 15) {
                    continue;
                }
                int lx = wx - baseX;
                for (int oz = -2; oz <= 2; oz++) {
                    int wz = dz0 + oz;
                    if (wz < baseZ || wz > baseZ + 15) {
                        continue;
                    }
                    int lz = wz - baseZ;
                    boolean corner = (Math.abs(ox) == 2 && Math.abs(oz) == 2);
                    boolean center = (ox == 0 && oz == 0);
                    if (corner) {
                        for (int y = topY - 4; y <= topY + 6; y++) {
                            setBlockSafe(chunkData, lx, y, lz, minY, maxY,
                                    (y > topY + 2) ? Material.IRON_BARS : Material.DEEPSLATE_TILES);
                        }
                    } else if (center) {
                        for (int y = topY - 2; y <= topY + 8; y++) {
                            setBlockSafe(chunkData, lx, y, lz, minY, maxY,
                                    (y == topY + 7) ? Material.MAGMA_BLOCK : Material.WAXED_CUT_COPPER);
                        }
                    } else if (Math.abs(ox) == 2 || Math.abs(oz) == 2) {
                        setBlockSafe(chunkData, lx, topY + 6, lz, minY, maxY, Material.IRON_BARS);
                    }
                }
            }
        } else if (p.subStyle() == SpaceFrontierField.BIOME_ABYSS) {
            int hx = p.cx() - (int) (p.radius() * 0.42);
            int hy = p.cy() + (int) (p.radius() * p.sy() * 0.42);
            int hz = p.cz() + 2;
            for (int ox = -4; ox <= 4; ox++) {
                int wx = hx + ox;
                if (wx < baseX || wx > baseX + 15) {
                    continue;
                }
                int lx = wx - baseX;
                for (int oz = -3; oz <= 3; oz++) {
                    int wz = hz + oz;
                    if (wz < baseZ || wz > baseZ + 15) {
                        continue;
                    }
                    int lz = wz - baseZ;
                    for (int oy = 0; oy <= 4; oy++) {
                        boolean shell = (oy == 0 || oy == 4 || Math.abs(oz) == 3 || ox == -4);
                        if (ox == 4 && Math.abs(oz) <= 1 && oy >= 1 && oy <= 3) {
                            setBlockSafe(chunkData, lx, hy + oy, lz, minY, maxY, Material.AIR);
                        } else if (shell) {
                            Material m;
                            if (oy == 4 && ox == 0 && oz == 0) {
                                m = Material.SEA_LANTERN;
                            } else if (Math.abs(oz) == 3 && oy == 2 && (ox & 1) == 0) {
                                m = Material.COPPER_GRATE;
                            } else if (((ox + oy + oz) & 3) == 0) {
                                m = Material.IRON_BLOCK;
                            } else {
                                m = Material.DEEPSLATE_TILES;
                            }
                            setBlockSafe(chunkData, lx, hy + oy, lz, minY, maxY, m);
                        } else {
                            setBlockSafe(chunkData, lx, hy + oy, lz, minY, maxY, Material.AIR);
                        }
                    }
                    if (ox == 0 && oz == 0 && bdEndRodUp != null) {
                        setBlockSafe(chunkData, lx, hy + 5, lz, minY, maxY, bdEndRodUp);
                        setBlockSafe(chunkData, lx, hy + 6, lz, minY, maxY, bdEndRodUp);
                    }
                }
            }
        }
    }

    private static double evalBodyNormDist(
            int wx, int wy, int wz, int dx, int dy, int dz,
            double invRx, double invRy, double invRz, PlanetoidInfo p
    ) {
        double nx = dx * invRx;
        double ny = dy * invRy;
        double nz = dz * invRz;
        double base = Math.sqrt(nx * nx + ny * ny + nz * nz);

        double n1 = SpaceFrontierField.valueNoise3D(wx * 0.055, wy * 0.055, wz * 0.055, p.seed()) * 2.0 - 1.0;
        double n2 = SpaceFrontierField.valueNoise3D(wx * 0.13, wy * 0.13, wz * 0.13, p.seed() ^ 0x517CC1B727220A95L) * 2.0 - 1.0;
        double deform = n1 * 0.15 + n2 * 0.055;

        double craterIndent = 0.0;
        if (p.major() && dy > -p.radius() * 0.2 && base > 0.65 && base < 1.25) {
            for (int c = 0; c < 3; c++) {
                long ch = SpaceFrontierField.mix64(p.seed() ^ (c * 0x9E3779B97F4A7C15L));
                double az = ((ch & 0xFFFFL) / 65535.0) * Math.PI * 2.0;
                double elev = 0.25 + (((ch >>> 16) & 0xFFFFL) / 65535.0) * 0.95;
                double crx = Math.cos(az) * Math.cos(elev);
                double cry = Math.sin(elev);
                double crz = Math.sin(az) * Math.cos(elev);
                double len = Math.max(0.001, base);
                double dot = (nx * crx + ny * cry + nz * crz) / len;
                if (dot > 0.84) {
                    double t = (dot - 0.84) / 0.16;
                    craterIndent += (t * t * 0.17) - (t * (1.0 - t) * 0.06);
                }
            }
        }

        return base - deform + craterIndent;
    }

    private static boolean isInsideNaturalArch(int dx, int dy, int dz, PlanetoidInfo p) {
        double r = p.radius();
        double spanX = r * 0.52;
        double localX = dx - r * 0.28;
        if (Math.abs(localX) > spanX + 3.0 || Math.abs(dz) > 5.0) {
            return false;
        }
        double u = localX / spanX;
        double archY = (r * p.sy() * 0.62) + (1.0 - u * u) * (r * 0.34);
        double distTube = Math.hypot(dy - archY, dz);
        return distTube <= 3.1;
    }

    private static boolean isCarvedVoid(
            int wx, int wy, int wz, int dx, int dy, int dz, double normDist, PlanetoidInfo p
    ) {
        double chR = p.megaMoon() ? 11.0 : Math.max(5.5, p.radius() * 0.22);
        if (dy >= -3 && dy <= chR * 0.85) {
            double dCh = Math.sqrt(dx * dx + (dy - 1.5) * (dy - 1.5) * 1.4 + dz * dz);
            if (dCh <= chR) {
                return true;
            }
        }

        if (p.megaMoon()) {
            double dUp = Math.sqrt(dx * dx + (dy - 14.0) * (dy - 14.0) * 1.3 + dz * dz);
            if (dUp <= 10.5 && dy >= 9) {
                return true;
            }
            if (dy >= -2 && dy <= 14 && (dx * dx + dz * dz) <= 10) {
                return true;
            }
        }

        if (isInsideEntryTunnel(dx, dy, dz, p, 0) || isInsideEntryTunnel(dx, dy, dz, p, 1)) {
            return true;
        }

        if (normDist < 0.96) {
            double freq = (p.subStyle() == SpaceFrontierField.BIOME_ABYSS) ? 0.072 : 0.082;
            double r1 = Math.abs(SpaceFrontierField.valueNoise3D(wx * freq, wy * freq, wz * freq, p.seed() ^ 0x123456789ABCDEFL) * 2.0 - 1.0);
            double r2 = Math.abs(SpaceFrontierField.valueNoise3D(wx * freq + 31.7, wy * freq - 19.3, wz * freq + 47.1, p.seed() ^ 0xFEDCBA987654321L) * 2.0 - 1.0);
            double thresh = (p.subStyle() == SpaceFrontierField.BIOME_ABYSS || p.megaMoon()) ? 0.135 : 0.105;
            if (r1 < thresh && r2 < thresh) {
                return true;
            }
        }
        return false;
    }

    private static boolean isInsideEntryTunnel(int dx, int dy, int dz, PlanetoidInfo p, int tunnelIdx) {
        long th = SpaceFrontierField.mix64(p.seed() ^ (tunnelIdx == 0 ? 0x6A09E667F3BCC908L : 0xBB67AE8584CAA73BL));
        double angle = ((th & 0xFFFFL) / 65535.0) * Math.PI * 2.0 + tunnelIdx * Math.PI;
        double dirX = Math.cos(angle);
        double dirZ = Math.sin(angle);
        double along = dx * dirX + dz * dirZ;
        if (along < 0.0 || along > p.radius() * 1.35) {
            return false;
        }
        double perp = -dx * dirZ + dz * dirX;
        double wobble = Math.sin(along * 0.16 + tunnelIdx * 2.0) * 2.2;
        double targetY = -1.0 + (along / Math.max(12.0, p.radius())) * (tunnelIdx == 0 ? 4.5 : -2.5);
        double distSq = (perp - wobble) * (perp - wobble) + (dy - targetY) * (dy - targetY);
        return distSq <= 3.1 * 3.1;
    }

    private static boolean isSafeContainedLavaSpot(
            int wx, int wy, int wz, int dx, int dy, int dz, double normDist, PlanetoidInfo p
    ) {
        return !isCarvedVoid(wx + 1, wy, wz, dx + 1, dy, dz, normDist, p)
                && !isCarvedVoid(wx - 1, wy, wz, dx - 1, dy, dz, normDist, p)
                && !isCarvedVoid(wx, wy, wz + 1, dx, dy, dz + 1, normDist, p)
                && !isCarvedVoid(wx, wy, wz - 1, dx, dy, dz - 1, normDist, p)
                && !isCarvedVoid(wx, wy - 1, wz, dx, dy - 1, dz, normDist, p);
    }

    private static Material pickVoxelMaterial(
            int wx, int wy, int wz, int dx, int dy, int dz, double normDist, boolean inArch, PlanetoidInfo p
    ) {
        long h = SpaceFrontierField.mix64((wx * 73856093L) ^ (wy * 19349663L) ^ (wz * 83492791L) ^ p.seed());
        int roll = (int) (Math.abs(h) % 1000);
        double oreNoise = SpaceFrontierField.valueNoise3D(wx * 0.22, wy * 0.22, wz * 0.22, p.seed() ^ 0x3C6EF372FE94F82BL);
        boolean surface = normDist > 0.86 || inArch;
        boolean deepCore = normDist < 0.44;

        return switch (p.subStyle()) {
            case SpaceFrontierField.BIOME_ROCKY -> {
                if (p.major() && normDist < 0.36 && normDist > 0.22) {
                    if (roll < 85) yield Material.BUDDING_AMETHYST;
                    if (roll < 550) yield Material.AMETHYST_BLOCK;
                    yield Material.CALCITE;
                }
                if (oreNoise > 0.82) {
                    if (deepCore && oreNoise > 0.86 && roll < 95) yield Material.DEEPSLATE_DIAMOND_ORE;
                    if (roll < 110) yield (deepCore ? Material.DEEPSLATE_GOLD_ORE : Material.GOLD_ORE);
                    if (roll < 440) yield Material.IRON_ORE;
                    if (roll < 740) yield Material.COPPER_ORE;
                    yield surface ? Material.TUFF : Material.DEEPSLATE;
                }
                if (surface) {
                    if (roll < 340) yield Material.ANDESITE;
                    if (roll < 620) yield Material.TUFF;
                    if (roll < 820) yield Material.COBBLESTONE;
                    yield Material.SMOOTH_BASALT;
                }
                yield (roll < 550) ? Material.DEEPSLATE : Material.TUFF;
            }
            case SpaceFrontierField.BIOME_ICE -> {
                if (p.major() && normDist < 0.40) {
                    if (roll < 85) yield Material.SEA_LANTERN;
                    if (roll < 380) yield Material.PRISMARINE;
                    if (roll < 650) yield Material.DARK_PRISMARINE;
                    yield Material.BLUE_ICE;
                }
                if (oreNoise > 0.80) {
                    if (deepCore && oreNoise > 0.84 && roll < 150) yield Material.DEEPSLATE_DIAMOND_ORE;
                    if (roll < 520) yield Material.AMETHYST_BLOCK;
                    yield Material.SEA_LANTERN;
                }
                if (surface) {
                    if (roll < 420) yield Material.PACKED_ICE;
                    if (roll < 680) yield Material.SNOW_BLOCK;
                    if (roll < 880) yield Material.BLUE_ICE;
                    yield Material.CALCITE;
                }
                yield (roll < 580) ? Material.PACKED_ICE : Material.BLUE_ICE;
            }
            case SpaceFrontierField.BIOME_PYRO -> {
                if (deepCore && oreNoise > 0.88 && roll < 45) {
                    yield Material.ANCIENT_DEBRIS;
                }
                if (deepCore && oreNoise > 0.91 && roll >= 45 && roll < 80) {
                    yield Material.RAW_GOLD_BLOCK;
                }
                if (p.major() && normDist < 0.56 && normDist > 0.36 && oreNoise > 0.86 && roll < 110
                        && isSafeContainedLavaSpot(wx, wy, wz, dx, dy, dz, normDist, p)) {
                    yield Material.LAVA;
                }
                if (p.major() && normDist < 0.68 && normDist > 0.40 && oreNoise > 0.82 && roll < 260) {
                    yield Material.MAGMA_BLOCK;
                }
                if (oreNoise > 0.87) {
                    if (roll < 90) yield Material.GILDED_BLACKSTONE;
                    if (roll < 220) yield Material.DEEPSLATE_GOLD_ORE;
                    if (roll < 390) yield Material.NETHER_GOLD_ORE;
                    if (roll < 640) yield Material.MAGMA_BLOCK;
                    yield (roll < 820) ? Material.BLACKSTONE : Material.BASALT;
                }
                if (surface) {
                    if (roll < 110) yield Material.YELLOW_TERRACOTTA;
                    if (roll < 420) yield Material.BASALT;
                    if (roll < 780) yield Material.BLACKSTONE;
                    yield Material.OBSIDIAN;
                }
                yield (roll < 480) ? Material.BLACKSTONE : ((roll < 820) ? Material.DEEPSLATE : Material.OBSIDIAN);
            }
            default -> {
                if (deepCore && oreNoise > 0.86 && roll < 110) {
                    yield (roll < 35) ? Material.ANCIENT_DEBRIS : Material.DEEPSLATE_DIAMOND_ORE;
                }
                if (oreNoise > 0.78) {
                    if (roll < 360) yield Material.CRYING_OBSIDIAN;
                    if (roll < 680) yield Material.SCULK;
                    yield Material.AMETHYST_BLOCK;
                }
                if (surface) {
                    if (roll < 220) yield Material.SCULK;
                    if (roll < 460) yield Material.DEEPSLATE_TILES;
                    if (roll < 740) yield Material.DEEPSLATE;
                    yield Material.CRYING_OBSIDIAN;
                }
                yield (roll < 520) ? Material.DEEPSLATE : ((roll < 780) ? Material.OBSIDIAN : Material.SCULK);
            }
        };
    }

    @Override
    public BiomeProvider getDefaultBiomeProvider(WorldInfo worldInfo) {
        return VOID_BIOME_PROVIDER;
    }

    @Override
    public void generateSurface(WorldInfo worldInfo, Random random, int chunkX, int chunkZ, ChunkData chunkData) {
    }

    @Override
    public void generateBedrock(WorldInfo worldInfo, Random random, int chunkX, int chunkZ, ChunkData chunkData) {
    }

    @Override
    public void generateCaves(WorldInfo worldInfo, Random random, int chunkX, int chunkZ, ChunkData chunkData) {
    }

    @Override
    public boolean shouldGenerateNoise() {
        return false;
    }

    @Override
    public boolean shouldGenerateSurface() {
        return false;
    }

    @Override
    public boolean shouldGenerateCaves() {
        return false;
    }

    @Override
    public boolean shouldGenerateDecorations() {
        return false;
    }

    @Override
    public boolean shouldGenerateMobs() {
        return false;
    }

    @Override
    public boolean shouldGenerateStructures() {
        return false;
    }

    @Override
    public boolean canSpawn(World world, int x, int z) {
        return true;
    }

    @Override
    public Location getFixedSpawnLocation(World world, Random random) {
        return new Location(
                world,
                OrbitalSectorBuilder.DOCKING_SPAWN_X,
                OrbitalSectorBuilder.DOCKING_SPAWN_Y,
                OrbitalSectorBuilder.DOCKING_SPAWN_Z,
                OrbitalSectorBuilder.DOCKING_SPAWN_YAW,
                0.0f
        );
    }
}
