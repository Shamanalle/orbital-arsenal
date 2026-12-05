package com.kasper.orbitalarsenal.api;

import java.util.Objects;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

/**
 * Fired when a player transfers between a planetary surface world and the Orbital Frontier.
 */
public final class OrbitTransferEvent extends Event implements Cancellable {

    private static final HandlerList HANDLERS = new HandlerList();

    public enum Direction {
        TO_ORBIT,
        TO_SURFACE
    }

    public enum TransferMethod {
        SPACECRAFT,
        EXPRESS,
        DROP_POD,
        EVAC_BEACON
    }

    private final Player player;
    private final Direction direction;
    private final TransferMethod method;
    private Location destination;
    private double cost;
    private boolean cancelled;

    public OrbitTransferEvent(
            Player player,
            Direction direction,
            TransferMethod method,
            Location destination,
            double cost
    ) {
        this.player = Objects.requireNonNull(player, "player");
        this.direction = Objects.requireNonNull(direction, "direction");
        this.method = Objects.requireNonNull(method, "method");
        this.destination = destination != null ? destination.clone() : null;
        this.cost = Double.isFinite(cost) ? Math.max(0.0, cost) : 0.0;
    }

    public Player getPlayer() {
        return player;
    }

    public Direction getDirection() {
        return direction;
    }

    public TransferMethod getMethod() {
        return method;
    }

    public Location getDestination() {
        return destination != null ? destination.clone() : null;
    }

    public void setDestination(Location destination) {
        this.destination = destination != null ? destination.clone() : null;
    }

    public double getCost() {
        return cost;
    }

    public void setCost(double cost) {
        this.cost = Double.isFinite(cost) ? Math.max(0.0, cost) : this.cost;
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
