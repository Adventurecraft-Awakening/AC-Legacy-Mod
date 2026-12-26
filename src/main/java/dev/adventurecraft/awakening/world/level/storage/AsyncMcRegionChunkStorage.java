package dev.adventurecraft.awakening.world.level.storage;

import dev.adventurecraft.awakening.ACMod;
import dev.adventurecraft.awakening.extension.nbt.ExCompoundTag;
import dev.adventurecraft.awakening.extension.world.level.chunk.storage.ExRegionFileCache;
import dev.adventurecraft.awakening.primitives.ChunkCoord;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.storage.OldChunkStorage;
import net.minecraft.world.level.chunk.storage.RegionFile;
import net.minecraft.world.level.chunk.storage.RegionFileCache;
import net.minecraft.world.level.storage.LevelData;

import javax.annotation.Nullable;
import java.io.*;
import java.util.concurrent.*;
import java.util.concurrent.locks.ReadWriteLock;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.function.Supplier;

public class AsyncMcRegionChunkStorage implements AsyncChunkStorage {

    private static final CompletableFuture<LevelChunk> NULL_CHUNK_FUTURE = CompletableFuture.completedFuture(null);

    private final ExecutorService executor;
    private final File basePath;

    private final ReadWriteLock saveQueueLock = new ReentrantReadWriteLock();
    private final Long2ObjectMap<CompletableFuture<Void>> saveQueue = new Long2ObjectOpenHashMap<>();

    public AsyncMcRegionChunkStorage(ExecutorService executor, File path) {
        this.executor = executor;
        this.basePath = path;
    }

    @Override
    public CompletionStage<LevelChunk> loadAsync(Level level, int x, int z) {
        var loader = new LevelChunkLoader(level, x, z);
        var saveFuture = this.getSaveFuture(x, z);
        if (saveFuture != null) {
            return saveFuture.thenCompose(_ -> {
                if (!loader.hasChunk()) {
                    return NULL_CHUNK_FUTURE;
                }
                // TODO: rehydrate saved chunk instead of loading from disk?
                return CompletableFuture.supplyAsync(loader, this.executor);
            });
        }
        if (loader.hasRegionButNotChunk()) {
            return NULL_CHUNK_FUTURE;
        }
        return CompletableFuture.supplyAsync(loader, this.executor);
    }

    @Override
    public LevelChunk load(Level level, int x, int z) {
        var saveFuture = this.getSaveFuture(x, z);
        if (saveFuture != null) {
            saveFuture.join();
        }
        return new LevelChunkLoader(level, x, z).get();
    }

    private @Nullable CompletableFuture<Void> getSaveFuture(int x, int z) {
        this.saveQueueLock.readLock().lock();
        CompletableFuture<Void> saveFuture = this.saveQueue.get(ChunkCoord.pack(x, z));
        this.saveQueueLock.readLock().unlock();
        return saveFuture;
    }

    public void save(Level level, LevelChunk chunk) {
        // Checked here because unloading a chunk saves it without asking LevelChunk.shouldSave.
        if (chunk.dontSave) {
            return;
        }
        // Build the tag on the calling (main) thread: OldChunkStorage.save iterates the chunk's
        // entity lists and tile entities, which the main thread changes. It also puts the chunk's
        // own arrays, and whatever arrays and tags tile entities hold, into the tag by reference,
        // so the finished tag is deep-copied before the worker gets it.
        CompoundTag liveTag = new CompoundTag();
        OldChunkStorage.save(chunk, level, liveTag);
        CompoundTag levelTag = ((ExCompoundTag) liveTag).copy();

        var saver = new LevelChunkSaver(level, chunk, levelTag);
        long key = ChunkCoord.pack(chunk.x, chunk.z);
        CompletableFuture<Void> future;
        this.saveQueueLock.writeLock().lock();
        try {
            future = this.saveQueue.compute(
                key, (_, entry) -> {
                    if (entry != null) {
                        return entry.thenRunAsync(saver, this.executor);
                    }
                    return CompletableFuture.runAsync(saver, this.executor);
                }
            );
        }
        finally {
            this.saveQueueLock.writeLock().unlock();
        }

        // Saves of one chunk chain onto each other; only the last one may take the chunk out of
        // the queue, so that loads and flush still wait for the saves chained after this one.
        int x = chunk.x;
        int z = chunk.z;
        future.whenComplete((_, error) -> {
            // Thrown past the saver's own catch, such as a session conflict; nothing else reports it
            // unless a load or flush happens to wait for this save.
            if (error != null) {
                ACMod.LOGGER.error("Failed to save chunk at {} {}", x, z, error);
            }
            this.saveQueueLock.writeLock().lock();
            try {
                this.saveQueue.remove(key, future);
            }
            finally {
                this.saveQueueLock.writeLock().unlock();
            }
        });
    }

    public void saveEntities(Level level, LevelChunk chunk) {
    }

    public void tick() {
    }

    /**
     * Waits for all queued saves. The lock is not held while waiting: finished saves take it to
     * leave the queue.
     */
    public void flush() {
        while (true) {
            CompletableFuture<?>[] pending;
            this.saveQueueLock.readLock().lock();
            try {
                pending = this.saveQueue.values().toArray(CompletableFuture[]::new);
            }
            finally {
                this.saveQueueLock.readLock().unlock();
            }
            if (pending.length == 0) {
                return;
            }
            CompletableFuture.allOf(pending).join();
        }
    }

    /**
     * An empty chunk that is never saved. Unlike null, it keeps world generation from making a new
     * chunk, which would be saved over the one on disk.
     */
    private static LevelChunk createPlaceholder(Level level, int x, int z) {
        var chunk = new LevelChunk(level, new byte[16 * 128 * 16], x, z);
        chunk.recalcHeightmap();
        chunk.terrainPopulated = true;
        chunk.dontSave = true;
        return chunk;
    }

    private class LevelChunkLoader implements Supplier<LevelChunk> {
        private final Level level;
        private final int x;
        private final int z;

        public LevelChunkLoader(Level level, int x, int z) {
            this.x = x;
            this.z = z;
            this.level = level;
        }

        /**
         * Opens the region and checks if it has the chunk.
         */
        public boolean hasChunk() {
            RegionFile regionFile = RegionFileCache.getRegionFile(basePath, x, z);
            return regionFile.hasChunk(x & 0x1F, z & 0x1F);
        }

        /**
         * Checks if the chunk exists only if the region is already open.
         */
        public boolean hasRegionButNotChunk() {
            RegionFile regionFile = ExRegionFileCache.tryGetRegionFile(basePath, x, z);
            return regionFile != null && !regionFile.hasChunk(x & 0x1F, z & 0x1F);
        }

        @Override
        public LevelChunk get() {
            var storage = AsyncMcRegionChunkStorage.this;
            DataInputStream dataInputStream = RegionFileCache.getChunkDataInputStream(storage.basePath, x, z);
            if (dataInputStream == null) {
                return null;
            }
            CompoundTag compoundTag = NbtIo.read((DataInput) dataInputStream);
            if (!compoundTag.hasKey("Level")) {
                System.out.println("Chunk file at " + x + "," + z + " is missing level data, skipping");
                return null;
            }
            if (!compoundTag.getCompoundTag("Level").hasKey("Blocks")) {
                System.out.println("Chunk file at " + x + "," + z + " is missing block data, skipping");
                return null;
            }
            LevelChunk chunk = OldChunkStorage.load(level, compoundTag.getCompoundTag("Level"));
            if (!chunk.isAt(x, z)) {
                ACMod.LOGGER.error(
                    "The chunk stored at {} {} in {} says it belongs at {} {}. It is left as it is on disk; " +
                        "the game shows an empty chunk there, and changes to it are not saved.",
                    x, z, storage.basePath, chunk.x, chunk.z);
                return createPlaceholder(level, x, z);
            }
            chunk.onLoad();
            return chunk;
        }
    }

    private class LevelChunkSaver implements Runnable {
        private final Level level;
        private final int x;
        private final int z;
        private final CompoundTag levelTag;

        public LevelChunkSaver(Level level, LevelChunk chunk, CompoundTag levelTag) {
            this.level = level;
            this.x = chunk.x;
            this.z = chunk.z;
            this.levelTag = levelTag;
        }

        @Override
        public void run() {
            level.checkSession();
            var storage = AsyncMcRegionChunkStorage.this;
            try {
                DataOutputStream dataOutputStream = RegionFileCache.getChunkDataOutputStream(
                    storage.basePath,
                    x,
                    z
                );
                CompoundTag chunkTag = new CompoundTag();
                chunkTag.putTag("Level", levelTag);
                NbtIo.write(chunkTag, (DataOutput) dataOutputStream);
                dataOutputStream.close();

                LevelData levelData = level.getLevelData();
                long sizeDelta = RegionFileCache.getSizeDelta(storage.basePath, x, z);
                levelData.setSize(levelData.getSize() + sizeDelta);
            }
            catch (Exception exception) {
                exception.printStackTrace();
            }
        }
    }
}

