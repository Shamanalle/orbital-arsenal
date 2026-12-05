package com.kasper.orbitalarsenal.common.rollback;

import com.kasper.orbitalarsenal.common.model.ImpactMode;
import com.kasper.orbitalarsenal.common.model.WarheadClass;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Crash-safe crater snapshot containing canonical true-original blocks and precomputed 3D AABB bounds.
 */
public final class CraterSnapshot {

    private final String id;
    private final String worldName;
    private final int centerX;
    private final int centerY;
    private final int centerZ;
    private final WarheadClass warheadClass;
    private final ImpactMode impactMode;
    private final String initiatorName;
    private final long createdAtMillis;
    private volatile long autoRollbackAtMillis;
    private volatile boolean restored;
    private volatile List<SavedBlockState> blocks;
    private volatile boolean hasBounds;
    private volatile int minX;
    private volatile int minY;
    private volatile int minZ;
    private volatile int maxX;
    private volatile int maxY;
    private volatile int maxZ;

    public CraterSnapshot(
            String id,
            String worldName,
            int centerX,
            int centerY,
            int centerZ,
            WarheadClass warheadClass,
            ImpactMode impactMode,
            String initiatorName,
            long createdAtMillis,
            long autoRollbackAtMillis,
            boolean restored,
            List<SavedBlockState> blocks
    ) {
        this.id = Objects.requireNonNull(id, "id");
        this.worldName = Objects.requireNonNull(worldName, "worldName");
        this.centerX = centerX;
        this.centerY = centerY;
        this.centerZ = centerZ;
        this.warheadClass = warheadClass != null ? warheadClass : WarheadClass.NUKE;
        this.impactMode = impactMode != null ? impactMode : ImpactMode.ROLLBACK;
        this.initiatorName = (initiatorName != null && !initiatorName.isBlank()) ? initiatorName : "Server";
        this.createdAtMillis = createdAtMillis;
        this.autoRollbackAtMillis = Math.max(0L, autoRollbackAtMillis);
        this.restored = restored;
        setBlocks(blocks);
    }

    public String id() {
        return id;
    }

    public String worldName() {
        return worldName;
    }

    public int centerX() {
        return centerX;
    }

    public int centerY() {
        return centerY;
    }

    public int centerZ() {
        return centerZ;
    }

    public WarheadClass warheadClass() {
        return warheadClass;
    }

    public ImpactMode impactMode() {
        return impactMode;
    }

    public String initiatorName() {
        return initiatorName;
    }

    public long createdAtMillis() {
        return createdAtMillis;
    }

    public long autoRollbackAtMillis() {
        return autoRollbackAtMillis;
    }

    public void setAutoRollbackAtMillis(long autoRollbackAtMillis) {
        this.autoRollbackAtMillis = Math.max(0L, autoRollbackAtMillis);
    }

    public boolean isRestored() {
        return restored;
    }

    public void setRestored(boolean restored) {
        this.restored = restored;
    }

    public boolean isPendingAutoRollback() {
        return !restored && autoRollbackAtMillis > 0L;
    }

    public List<SavedBlockState> blocks() {
        return blocks;
    }

    public void setBlocks(List<SavedBlockState> nextBlocks) {
        List<SavedBlockState> safe = nextBlocks != null
                ? Collections.unmodifiableList(new ArrayList<>(nextBlocks))
                : List.of();
        this.blocks = safe;
        if (safe.isEmpty()) {
            this.hasBounds = false;
            this.minX = this.maxX = centerX;
            this.minY = this.maxY = centerY;
            this.minZ = this.maxZ = centerZ;
            return;
        }
        int x0 = Integer.MAX_VALUE;
        int y0 = Integer.MAX_VALUE;
        int z0 = Integer.MAX_VALUE;
        int x1 = Integer.MIN_VALUE;
        int y1 = Integer.MIN_VALUE;
        int z1 = Integer.MIN_VALUE;
        for (SavedBlockState b : safe) {
            if (b.x() < x0) x0 = b.x();
            if (b.y() < y0) y0 = b.y();
            if (b.z() < z0) z0 = b.z();
            if (b.x() > x1) x1 = b.x();
            if (b.y() > y1) y1 = b.y();
            if (b.z() > z1) z1 = b.z();
        }
        this.minX = x0;
        this.minY = y0;
        this.minZ = z0;
        this.maxX = x1;
        this.maxY = y1;
        this.maxZ = z1;
        this.hasBounds = true;
    }

    public boolean hasBounds() {
        return hasBounds;
    }

    public int minX() {
        return minX;
    }

    public int minY() {
        return minY;
    }

    public int minZ() {
        return minZ;
    }

    public int maxX() {
        return maxX;
    }

    public int maxY() {
        return maxY;
    }

    public int maxZ() {
        return maxZ;
    }

    public boolean boundsOverlapWithMargin(CraterSnapshot other, int margin) {
        if (other == null || !this.hasBounds || !other.hasBounds) {
            return false;
        }
        if (!this.worldName.equals(other.worldName)) {
            return false;
        }
        int m = Math.max(0, margin);
        return this.minX <= other.maxX + m && this.maxX + m >= other.minX
                && this.minY <= other.maxY + m && this.maxY + m >= other.minY
                && this.minZ <= other.maxZ + m && this.maxZ + m >= other.minZ;
    }

    public CraterSnapshot withBlocks(List<SavedBlockState> replacementBlocks) {
        return new CraterSnapshot(
                id,
                worldName,
                centerX,
                centerY,
                centerZ,
                warheadClass,
                impactMode,
                initiatorName,
                createdAtMillis,
                autoRollbackAtMillis,
                restored,
                replacementBlocks
        );
    }
}
