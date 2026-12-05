package com.kasper.orbitalarsenal.common.rollback;

import com.kasper.orbitalarsenal.common.model.ImpactMode;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Canonical True-Original Block Ownership ledger for overlapping missile salvos:
 * preserves the very first true-original block state before any crater hit, transfers ownership
 * atomically to newer snapshots, enforces {@link #MAX_PENDING_ROLLBACK_SNAPSHOTS} eviction,
 * synchronizes rollback timers across connected overlapping clusters, and partitions radial batches
 * strictly within {@link #MAX_BLOCKS_PER_TICK} ({@code <= 3,000} blocks/tick).
 */
public final class OverlappingRollbackOwnership {

    public static final int MAX_PENDING_ROLLBACK_SNAPSHOTS = 32;
    public static final int MAX_BLOCKS_PER_TICK = 3_000;

    private final Map<String, Map<Long, BlockOwnershipEntry>> activeBlockOwners = new ConcurrentHashMap<>();
    private final Map<String, Integer> ownedBlockCounts = new ConcurrentHashMap<>();
    private final Map<String, CraterSnapshot> trackedSnapshots = new LinkedHashMap<>();

    public record BlockPos(int x, int y, int z) {
        public long packKey() {
            return packBlockKey(x, y, z);
        }
    }

    public record BlockOwnershipEntry(String ownerSnapshotId, SavedBlockState trueOriginal) {
    }

    public record AdoptResult(
            CraterSnapshot canonicalSnapshot,
            Set<String> displacedOwners,
            Set<String> supersededOwners,
            List<CraterSnapshot> evictedPendingRollbacks
    ) {
    }

    public static long packBlockKey(int x, int y, int z) {
        return (((long) x & 0x3FFFFFFL) << 38) | (((long) z & 0x3FFFFFFL) << 12) | ((long) y & 0xFFFL);
    }

    public static BlockPos unpackBlockKey(long key) {
        int x = (int) (key >> 38);
        int z = (int) ((key << 26) >> 38);
        int y = (int) ((key << 52) >> 52);
        return new BlockPos(x, y, z);
    }

    /**
     * Adopts a newly captured crater snapshot:
     * <ol>
     *   <li>Enforces {@link #MAX_PENDING_ROLLBACK_SNAPSHOTS} eviction guard for ROLLBACK snapshots.</li>
     *   <li>Substitutes each overlapping block with its canonical true-original from the first strike.</li>
     *   <li>Transfers ownership to {@code incoming.id()} and detects completely superseded old snapshots.</li>
     * </ol>
     */
    public synchronized AdoptResult adoptSnapshot(CraterSnapshot incoming) {
        if (incoming == null) {
            throw new IllegalArgumentException("incoming snapshot must not be null");
        }
        List<CraterSnapshot> evicted = new ArrayList<>();
        if (incoming.impactMode() == ImpactMode.ROLLBACK && incoming.autoRollbackAtMillis() > 0L) {
            evictOverCapPendingLocked(evicted);
        }

        Map<Long, BlockOwnershipEntry> ledger = activeBlockOwners.computeIfAbsent(
                incoming.worldName(), k -> new ConcurrentHashMap<>());
        List<SavedBlockState> canonicalBlocks = new ArrayList<>(incoming.blocks().size());
        Set<String> displacedOwners = new HashSet<>();

        for (SavedBlockState captured : incoming.blocks()) {
            long key = packBlockKey(captured.x(), captured.y(), captured.z());
            BlockOwnershipEntry existing = ledger.get(key);
            SavedBlockState trueOriginal = (existing != null) ? existing.trueOriginal() : captured;
            assignOwnershipLocked(ledger, key, incoming.id(), trueOriginal, displacedOwners);
            canonicalBlocks.add(trueOriginal);
        }

        CraterSnapshot canonical = incoming.withBlocks(canonicalBlocks);
        trackedSnapshots.put(canonical.id(), canonical);

        Set<String> supersededOwners = new HashSet<>();
        for (String oldId : displacedOwners) {
            if (getOwnedBlockCount(oldId) <= 0) {
                supersededOwners.add(oldId);
                ownedBlockCounts.remove(oldId);
                CraterSnapshot oldRec = trackedSnapshots.get(oldId);
                if (oldRec != null) {
                    oldRec.setRestored(true);
                }
            }
        }

        return new AdoptResult(
                canonical,
                Set.copyOf(displacedOwners),
                Set.copyOf(supersededOwners),
                List.copyOf(evicted)
        );
    }

    /**
     * Rebuilds ownership strictly chronologically (oldest first) after server restart.
     */
    public synchronized Set<String> rebuildFromSnapshotsOldestFirst(List<CraterSnapshot> activeOldestFirst) {
        clear();
        Set<String> seenIds = new HashSet<>();
        if (activeOldestFirst != null) {
            List<CraterSnapshot> sorted = new ArrayList<>(activeOldestFirst);
            sorted.sort(Comparator.comparingLong(CraterSnapshot::createdAtMillis));
            for (CraterSnapshot rec : sorted) {
                if (rec == null || rec.isRestored()) {
                    continue;
                }
                Map<Long, BlockOwnershipEntry> ledger = activeBlockOwners.computeIfAbsent(
                        rec.worldName(), k -> new ConcurrentHashMap<>());
                List<SavedBlockState> canonical = new ArrayList<>(rec.blocks().size());
                boolean changed = false;
                for (SavedBlockState sb : rec.blocks()) {
                    long key = packBlockKey(sb.x(), sb.y(), sb.z());
                    BlockOwnershipEntry prev = ledger.get(key);
                    SavedBlockState trueOrig = (prev != null) ? prev.trueOriginal() : sb;
                    if (prev != null && !trueOrig.equals(sb)) {
                        changed = true;
                    }
                    assignOwnershipLocked(ledger, key, rec.id(), trueOrig, seenIds);
                    canonical.add(trueOrig);
                }
                if (changed) {
                    rec.setBlocks(canonical);
                }
                trackedSnapshots.put(rec.id(), rec);
                seenIds.add(rec.id());
            }
        }
        Set<String> superseded = new HashSet<>();
        for (String id : seenIds) {
            if (getOwnedBlockCount(id) <= 0) {
                ownedBlockCounts.remove(id);
                superseded.add(id);
                CraterSnapshot rec = trackedSnapshots.get(id);
                if (rec != null) {
                    rec.setRestored(true);
                }
            }
        }
        return Set.copyOf(superseded);
    }

    /**
     * Atomically claims and releases ownership of a single block during restore if still owned by {@code snapshotId}.
     * Returns {@code null} if a newer snapshot took ownership (preventing stale craters from overwriting fresh ones).
     */
    public synchronized BlockOwnershipEntry releaseBlockOnRestore(
            String worldName,
            int x,
            int y,
            int z,
            String snapshotId
    ) {
        if (worldName == null || snapshotId == null) {
            return null;
        }
        Map<Long, BlockOwnershipEntry> ledger = activeBlockOwners.get(worldName);
        if (ledger == null) {
            return null;
        }
        long key = packBlockKey(x, y, z);
        BlockOwnershipEntry current = ledger.get(key);
        if (current == null || !snapshotId.equals(current.ownerSnapshotId())) {
            return null;
        }
        ledger.remove(key);
        decrementCountLocked(snapshotId);
        return current;
    }

    /**
     * Removes a snapshot and releases any block positions still owned by it.
     */
    public synchronized void removeSnapshot(String snapshotId) {
        if (snapshotId == null) {
            return;
        }
        CraterSnapshot tracked = trackedSnapshots.remove(snapshotId);
        if (tracked != null) {
            Map<Long, BlockOwnershipEntry> ledger = activeBlockOwners.get(tracked.worldName());
            if (ledger != null) {
                for (SavedBlockState sb : tracked.blocks()) {
                    long key = packBlockKey(sb.x(), sb.y(), sb.z());
                    BlockOwnershipEntry cur = ledger.get(key);
                    if (cur != null && snapshotId.equals(cur.ownerSnapshotId())) {
                        ledger.remove(key);
                    }
                }
            }
        } else {
            for (Map<Long, BlockOwnershipEntry> ledger : activeBlockOwners.values()) {
                ledger.values().removeIf(entry -> snapshotId.equals(entry.ownerSnapshotId()));
            }
        }
        ownedBlockCounts.remove(snapshotId);
    }

    public boolean isBlockOwnedBy(String worldName, int x, int y, int z, String snapshotId) {
        return isBlockOwnedBy(worldName, packBlockKey(x, y, z), snapshotId);
    }

    public boolean isBlockOwnedBy(String worldName, long packedKey, String snapshotId) {
        if (snapshotId == null) {
            return true;
        }
        if (worldName == null) {
            return false;
        }
        Map<Long, BlockOwnershipEntry> ledger = activeBlockOwners.get(worldName);
        if (ledger == null) {
            return false;
        }
        BlockOwnershipEntry own = ledger.get(packedKey);
        return own != null && snapshotId.equals(own.ownerSnapshotId());
    }

    public BlockOwnershipEntry getOwnership(String worldName, int x, int y, int z) {
        if (worldName == null) {
            return null;
        }
        Map<Long, BlockOwnershipEntry> ledger = activeBlockOwners.get(worldName);
        return ledger != null ? ledger.get(packBlockKey(x, y, z)) : null;
    }

    public int getOwnedBlockCount(String snapshotId) {
        if (snapshotId == null) {
            return 0;
        }
        Integer count = ownedBlockCounts.get(snapshotId);
        return count != null ? count : 0;
    }

    public synchronized int getActiveBlockOwnersCount() {
        int total = 0;
        for (Map<Long, BlockOwnershipEntry> ledger : activeBlockOwners.values()) {
            total += ledger.size();
        }
        return total;
    }

    public synchronized void clear() {
        activeBlockOwners.clear();
        ownedBlockCounts.clear();
        trackedSnapshots.clear();
    }

    /**
     * Synchronizes rollback timers across the entire connected cluster of overlapping pending ROLLBACK snapshots
     * (connected via displaced block ownership or 3D AABB overlap within ±2 blocks).
     *
     * @return map of {@code snapshotId -> updatedAutoRollbackAtMillis} for snapshots whose timer was extended.
     */
    public static Map<String, Long> syncClusterRollbackTimers(
            CraterSnapshot newest,
            Set<String> displacedOwners,
            Collection<CraterSnapshot> pendingRollbacks,
            long rollbackDelaySeconds
    ) {
        if (newest == null || newest.autoRollbackAtMillis() <= 0L || pendingRollbacks == null || pendingRollbacks.size() <= 1) {
            return Map.of();
        }

        Map<String, CraterSnapshot> pendingById = new HashMap<>();
        for (CraterSnapshot rec : pendingRollbacks) {
            if (rec != null && !rec.isRestored() && newest.worldName().equals(rec.worldName())) {
                pendingById.put(rec.id(), rec);
            }
        }

        Set<String> clusterIds = new HashSet<>();
        Queue<CraterSnapshot> queue = new ArrayDeque<>();
        clusterIds.add(newest.id());
        queue.add(newest);
        if (displacedOwners != null) {
            for (String oldId : displacedOwners) {
                CraterSnapshot oldRec = pendingById.get(oldId);
                if (oldRec != null && clusterIds.add(oldRec.id())) {
                    queue.add(oldRec);
                }
            }
        }
        while (!queue.isEmpty()) {
            CraterSnapshot cur = queue.poll();
            for (CraterSnapshot cand : pendingById.values()) {
                if (clusterIds.contains(cand.id())) {
                    continue;
                }
                if (cur.boundsOverlapWithMargin(cand, 2)) {
                    clusterIds.add(cand.id());
                    queue.add(cand);
                }
            }
        }

        long targetAt = newest.autoRollbackAtMillis();
        long autoSec = Math.max(1L, rollbackDelaySeconds);
        long maxExtensionMs = Math.max(autoSec * 2L, autoSec + 120L) * 1000L;

        Map<String, Long> updated = new LinkedHashMap<>();
        for (String memberId : clusterIds) {
            if (memberId.equals(newest.id())) {
                continue;
            }
            CraterSnapshot oldRec = pendingById.get(memberId);
            if (oldRec == null || oldRec.isRestored()) {
                continue;
            }
            long capAt = oldRec.createdAtMillis() + maxExtensionMs;
            long syncedAt = Math.min(targetAt, capAt);
            if (syncedAt > oldRec.autoRollbackAtMillis()) {
                oldRec.setAutoRollbackAtMillis(syncedAt);
                updated.put(oldRec.id(), syncedAt);
            }
        }
        return updated;
    }

    /**
     * Sorts blocks bottom-up then radially from crater center and partitions them into tick batches
     * strictly bounded by {@code min(3000, max(1, maxPerTick))}.
     */
    public static List<List<SavedBlockState>> computeRadialBatches(
            List<SavedBlockState> blocks,
            int centerX,
            int centerY,
            int centerZ,
            int maxPerTick
    ) {
        if (blocks == null || blocks.isEmpty()) {
            return List.of();
        }
        int batchLimit = Math.max(1, Math.min(MAX_BLOCKS_PER_TICK, maxPerTick));
        List<SavedBlockState> sorted = new ArrayList<>(blocks);
        sorted.sort(Comparator
                .comparingInt(SavedBlockState::y)
                .thenComparingDouble(b -> {
                    double dx = b.x() - centerX;
                    double dz = b.z() - centerZ;
                    return dx * dx + dz * dz;
                }));

        int batchCount = (sorted.size() + batchLimit - 1) / batchLimit;
        List<List<SavedBlockState>> batches = new ArrayList<>(batchCount);
        for (int i = 0; i < sorted.size(); i += batchLimit) {
            int end = Math.min(sorted.size(), i + batchLimit);
            batches.add(List.copyOf(sorted.subList(i, end)));
        }
        return batches;
    }

    private void evictOverCapPendingLocked(List<CraterSnapshot> evictedOut) {
        while (countPendingRollbacksLocked() >= MAX_PENDING_ROLLBACK_SNAPSHOTS) {
            CraterSnapshot oldest = findOldestPendingRollbackLocked();
            if (oldest == null) {
                break;
            }
            removeSnapshot(oldest.id());
            oldest.setRestored(true);
            evictedOut.add(oldest);
        }
    }

    private int countPendingRollbacksLocked() {
        int count = 0;
        for (CraterSnapshot rec : trackedSnapshots.values()) {
            if (rec.isPendingAutoRollback()) {
                count++;
            }
        }
        return count;
    }

    private CraterSnapshot findOldestPendingRollbackLocked() {
        CraterSnapshot oldest = null;
        for (CraterSnapshot rec : trackedSnapshots.values()) {
            if (!rec.isPendingAutoRollback()) {
                continue;
            }
            if (oldest == null || rec.createdAtMillis() < oldest.createdAtMillis()) {
                oldest = rec;
            }
        }
        return oldest;
    }

    private void assignOwnershipLocked(
            Map<Long, BlockOwnershipEntry> ledger,
            long blockKey,
            String newOwnerId,
            SavedBlockState trueOriginal,
            Set<String> displacedOwners
    ) {
        BlockOwnershipEntry prev = ledger.put(blockKey, new BlockOwnershipEntry(newOwnerId, trueOriginal));
        if (prev != null) {
            if (!prev.ownerSnapshotId().equals(newOwnerId)) {
                decrementCountLocked(prev.ownerSnapshotId());
                incrementCountLocked(newOwnerId);
                if (displacedOwners != null) {
                    displacedOwners.add(prev.ownerSnapshotId());
                }
            }
        } else {
            incrementCountLocked(newOwnerId);
        }
    }

    private void incrementCountLocked(String snapshotId) {
        ownedBlockCounts.merge(snapshotId, 1, Integer::sum);
    }

    private void decrementCountLocked(String snapshotId) {
        ownedBlockCounts.compute(snapshotId, (k, v) -> (v == null || v <= 1) ? null : v - 1);
    }
}
