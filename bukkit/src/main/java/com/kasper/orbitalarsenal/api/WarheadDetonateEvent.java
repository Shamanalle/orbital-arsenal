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
 * Fired right before a warhead detonates at its epicenter.
 */
public final class WarheadDetonateEvent extends Event implements Cancellable {

    private static final HandlerList HANDLERS = new HandlerList();

    private final WarheadClass warheadClass;
    private final Location epicenter;
    private final Player initiator;
    private ImpactMode impactMode;
    private int blastRadius;
    private double power;
    private boolean cancelled;

    public WarheadDetonateEvent(
            WarheadClass warheadClass,
            ImpactMode impactMode,
            Location epicenter,
            int blastRadius,
            double power,
            Player initiator
    ) {
        this.warheadClass = Objects.requireNonNull(warheadClass, "warheadClass");
        this.impactMode = warheadClass.effectiveMode(impactMode);
        this.epicenter = epicenter != null ? epicenter.clone() : null;
        this.blastRadius = Math.max(0, blastRadius);
        this.power = Math.max(0.0, power);
        this.initiator = initiator;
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

    public Location getEpicenter() {
        return epicenter != null ? epicenter.clone() : null;
    }

    public int getBlastRadius() {
        return blastRadius;
    }

    public void setBlastRadius(int blastRadius) {
        this.blastRadius = Math.max(0, blastRadius);
    }

    public double getPower() {
        return power;
    }

    public void setPower(double power) {
        this.power = Double.isFinite(power) ? Math.max(0.0, power) : this.power;
    }

    public Player getInitiator() {
        return initiator;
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
