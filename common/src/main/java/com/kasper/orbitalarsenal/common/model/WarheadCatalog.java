package com.kasper.orbitalarsenal.common.model;

import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Immutable catalog of configured {@link WarheadProfile} entries for all 15 {@link WarheadClass}es.
 */
public final class WarheadCatalog {

    private static final WarheadCatalog DEFAULTS = createDefaults();

    private final Map<WarheadClass, WarheadProfile> profiles;

    private WarheadCatalog(EnumMap<WarheadClass, WarheadProfile> profiles) {
        this.profiles = Collections.unmodifiableMap(profiles);
    }

    private static WarheadCatalog createDefaults() {
        EnumMap<WarheadClass, WarheadProfile> map = new EnumMap<>(WarheadClass.class);
        for (WarheadClass wc : WarheadClass.values()) {
            map.put(wc, WarheadProfile.defaults(wc));
        }
        return new WarheadCatalog(map);
    }

    public static WarheadCatalog defaults() {
        return DEFAULTS;
    }

    public static WarheadCatalog of(Map<WarheadClass, WarheadProfile> overrides) {
        EnumMap<WarheadClass, WarheadProfile> map = new EnumMap<>(WarheadClass.class);
        for (WarheadClass wc : WarheadClass.values()) {
            WarheadProfile custom = overrides != null ? overrides.get(wc) : null;
            map.put(wc, custom != null ? custom : WarheadProfile.defaults(wc));
        }
        return new WarheadCatalog(map);
    }

    public WarheadProfile get(WarheadClass warheadClass) {
        if (warheadClass == null) {
            return WarheadProfile.defaults(WarheadClass.NUKE);
        }
        WarheadProfile profile = profiles.get(warheadClass);
        return profile != null ? profile : WarheadProfile.defaults(warheadClass);
    }

    public WarheadProfile getById(String rawId) {
        WarheadClass wc = WarheadClass.fromId(rawId);
        return wc != null ? get(wc) : null;
    }

    public boolean isEnabled(WarheadClass warheadClass) {
        return warheadClass != null && get(warheadClass).enabled();
    }

    public Collection<WarheadProfile> allProfiles() {
        return profiles.values();
    }

    public List<WarheadClass> enabledClasses() {
        return profiles.values().stream()
                .filter(WarheadProfile::enabled)
                .map(WarheadProfile::warheadClass)
                .toList();
    }
}
