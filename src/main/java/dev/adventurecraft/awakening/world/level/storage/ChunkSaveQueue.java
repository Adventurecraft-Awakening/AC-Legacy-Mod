package dev.adventurecraft.awakening.world.level.storage;

import dev.adventurecraft.awakening.ACMod;
import dev.adventurecraft.awakening.primitives.ChunkCoord;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;

import javax.annotation.Nullable;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.Executor;

/**
 * Writes chunks on an executor, the saves of one chunk in the order they were queued. The data of a
 * failed save is kept until a later save of that chunk succeeds, and loads read it meanwhile.
 */
final class ChunkSaveQueue {

    interface Writer {
        void write(int x, int z, CompoundTag tag) throws Exception;
    }

    private final Executor executor;
    private final Writer writer;

    /** The last queued save of each chunk. These futures never complete exceptionally. */
    private final ConcurrentMap<Long, CompletableFuture<Void>> pending = new ConcurrentHashMap<>();

    /**
     * Compressed, since a full disk can fail thousands of chunks. Only a chunk's own saves change
     * its entry, and they run one after another.
     */
    final ConcurrentMap<Long, byte[]> failed;

    ChunkSaveQueue(Executor executor, Writer writer, ConcurrentMap<Long, byte[]> failed) {
        this.executor = executor;
        this.writer = writer;
        this.failed = failed;
    }

    /** The tag must not change afterwards. */
    void save(int x, int z, CompoundTag tag) {
        this.enqueue(x, z, () -> this.write(x, z, tag));
    }

    private void enqueue(int x, int z, Runnable save) {
        Long key = ChunkCoord.pack(x, z);
        var future = this.pending.compute(key, (_, previous) -> {
            var next = previous != null
                ? previous.thenRunAsync(save, this.executor)
                : CompletableFuture.runAsync(save, this.executor);
            // Only what write() could not handle itself, such as running out of memory. It must not
            // cancel the saves chained after this one, nor throw from a load that waits for it.
            return next.exceptionally(error -> {
                ACMod.LOGGER.error("Lost the save of chunk {} {}", x, z, error);
                return null;
            });
        });
        // Only the last save may take the chunk out, so that loads and flush wait for all of them.
        future.whenComplete((_, _) -> this.pending.remove(key, future));
    }

    private void write(int x, int z, CompoundTag tag) {
        Long key = ChunkCoord.pack(x, z);
        try {
            this.writer.write(x, z, tag);
            this.failed.remove(key);
        }
        catch (Throwable error) {
            var data = new ByteArrayOutputStream();
            NbtIo.write(tag, data);
            this.failed.put(key, data.toByteArray());
            ACMod.LOGGER.error("Failed to save chunk {} {}, keeping it in memory", x, z, error);
        }
    }

    /** The queued save of a chunk, if any. It never completes exceptionally. */
    @Nullable CompletableFuture<Void> getPending(int x, int z) {
        return this.pending.get(ChunkCoord.pack(x, z));
    }

    /** A new copy of the data the last save of this chunk failed to write, if it failed. */
    @Nullable CompoundTag readFailed(int x, int z) {
        byte[] data = this.failed.get(ChunkCoord.pack(x, z));
        return data != null ? NbtIo.read(new ByteArrayInputStream(data)) : null;
    }

    /** Waits for all queued saves, then tries those that failed once more. */
    void flush() {
        this.awaitPending();
        for (long key : this.failed.keySet()) {
            int x = ChunkCoord.unpackX(key);
            int z = ChunkCoord.unpackZ(key);
            this.enqueue(x, z, () -> this.write(x, z, this.readFailed(x, z)));
        }
        this.awaitPending();
    }

    private void awaitPending() {
        while (!this.pending.isEmpty()) {
            CompletableFuture.allOf(this.pending.values().toArray(CompletableFuture[]::new)).join();
        }
    }
}
