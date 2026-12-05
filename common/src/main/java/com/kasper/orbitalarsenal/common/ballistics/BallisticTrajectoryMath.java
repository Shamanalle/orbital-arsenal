package com.kasper.orbitalarsenal.common.ballistics;

import com.kasper.orbitalarsenal.common.model.Vec3;
import com.kasper.orbitalarsenal.common.model.WarheadClass;

/**
 * Pure-Java ballistic trajectory math: Michaelis-Menten cruise velocity curve,
 * Bezier apex compensation ({@code / 0.75}), quadratic and cubic Bezier evaluation,
 * Adaptive Chunk Pacing ({@code 1.0x / 0.45x / 0.25x}), and spacecraft ascent G-force.
 */
public final class BallisticTrajectoryMath {

    public static final double BEZIER_MIDPOINT_COMPENSATION = 0.75;
    public static final double PACE_FULL = 1.0;
    public static final double PACE_CAUTION = 0.45;
    public static final double PACE_CRITICAL = 0.25;

    private BallisticTrajectoryMath() {
    }

    /**
     * Computed ballistic flight plan for a missile launch.
     */
    public record BallisticPlan(
            double cruiseSpeedBps,
            double flightSeconds,
            int totalFlightTicks,
            double desiredPeakDelta,
            double actualPeakY,
            double controlY,
            int launchRampTicks
    ) {
    }

    public static boolean isHeavyBallistic(WarheadClass type) {
        return type != null && type.isHeavyBallistic();
    }

    /**
     * Computes balanced cruise velocity (Michaelis-Menten saturation curve preventing linear speed explosion),
     * flight duration (up to 300 s), apex altitude, and compensated cubic Bezier {@code controlY} ({@code / 0.75}).
     */
    public static BallisticPlan computeBallisticPlan(
            WarheadClass type,
            double horizDist,
            double startY,
            double targetY,
            boolean hasRider
    ) {
        double d = Math.max(10.0, Double.isFinite(horizDist) ? horizDist : 10.0);
        double maxBaseY = Math.max(startY, targetY);
        double midBaseY = 0.5 * (startY + targetY);

        if (type == WarheadClass.CRUISE) {
            double minSpeed = hasRider ? 24.0 : 26.0;
            double maxSpeed = hasRider ? 36.0 : 42.0;
            double halfSat = 600.0;
            double launchPhase = 2.0;
            double speedBps = minSpeed + (maxSpeed - minSpeed) * (d / (d + halfSat));
            double secs = Math.max(4.5, Math.min(300.0, launchPhase + d / speedBps));
            int ticks = Math.max(90, (int) Math.round(secs * 20.0));
            double peakDelta = 24.0 + 22.0 * (d / (d + 1000.0));
            double actualPeakY = maxBaseY + peakDelta;
            return new BallisticPlan(speedBps, secs, ticks, peakDelta, actualPeakY, actualPeakY, 18);
        }

        boolean heavy = isHeavyBallistic(type);
        double minSpeed;
        double maxSpeed;
        double halfSat;
        double launchPhase;
        double desiredPeakDelta;
        double peakCapY;

        if (heavy) {
            minSpeed = hasRider ? 32.0 : 38.0;
            maxSpeed = hasRider ? 68.0 : 110.0;
            halfSat = hasRider ? 1100.0 : 1400.0;
            launchPhase = 3.5;
            desiredPeakDelta = 60.0 + 490.0 * (d / (d + 1600.0));
            if (type == WarheadClass.BUNKER_BUSTER) {
                desiredPeakDelta = Math.max(110.0, desiredPeakDelta);
            }
            peakCapY = 620.0;
        } else {
            minSpeed = hasRider ? 30.0 : 34.0;
            maxSpeed = hasRider ? 68.0 : 90.0;
            halfSat = hasRider ? 1100.0 : 1200.0;
            launchPhase = 3.2;
            desiredPeakDelta = 50.0 + 340.0 * (d / (d + 1400.0));
            peakCapY = 470.0;
        }

        double speedBps = minSpeed + (maxSpeed - minSpeed) * (d / (d + halfSat));
        double secs = Math.max(4.5, Math.min(300.0, launchPhase + d / speedBps));
        int ticks = Math.max(90, (int) Math.round(secs * 20.0));

        // Cubic Bezier midpoint compensation: y(0.5) = midBaseY + 0.75 * (controlY - midBaseY)
        double actualPeakY = Math.min(peakCapY, maxBaseY + desiredPeakDelta);
        double effectiveDelta = Math.max(30.0, actualPeakY - midBaseY);
        double controlY = midBaseY + (effectiveDelta / BEZIER_MIDPOINT_COMPENSATION);
        int rampTicks = heavy ? 58 : 52;

        return new BallisticPlan(speedBps, secs, ticks, actualPeakY - maxBaseY, actualPeakY, controlY, rampTicks);
    }

    /**
     * Computes compensated cubic Bezier {@code controlY} for the Tsar parachute carrier,
     * guaranteeing the real apex sits at least 45 blocks above the parachute release point.
     */
    public static double computeTsarParachuteControlY(
            double startY,
            double chuteReleaseY,
            double targetY,
            double horizDist,
            boolean hasRider
    ) {
        BallisticPlan plan = computeBallisticPlan(WarheadClass.TSAR, horizDist, startY, targetY, hasRider);
        double midBaseY = 0.5 * (startY + chuteReleaseY);
        double minPeakY = chuteReleaseY + 45.0;
        double actualPeakY = Math.max(plan.actualPeakY(), minPeakY);
        return midBaseY + Math.max(45.0, actualPeakY - midBaseY) / BEZIER_MIDPOINT_COMPENSATION;
    }

    /**
     * Time-step progress multiplier: smooth heavy liftoff ramp (0.24 -> 1.00), steady supersonic cruise (1.00),
     * and moderate terminal dive acceleration (up to 1.30x on final 18% of flight).
     */
    public static double ballisticStepMultiplier(int tick, double progress, int launchRampTicks, boolean orbitalStrike) {
        if (!orbitalStrike && launchRampTicks > 0 && tick <= launchRampTicks) {
            double r = Math.max(0.0, Math.min(1.0, tick / (double) launchRampTicks));
            double smooth = r * r * (3.0 - 2.0 * r);
            return 0.24 + 0.76 * smooth;
        }
        if (progress >= 0.82) {
            double term = Math.max(0.0, Math.min(1.0, (progress - 0.82) / 0.18));
            return 1.00 + 0.30 * term;
        }
        return 1.00;
    }

    public static Vec3 evalQuadraticBezier(Vec3 p0, Vec3 p1, Vec3 p2, double t) {
        double ct = Math.max(0.0, Math.min(1.0, t));
        double u = 1.0 - ct;
        double u2 = u * u;
        double t2 = ct * ct;
        double x = u2 * p0.x() + 2.0 * u * ct * p1.x() + t2 * p2.x();
        double y = u2 * p0.y() + 2.0 * u * ct * p1.y() + t2 * p2.y();
        double z = u2 * p0.z() + 2.0 * u * ct * p1.z() + t2 * p2.z();
        return new Vec3(x, y, z);
    }

    public static Vec3 evalQuadraticBezierDerivative(Vec3 p0, Vec3 p1, Vec3 p2, double t) {
        double ct = Math.max(0.0, Math.min(1.0, t));
        double u = 1.0 - ct;
        double x = 2.0 * u * (p1.x() - p0.x()) + 2.0 * ct * (p2.x() - p1.x());
        double y = 2.0 * u * (p1.y() - p0.y()) + 2.0 * ct * (p2.y() - p1.y());
        double z = 2.0 * u * (p1.z() - p0.z()) + 2.0 * ct * (p2.z() - p1.z());
        return new Vec3(x, y, z);
    }

    public static Vec3 evalCubicBezier(Vec3 p0, Vec3 p1, Vec3 p2, Vec3 p3, double t) {
        double ct = Math.max(0.0, Math.min(1.0, t));
        double u = 1.0 - ct;
        double u2 = u * u;
        double u3 = u2 * u;
        double t2 = ct * ct;
        double t3 = t2 * ct;
        double x = u3 * p0.x() + 3.0 * u2 * ct * p1.x() + 3.0 * u * t2 * p2.x() + t3 * p3.x();
        double y = u3 * p0.y() + 3.0 * u2 * ct * p1.y() + 3.0 * u * t2 * p2.y() + t3 * p3.y();
        double z = u3 * p0.z() + 3.0 * u2 * ct * p1.z() + 3.0 * u * t2 * p2.z() + t3 * p3.z();
        return new Vec3(x, y, z);
    }

    public static Vec3 evalCubicBezierDerivative(Vec3 p0, Vec3 p1, Vec3 p2, Vec3 p3, double t) {
        double ct = Math.max(0.0, Math.min(1.0, t));
        double u = 1.0 - ct;
        double x = 3.0 * u * u * (p1.x() - p0.x())
                + 6.0 * u * ct * (p2.x() - p1.x())
                + 3.0 * ct * ct * (p3.x() - p2.x());
        double y = 3.0 * u * u * (p1.y() - p0.y())
                + 6.0 * u * ct * (p2.y() - p1.y())
                + 3.0 * ct * ct * (p3.y() - p2.y());
        double z = 3.0 * u * u * (p1.z() - p0.z())
                + 6.0 * u * ct * (p2.z() - p1.z())
                + 3.0 * ct * ct * (p3.z() - p2.z());
        return new Vec3(x, y, z);
    }

    /**
     * Adaptive Chunk Pacing multiplier preventing riders from entering unloaded void chunks:
     * returns {@code 0.25} when the immediate chunk is unloaded, {@code 0.45} when the next lookahead
     * or target chunk is still streaming, and {@code 1.0} when all checked chunks are ready.
     */
    public static double computeAdaptiveChunkPace(boolean currentLoaded, boolean nextLoaded, boolean targetLoaded) {
        if (!currentLoaded) {
            return PACE_CRITICAL;
        }
        if (!nextLoaded || !targetLoaded) {
            return PACE_CAUTION;
        }
        return PACE_FULL;
    }

    /**
     * Computes crewed spacecraft ascent acceleration load in G (1.0g .. 4.6g).
     */
    public static double computeSpacecraftGForce(double speed, boolean stage1Detached) {
        double safeSpeed = (Double.isFinite(speed) && speed > 0.0) ? speed : 0.0;
        return 1.0 + Math.min(3.6, safeSpeed * 0.72 + (stage1Detached ? 0.45 : 0.0));
    }

    /**
     * Smooth 55-second orbital ascent altitude gain curve from heavy liftoff to MECO (0.0 -> 1.0).
     */
    public static double computeSpacecraftAscentGainFraction(double normalizedProgress) {
        double s = Math.max(0.0, Math.min(1.0, normalizedProgress));
        return s * (0.05 + s * (1.55 - 0.60 * s));
    }
}
