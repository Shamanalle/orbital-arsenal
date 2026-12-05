package com.kasper.orbitalarsenal.common;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kasper.orbitalarsenal.common.frontier.SpaceFrontierField;
import com.kasper.orbitalarsenal.common.frontier.SpaceFrontierField.FrontierBiome;
import com.kasper.orbitalarsenal.common.frontier.SpaceFrontierField.PlanetoidInfo;
import com.kasper.orbitalarsenal.common.frontier.SpaceFrontierField.SignalBearing;
import com.kasper.orbitalarsenal.common.model.Vec3;
import java.util.EnumSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * Verifies deterministic {@link SpaceFrontierField} projection across the 20,000 x 20,000 Open Space Frontier:
 * 256x256 macro-cell determinism, Inner Hub void exclusion ({@code R < 385}), reachability of all 5 belts,
 * major-planetoid gravity wells ({@code R >= 22}), deep vacuum detection, analog signal bearings, and comet streams.
 */
final class SpaceFrontierFieldTest {

    @Test
    void macroCellPlanetoidGenerationIsStrictlyDeterministic() {
        int[][] cells = {{3, 2}, {-5, 4}, {12, -9}, {-20, -18}, {30, 15}};
        for (int[] cell : cells) {
            PlanetoidInfo[] first = SpaceFrontierField.generateCellPlanetoids(cell[0], cell[1]);
            PlanetoidInfo[] second = SpaceFrontierField.generateCellPlanetoids(cell[0], cell[1]);
            PlanetoidInfo[] cached = SpaceFrontierField.getCellPlanetoids(cell[0], cell[1]);

            assertArrayEquals(first, second, "Cell generation must be bit-for-bit deterministic");
            assertArrayEquals(first, cached, "Cached cell planetoids must match fresh generation");
            assertTrue(first.length > 0, "Frontier cell (" + cell[0] + "," + cell[1] + ") should contain planetoids");
        }
    }

    @Test
    void innerHubWithinRadius385IsStrictlyVoid() {
        double[][] hubPoints = {
                {0.0, 0.0},
                {100.0, 0.0},
                {-200.0, 150.0},
                {270.0, 270.0}, // hypot ~ 381.8 < 385
                {0.0, -384.5}
        };
        for (double[] pt : hubPoints) {
            assertNull(SpaceFrontierField.getBiome(pt[0], pt[1]), "Hub R < 385 must have null FrontierBiome");
            assertEquals(-1, SpaceFrontierField.classifyBiomeCode(pt[0], pt[1]));
            assertFalse(SpaceFrontierField.isDeepVacuum(pt[0], 150.0, pt[1]),
                    "Inner Hub must never report deep vacuum");
        }

        // Verify no generated planetoid around the hub cells intrudes inside HUB_SAFE_RADIUS (385)
        for (int cx = -3; cx <= 3; cx++) {
            for (int cz = -3; cz <= 3; cz++) {
                for (PlanetoidInfo p : SpaceFrontierField.getCellPlanetoids(cx, cz)) {
                    double innerEdge = Math.hypot(p.cx(), p.cz()) - (p.maxX() - p.cx());
                    assertTrue(innerEdge >= SpaceFrontierField.HUB_SAFE_RADIUS - 1.0,
                            "Planetoid at (" + p.cx() + "," + p.cz() + ") must not intrude inside R < 385 hub");
                }
            }
        }
    }

    @Test
    void allFiveFrontierBiomesAndFarReachMegaMoonsAreReachableAcross20kField() {
        // Explicit band spot checks
        assertEquals(FrontierBiome.ROCKY_ARCHIPELAGO, SpaceFrontierField.getBiome(700.0, 0.0));
        assertEquals(FrontierBiome.ICE_RING, SpaceFrontierField.getBiome(-1200.0, -1000.0));
        assertEquals(FrontierBiome.PYROCLASTIC_RIFT, SpaceFrontierField.getBiome(1200.0, 1000.0));
        assertEquals(FrontierBiome.DEEP_ABYSS, SpaceFrontierField.getBiome(2500.0, 0.0));
        assertEquals(FrontierBiome.FAR_REACH, SpaceFrontierField.getBiome(5500.0, -4000.0));

        // Sweep 20,000 x 20,000 macro-cells to verify all 5 biomes spawn planetoids and Mega-Moons exist
        Set<FrontierBiome> seenBiomes = EnumSet.noneOf(FrontierBiome.class);
        int megaMoonsFound = 0;

        for (int cx = -36; cx <= 36; cx += 2) {
            for (int cz = -36; cz <= 36; cz += 2) {
                for (PlanetoidInfo p : SpaceFrontierField.getCellPlanetoids(cx, cz)) {
                    seenBiomes.add(p.biome());
                    if (p.megaMoon()) {
                        megaMoonsFound++;
                        assertEquals(FrontierBiome.FAR_REACH, p.biome());
                        assertTrue(p.major());
                        assertTrue(p.radius() >= 54, "Mega-Moon radius must be >= 54");
                        assertTrue(p.hasSecondCache(), "Mega-Moon must have dual Ancient Vault caches");
                    }
                }
            }
        }

        assertEquals(EnumSet.allOf(FrontierBiome.class), seenBiomes,
                "All 5 FrontierBiome belts must generate planetoids across 20,000x20,000");
        assertTrue(megaMoonsFound > 0, "Far Reach must contain procedural Mega-Moons");
    }

    @Test
    void gravityWellsActivateOnlyForMajorPlanetoidsAndDeepVacuumExcludesBodies() {
        PlanetoidInfo major = null;
        PlanetoidInfo minor = null;

        outer:
        for (int cx = 3; cx <= 15; cx++) {
            for (int cz = 3; cz <= 15; cz++) {
                for (PlanetoidInfo p : SpaceFrontierField.getCellPlanetoids(cx, cz)) {
                    if (major == null && p.major() && p.radius() >= 22) {
                        major = p;
                    }
                    if (minor == null && !p.major() && p.radius() < 22) {
                        minor = p;
                    }
                    if (major != null && minor != null) {
                        break outer;
                    }
                }
            }
        }

        assertNotNull(major, "Should find a major planetoid (R >= 22)");
        assertNotNull(minor, "Should find a minor asteroid (R < 22)");

        // Inside major planetoid gravity well (center and radius + 5)
        PlanetoidInfo atCenter = SpaceFrontierField.findGravityWell(major.cx(), major.cy(), major.cz());
        assertEquals(major, atCenter);
        PlanetoidInfo inOrbit = SpaceFrontierField.findGravityWell(major.cx() + major.radius() + 5.0, major.cy(), major.cz());
        assertEquals(major, inOrbit);
        assertFalse(SpaceFrontierField.isDeepVacuum(major.cx(), major.cy(), major.cz()),
                "Inside a major planetoid must not be deep vacuum");

        // Minor asteroid center must NOT produce a gravity well owned by the minor asteroid
        PlanetoidInfo atMinor = SpaceFrontierField.findGravityWell(minor.cx(), minor.cy(), minor.cz());
        if (atMinor != null) {
            assertTrue(atMinor.major() && atMinor.radius() >= 22,
                    "Gravity well must never be owned by a minor asteroid");
        }
        assertFalse(SpaceFrontierField.isDeepVacuum(minor.cx(), minor.cy(), minor.cz()),
                "Inside a minor asteroid must not be deep vacuum");

        // High altitude in open Frontier (clear of all planetoids) must report deep vacuum
        assertTrue(SpaceFrontierField.isDeepVacuum(1500.0, 360.0, 1500.0),
                "High open space well clear of planetoids outside Hub must be deep vacuum");
    }

    @Test
    void nearestSignalBearingReturnsValidBoundsAndRespondsToLookAlignment() {
        Vec3 origin = new Vec3(1500.0, 150.0, 1500.0);
        SignalBearing initial = SpaceFrontierField.findNearestSignal(origin, new Vec3(1.0, 0.0, 0.0), 2000.0);
        assertNotNull(initial, "Astro scanner must locate a major planetoid signal in Frontier");
        assertTrue(initial.distance() > 0.0 && initial.distance() <= 2000.0);
        assertTrue(initial.angleDeltaDeg() >= 0.0 && initial.angleDeltaDeg() <= 180.0);
        assertTrue(initial.strength() >= 0.05 && initial.strength() <= 1.0);

        // Point directly at discovered target vs directly opposite
        Vec3 toTarget = new Vec3(
                initial.targetX() - origin.x(),
                initial.targetY() - origin.y(),
                initial.targetZ() - origin.z()
        ).normalize();

        SignalBearing aligned = SpaceFrontierField.findNearestSignal(origin, toTarget, 2000.0);
        SignalBearing opposite = SpaceFrontierField.findNearestSignal(origin, toTarget.scale(-1.0), 2000.0);
        assertNotNull(aligned);
        assertNotNull(opposite);

        assertEquals(0.0, aligned.angleDeltaDeg(), 1e-4, "Direct aim must yield ~0 degree angle delta");
        assertEquals(180.0, opposite.angleDeltaDeg(), 1e-4, "Opposite aim must yield ~180 degree angle delta");
        assertTrue(aligned.strength() > opposite.strength(),
                "Signal strength must be strictly higher when aimed directly at the bearing");
        assertTrue(aligned.strength() >= 0.05 && aligned.strength() <= 1.0);
        assertTrue(opposite.strength() >= 0.05 && opposite.strength() <= 1.0);

        // Zero range or null origin returns null cleanly
        assertNull(SpaceFrontierField.findNearestSignal(null, Vec3.UP, 1000.0));
        assertNull(SpaceFrontierField.findNearestSignal(origin, Vec3.UP, 0.0));
    }

    @Test
    void cometStreamBoostActivatesAlongCardinalCorridorsAndOrbitalRingBands() {
        // Excluded zones: inside hub, outside Y=[118..176], beyond border
        assertNull(SpaceFrontierField.getCometStreamBoost(new Vec3(200.0, 152.0, -24.0)));
        assertNull(SpaceFrontierField.getCometStreamBoost(new Vec3(1000.0, 90.0, -24.0)));
        assertNull(SpaceFrontierField.getCometStreamBoost(new Vec3(1000.0, 210.0, -24.0)));
        assertNull(SpaceFrontierField.getCometStreamBoost(new Vec3(9920.0, 152.0, -24.0)));
        assertNull(SpaceFrontierField.getCometStreamBoost(null));

        // 1. +X cardinal corridor (x >= 420, z ~ -24, y ~ 152)
        Vec3 eastBoost = findCorridorBoost(500.0, 2500.0, x -> new Vec3(x, 152.0, -24.0));
        assertNotNull(eastBoost, "Should find deep-vacuum boost on +X corridor");
        assertEquals(0.24, eastBoost.x(), 1e-9);
        assertTrue(eastBoost.isFinite());

        // 2. -X cardinal corridor (x <= -420, z ~ -32, y ~ 152)
        Vec3 westBoost = findCorridorBoost(500.0, 2500.0, d -> new Vec3(-d, 152.0, -32.0));
        assertNotNull(westBoost, "Should find deep-vacuum boost on -X corridor");
        assertEquals(-0.24, westBoost.x(), 1e-9);

        // 3. +Z cardinal corridor (z >= 420, x ~ -42, y ~ 164)
        Vec3 southBoost = findCorridorBoost(500.0, 2500.0, d -> new Vec3(-42.0, 164.0, d));
        assertNotNull(southBoost, "Should find deep-vacuum boost on +Z corridor");
        assertEquals(0.24, southBoost.z(), 1e-9);

        // 4. -Z cardinal corridor (z <= -420, x ~ 78, y ~ 166)
        Vec3 northBoost = findCorridorBoost(500.0, 2500.0, d -> new Vec3(78.0, 166.0, -d));
        assertNotNull(northBoost, "Should find deep-vacuum boost on -Z corridor");
        assertEquals(-0.24, northBoost.z(), 1e-9);

        // 5. Orbital ring bands (R = 740, 1580, 2560, and repeating outer band R = 3410)
        double[] ringRadii = {740.0, 1580.0, 2560.0, 3410.0};
        for (double ringR : ringRadii) {
            Vec3 ringBoost = findRingBoost(ringR);
            assertNotNull(ringBoost, "Should find deep-vacuum tangential boost on orbital ring R=" + ringR);
            double horizSpeed = Math.hypot(ringBoost.x(), ringBoost.z());
            assertEquals(0.23, horizSpeed, 1e-6, "Ring stream tangential speed must be 0.23");
            assertTrue(ringBoost.isFinite());
        }
    }

    private static Vec3 findCorridorBoost(double start, double end, java.util.function.DoubleFunction<Vec3> posFn) {
        for (double d = start; d <= end; d += 25.0) {
            Vec3 pos = posFn.apply(d);
            if (SpaceFrontierField.isDeepVacuum(pos.x(), pos.y(), pos.z())) {
                Vec3 boost = SpaceFrontierField.getCometStreamBoost(pos);
                if (boost != null) {
                    return boost;
                }
            }
        }
        return null;
    }

    private static Vec3 findRingBoost(double ringR) {
        // Avoid cardinal corridors by starting at 25 degrees
        for (int deg = 25; deg < 360; deg += 15) {
            double rad = Math.toRadians(deg);
            double x = Math.cos(rad) * ringR;
            double z = Math.sin(rad) * ringR;
            if (SpaceFrontierField.isDeepVacuum(x, 148.0, z)) {
                Vec3 boost = SpaceFrontierField.getCometStreamBoost(new Vec3(x, 148.0, z));
                if (boost != null) {
                    return boost;
                }
            }
        }
        return null;
    }
}
