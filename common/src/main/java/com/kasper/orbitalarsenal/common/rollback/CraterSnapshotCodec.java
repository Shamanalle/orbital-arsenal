package com.kasper.orbitalarsenal.common.rollback;

import com.kasper.orbitalarsenal.common.model.ImpactMode;
import com.kasper.orbitalarsenal.common.model.WarheadClass;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.Deflater;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * High-speed binary GZIP palette codec ({@code crater-snapshots.bin.gz}) handling 250,000+ block mega-craters
 * with atomic temporary-file writes and zero platform dependencies.
 */
public final class CraterSnapshotCodec {

    /** ASCII magic bytes {@code "OARS"} (OrbitalArsenal Rollback Snapshots). */
    public static final int MAGIC = 0x4F415253;
    public static final int FORMAT_VERSION = 2;
    public static final int MAX_SNAPSHOT_COUNT = 256;
    public static final int MAX_PALETTE_SIZE = 65535;
    public static final int MAX_BLOCKS_PER_SNAPSHOT = 4_000_000;
    private static final int IO_BUFFER_SIZE = 65536;

    private CraterSnapshotCodec() {
    }

    public static void saveAtomic(Path targetFile, Collection<CraterSnapshot> snapshots) throws IOException {
        Path parent = targetFile.toAbsolutePath().getParent();
        if (parent != null && !Files.exists(parent)) {
            Files.createDirectories(parent);
        }
        Path tempFile = targetFile.resolveSibling(targetFile.getFileName() + ".tmp");
        try (OutputStream fos = Files.newOutputStream(tempFile)) {
            write(fos, snapshots);
        } catch (IOException ex) {
            Files.deleteIfExists(tempFile);
            throw ex;
        }
        try {
            Files.move(tempFile, targetFile, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException atomicEx) {
            Files.move(tempFile, targetFile, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    public static List<CraterSnapshot> load(Path sourceFile) throws IOException {
        if (sourceFile == null || !Files.exists(sourceFile)) {
            return List.of();
        }
        try (InputStream fis = Files.newInputStream(sourceFile)) {
            return read(fis);
        }
    }

    public static void write(OutputStream rawOut, Collection<CraterSnapshot> snapshots) throws IOException {
        List<CraterSnapshot> safeList = snapshots != null ? new ArrayList<>(snapshots) : List.of();
        GZIPOutputStream gzip = new GZIPOutputStream(rawOut, IO_BUFFER_SIZE) {
            {
                def.setLevel(Deflater.BEST_SPEED);
            }
        };
        try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(gzip, IO_BUFFER_SIZE))) {
            out.writeInt(MAGIC);
            out.writeInt(FORMAT_VERSION);
            out.writeInt(safeList.size());

            for (CraterSnapshot rec : safeList) {
                out.writeUTF(rec.id());
                out.writeUTF(rec.worldName());
                out.writeInt(rec.centerX());
                out.writeInt(rec.centerY());
                out.writeInt(rec.centerZ());
                out.writeUTF(rec.warheadClass().id());
                out.writeUTF(rec.impactMode().id());
                out.writeUTF(rec.initiatorName());
                out.writeLong(rec.createdAtMillis());
                out.writeLong(rec.autoRollbackAtMillis());
                out.writeBoolean(rec.isRestored());

                List<SavedBlockState> rawBlocks = rec.blocks();
                List<String> palette = new ArrayList<>();
                Map<String, Integer> paletteMap = new HashMap<>();
                int[] blockPalIndices = new int[rawBlocks.size()];
                int validCount = 0;

                for (int i = 0; i < rawBlocks.size(); i++) {
                    SavedBlockState b = rawBlocks.get(i);
                    String bd = b.blockData();
                    Integer existing = paletteMap.get(bd);
                    int idx;
                    if (existing != null) {
                        idx = existing;
                    } else if (palette.size() < MAX_PALETTE_SIZE) {
                        idx = palette.size();
                        palette.add(bd);
                        paletteMap.put(bd, idx);
                    } else {
                        blockPalIndices[i] = -1;
                        continue;
                    }
                    blockPalIndices[i] = idx;
                    validCount++;
                }

                out.writeInt(palette.size());
                for (String entry : palette) {
                    out.writeUTF(entry);
                }
                out.writeInt(validCount);
                for (int i = 0; i < rawBlocks.size(); i++) {
                    int idx = blockPalIndices[i];
                    if (idx < 0) {
                        continue;
                    }
                    SavedBlockState b = rawBlocks.get(i);
                    out.writeInt(b.x());
                    out.writeInt(b.y());
                    out.writeInt(b.z());
                    out.writeShort(idx & 0xFFFF);
                }
            }
            out.flush();
        }
    }

    public static List<CraterSnapshot> read(InputStream rawIn) throws IOException {
        try (DataInputStream in = new DataInputStream(
                new BufferedInputStream(new GZIPInputStream(rawIn, IO_BUFFER_SIZE), IO_BUFFER_SIZE))) {
            int magic = in.readInt();
            int version = in.readInt();
            if (magic != MAGIC) {
                throw new IOException("Invalid crater snapshot magic: 0x" + Integer.toHexString(magic));
            }
            if (version != FORMAT_VERSION) {
                throw new IOException("Unsupported crater snapshot format version: " + version);
            }
            int count = in.readInt();
            if (count < 0 || count > MAX_SNAPSHOT_COUNT) {
                throw new IOException("Invalid crater snapshot count: " + count);
            }

            List<CraterSnapshot> result = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                String id = in.readUTF();
                String worldName = in.readUTF();
                int cx = in.readInt();
                int cy = in.readInt();
                int cz = in.readInt();
                WarheadClass wc = WarheadClass.fromId(in.readUTF());
                ImpactMode mode = ImpactMode.fromId(in.readUTF(), ImpactMode.ROLLBACK);
                String initiator = in.readUTF();
                long createdAt = in.readLong();
                long autoAt = in.readLong();
                boolean restored = in.readBoolean();

                int paletteSize = in.readInt();
                if (paletteSize < 0 || paletteSize > MAX_PALETTE_SIZE) {
                    throw new IOException("Invalid snapshot palette size: " + paletteSize);
                }
                String[] palette = new String[paletteSize];
                for (int p = 0; p < paletteSize; p++) {
                    palette[p] = in.readUTF();
                }

                int blockCount = in.readInt();
                if (blockCount < 0 || blockCount > MAX_BLOCKS_PER_SNAPSHOT) {
                    throw new IOException("Invalid snapshot block count: " + blockCount);
                }
                List<SavedBlockState> blocks = new ArrayList<>(blockCount);
                for (int b = 0; b < blockCount; b++) {
                    int bx = in.readInt();
                    int by = in.readInt();
                    int bz = in.readInt();
                    int palIdx = in.readUnsignedShort();
                    if (palIdx < palette.length) {
                        blocks.add(new SavedBlockState(bx, by, bz, palette[palIdx]));
                    }
                }

                if (!worldName.isBlank()) {
                    result.add(new CraterSnapshot(
                            id,
                            worldName,
                            cx,
                            cy,
                            cz,
                            wc,
                            mode,
                            initiator,
                            createdAt,
                            autoAt,
                            restored,
                            blocks
                    ));
                }
            }
            return result;
        }
    }
}
