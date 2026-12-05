package com.kasper.orbitalarsenal.common;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kasper.orbitalarsenal.common.model.ImpactMode;
import com.kasper.orbitalarsenal.common.model.WarheadClass;
import com.kasper.orbitalarsenal.common.rollback.CraterSnapshot;
import com.kasper.orbitalarsenal.common.rollback.CraterSnapshotCodec;
import com.kasper.orbitalarsenal.common.rollback.SavedBlockState;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Verifies {@link CraterSnapshotCodec} binary GZIP palette encoding at Tsar Bomba scale (250,000+ blocks),
 * magic header integrity, atomic persistence, empty-list handling, and corrupt/truncated stream rejection.
 */
final class CraterSnapshotCodecTest {

    private static final String[] SAMPLE_PALETTE = {
            "minecraft:stone",
            "minecraft:grass_block[snowy=false]",
            "minecraft:dirt",
            "minecraft:deepslate[axis=y]",
            "minecraft:oak_log[axis=y]",
            "minecraft:oak_leaves[distance=1,persistent=false,waterlogged=false]",
            "minecraft:oak_stairs[facing=north,half=bottom,shape=straight,waterlogged=false]",
            "minecraft:water[level=0]",
            "minecraft:sand",
            "minecraft:gravel",
            "minecraft:tuff",
            "minecraft:andesite"
    };

    @Test
    void roundTripTsarScale250kPlusBlocksAtomicSaveAndLoad(@TempDir Path tempDir) throws IOException {
        int blockCount = 260_000;
        List<SavedBlockState> blocks = new ArrayList<>(blockCount);
        int baseX = -4096;
        int baseY = -64;
        int baseZ = 8192;

        for (int i = 0; i < blockCount; i++) {
            int dx = i % 100;
            int dz = (i / 100) % 100;
            int dy = i / 10_000;
            String blockData = SAMPLE_PALETTE[i % SAMPLE_PALETTE.length];
            blocks.add(new SavedBlockState(baseX + dx, baseY + dy, baseZ + dz, blockData));
        }

        long createdAt = 1_765_000_000_123L;
        long autoRollbackAt = createdAt + 180_000L;
        CraterSnapshot tsarSnapshot = new CraterSnapshot(
                "tsar-megacrater-01",
                "world",
                baseX + 50,
                baseY + 13,
                baseZ + 50,
                WarheadClass.TSAR,
                ImpactMode.ROLLBACK,
                "Commander",
                createdAt,
                autoRollbackAt,
                false,
                blocks
        );

        Path binFile = tempDir.resolve("nested/crater-snapshots.bin.gz");
        CraterSnapshotCodec.saveAtomic(binFile, List.of(tsarSnapshot));

        assertTrue(Files.isRegularFile(binFile), "Snapshot archive must be written");
        assertFalse(Files.exists(binFile.resolveSibling(binFile.getFileName() + ".tmp")),
                "Atomic save must not leave behind a temporary sibling file");

        List<CraterSnapshot> loaded = CraterSnapshotCodec.load(binFile);
        assertEquals(1, loaded.size());

        CraterSnapshot out = loaded.get(0);
        assertEquals(tsarSnapshot.id(), out.id());
        assertEquals(tsarSnapshot.worldName(), out.worldName());
        assertEquals(tsarSnapshot.centerX(), out.centerX());
        assertEquals(tsarSnapshot.centerY(), out.centerY());
        assertEquals(tsarSnapshot.centerZ(), out.centerZ());
        assertEquals(WarheadClass.TSAR, out.warheadClass());
        assertEquals(ImpactMode.ROLLBACK, out.impactMode());
        assertEquals("Commander", out.initiatorName());
        assertEquals(createdAt, out.createdAtMillis());
        assertEquals(autoRollbackAt, out.autoRollbackAtMillis());
        assertFalse(out.isRestored());

        // Verify AABB bounds recomputed accurately
        assertTrue(out.hasBounds());
        assertEquals(baseX, out.minX());
        assertEquals(baseX + 99, out.maxX());
        assertEquals(baseY, out.minY());
        assertEquals(baseY + 25, out.maxY());
        assertEquals(baseZ, out.minZ());
        assertEquals(baseZ + 99, out.maxZ());

        // Verify every single block coordinate and blockData string bit-for-bit
        assertEquals(blockCount, out.blocks().size());
        for (int i = 0; i < blockCount; i++) {
            assertEquals(blocks.get(i), out.blocks().get(i), "Mismatch at block index " + i);
        }
    }

    @Test
    void writesCanonicalOarsMagicHeaderAndVersion2() throws IOException {
        assertEquals(0x4F415253, CraterSnapshotCodec.MAGIC);
        assertEquals("OARS", new String(new byte[]{
                (byte) (CraterSnapshotCodec.MAGIC >>> 24),
                (byte) (CraterSnapshotCodec.MAGIC >>> 16),
                (byte) (CraterSnapshotCodec.MAGIC >>> 8),
                (byte) CraterSnapshotCodec.MAGIC
        }, StandardCharsets.US_ASCII));

        CraterSnapshot snap = new CraterSnapshot(
                "nuke-header-check",
                "world",
                10, 64, -20,
                WarheadClass.NUKE,
                ImpactMode.DESTROY,
                "Server",
                1000L,
                0L,
                true,
                List.of(new SavedBlockState(10, 64, -20, "minecraft:stone"))
        );

        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        CraterSnapshotCodec.write(baos, List.of(snap));

        try (DataInputStream dis = new DataInputStream(
                new GZIPInputStream(new ByteArrayInputStream(baos.toByteArray())))) {
            assertEquals(0x4F415253, dis.readInt(), "Magic header must be 0x4F415253 (OARS)");
            assertEquals(CraterSnapshotCodec.FORMAT_VERSION, dis.readInt(), "Format version must be 2");
            assertEquals(1, dis.readInt(), "Snapshot count must be 1");
        }
    }

    @Test
    void handlesEmptyMissingAndMultiSnapshotAtomicOverwrites(@TempDir Path tempDir) throws IOException {
        Path missing = tempDir.resolve("does-not-exist.bin.gz");
        assertTrue(CraterSnapshotCodec.load(missing).isEmpty());
        assertTrue(CraterSnapshotCodec.load(null).isEmpty());

        Path target = tempDir.resolve("crater-snapshots.bin.gz");
        CraterSnapshotCodec.saveAtomic(target, List.of());
        assertTrue(CraterSnapshotCodec.load(target).isEmpty());

        ByteArrayOutputStream nullOut = new ByteArrayOutputStream();
        CraterSnapshotCodec.write(nullOut, null);
        assertTrue(CraterSnapshotCodec.read(new ByteArrayInputStream(nullOut.toByteArray())).isEmpty());

        CraterSnapshot s1 = new CraterSnapshot(
                "s1", "world", 0, 64, 0,
                WarheadClass.KINETIC, ImpactMode.ROLLBACK, "Alpha",
                10_000L, 190_000L, false,
                List.of(new SavedBlockState(0, 64, 0, "minecraft:stone"))
        );
        CraterSnapshot s2 = new CraterSnapshot(
                "s2", "world_nether", -50, 40, 80,
                WarheadClass.BUNKER_BUSTER, ImpactMode.DESTROY, "Beta",
                20_000L, 0L, true,
                List.of(new SavedBlockState(-50, 40, 80, "minecraft:netherrack"))
        );

        CraterSnapshotCodec.saveAtomic(target, List.of(s1));
        assertEquals(1, CraterSnapshotCodec.load(target).size());

        // Atomic overwrite replaces previous contents completely
        CraterSnapshotCodec.saveAtomic(target, List.of(s1, s2));
        List<CraterSnapshot> reloaded = CraterSnapshotCodec.load(target);
        assertEquals(2, reloaded.size());
        assertEquals("s1", reloaded.get(0).id());
        assertEquals(WarheadClass.KINETIC, reloaded.get(0).warheadClass());
        assertEquals("s2", reloaded.get(1).id());
        assertEquals(WarheadClass.BUNKER_BUSTER, reloaded.get(1).warheadClass());
        assertEquals(ImpactMode.DESTROY, reloaded.get(1).impactMode());
        assertTrue(reloaded.get(1).isRestored());
    }

    @Test
    void rejectsBadMagicBadVersionCorruptAndTruncatedStreams() throws IOException {
        // 1. Non-GZIP garbage
        assertThrows(IOException.class, () ->
                CraterSnapshotCodec.read(new ByteArrayInputStream("not-a-gzip-stream".getBytes(StandardCharsets.UTF_8))));

        // 2. Wrong magic header inside valid GZIP
        byte[] badMagic = gzipInts(0xDEADBEEF, CraterSnapshotCodec.FORMAT_VERSION, 0);
        assertThrows(IOException.class, () -> CraterSnapshotCodec.read(new ByteArrayInputStream(badMagic)));

        // 3. Unsupported format version
        byte[] badVersion = gzipInts(CraterSnapshotCodec.MAGIC, 99, 0);
        assertThrows(IOException.class, () -> CraterSnapshotCodec.read(new ByteArrayInputStream(badVersion)));

        // 4. Out-of-range snapshot count
        byte[] badCountNeg = gzipInts(CraterSnapshotCodec.MAGIC, CraterSnapshotCodec.FORMAT_VERSION, -1);
        assertThrows(IOException.class, () -> CraterSnapshotCodec.read(new ByteArrayInputStream(badCountNeg)));
        byte[] badCountHuge = gzipInts(CraterSnapshotCodec.MAGIC, CraterSnapshotCodec.FORMAT_VERSION,
                CraterSnapshotCodec.MAX_SNAPSHOT_COUNT + 1);
        assertThrows(IOException.class, () -> CraterSnapshotCodec.read(new ByteArrayInputStream(badCountHuge)));

        // 5. Truncated valid snapshot payload
        List<SavedBlockState> blocks = new ArrayList<>(500);
        for (int i = 0; i < 500; i++) {
            blocks.add(new SavedBlockState(i, 64, -i, "minecraft:stone"));
        }
        CraterSnapshot snap = new CraterSnapshot(
                "trunc-test", "world", 0, 64, 0,
                WarheadClass.NUKE, ImpactMode.ROLLBACK, "Tester",
                1000L, 181_000L, false, blocks
        );
        ByteArrayOutputStream full = new ByteArrayOutputStream();
        CraterSnapshotCodec.write(full, List.of(snap));
        byte[] validBytes = full.toByteArray();
        byte[] truncated = Arrays.copyOf(validBytes, validBytes.length / 2);
        assertThrows(IOException.class, () -> CraterSnapshotCodec.read(new ByteArrayInputStream(truncated)));
    }

    private static byte[] gzipInts(int... ints) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (DataOutputStream dos = new DataOutputStream(new GZIPOutputStream(baos))) {
            for (int v : ints) {
                dos.writeInt(v);
            }
        }
        return baos.toByteArray();
    }
}
