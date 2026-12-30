package dev.adventurecraft.awakening.world.level.storage;

import com.github.luben.zstd.ZstdOutputStream;
import net.minecraft.world.level.chunk.storage.RegionFile;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Path;
import java.util.Random;
import java.util.zip.DeflaterOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class RegionFileTest {

    private static final int SECTORS = 16;

    /** Stores a chunk in column {@code x} of row 0, as it is on disk. */
    private static void store(RandomAccessFile file, int x, int compression, byte[] data) throws IOException {
        int sector = 2 + x * SECTORS;
        file.seek(x * 4L);
        file.writeInt(sector << 8 | SECTORS);
        file.seek(sector * 4096L);
        file.writeInt(data.length + 1);
        file.writeByte(compression);
        file.write(data);
    }

    @Test
    void readsZlibAndZstdAndFindsDamage(@TempDir Path dir) throws IOException {
        byte[] data = new byte[50_000];
        new Random(1).nextBytes(data);
        var zlib = new ByteArrayOutputStream();
        try (var out = new DeflaterOutputStream(zlib)) {
            out.write(data);
        }
        var zstd = new ByteArrayOutputStream();
        new DataOutputStream(zstd).writeUTF("adventurecraft:zstd");
        try (var out = new ZstdOutputStream(zstd, 7).setChecksum(true)) {
            out.write(data);
        }
        byte[] damaged = zstd.toByteArray();
        damaged[30_000] ^= 1;

        File path = dir.resolve("r.0.0.mcr").toFile();
        try (var file = new RandomAccessFile(path, "rw")) {
            file.setLength((2 + 3 * SECTORS) * 4096L);
            store(file, 0, 2, zlib.toByteArray());
            store(file, 1, 127, zstd.toByteArray());
            store(file, 2, 127, damaged);
        }

        var region = new RegionFile(path);
        for (int x = 0; x < 2; x++) {
            try (var in = region.readChunk(x, 0)) {
                assertArrayEquals(data, in.readAllBytes(), "chunk " + x);
            }
        }
        try (var in = region.readChunk(2, 0)) {
            assertThrows(IOException.class, in::readAllBytes);
        }
        region.close();
    }
}
