package com.kasper.orbitalarsenal.common.model;

import java.util.Locale;

/**
 * Pure-Java catalog of all 15 missile, ABM interceptor, and crewed spacecraft classes.
 */
public enum WarheadClass {

    NUKE(
            "nuke",
            "#FFE082",
            "FIREWORK_ROCKET",
            "rockets/missile_nuke",
            "rockets/fx_rocket_nuke",
            8.8,
            52,
            108,
            1.65,
            10.5,
            0,
            false,
            false,
            false
    ),
    TSAR(
            "tsar",
            "#FF6B3D",
            "NETHERITE_SCRAP",
            "rockets/missile_tsar",
            "rockets/fx_rocket_tsar",
            7.2,
            76,
            180,
            2.8,
            12.5,
            0,
            false,
            false,
            false
    ),
    MIRV(
            "mirv",
            "#E08A1E",
            "FIREWORK_ROCKET",
            "rockets/missile_mirv",
            "rockets/fx_rocket_mirv",
            8.2,
            32,
            22,
            1.3,
            9.5,
            14,
            false,
            false,
            false
    ),
    THERMOBARIC(
            "thermobaric",
            "#FF8080",
            "FIREWORK_ROCKET",
            "rockets/missile_thermobaric",
            "rockets/fx_rocket_thermobaric",
            7.4,
            30,
            40,
            1.35,
            8.5,
            0,
            false,
            false,
            false
    ),
    KINETIC(
            "kinetic",
            "#A9DFFF",
            "FIREWORK_ROCKET",
            "rockets/missile_kinetic",
            "rockets/fx_rocket_kinetic",
            7.2,
            16,
            100,
            1.45,
            7.8,
            0,
            false,
            false,
            false
    ),
    SINGULARITY(
            "singularity",
            "#D8B4F8",
            "FIREWORK_ROCKET",
            "rockets/missile_singularity",
            "rockets/fx_rocket_singularity",
            6.8,
            32,
            55,
            1.25,
            8.8,
            0,
            false,
            false,
            false
    ),
    EMP(
            "emp",
            "#A9DFFF",
            "FIREWORK_ROCKET",
            "rockets/missile_emp",
            "rockets/fx_rocket_emp",
            7.5,
            38,
            0,
            1.2,
            8.0,
            0,
            false,
            false,
            false
    ),
    CRYO(
            "cryo",
            "#67E8F9",
            "FIREWORK_ROCKET",
            "rockets/missile_cryo",
            "rockets/fx_rocket_cryo",
            7.6,
            34,
            26,
            1.25,
            8.5,
            0,
            false,
            false,
            false
    ),
    CRUISE(
            "cruise",
            "#FFE082",
            "SPECTRAL_ARROW",
            "rockets/missile_cruise",
            "rockets/fx_rocket_cruise",
            4.4,
            24,
            0,
            1.3,
            11.0,
            0,
            false,
            false,
            false
    ),
    BUNKER_BUSTER(
            "bunker_buster",
            "#E08A1E",
            "NETHERITE_INGOT",
            "rockets/missile_bunker_buster",
            "rockets/fx_rocket_bunker_buster",
            5.0,
            26,
            0,
            1.4,
            8.5,
            0,
            false,
            false,
            false
    ),
    CLUSTER(
            "cluster",
            "#E08A1E",
            "FIREWORK_STAR",
            "rockets/missile_cluster",
            "rockets/fx_rocket_cluster",
            4.8,
            28,
            0,
            1.25,
            8.2,
            32,
            false,
            false,
            false
    ),
    INCENDIARY(
            "incendiary",
            "#FF8080",
            "NETHER_BRICK",
            "rockets/missile_incendiary",
            "rockets/fx_rocket_incendiary",
            4.8,
            36,
            0,
            1.2,
            8.2,
            30,
            false,
            false,
            false
    ),
    SUPERNOVA(
            "supernova",
            "#6EE7B7",
            "FIREWORK_ROCKET",
            "rockets/missile_supernova",
            "rockets/fx_rocket_supernova",
            6.6,
            24,
            0,
            0.0,
            7.0,
            0,
            false,
            true,
            false
    ),
    INTERCEPTOR(
            "interceptor",
            "#6EE7B7",
            "FIREWORK_ROCKET",
            "rockets/missile_interceptor",
            "rockets/fx_rocket_interceptor",
            6.8,
            10,
            0,
            1.0,
            4.5,
            0,
            false,
            true,
            true
    ),
    SPACECRAFT(
            "spacecraft",
            "#A9DFFF",
            "FIREWORK_ROCKET",
            "rockets/spacecraft",
            "rockets/fx_rocket_spacecraft",
            9.5,
            0,
            0,
            0.0,
            60.0,
            0,
            true,
            true,
            false
    );

    private final String id;
    private final String accentHex;
    private final String iconMaterialKey;
    private final String packMarker;
    private final String fxPackMarker;
    private final double heightBlocks;
    private final int defaultBlastRadius;
    private final int defaultMushroomHeight;
    private final double defaultPower;
    private final double defaultFlightSeconds;
    private final int defaultSubmunitions;
    private final boolean crewed;
    private final boolean alwaysSafe;
    private final boolean interceptor;

    WarheadClass(
            String id,
            String accentHex,
            String iconMaterialKey,
            String packMarker,
            String fxPackMarker,
            double heightBlocks,
            int defaultBlastRadius,
            int defaultMushroomHeight,
            double defaultPower,
            double defaultFlightSeconds,
            int defaultSubmunitions,
            boolean crewed,
            boolean alwaysSafe,
            boolean interceptor
    ) {
        this.id = id;
        this.accentHex = accentHex;
        this.iconMaterialKey = iconMaterialKey;
        this.packMarker = packMarker;
        this.fxPackMarker = fxPackMarker;
        this.heightBlocks = heightBlocks;
        this.defaultBlastRadius = defaultBlastRadius;
        this.defaultMushroomHeight = defaultMushroomHeight;
        this.defaultPower = defaultPower;
        this.defaultFlightSeconds = defaultFlightSeconds;
        this.defaultSubmunitions = defaultSubmunitions;
        this.crewed = crewed;
        this.alwaysSafe = alwaysSafe;
        this.interceptor = interceptor;
    }

    public String id() {
        return id;
    }

    public String accentHex() {
        return accentHex;
    }

    public String iconMaterialKey() {
        return iconMaterialKey;
    }

    public String packMarker() {
        return packMarker;
    }

    public String fxPackMarker() {
        return fxPackMarker;
    }

    public double heightBlocks() {
        return heightBlocks;
    }

    public int defaultBlastRadius() {
        return defaultBlastRadius;
    }

    public int defaultMushroomHeight() {
        return defaultMushroomHeight;
    }

    public double defaultPower() {
        return defaultPower;
    }

    public double defaultFlightSeconds() {
        return defaultFlightSeconds;
    }

    public int defaultSubmunitions() {
        return defaultSubmunitions;
    }

    public boolean isCrewed() {
        return crewed;
    }

    public boolean isAlwaysSafe() {
        return alwaysSafe;
    }

    public boolean isInterceptor() {
        return interceptor;
    }

    /**
     * True for all 12 strike warhead classes eligible for ABM Dome interception.
     */
    public boolean isInterceptableStrike() {
        return !crewed && !alwaysSafe && !interceptor;
    }

    public boolean isHeavyBallistic() {
        return this == NUKE
                || this == TSAR
                || this == MIRV
                || this == BUNKER_BUSTER
                || this == SINGULARITY;
    }

    public boolean isHeavyLiftoff() {
        return this == NUKE
                || this == TSAR
                || this == SPACECRAFT
                || this == THERMOBARIC
                || this == BUNKER_BUSTER;
    }

    public ImpactMode effectiveMode(ImpactMode requested) {
        if (alwaysSafe || requested == null) {
            return ImpactMode.SAFE;
        }
        return requested;
    }

    public static WarheadClass fromId(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String norm = raw.trim().toLowerCase(Locale.ROOT)
                .replace('-', '_')
                .replace("missile_", "");
        return switch (norm) {
            case "nuke", "saturn", "nuclear", "icbm", "ядерная", "сатурн", "мбр" -> NUKE;
            case "tsar", "tsar_bomba", "an602", "царь", "царь_бомба", "ан602", "мегатонник" -> TSAR;
            case "mirv", "shkval", "шквал", "ргч", "разделяющаяся" -> MIRV;
            case "thermobaric", "thermo", "vacuum", "odab", "вакуум", "одаб", "термобарическая" -> THERMOBARIC;
            case "kinetic", "spear", "kopie", "hypersonic", "копье", "копьё", "гиперзвук" -> KINETIC;
            case "singularity", "gravity", "blackhole", "сингулярность", "воронка" -> SINGULARITY;
            case "emp", "eclipse", "эми", "затмение", "электромагнитная" -> EMP;
            case "cryo", "ice", "frost", "zero", "крио", "ледяная", "мороз" -> CRYO;
            case "cruise", "kalibr", "caliber", "крылатая", "калибр" -> CRUISE;
            case "bunker_buster", "bunkerbuster", "bunker", "penetrator", "пробойник", "бетонобойная", "бункерная" -> BUNKER_BUSTER;
            case "cluster", "uragan", "mlrs", "кассетная", "ураган", "рсзо" -> CLUSTER;
            case "incendiary", "napalm", "phosphorus", "фосфорная", "напалм", "зажигательная" -> INCENDIARY;
            case "supernova", "tactical", "show", "firework", "сверхновая", "салют", "шоу" -> SUPERNOVA;
            case "interceptor", "abm", "abm_interceptor", "dome", "kupol", "перехватчик", "купол", "пво" -> INTERCEPTOR;
            case "spacecraft", "space", "ship", "vanguard", "vanguard_1", "корабль", "космос" -> SPACECRAFT;
            default -> null;
        };
    }
}
