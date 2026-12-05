package com.kasper.orbitalarsenal.common;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kasper.orbitalarsenal.common.model.ImpactMode;
import com.kasper.orbitalarsenal.common.model.WarheadClass;
import com.kasper.orbitalarsenal.common.rollback.CraterSnapshot;
import com.kasper.orbitalarsenal.common.rollback.OverlappingRollbackOwnership;
import com.kasper.orbitalarsenal.common.rollback.SavedBlockState;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * Verifies Canonical True-Original Block Ownership ({@link OverlappingRollbackOwnership}):
 * overlapping crater adoption, release-on-restore ordering, cluster timer synchronization,
 * 32-snapshot eviction guard, negative coordinate bit-packing, and radial <= 3,000 blocks/tick batching.
 */
final class OverlappingRollbackTest {

    @Test
    void overlappingCratersPreserveTrueOriginalAndTransferOwnershipAndRestoreCleanly() {
        OverlappingRollbackOwnership ledger = new OverlappingRollbackOwnership();

        // Crater A covers x in [0..9], z in [0..9], y=64 (100 blocks) with pristine terrain
        List<SavedBlockState> blocksA = new ArrayList<>(100);
        for (int x = 0; x < 10; x++) {
            for (int z = 0; z < 10; z++) {
                blocksA.add(new SavedBlockState(x, 64, z, (x % 2 == 0) ? "minecraft:grass_block" : "minecraft:stone"));
            }
        }
        CraterSnapshot snapA = new CraterSnapshot(
                "crater-A", "world", 5, 64, 5,
                WarheadClass.NUKE, ImpactMode.ROLLBACK, "Alpha",
                100_000L, 280_000L, false, blocksA
        );

        OverlappingRollbackOwnership.AdoptResult resA = ledger.adoptSnapshot(snapA);
        assertEquals(100, ledger.getOwnedBlockCount("crater-A"));
        assertEquals(100, ledger.getActiveBlockOwnersCount());
        assertTrue(resA.displacedOwners().isEmpty());
        assertTrue(resA.supersededOwners().isEmpty());
        assertTrue(resA.evictedPendingRollbacks().isEmpty());

        // Crater B hits x in [5..14], z in [0..9], y=64:
        // On overlap [5..9] it captures crater A's scorched blackstone; on [10..14] it captures untouched oak_planks.
        List<SavedBlockState> blocksB = new ArrayList<>(100);
        for (int x = 5; x < 15; x++) {
            for (int z = 0; z < 10; z++) {
                String observed = (x < 10) ? "minecraft:blackstone" : "minecraft:oak_planks";
                blocksB.add(new SavedBlockState(x, 64, z, observed));
            }
        }
        CraterSnapshot snapB = new CraterSnapshot(
                "crater-B", "world", 10, 64, 5,
                WarheadClass.TSAR, ImpactMode.ROLLBACK, "Bravo",
                160_000L, 340_000L, false, blocksB
        );

        OverlappingRollbackOwnership.AdoptResult resB = ledger.adoptSnapshot(snapB);
        assertEquals(Set.of("crater-A"), resB.displacedOwners());
        assertTrue(resB.supersededOwners().isEmpty(), "Crater A still owns 50 non-overlapping blocks");
        assertEquals(50, ledger.getOwnedBlockCount("crater-A"));
        assertEquals(100, ledger.getOwnedBlockCount("crater-B"));
        assertEquals(150, ledger.getActiveBlockOwnersCount());

        // Canonical snapshot B must carry crater A's true original on overlap [5..9], not scorched blackstone
        for (SavedBlockState sb : resB.canonicalSnapshot().blocks()) {
            if (sb.x() < 10) {
                String expectedTrueOrig = (sb.x() % 2 == 0) ? "minecraft:grass_block" : "minecraft:stone";
                assertEquals(expectedTrueOrig, sb.blockData(), "Overlap must preserve crater A's canonical trueOriginal");
                assertTrue(ledger.isBlockOwnedBy("world", sb.x(), sb.y(), sb.z(), "crater-B"));
                assertFalse(ledger.isBlockOwnedBy("world", sb.x(), sb.y(), sb.z(), "crater-A"));
            } else {
                assertEquals("minecraft:oak_planks", sb.blockData());
                assertTrue(ledger.isBlockOwnedBy("world", sb.x(), sb.y(), sb.z(), "crater-B"));
            }
        }

        // Restoring A must skip the 50 overlap blocks now owned by B and restore only A's 50 remaining blocks
        int restoredByA = 0;
        int skippedByA = 0;
        for (SavedBlockState sb : resA.canonicalSnapshot().blocks()) {
            OverlappingRollbackOwnership.BlockOwnershipEntry released =
                    ledger.releaseBlockOnRestore("world", sb.x(), sb.y(), sb.z(), "crater-A");
            if (released != null) {
                restoredByA++;
                assertTrue(sb.x() < 5, "Only x < 5 should be released when restoring A");
                assertEquals(sb.blockData(), released.trueOriginal().blockData());
            } else {
                skippedByA++;
                assertTrue(sb.x() >= 5, "Overlap x >= 5 must be skipped while owned by B");
            }
        }
        assertEquals(50, restoredByA);
        assertEquals(50, skippedByA);
        assertEquals(0, ledger.getOwnedBlockCount("crater-A"));
        assertEquals(100, ledger.getOwnedBlockCount("crater-B"));

        // Restoring B restores A's canonical true original on [5..9] and oak_planks on [10..14]
        int restoredByB = 0;
        for (SavedBlockState sb : resB.canonicalSnapshot().blocks()) {
            OverlappingRollbackOwnership.BlockOwnershipEntry released =
                    ledger.releaseBlockOnRestore("world", sb.x(), sb.y(), sb.z(), "crater-B");
            assertNotNull(released);
            restoredByB++;
            if (sb.x() < 10) {
                String expectedTrueOrig = (sb.x() % 2 == 0) ? "minecraft:grass_block" : "minecraft:stone";
                assertEquals(expectedTrueOrig, released.trueOriginal().blockData());
            } else {
                assertEquals("minecraft:oak_planks", released.trueOriginal().blockData());
            }
        }
        assertEquals(100, restoredByB);
        assertEquals(0, ledger.getOwnedBlockCount("crater-B"));
        assertEquals(0, ledger.getActiveBlockOwnersCount());
    }

    @Test
    void completeSupersessionAndChronologicalRestartRebuild() {
        OverlappingRollbackOwnership ledger = new OverlappingRollbackOwnership();
        CraterSnapshot first = new CraterSnapshot(
                "old", "world", 0, 64, 0,
                WarheadClass.NUKE, ImpactMode.ROLLBACK, "P1",
                10_000L, 190_000L, false,
                List.of(
                        new SavedBlockState(0, 64, 0, "minecraft:emerald_ore"),
                        new SavedBlockState(1, 64, 0, "minecraft:stone")
                )
        );
        CraterSnapshot second = new CraterSnapshot(
                "new", "world", 0, 64, 0,
                WarheadClass.TSAR, ImpactMode.ROLLBACK, "P2",
                20_000L, 200_000L, false,
                List.of(
                        new SavedBlockState(0, 64, 0, "minecraft:blackstone"),
                        new SavedBlockState(1, 64, 0, "minecraft:blackstone"),
                        new SavedBlockState(2, 64, 0, "minecraft:dirt")
                )
        );

        OverlappingRollbackOwnership.AdoptResult adoptFirst = ledger.adoptSnapshot(first);
        OverlappingRollbackOwnership.AdoptResult adoptSecond = ledger.adoptSnapshot(second);
        assertEquals(Set.of("old"), adoptSecond.displacedOwners());
        assertEquals(Set.of("old"), adoptSecond.supersededOwners());
        assertEquals(0, ledger.getOwnedBlockCount("old"));
        assertEquals(3, ledger.getOwnedBlockCount("new"));
        assertTrue(adoptFirst.canonicalSnapshot().isRestored(), "Completely superseded snapshot must be marked restored");

        // Rebuild chronologically even if input list arrives newest-first
        CraterSnapshot diskOld = new CraterSnapshot(
                "disk-old", "world", 0, 64, 0,
                WarheadClass.NUKE, ImpactMode.ROLLBACK, "P1",
                10_000L, 190_000L, false,
                List.of(new SavedBlockState(0, 64, 0, "minecraft:grass_block"))
        );
        CraterSnapshot diskNew = new CraterSnapshot(
                "disk-new", "world", 0, 64, 0,
                WarheadClass.TSAR, ImpactMode.ROLLBACK, "P2",
                20_000L, 200_000L, false,
                List.of(
                        new SavedBlockState(0, 64, 0, "minecraft:magma_block"),
                        new SavedBlockState(1, 64, 0, "minecraft:sand")
                )
        );
        OverlappingRollbackOwnership rebuilt = new OverlappingRollbackOwnership();
        Set<String> superseded = rebuilt.rebuildFromSnapshotsOldestFirst(List.of(diskNew, diskOld));
        assertEquals(Set.of("disk-old"), superseded);
        assertTrue(diskOld.isRestored());
        assertEquals("minecraft:grass_block", rebuilt.getOwnership("world", 0, 64, 0).trueOriginal().blockData());
        assertEquals("disk-new", rebuilt.getOwnership("world", 0, 64, 0).ownerSnapshotId());
        assertEquals("minecraft:grass_block", diskNew.blocks().get(0).blockData());
    }

    @Test
    void syncClusterRollbackTimersAlignsTransitiveClusterAndRespectsMaxExtensionCap() {
        CraterSnapshot a = new CraterSnapshot(
                "A", "world", 0, 64, 0,
                WarheadClass.NUKE, ImpactMode.ROLLBACK, "P1",
                100_000L, 280_000L, false,
                List.of(new SavedBlockState(0, 64, 0, "minecraft:stone"), new SavedBlockState(10, 64, 10, "minecraft:stone"))
        );
        CraterSnapshot b = new CraterSnapshot(
                "B", "world", 10, 64, 10,
                WarheadClass.NUKE, ImpactMode.ROLLBACK, "P2",
                160_000L, 340_000L, false,
                List.of(new SavedBlockState(11, 64, 11, "minecraft:stone"), new SavedBlockState(20, 64, 20, "minecraft:stone"))
        );
        // C overlaps B (within ±2 margin) and is transitively connected to A
        CraterSnapshot c = new CraterSnapshot(
                "C", "world", 22, 64, 22,
                WarheadClass.NUKE, ImpactMode.ROLLBACK, "P3",
                220_000L, 400_000L, false,
                List.of(new SavedBlockState(21, 64, 21, "minecraft:stone"), new SavedBlockState(30, 64, 30, "minecraft:stone"))
        );
        // Disjoint crater far away in same world
        CraterSnapshot far = new CraterSnapshot(
                "FAR", "world", 5000, 64, 5000,
                WarheadClass.NUKE, ImpactMode.ROLLBACK, "P4",
                100_000L, 280_000L, false,
                List.of(new SavedBlockState(5000, 64, 5000, "minecraft:stone"))
        );
        // Same coordinates but different world
        CraterSnapshot otherWorld = new CraterSnapshot(
                "NETHER", "world_nether", 0, 64, 0,
                WarheadClass.NUKE, ImpactMode.ROLLBACK, "P5",
                100_000L, 280_000L, false,
                List.of(new SavedBlockState(0, 64, 0, "minecraft:netherrack"))
        );

        Map<String, Long> synced = OverlappingRollbackOwnership.syncClusterRollbackTimers(
                c, Set.of("B"), List.of(a, b, c, far, otherWorld), 180L
        );

        assertEquals(Map.of("A", 400_000L, "B", 400_000L), synced);
        assertEquals(400_000L, a.autoRollbackAtMillis());
        assertEquals(400_000L, b.autoRollbackAtMillis());
        assertEquals(280_000L, far.autoRollbackAtMillis(), "Unconnected distant crater must keep original timer");
        assertEquals(280_000L, otherWorld.autoRollbackAtMillis(), "Different-world crater must keep original timer");

        // Cap check: delay=180s -> maxExtension = max(360s, 300s) = 360_000ms from createdAt
        // For A (created 100_000L), capAt = 460_000L. A hit targeting 900_000L must clamp A to 460_000L!
        CraterSnapshot late = new CraterSnapshot(
                "LATE", "world", 22, 64, 22,
                WarheadClass.TSAR, ImpactMode.ROLLBACK, "P6",
                720_000L, 900_000L, false,
                List.of(new SavedBlockState(21, 64, 21, "minecraft:stone"))
        );
        Map<String, Long> capped = OverlappingRollbackOwnership.syncClusterRollbackTimers(
                late, Set.of("C"), List.of(a, b, c, late), 180L
        );
        assertEquals(460_000L, capped.get("A"));
        assertEquals(460_000L, a.autoRollbackAtMillis());
    }

    @Test
    void evictionGuardEnforcesMax32PendingRollbackSnapshots() {
        assertEquals(32, OverlappingRollbackOwnership.MAX_PENDING_ROLLBACK_SNAPSHOTS);
        OverlappingRollbackOwnership ledger = new OverlappingRollbackOwnership();
        List<CraterSnapshot> adopted = new ArrayList<>();

        for (int i = 1; i <= OverlappingRollbackOwnership.MAX_PENDING_ROLLBACK_SNAPSHOTS; i++) {
            CraterSnapshot snap = new CraterSnapshot(
                    "snap-" + i,
                    "world",
                    i * 100, 64, 0,
                    WarheadClass.NUKE,
                    ImpactMode.ROLLBACK,
                    "Tester",
                    1_000L * i,
                    200_000L + 1_000L * i,
                    false,
                    List.of(new SavedBlockState(i * 100, 64, 0, "minecraft:stone"))
            );
            OverlappingRollbackOwnership.AdoptResult res = ledger.adoptSnapshot(snap);
            assertTrue(res.evictedPendingRollbacks().isEmpty(), "No eviction expected up to cap 32 (i=" + i + ")");
            adopted.add(res.canonicalSnapshot());
        }
        assertEquals(32, ledger.getActiveBlockOwnersCount());

        // Adopting the 33rd pending ROLLBACK snapshot must evict strictly the oldest (snap-1)
        CraterSnapshot snap33 = new CraterSnapshot(
                "snap-33",
                "world",
                3300, 64, 0,
                WarheadClass.NUKE,
                ImpactMode.ROLLBACK,
                "Tester",
                33_000L,
                233_000L,
                false,
                List.of(new SavedBlockState(3300, 64, 0, "minecraft:stone"))
        );
        OverlappingRollbackOwnership.AdoptResult res33 = ledger.adoptSnapshot(snap33);
        assertEquals(1, res33.evictedPendingRollbacks().size());
        assertEquals("snap-1", res33.evictedPendingRollbacks().get(0).id());
        assertTrue(adopted.get(0).isRestored(), "Evicted oldest snapshot must be marked restored");
        assertEquals(0, ledger.getOwnedBlockCount("snap-1"));
        assertNull(ledger.getOwnership("world", 100, 64, 0), "Evicted snapshot ownership must be cleared");
        assertEquals(1, ledger.getOwnedBlockCount("snap-33"));
        assertEquals(32, ledger.getActiveBlockOwnersCount());

        // Adopting a DESTROY snapshot (autoRollbackAtMillis == 0) must NOT evict pending rollbacks
        CraterSnapshot destroySnap = new CraterSnapshot(
                "destroy-1",
                "world",
                9000, 64, 0,
                WarheadClass.KINETIC,
                ImpactMode.DESTROY,
                "Tester",
                34_000L,
                0L,
                false,
                List.of(new SavedBlockState(9000, 64, 0, "minecraft:stone"))
        );
        OverlappingRollbackOwnership.AdoptResult resDestroy = ledger.adoptSnapshot(destroySnap);
        assertTrue(resDestroy.evictedPendingRollbacks().isEmpty());
        assertEquals(1, ledger.getOwnedBlockCount("snap-2"), "snap-2 must not be evicted by DESTROY snapshot");
    }

    @Test
    void computeRadialBatchesEnforces3000CapPreservesUnionAndOrdersBottomUpRadially() {
        assertEquals(3_000, OverlappingRollbackOwnership.MAX_BLOCKS_PER_TICK);
        int cx = 100;
        int cy = 64;
        int cz = -200;

        List<SavedBlockState> input = new ArrayList<>(10_000);
        // Deliberately insert in reverse Y and reverse radius order
        for (int y = 69; y >= 50; y--) {
            for (int dx = 11; dx >= -13; dx--) {
                for (int dz = 9; dz >= -10; dz--) {
                    input.add(new SavedBlockState(cx + dx, y, cz + dz, "minecraft:stone"));
                }
            }
        }
        assertEquals(10_000, input.size());

        // Even when caller asks for 9999/tick, batches must strictly respect MAX_BLOCKS_PER_TICK (3000)
        List<List<SavedBlockState>> batches = OverlappingRollbackOwnership.computeRadialBatches(input, cx, cy, cz, 9999);
        assertEquals(4, batches.size());
        assertEquals(3_000, batches.get(0).size());
        assertEquals(3_000, batches.get(1).size());
        assertEquals(3_000, batches.get(2).size());
        assertEquals(1_000, batches.get(3).size());

        Set<SavedBlockState> seen = new HashSet<>(10_000);
        SavedBlockState prev = null;
        for (List<SavedBlockState> batch : batches) {
            assertTrue(batch.size() <= 3_000, "Every batch must be <= 3,000 blocks");
            for (SavedBlockState cur : batch) {
                assertTrue(seen.add(cur), "Duplicate block found in radial batches: " + cur);
                if (prev != null) {
                    assertTrue(cur.y() >= prev.y(), "Batches must be ordered bottom-up by Y");
                    if (cur.y() == prev.y()) {
                        double prevDistSq = Math.pow(prev.x() - cx, 2) + Math.pow(prev.z() - cz, 2);
                        double curDistSq = Math.pow(cur.x() - cx, 2) + Math.pow(cur.z() - cz, 2);
                        assertTrue(curDistSq >= prevDistSq - 1e-9,
                                "Blocks at same Y must be ordered radially outward");
                    }
                }
                prev = cur;
            }
        }
        assertEquals(new HashSet<>(input), seen, "Union of batches must equal exact input set");
        assertTrue(OverlappingRollbackOwnership.computeRadialBatches(List.of(), 0, 0, 0, 3000).isEmpty());
    }

    @Test
    void packAndUnpackBlockKeyHandlesNegativeAndBoundaryCoordinates() {
        int[][] coords = {
                {0, 0, 0},
                {-1, -64, -1},
                {-30_000_000, -64, -30_000_000},
                {29_999_999, 319, 29_999_999},
                {-12345, 255, 67890},
                {33_554_431, 2047, -33_554_432},
                {-33_554_432, -2048, 33_554_431}
        };
        for (int[] c : coords) {
            long key = OverlappingRollbackOwnership.packBlockKey(c[0], c[1], c[2]);
            OverlappingRollbackOwnership.BlockPos unpacked = OverlappingRollbackOwnership.unpackBlockKey(key);
            assertEquals(c[0], unpacked.x(), "X round-trip mismatch");
            assertEquals(c[1], unpacked.y(), "Y round-trip mismatch");
            assertEquals(c[2], unpacked.z(), "Z round-trip mismatch");
        }
    }
}
