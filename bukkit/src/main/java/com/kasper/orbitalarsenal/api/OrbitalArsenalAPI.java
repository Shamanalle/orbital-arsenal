package com.kasper.orbitalarsenal.api;

import com.kasper.orbitalarsenal.common.model.ImpactMode;
import com.kasper.orbitalarsenal.common.model.WarheadCatalog;
import com.kasper.orbitalarsenal.common.model.WarheadClass;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;
import org.bukkit.Location;
import org.bukkit.entity.Player;

/**
 * Public Developer API for OrbitalArsenal.
 */
public interface OrbitalArsenalAPI {

    boolean launchMissile(
            Player initiator,
            WarheadClass warheadClass,
            ImpactMode mode,
            Location launchOrigin,
            Location targetLocation
    );

    int getActiveMissileCount();

    int getActiveCraterCount();

    boolean isInOrbit(Player player);

    double getEffectiveGravityG(Player player);

    String getFrontierBeltName(Location location);

    WarheadCatalog getWarheadCatalog();

    static OrbitalArsenalAPI get() {
        OrbitalArsenalAPI api = Holder.INSTANCE.get();
        if (api == null) {
            throw new IllegalStateException("OrbitalArsenalAPI is not registered (plugin not enabled)");
        }
        return api;
    }

    static boolean isRegistered() {
        return Holder.INSTANCE.get() != null;
    }

    /**
     * Internal registration hook invoked by {@code OrbitalArsenalPlugin#onEnable()}.
     */
    static void register(OrbitalArsenalAPI api) {
        Holder.INSTANCE.set(Objects.requireNonNull(api, "api"));
    }

    /**
     * Internal teardown hook invoked by {@code OrbitalArsenalPlugin#onDisable()}.
     */
    static void unregister(OrbitalArsenalAPI api) {
        Holder.INSTANCE.compareAndSet(api, null);
    }

    final class Holder {
        private static final AtomicReference<OrbitalArsenalAPI> INSTANCE = new AtomicReference<>();

        private Holder() {
        }
    }
}
