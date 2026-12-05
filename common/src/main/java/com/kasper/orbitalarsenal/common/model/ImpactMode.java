package com.kasper.orbitalarsenal.common.model;

import java.util.Locale;

/**
 * Environmental impact mode for warhead detonation.
 */
public enum ImpactMode {

    SAFE("safe", "#6EE7B7", "LIME_DYE"),
    ROLLBACK("rollback", "#FFE082", "ORANGE_DYE"),
    DESTROY("destroy", "#FF8080", "RED_DYE");

    private final String id;
    private final String accentHex;
    private final String iconMaterialKey;

    ImpactMode(String id, String accentHex, String iconMaterialKey) {
        this.id = id;
        this.accentHex = accentHex;
        this.iconMaterialKey = iconMaterialKey;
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

    public ImpactMode next() {
        return switch (this) {
            case SAFE -> ROLLBACK;
            case ROLLBACK -> DESTROY;
            case DESTROY -> SAFE;
        };
    }

    public static ImpactMode fromId(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        return switch (raw.trim().toLowerCase(Locale.ROOT)) {
            case "safe", "cinema", "kinoshny", "кино", "киношный", "безопасный" -> SAFE;
            case "rollback", "restore", "auto", "откат", "автооткат", "временный" -> ROLLBACK;
            case "destroy", "destructive", "combat", "crater", "снос", "боевой", "разрушение" -> DESTROY;
            default -> null;
        };
    }

    public static ImpactMode fromId(String raw, ImpactMode fallback) {
        ImpactMode parsed = fromId(raw);
        return parsed != null ? parsed : (fallback != null ? fallback : SAFE);
    }
}
