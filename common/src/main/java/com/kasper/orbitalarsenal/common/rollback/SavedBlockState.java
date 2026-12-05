package com.kasper.orbitalarsenal.common.rollback;

import java.util.Objects;

/**
 * Immutable saved original block coordinate and serialized block-data string.
 */
public record SavedBlockState(int x, int y, int z, String blockData) {

    public SavedBlockState {
        blockData = (blockData != null && !blockData.isBlank()) ? blockData : "minecraft:air";
    }

    public OverlappingRollbackOwnership.BlockPos pos() {
        return new OverlappingRollbackOwnership.BlockPos(x, y, z);
    }

    public long packedKey() {
        return OverlappingRollbackOwnership.packBlockKey(x, y, z);
    }

    public boolean samePosition(SavedBlockState other) {
        return other != null && this.x == other.x && this.y == other.y && this.z == other.z;
    }

    public SavedBlockState withBlockData(String nextBlockData) {
        return new SavedBlockState(x, y, z, Objects.requireNonNullElse(nextBlockData, "minecraft:air"));
    }
}
