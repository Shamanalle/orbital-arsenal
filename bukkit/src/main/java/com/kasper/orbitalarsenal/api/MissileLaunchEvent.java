package com.kasper.orbitalarsenal.api;

import com.kasper.orbitalarsenal.common.model.ImpactMode;
import com.kasper.orbitalarsenal.common.model.WarheadClass;
import java.util.Objects;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

/**
 * Fired when a missile, ABM interceptor, or crewed spacecraft is about to launch.
 */
public final class MissileLaunchEvent extends Event implements Cancellable {

    private static final HandlerList HANDLERS = new HandlerList();

    private final Player initiator;
    private final WarheadClass warheadClass;
    private final Location launchOrigin;
    private final boolean orbitalStrike;
    private ImpactMode impactMode;
    private Location targetLocation;
    private boolean cancelled;

    public MissileLaunchEvent(
            Player initiator,
            WarheadClass warheadClass,
            ImpactMode impactMode,
            Location launchOrigin,
            Location targetLocation,
            boolean orbitalStrike
    ) {
        this.initiator = initiator;
        this.warheadClass = Objects.requireNonNull(warheadClass, "warheadClass");
        this.impactMode = warheadClass.effectiveMode(impactMode);
        this.launchOrigin = launchOrigin != null ? launchOrigin.clone() : null;
        this.targetLocation = targetLocation != null ? targetLocation.clone() : null;
        this.orbitalStrike = orbitalStrike;
    }

    public Player getInitiator() {
        return initiator;
    }

    public WarheadClass getWarheadClass() {
        return warheadClass;
    }

    public ImpactMode getImpactMode() {
        return impactMode;
    }

    public void setImpactMode(ImpactMode impactMode) {
        this.impactMode = warheadClass.effectiveMode(impactMode);
    }

    public Location getLaunchOrigin() {
        return launchOrigin != null ? launchOrigin.clone() : null;
    }

    public Location getTargetLocation() {
        return targetLocation != null ? targetLocation.clone() : null;
    }

    public void setTargetLocation(Location targetLocation) {
        this.targetLocation = targetLocation != null ? targetLocation.clone() : null;
    }

    public boolean isOrbitalStrike() {
        return orbitalStrike;
    }

    @Override
    public boolean isCancelled() {
        return cancelled;
    }

    @Override
    public void setCancelled(boolean cancel) {
        this.cancelled = cancel;
    }

    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
