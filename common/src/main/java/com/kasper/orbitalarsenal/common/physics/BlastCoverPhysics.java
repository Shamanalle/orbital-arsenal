package com.kasper.orbitalarsenal.common.physics;

import com.kasper.orbitalarsenal.common.model.Vec3;
import java.util.Locale;
import java.util.Set;

/**
 * Pure-Java 4-zone blast physics, ray-marched bunker/cover attenuation, SAFE-mode zero-harm enforcement,
 * and zero-farm valuable-block guard for crater replacement palettes.
 */
public final class BlastCoverPhysics {

    public static final double ZONE1_RATIO = 0.42;
    public static final double SEVERE_RATIO = 0.72;
    public static final double MAX_RANGE_MULTIPLIER = 1.90;
    public static final double COVER_EXPOSED = 1.00;
    public static final double COVER_PARTIAL = 0.58;
    public static final double COVER_BUNKER = 0.22;
    public static final double THERMAL_COVER_THRESHOLD = 0.25;

    private static final Set<String> FARMABLE_VALUABLE_EXACT = Set.of(
            "OBSIDIAN",
            "CRYING_OBSIDIAN",
            "ANCIENT_DEBRIS",
            "NETHERITE_BLOCK",
            "DIAMOND_BLOCK",
            "EMERALD_BLOCK",
            "GOLD_BLOCK",
            "IRON_BLOCK",
            "COPPER_BLOCK",
            "EXPOSED_COPPER",
            "WEATHERED_COPPER",
            "OXIDIZED_COPPER",
            "WAXED_COPPER_BLOCK",
            "LAPIS_BLOCK",
            "REDSTONE_BLOCK",
            "COAL_BLOCK",
            "QUARTZ_BLOCK",
            "AMETHYST_BLOCK",
            "BUDDING_AMETHYST",
            "AMETHYST_CLUSTER",
            "LARGE_AMETHYST_BUD",
            "MEDIUM_AMETHYST_BUD",
            "SMALL_AMETHYST_BUD",
            "TINTED_GLASS",
            "SCULK",
            "SCULK_VEIN",
            "SCULK_CATALYST",
            "SCULK_SHRIEKER",
            "SCULK_SENSOR",
            "CALIBRATED_SCULK_SENSOR",
            "GILDED_BLACKSTONE",
            "BEACON",
            "SPAWNER",
            "TRIAL_SPAWNER",
            "VAULT",
            "SPONGE",
            "WET_SPONGE",
            "DRAGON_EGG",
            "HEAVY_CORE",
            "ENCHANTING_TABLE",
            "LODESTONE",
            "RESPAWN_ANCHOR",
            "SEA_LANTERN",
            "GLOWSTONE",
            "SHROOMLIGHT",
            "PRISMARINE",
            "PRISMARINE_BRICKS",
            "DARK_PRISMARINE"
    );

    private BlastCoverPhysics() {
    }

    /**
     * Four active blast zones plus out-of-range classification.
     */
    public enum BlastZone {
        VAPORIZATION,
        SEVERE_BLAST,
        SHOCKWAVE,
        FALLOUT_EDGE,
        OUT_OF_RANGE
    }

    /**
     * Samples block opacity along a line-of-sight cover ray ({@code 0.0} = passable/air, {@code 1.0} = full occluder).
     */
    @FunctionalInterface
    public interface BlockOpacitySampler {
        double sampleOpacity(int blockX, int blockY, int blockZ);
    }

    public static BlastZone classifyZone(double distance, double blastRadius) {
        if (!Double.isFinite(distance) || !Double.isFinite(blastRadius) || distance < 0.0 || blastRadius <= 0.0) {
            return BlastZone.OUT_OF_RANGE;
        }
        if (distance <= blastRadius * ZONE1_RATIO) {
            return BlastZone.VAPORIZATION;
        }
        if (distance <= blastRadius * SEVERE_RATIO) {
            return BlastZone.SEVERE_BLAST;
        }
        if (distance <= blastRadius) {
            return BlastZone.SHOCKWAVE;
        }
        if (distance <= blastRadius * MAX_RANGE_MULTIPLIER) {
            return BlastZone.FALLOUT_EDGE;
        }
        return BlastZone.OUT_OF_RANGE;
    }

    /**
     * Line-of-sight ray-march from {@code epicenter + (0, 1.25, 0)} to {@code targetEye} in 1.25-block steps:
     * <ul>
     *   <li>0 solid occluders -> {@code 1.00}</li>
     *   <li>1..3 solid occluders -> {@code 0.58}</li>
     *   <li>>= 4 solid occluders (bunker / cave) -> {@code 0.22} (blocks thermal and radiation completely)</li>
     * </ul>
     */
    public static double computeCoverFactor(
            Vec3 epicenter,
            Vec3 targetEye,
            double maxDist,
            BlockOpacitySampler sampler
    ) {
        if (epicenter == null || targetEye == null || sampler == null || maxDist <= 0.0) {
            return COVER_EXPOSED;
        }
        double sx = epicenter.x();
        double sy = epicenter.y() + 1.25;
        double sz = epicenter.z();
        double dx = targetEye.x() - sx;
        double dy = targetEye.y() - sy;
        double dz = targetEye.z() - sz;
        double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (dist <= 2.2) {
            return COVER_EXPOSED;
        }

        double traceDist = Math.min(dist - 0.75, maxDist);
        double invDist = 1.0 / dist;
        double ux = dx * invDist;
        double uy = dy * invDist;
        double uz = dz * invDist;

        double accumulatedOpacity = 0.0;
        int lastBx = Integer.MIN_VALUE;
        int lastBy = Integer.MIN_VALUE;
        int lastBz = Integer.MIN_VALUE;

        for (double t = 1.5; t < traceDist; t += 1.25) {
            int bx = (int) Math.floor(sx + ux * t);
            int by = (int) Math.floor(sy + uy * t);
            int bz = (int) Math.floor(sz + uz * t);
            if (bx == lastBx && by == lastBy && bz == lastBz) {
                continue;
            }
            lastBx = bx;
            lastBy = by;
            lastBz = bz;

            double op = sampler.sampleOpacity(bx, by, bz);
            if (Double.isFinite(op) && op > 0.0) {
                accumulatedOpacity += Math.min(1.0, op);
                if (accumulatedOpacity >= 4.0) {
                    return COVER_BUNKER;
                }
            }
        }

        if (accumulatedOpacity <= 0.0) {
            return COVER_EXPOSED;
        }
        if (accumulatedOpacity < 1.0) {
            return COVER_EXPOSED - (COVER_EXPOSED - COVER_PARTIAL) * accumulatedOpacity;
        }
        return COVER_PARTIAL;
    }

    /**
     * Inverse-square 4-zone blast attenuation curve (100% -> 82% in zone 1, 82% -> 18% in zone 2, 18% -> 2 HP in zone 3).
     */
    public static double computeZoneDamageFraction(double distance, double blastRadius, double peakDamage) {
        if (!Double.isFinite(distance) || !Double.isFinite(blastRadius) || distance < 0.0 || blastRadius <= 0.0) {
            return 0.0;
        }
        double maxRange = blastRadius * MAX_RANGE_MULTIPLIER;
        if (distance > maxRange) {
            return 0.0;
        }
        double zone1End = blastRadius * ZONE1_RATIO;
        if (distance <= zone1End) {
            double t1 = distance / Math.max(0.5, zone1End);
            return 1.0 - 0.18 * t1;
        }
        if (distance <= blastRadius) {
            double rHalf = Math.max(3.5, blastRadius * 0.65);
            double invAtZ1 = 1.0 / (1.0 + Math.pow(zone1End / rHalf, 2.0));
            double invAtR = 1.0 / (1.0 + Math.pow(blastRadius / rHalf, 2.0));
            double invSpan = Math.max(1.0e-5, invAtZ1 - invAtR);
            double inv = 1.0 / (1.0 + Math.pow(distance / rHalf, 2.0));
            double norm = Math.max(0.0, Math.min(1.0, (inv - invAtR) / invSpan));
            return 0.18 + 0.64 * norm;
        }
        double t3 = (distance - blastRadius) / Math.max(1.0, maxRange - blastRadius);
        double edgeFrac = Math.min(0.18, 2.0 / Math.max(10.0, peakDamage));
        return Math.max(0.0, 0.18 + (edgeFrac - 0.18) * t3);
    }

    /**
     * Computes final blast damage. Strictly returns {@code 0.0} when {@code safeMode} is true.
     */
    public static double computeBlastDamage(
            double distance,
            double blastRadius,
            double peakDamage,
            double coverFactor,
            boolean safeMode
    ) {
        if (safeMode || !Double.isFinite(peakDamage) || peakDamage <= 0.0) {
            return 0.0;
        }
        double clampedCover = Double.isFinite(coverFactor) ? Math.max(0.0, Math.min(1.0, coverFactor)) : 0.0;
        double zoneFrac = computeZoneDamageFraction(distance, blastRadius, peakDamage);
        return Math.max(0.0, peakDamage * zoneFrac * clampedCover);
    }

    /**
     * Computes shockwave velocity impulse vector. Strictly returns {@link Vec3#ZERO} when {@code safeMode} is true.
     */
    public static Vec3 computeShockwaveImpulse(
            Vec3 epicenter,
            Vec3 targetPos,
            double blastRadius,
            double peakDamage,
            double maxKnockback,
            double coverFactor,
            boolean safeMode
    ) {
        if (safeMode || epicenter == null || targetPos == null || maxKnockback <= 0.0 || blastRadius <= 0.0) {
            return Vec3.ZERO;
        }
        double dist = epicenter.distanceTo(targetPos);
        if (dist > blastRadius * MAX_RANGE_MULTIPLIER) {
            return Vec3.ZERO;
        }
        double clampedCover = Double.isFinite(coverFactor) ? Math.max(0.0, Math.min(1.0, coverFactor)) : 0.0;
        double zoneFrac = computeZoneDamageFraction(dist, blastRadius, peakDamage);
        double pushFactor = Math.max(0.10, zoneFrac) * clampedCover;
        double pushMag = Math.min(2.35, maxKnockback * pushFactor);
        if (pushMag <= 0.08) {
            return Vec3.ZERO;
        }
        Vec3 dir = targetPos.sub(epicenter);
        if (dir.lengthSquared() < 0.05) {
            dir = new Vec3(0.4, 0.6, 0.4);
        }
        Vec3 scaled = dir.normalize().scale(pushMag);
        double y = Math.min(1.25, (0.28 + 0.72 * zoneFrac) * clampedCover);
        Vec3 result = new Vec3(scaled.x(), y, scaled.z());
        return result.isFinite() ? result : Vec3.ZERO;
    }

    /**
     * Thermal flash burns and radiation debuffs are strictly blocked in SAFE mode and inside bunkers (cover <= 0.25).
     */
    public static boolean shouldApplyThermalOrRadiation(double coverFactor, boolean safeMode) {
        return !safeMode && Double.isFinite(coverFactor) && coverFactor > THERMAL_COVER_THRESHOLD;
    }

    /**
     * Zero-farm safeguard: returns {@code true} if the given material key represents an ore or valuable resource
     * that must NEVER be generated by crater replacement palettes.
     */
    public static boolean isFarmableValuableBlock(String materialKey) {
        if (materialKey == null || materialKey.isBlank()) {
            return false;
        }
        String norm = materialKey.trim().toUpperCase(Locale.ROOT);
        int colon = norm.indexOf(':');
        if (colon >= 0) {
            norm = norm.substring(colon + 1);
        }
        if (FARMABLE_VALUABLE_EXACT.contains(norm)) {
            return true;
        }
        if (norm.endsWith("_ORE") || norm.startsWith("RAW_") || norm.contains("SHULKER_BOX") || norm.contains("SPAWNER")) {
            return true;
        }
        return norm.contains("DIAMOND")
                || norm.contains("EMERALD")
                || norm.contains("NETHERITE")
                || norm.contains("ANCIENT_DEBRIS")
                || norm.contains("GOLD_BLOCK")
                || norm.contains("AMETHYST")
                || norm.contains("SCULK");
    }
}
