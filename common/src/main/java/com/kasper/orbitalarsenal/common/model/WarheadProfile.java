package com.kasper.orbitalarsenal.common.model;

import java.util.Objects;

/**
 * Configurable runtime profile for a single warhead class loaded from {@code warheads.yml}.
 */
public record WarheadProfile(
        WarheadClass warheadClass,
        boolean enabled,
        int radius,
        double damageMultiplier,
        double power,
        int mushroomHeight,
        double flightSeconds,
        int submunitions,
        double launchCost,
        int cooldownSeconds,
        ImpactMode defaultMode,
        boolean craftable
) {

    public WarheadProfile {
        Objects.requireNonNull(warheadClass, "warheadClass");
        radius = Math.max(0, radius);
        damageMultiplier = Double.isFinite(damageMultiplier) ? Math.max(0.0, damageMultiplier) : 1.0;
        power = Double.isFinite(power) ? Math.max(0.0, power) : warheadClass.defaultPower();
        mushroomHeight = Math.max(0, mushroomHeight);
        flightSeconds = Double.isFinite(flightSeconds) ? Math.max(2.0, flightSeconds) : warheadClass.defaultFlightSeconds();
        submunitions = Math.max(0, submunitions);
        launchCost = Double.isFinite(launchCost) ? Math.max(0.0, launchCost) : 0.0;
        cooldownSeconds = Math.max(0, cooldownSeconds);
        defaultMode = warheadClass.effectiveMode(defaultMode != null ? defaultMode : ImpactMode.ROLLBACK);
    }

    public static WarheadProfile defaults(WarheadClass wc) {
        Objects.requireNonNull(wc, "wc");
        ImpactMode defMode = wc.isAlwaysSafe() ? ImpactMode.SAFE : ImpactMode.ROLLBACK;
        return new WarheadProfile(
                wc,
                true,
                wc.defaultBlastRadius(),
                1.0,
                wc.defaultPower(),
                wc.defaultMushroomHeight(),
                wc.defaultFlightSeconds(),
                wc.defaultSubmunitions(),
                0.0,
                0,
                defMode,
                true
        );
    }

    public double powerScale() {
        double base = Math.max(0.1, warheadClass.defaultPower());
        return Math.max(0.35, Math.min(2.5, (power / base) * damageMultiplier));
    }
}
