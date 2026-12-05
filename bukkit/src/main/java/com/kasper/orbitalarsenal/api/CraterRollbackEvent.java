package com.kasper.orbitalarsenal.api;

import com.kasper.orbitalarsenal.common.model.WarheadClass;
import java.util.Objects;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

/**
 * Fired when a crater rollback starts or completes. Cancelling {@link Phase#STARTED} aborts the rollback.
 */
public final class CraterRollbackEvent extends Event implements Cancellable {

    private static final HandlerList HANDLERS = new HandlerList();

    public enum Phase {
        STARTED,
        COMPLETED
    }

    private final String snapshotId;
    private final String worldName;
    private final int centerX;
    private final int centerY;
    private final int centerZ;
    private final WarheadClass warheadClass;
    private final int blockCount;
    private final Phase phase;
    private boolean cancelled;

    public CraterRollbackEvent(
            String snapshotId,
            String worldName,
            int centerX,
            int centerY,
            int centerZ,
            WarheadClass warheadClass,
            int blockCount,
            Phase phase
    ) {
        this.snapshotId = Objects.requireNonNull(snapshotId, "snapshotId");
        this.worldName = Objects.requireNonNull(worldName, "worldName");
        this.centerX = centerX;
        this.centerY = centerY;
        this.centerZ = centerZ;
        this.warheadClass = warheadClass != null ? warheadClass : WarheadClass.NUKE;
        this.blockCount = Math.max(0, blockCount);
        this.phase = Objects.requireNonNull(phase, "phase");
    }

    public String getSnapshotId() {
        return snapshotId;
    }

    public String getWorldName() {
        return worldName;
    }

    public int getCenterX() {
        return centerX;
    }

    public int getCenterY() {
        return centerY;
    }

    public int getCenterZ() {
        return centerZ;
    }

    public WarheadClass getWarheadClass() {
        return warheadClass;
    }

    public int getBlockCount() {
        return blockCount;
    }

    public Phase getPhase() {
        return phase;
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
