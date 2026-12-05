package com.kasper.orbitalarsenal.common;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kasper.orbitalarsenal.common.model.Vec3;
import com.kasper.orbitalarsenal.common.physics.BlastCoverPhysics;
import com.kasper.orbitalarsenal.common.physics.BlastCoverPhysics.BlastZone;
import com.kasper.orbitalarsenal.common.physics.BlastCoverPhysics.BlockOpacitySampler;
import org.junit.jupiter.api.Test;

/**
 * Verifies {@link BlastCoverPhysics}: 5-state blast zone classification, inverse-square attenuation,
 * line-of-sight bunker cover ray-marching, strict {@code SAFE} mode zero-harm invariant, and
 * zero-farm valuable block filtering.
 */
final class BlastCoverPhysicsTest {

    @Test
    void classifiesAllFiveBlastZonesAndInvalidInputs() {
        double r = 100.0;

        // Zone 1: Vaporization (<= 0.42 * R)
        assertEquals(BlastZone.VAPORIZATION, BlastCoverPhysics.classifyZone(0.0, r));
        assertEquals(BlastZone.VAPORIZATION, BlastCoverPhysics.classifyZone(25.0, r));
        assertEquals(BlastZone.VAPORIZATION, BlastCoverPhysics.classifyZone(42.0, r));

        // Zone 2: Severe Blast (0.42 * R < d <= 0.72 * R)
        assertEquals(BlastZone.SEVERE_BLAST, BlastCoverPhysics.classifyZone(42.01, r));
        assertEquals(BlastZone.SEVERE_BLAST, BlastCoverPhysics.classifyZone(60.0, r));
        assertEquals(BlastZone.SEVERE_BLAST, BlastCoverPhysics.classifyZone(72.0, r));

        // Zone 3: Shockwave (0.72 * R < d <= R)
        assertEquals(BlastZone.SHOCKWAVE, BlastCoverPhysics.classifyZone(72.01, r));
        assertEquals(BlastZone.SHOCKWAVE, BlastCoverPhysics.classifyZone(100.0, r));

        // Zone 4: Fallout Edge (R < d <= 1.90 * R)
        assertEquals(BlastZone.FALLOUT_EDGE, BlastCoverPhysics.classifyZone(100.01, r));
        assertEquals(BlastZone.FALLOUT_EDGE, BlastCoverPhysics.classifyZone(150.0, r));
        assertEquals(BlastZone.FALLOUT_EDGE, BlastCoverPhysics.classifyZone(190.0, r));

        // Out of range (> 1.90 * R or invalid)
        assertEquals(BlastZone.OUT_OF_RANGE, BlastCoverPhysics.classifyZone(190.01, r));
        assertEquals(BlastZone.OUT_OF_RANGE, BlastCoverPhysics.classifyZone(-1.0, r));
        assertEquals(BlastZone.OUT_OF_RANGE, BlastCoverPhysics.classifyZone(10.0, 0.0));
        assertEquals(BlastZone.OUT_OF_RANGE, BlastCoverPhysics.classifyZone(Double.NaN, r));
        assertEquals(BlastZone.OUT_OF_RANGE, BlastCoverPhysics.classifyZone(10.0, Double.POSITIVE_INFINITY));
    }

    @Test
    void zoneDamageFractionDecaysMonotonicallyAcrossZones() {
        double r = 52.0;
        double peak = 80.0;

        assertEquals(1.0, BlastCoverPhysics.computeZoneDamageFraction(0.0, r, peak), 1e-9);
        assertEquals(0.82, BlastCoverPhysics.computeZoneDamageFraction(r * BlastCoverPhysics.ZONE1_RATIO, r, peak), 1e-9);
        assertEquals(0.18, BlastCoverPhysics.computeZoneDamageFraction(r, r, peak), 1e-6);
        assertEquals(0.0, BlastCoverPhysics.computeZoneDamageFraction(r * BlastCoverPhysics.MAX_RANGE_MULTIPLIER + 0.1, r, peak), 1e-9);

        double prev = 1.01;
        for (int d = 0; d <= (int) Math.ceil(r * BlastCoverPhysics.MAX_RANGE_MULTIPLIER); d++) {
            double frac = BlastCoverPhysics.computeZoneDamageFraction(d, r, peak);
            assertTrue(frac >= 0.0 && frac <= 1.0);
            assertTrue(frac <= prev + 1e-9, "Zone damage fraction must be non-increasing at d=" + d);
            prev = frac;
        }
    }

    @Test
    void coverRayMarchAttenuatesOpenPartialAndReinforcedBunkerCover() {
        Vec3 epicenter = new Vec3(0.0, 64.0, 0.0);
        Vec3 targetEye = new Vec3(30.0, 65.25, 0.0);

        // Open line of sight -> COVER_EXPOSED (1.00)
        BlockOpacitySampler openAir = (x, y, z) -> 0.0;
        assertEquals(BlastCoverPhysics.COVER_EXPOSED,
                BlastCoverPhysics.computeCoverFactor(epicenter, targetEye, 60.0, openAir), 1e-9);

        // Thin 2-block wall at x in [10..11] -> COVER_PARTIAL (0.58)
        BlockOpacitySampler thinWall = (x, y, z) -> (x >= 10 && x <= 11) ? 1.0 : 0.0;
        assertEquals(BlastCoverPhysics.COVER_PARTIAL,
                BlastCoverPhysics.computeCoverFactor(epicenter, targetEye, 60.0, thinWall), 1e-9);

        // Thick reinforced bunker wall (>= 4 sampled blocks) -> COVER_BUNKER (0.22)
        BlockOpacitySampler bunkerWall = (x, y, z) -> (x >= 10 && x <= 18) ? 1.0 : 0.0;
        assertEquals(BlastCoverPhysics.COVER_BUNKER,
                BlastCoverPhysics.computeCoverFactor(epicenter, targetEye, 60.0, bunkerWall), 1e-9);

        // Fractional opacity (single 0.5 translucent block at x=10) -> smoothly interpolated
        BlockOpacitySampler glassBlock = (x, y, z) -> (x == 10) ? 0.5 : 0.0;
        double expectedHalf = BlastCoverPhysics.COVER_EXPOSED
                - (BlastCoverPhysics.COVER_EXPOSED - BlastCoverPhysics.COVER_PARTIAL) * 0.5;
        assertEquals(expectedHalf,
                BlastCoverPhysics.computeCoverFactor(epicenter, targetEye, 60.0, glassBlock), 1e-9);

        // Point-blank (<= 2.2 blocks) ignores cover
        assertEquals(BlastCoverPhysics.COVER_EXPOSED,
                BlastCoverPhysics.computeCoverFactor(epicenter, new Vec3(1.0, 65.25, 0.0), 60.0, bunkerWall), 1e-9);

        // Verify bunker cover drastically lowers actual blast damage vs exposed target
        double exposedDmg = BlastCoverPhysics.computeBlastDamage(20.0, 52.0, 100.0, BlastCoverPhysics.COVER_EXPOSED, false);
        double bunkerDmg = BlastCoverPhysics.computeBlastDamage(20.0, 52.0, 100.0, BlastCoverPhysics.COVER_BUNKER, false);
        assertTrue(exposedDmg > 0.0);
        assertTrue(bunkerDmg < exposedDmg * 0.30);
    }

    @Test
    void safeModeEnforcesStrictZeroDamageZeroImpulseAndZeroThermalRadiation() {
        Vec3 epicenter = new Vec3(0.0, 64.0, 0.0);
        double[] distances = {0.0, 5.0, 25.0, 60.0, 120.0};
        double[] covers = {BlastCoverPhysics.COVER_EXPOSED, BlastCoverPhysics.COVER_PARTIAL, BlastCoverPhysics.COVER_BUNKER};

        for (double dist : distances) {
            Vec3 target = new Vec3(dist, 64.0, 0.0);
            for (double cover : covers) {
                assertEquals(0.0,
                        BlastCoverPhysics.computeBlastDamage(dist, 76.0, 200.0, cover, true),
                        "SAFE mode must deal strictly 0.0 damage");
                assertEquals(Vec3.ZERO,
                        BlastCoverPhysics.computeShockwaveImpulse(epicenter, target, 76.0, 200.0, 2.5, cover, true),
                        "SAFE mode must produce strictly Vec3.ZERO shockwave impulse");
                assertFalse(BlastCoverPhysics.shouldApplyThermalOrRadiation(cover, true),
                        "SAFE mode must strictly suppress thermal & radiation debuffs");
            }
        }

        // Non-SAFE mode produces real outward shockwave and blocks thermal/rad strictly inside bunkers (<= 0.25)
        Vec3 outward = BlastCoverPhysics.computeShockwaveImpulse(
                epicenter, new Vec3(20.0, 64.0, 0.0), 52.0, 100.0, 2.0, BlastCoverPhysics.COVER_EXPOSED, false);
        assertTrue(outward.isFinite());
        assertTrue(outward.x() > 0.0, "Shockwave must push target away from epicenter");
        assertTrue(outward.y() > 0.0, "Shockwave must impart upward lift");

        assertTrue(BlastCoverPhysics.shouldApplyThermalOrRadiation(BlastCoverPhysics.COVER_EXPOSED, false));
        assertTrue(BlastCoverPhysics.shouldApplyThermalOrRadiation(BlastCoverPhysics.COVER_PARTIAL, false));
        assertFalse(BlastCoverPhysics.shouldApplyThermalOrRadiation(BlastCoverPhysics.COVER_BUNKER, false),
                "Bunker cover (0.22 <= 0.25) must block thermal flash and radiation debuffs");
    }

    @Test
    void zeroFarmGuardBlocksOresValuablesAndSpawnersWhileAllowingCraterBlocks() {
        String[] forbiddenValuables = {
                "COAL_ORE", "IRON_ORE", "GOLD_ORE", "DIAMOND_ORE", "EMERALD_ORE",
                "DEEPSLATE_DIAMOND_ORE", "NETHER_GOLD_ORE", "NETHER_QUARTZ_ORE",
                "RAW_IRON_BLOCK", "RAW_GOLD_BLOCK", "RAW_COPPER_BLOCK",
                "DIAMOND_BLOCK", "EMERALD_BLOCK", "NETHERITE_BLOCK",
                "GOLD_BLOCK", "IRON_BLOCK", "ANCIENT_DEBRIS",
                "BEACON", "SHULKER_BOX", "PURPLE_SHULKER_BOX",
                "SPAWNER", "TRIAL_SPAWNER", "HEAVY_CORE",
                "OBSIDIAN", "CRYING_OBSIDIAN", "SCULK", "SCULK_CATALYST",
                "AMETHYST_BLOCK", "BUDDING_AMETHYST", "DRAGON_EGG",
                "minecraft:diamond_ore", "minecraft:ancient_debris", "minecraft:spawner", "minecraft:heavy_core"
        };
        for (String key : forbiddenValuables) {
            assertTrue(BlastCoverPhysics.isFarmableValuableBlock(key),
                    "Zero-farm guard must block valuable/farmable block: " + key);
        }

        String[] allowedCraterMaterials = {
                "STONE", "COBBLESTONE", "BASALT", "SMOOTH_BASALT", "TUFF",
                "BLACKSTONE", "POLISHED_BLACKSTONE", "CRACKED_POLISHED_BLACKSTONE_BRICKS",
                "COBBLED_DEEPSLATE", "MAGMA_BLOCK", "BLACK_CONCRETE",
                "PURPLE_TERRACOTTA", "GRAY_STAINED_GLASS", "LIGHT_GRAY_STAINED_GLASS",
                "GRAVEL", "DIRT", "COARSE_DIRT", "SAND", "AIR",
                "minecraft:blackstone", "minecraft:smooth_basalt", "minecraft:tuff",
                "", null
        };
        for (String key : allowedCraterMaterials) {
            assertFalse(BlastCoverPhysics.isFarmableValuableBlock(key),
                    "Zero-farm guard must allow non-farmable crater material: " + key);
        }
    }
}
