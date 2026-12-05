package com.kasper.orbitalarsenal.api;

import com.kasper.orbitalarsenal.common.model.WarheadClass;
import java.util.Objects;
import java.util.UUID;
import org.bukkit.Location;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

/**
 * Fired when an ABM Dome interceptor is about to destroy an incoming strike missile mid-air.
 */
public final class MissileInterceptEvent extends Event implements Cancellable {

    private static final HandlerList HANDLERS = new HandlerList();

    private final UUID interceptedFlightId;
    private final WarheadClass interceptedWarhead;
    private final Location interceptLocation;
    private final UUID defenderUuid;
    private final boolean automaticAbm;
    private boolean cancelled;

    public MissileInterceptEvent(
            UUID interceptedFlightId,
            WarheadClass interceptedWarhead,
            Location interceptLocation,
            UUID defenderUuid,
            boolean automaticAbm
    ) {
        this.interceptedFlightId = interceptedFlightId;
        this.interceptedWarhead = Objects.requireNonNull(interceptedWarhead, "interceptedWarhead");
        this.interceptLocation = interceptLocation != null ? interceptLocation.clone() : null;
        this.defenderUuid = defenderUuid;
        this.automaticAbm = automaticAbm;
    }

    public UUID getInterceptedFlightId() {
        return interceptedFlightId;
    }

    public WarheadClass getInterceptedWarhead() {
        return interceptedWarhead;
    }

    public Location getInterceptLocation() {
        return interceptLocation != null ? interceptLocation.clone() : null;
    }

    public UUID getDefenderUuid() {
        return defenderUuid;
    }

    public boolean isAutomaticAbm() {
        return automaticAbm;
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
