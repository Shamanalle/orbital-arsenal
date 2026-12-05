package com.kasper.orbitalarsenal.common;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kasper.orbitalarsenal.common.ballistics.BallisticTrajectoryMath;
import com.kasper.orbitalarsenal.common.ballistics.BallisticTrajectoryMath.BallisticPlan;
import com.kasper.orbitalarsenal.common.model.Vec3;
import com.kasper.orbitalarsenal.common.model.WarheadClass;
import org.junit.jupiter.api.Test;

/**
 * Verifies pure-Java ballistic math ({@link BallisticTrajectoryMath}):
 * Michaelis-Menten cruise scaling, Bezier apex compensation ({@code / 0.75}),
 * quadratic & cubic Bezier evaluation/derivatives, Adaptive Chunk Pacing, and spacecraft ascent curves.
 */
final class BallisticMathTest {

    @Test
    void michaelisMentenScalingIsMonotonicAndBoundedAcrossRanges() {
        double[] ranges = {20.0, 100.0, 400.0, 1200.0, 3500.0, 10000.0, 30000.0};

        // Heavy ballistic (TSAR): unmanned 38..110 bps, manned 32..68 bps
        double prevUnmanned = 0.0;
        double prevManned = 0.0;
        for (double dist : ranges) {
            BallisticPlan unmanned = BallisticTrajectoryMath.computeBallisticPlan(WarheadClass.TSAR, dist, 64.0, 70.0, false);
            BallisticPlan manned = BallisticTrajectoryMath.computeBallisticPlan(WarheadClass.TSAR, dist, 64.0, 70.0, true);

            assertTrue(unmanned.cruiseSpeedBps() > prevUnmanned, "Unmanned speed must increase monotonically");
            assertTrue(manned.cruiseSpeedBps() > prevManned, "Manned speed must increase monotonically");
            assertTrue(unmanned.cruiseSpeedBps() > 38.0 && unmanned.cruiseSpeedBps() < 110.0);
            assertTrue(manned.cruiseSpeedBps() > 32.0 && manned.cruiseSpeedBps() < 68.0);
            assertTrue(manned.cruiseSpeedBps() < unmanned.cruiseSpeedBps(), "Rider speed must stay calmer than unmanned");
            assertTrue(unmanned.flightSeconds() >= 4.5 && unmanned.flightSeconds() <= 300.0);
            assertTrue(unmanned.totalFlightTicks() >= 90);

            prevUnmanned = unmanned.cruiseSpeedBps();
            prevManned = manned.cruiseSpeedBps();
        }

        // Standard ballistic (THERMOBARIC): unmanned 34..90 bps
        double prevStd = 0.0;
        for (double dist : ranges) {
            BallisticPlan std = BallisticTrajectoryMath.computeBallisticPlan(WarheadClass.THERMOBARIC, dist, 64.0, 64.0, false);
            assertTrue(std.cruiseSpeedBps() > prevStd);
            assertTrue(std.cruiseSpeedBps() > 34.0 && std.cruiseSpeedBps() < 90.0);
            assertTrue(std.actualPeakY() <= 470.0);
            prevStd = std.cruiseSpeedBps();
        }

        // Cruise missile: unmanned 26..42 bps, manned 24..36 bps
        double prevCruise = 0.0;
        for (double dist : ranges) {
            BallisticPlan cruise = BallisticTrajectoryMath.computeBallisticPlan(WarheadClass.CRUISE, dist, 64.0, 64.0, false);
            assertTrue(cruise.cruiseSpeedBps() > prevCruise);
            assertTrue(cruise.cruiseSpeedBps() > 26.0 && cruise.cruiseSpeedBps() < 42.0);
            assertEquals(18, cruise.launchRampTicks());
            prevCruise = cruise.cruiseSpeedBps();
        }
    }

    @Test
    void bezierApexCompensationProducesExactActualPeakAtMidpoint() {
        WarheadClass[] ballisticClasses = {
                WarheadClass.NUKE,
                WarheadClass.TSAR,
                WarheadClass.MIRV,
                WarheadClass.BUNKER_BUSTER,
                WarheadClass.SINGULARITY,
                WarheadClass.THERMOBARIC,
                WarheadClass.EMP,
                WarheadClass.CRYO
        };
        double[] distances = {120.0, 600.0, 2400.0};

        for (WarheadClass wc : ballisticClasses) {
            for (double dist : distances) {
                double startY = 64.0;
                double targetY = 82.0;
                BallisticPlan plan = BallisticTrajectoryMath.computeBallisticPlan(wc, dist, startY, targetY, false);

                Vec3 p0 = new Vec3(0.0, startY, 0.0);
                Vec3 p1 = new Vec3(dist / 3.0, plan.controlY(), 0.0);
                Vec3 p2 = new Vec3(2.0 * dist / 3.0, plan.controlY(), 0.0);
                Vec3 p3 = new Vec3(dist, targetY, 0.0);

                // Midpoint y(0.5) of cubic Bezier with equal interior control Y must match actualPeakY via / 0.75 compensation
                Vec3 mid = BallisticTrajectoryMath.evalCubicBezier(p0, p1, p2, p3, 0.5);
                assertEquals(plan.actualPeakY(), mid.y(), 1.0e-6,
                        "Compensated cubic Bezier midpoint must match actualPeakY for " + wc + " at dist=" + dist);
                assertTrue(plan.controlY() > plan.actualPeakY(),
                        "ControlY must overshoot actualPeakY due to / 0.75 compensation");
            }
        }

        // Bunker buster requires steep vertical dive (desiredPeakDelta >= 110)
        BallisticPlan bunkerShort = BallisticTrajectoryMath.computeBallisticPlan(WarheadClass.BUNKER_BUSTER, 80.0, 64.0, 64.0, false);
        assertTrue(bunkerShort.actualPeakY() >= 64.0 + 110.0 - 1e-6);

        // Tsar parachute carrier controlY guarantees real apex >= chuteReleaseY + 45
        double startY = 70.0;
        double chuteReleaseY = 260.0;
        double controlY = BallisticTrajectoryMath.computeTsarParachuteControlY(startY, chuteReleaseY, 64.0, 400.0, false);
        Vec3 tsarMid = BallisticTrajectoryMath.evalCubicBezier(
                new Vec3(0.0, startY, 0.0),
                new Vec3(133.0, controlY, 0.0),
                new Vec3(266.0, controlY, 0.0),
                new Vec3(400.0, chuteReleaseY, 0.0),
                0.5
        );
        assertTrue(tsarMid.y() >= chuteReleaseY + 45.0 - 1e-6,
                "Tsar parachute apex must clear chuteReleaseY + 45 blocks");
    }

    @Test
    void quadraticAndCubicBezierEndpointsAndDerivativesMatchCalculus() {
        Vec3 p0 = new Vec3(10.0, 64.0, -20.0);
        Vec3 p1 = new Vec3(40.0, 210.0, 30.0);
        Vec3 p2 = new Vec3(90.0, 72.0, 110.0);

        assertEquals(p0, BallisticTrajectoryMath.evalQuadraticBezier(p0, p1, p2, 0.0));
        assertEquals(p0, BallisticTrajectoryMath.evalQuadraticBezier(p0, p1, p2, -0.5));
        assertEquals(p2, BallisticTrajectoryMath.evalQuadraticBezier(p0, p1, p2, 1.0));
        assertEquals(p2, BallisticTrajectoryMath.evalQuadraticBezier(p0, p1, p2, 1.5));

        Vec3 qMid = BallisticTrajectoryMath.evalQuadraticBezier(p0, p1, p2, 0.5);
        assertEquals(0.25 * p0.x() + 0.5 * p1.x() + 0.25 * p2.x(), qMid.x(), 1e-9);
        assertEquals(0.25 * p0.y() + 0.5 * p1.y() + 0.25 * p2.y(), qMid.y(), 1e-9);
        assertEquals(0.25 * p0.z() + 0.5 * p1.z() + 0.25 * p2.z(), qMid.z(), 1e-9);

        // Exact quadratic endpoint tangents: 2*(p1-p0) at t=0, 2*(p2-p1) at t=1
        assertVecEquals(p1.sub(p0).scale(2.0), BallisticTrajectoryMath.evalQuadraticBezierDerivative(p0, p1, p2, 0.0), 1e-9);
        assertVecEquals(p2.sub(p1).scale(2.0), BallisticTrajectoryMath.evalQuadraticBezierDerivative(p0, p1, p2, 1.0), 1e-9);

        // Numerical finite-difference derivative check at t=0.35
        double h = 1.0e-6;
        Vec3 qNum = BallisticTrajectoryMath.evalQuadraticBezier(p0, p1, p2, 0.35 + h)
                .sub(BallisticTrajectoryMath.evalQuadraticBezier(p0, p1, p2, 0.35 - h))
                .scale(1.0 / (2.0 * h));
        assertVecEquals(qNum, BallisticTrajectoryMath.evalQuadraticBezierDerivative(p0, p1, p2, 0.35), 1e-5);

        // Cubic Bezier endpoints and tangents
        Vec3 c0 = new Vec3(-100.0, 64.0, 50.0);
        Vec3 c1 = new Vec3(-20.0, 320.0, 80.0);
        Vec3 c2 = new Vec3(80.0, 340.0, -40.0);
        Vec3 c3 = new Vec3(200.0, 70.0, -120.0);

        assertEquals(c0, BallisticTrajectoryMath.evalCubicBezier(c0, c1, c2, c3, 0.0));
        assertEquals(c3, BallisticTrajectoryMath.evalCubicBezier(c0, c1, c2, c3, 1.0));
        assertVecEquals(c1.sub(c0).scale(3.0), BallisticTrajectoryMath.evalCubicBezierDerivative(c0, c1, c2, c3, 0.0), 1e-9);
        assertVecEquals(c3.sub(c2).scale(3.0), BallisticTrajectoryMath.evalCubicBezierDerivative(c0, c1, c2, c3, 1.0), 1e-9);

        Vec3 cNum = BallisticTrajectoryMath.evalCubicBezier(c0, c1, c2, c3, 0.62 + h)
                .sub(BallisticTrajectoryMath.evalCubicBezier(c0, c1, c2, c3, 0.62 - h))
                .scale(1.0 / (2.0 * h));
        assertVecEquals(cNum, BallisticTrajectoryMath.evalCubicBezierDerivative(c0, c1, c2, c3, 0.62), 1e-4);
    }

    @Test
    void adaptiveChunkPaceReturnsExactMultipliersForAllStates() {
        assertEquals(1.0, BallisticTrajectoryMath.computeAdaptiveChunkPace(true, true, true));

        assertEquals(0.45, BallisticTrajectoryMath.computeAdaptiveChunkPace(true, false, true));
        assertEquals(0.45, BallisticTrajectoryMath.computeAdaptiveChunkPace(true, true, false));
        assertEquals(0.45, BallisticTrajectoryMath.computeAdaptiveChunkPace(true, false, false));

        assertEquals(0.25, BallisticTrajectoryMath.computeAdaptiveChunkPace(false, true, true));
        assertEquals(0.25, BallisticTrajectoryMath.computeAdaptiveChunkPace(false, false, true));
        assertEquals(0.25, BallisticTrajectoryMath.computeAdaptiveChunkPace(false, true, false));
        assertEquals(0.25, BallisticTrajectoryMath.computeAdaptiveChunkPace(false, false, false));
    }

    @Test
    void stepMultiplierAndSpacecraftCurvesObeyBounds() {
        // Liftoff ramp 0.24 -> 1.00, cruise 1.00, terminal dive 1.00 -> 1.30
        assertEquals(0.24, BallisticTrajectoryMath.ballisticStepMultiplier(0, 0.0, 50, false), 1e-9);
        assertEquals(0.62, BallisticTrajectoryMath.ballisticStepMultiplier(25, 0.1, 50, false), 1e-9);
        assertEquals(1.00, BallisticTrajectoryMath.ballisticStepMultiplier(50, 0.2, 50, false), 1e-9);
        assertEquals(1.00, BallisticTrajectoryMath.ballisticStepMultiplier(80, 0.5, 50, false), 1e-9);
        assertEquals(1.30, BallisticTrajectoryMath.ballisticStepMultiplier(200, 1.0, 50, false), 1e-9);
        // Orbital strike bypasses ground liftoff ramp
        assertEquals(1.00, BallisticTrajectoryMath.ballisticStepMultiplier(0, 0.0, 50, true), 1e-9);

        // Spacecraft G-force bounded in [1.0, 4.6]
        assertEquals(1.0, BallisticTrajectoryMath.computeSpacecraftGForce(0.0, false), 1e-9);
        assertEquals(1.0, BallisticTrajectoryMath.computeSpacecraftGForce(-5.0, false), 1e-9);
        assertEquals(1.0, BallisticTrajectoryMath.computeSpacecraftGForce(Double.NaN, false), 1e-9);
        assertEquals(1.45, BallisticTrajectoryMath.computeSpacecraftGForce(0.0, true), 1e-9);
        double gStage1 = BallisticTrajectoryMath.computeSpacecraftGForce(2.0, false);
        double gStage2 = BallisticTrajectoryMath.computeSpacecraftGForce(2.0, true);
        assertTrue(gStage2 > gStage1);
        assertEquals(4.6, BallisticTrajectoryMath.computeSpacecraftGForce(99.0, true), 1e-9);

        // Spacecraft ascent gain fraction: smooth monotonic 0.0 -> 1.0
        assertEquals(0.0, BallisticTrajectoryMath.computeSpacecraftAscentGainFraction(-0.2), 1e-9);
        assertEquals(0.0, BallisticTrajectoryMath.computeSpacecraftAscentGainFraction(0.0), 1e-9);
        assertEquals(1.0, BallisticTrajectoryMath.computeSpacecraftAscentGainFraction(1.0), 1e-9);
        assertEquals(1.0, BallisticTrajectoryMath.computeSpacecraftAscentGainFraction(1.4), 1e-9);
        double prevGain = -1.0;
        for (int i = 0; i <= 100; i++) {
            double s = i / 100.0;
            double gain = BallisticTrajectoryMath.computeSpacecraftAscentGainFraction(s);
            assertTrue(gain >= 0.0 && gain <= 1.0);
            assertTrue(gain > prevGain, "Ascent gain must increase strictly monotonically");
            prevGain = gain;
        }
    }

    private static void assertVecEquals(Vec3 expected, Vec3 actual, double eps) {
        assertEquals(expected.x(), actual.x(), eps, "Vec3.x mismatch");
        assertEquals(expected.y(), actual.y(), eps, "Vec3.y mismatch");
        assertEquals(expected.z(), actual.z(), eps, "Vec3.z mismatch");
    }
}
