package dev.adventurecraft.awakening.world.level.storage;

import dev.adventurecraft.awakening.ACMod;
import dev.adventurecraft.awakening.dom.Node;
import dev.adventurecraft.awakening.extension.client.gui.ExInGameHud;
import dev.adventurecraft.awakening.extension.nbt.ExCompoundTag;
import dev.adventurecraft.awakening.extension.world.level.chunk.storage.ExRegionFileCache;
import dev.adventurecraft.awakening.primitives.ChunkCoord;
import net.minecraft.client.Minecraft;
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
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.*;
import java.util.function.Supplier;

public class AsyncMcRegionChunkStorage implements AsyncChunkStorage {

    private static final CompletableFuture<LevelChunk> NULL_CHUNK_FUTURE = CompletableFuture.completedFuture(null);

    /**
     * Failed saves of levels that were left, by folder; the next storage of the folder takes them
     * over. Added by flush rather than on failure, since leaving a level that another game has
     * opened skips the flush, and that game's chunks must stay. Main thread only.
     */
    private static final Map<File, ConcurrentMap<Long, byte[]>> UNSAVED = new HashMap<>();

    private final ExecutorService executor;
    private final File basePath;
    private final ChunkSaveQueue saves;

    /** The level this storage belongs to; saves taken over from an earlier one are written for it. */
    private volatile Level level;

    private boolean wasFailing;

    public AsyncMcRegionChunkStorage(ExecutorService executor, File path) {
        this.executor = executor;
        this.basePath = path;
        if (!new File(path, "region").isDirectory()) {
            // The level was deleted; its chunks don't belong to a new one of the same name.
            UNSAVED.remove(path);
        }
        this.saves = new ChunkSaveQueue(
            executor, this::write, UNSAVED.getOrDefault(path, new ConcurrentHashMap<>()));
    }

    @Override
    public CompletionStage<LevelChunk> loadAsync(Level level, int x, int z) {
        this.level = level;
        var loader = new LevelChunkLoader(level, x, z);
        var saveFuture = this.saves.getPending(x, z);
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
        this.level = level;
        var saveFuture = this.saves.getPending(x, z);
        if (saveFuture != null) {
            saveFuture.join();
        }
        return new LevelChunkLoader(level, x, z).get();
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
        CompoundTag chunkTag = new CompoundTag();
        chunkTag.putTag("Level", ((ExCompoundTag) liveTag).copy());

        this.level = level;
        this.saves.save(chunk.x, chunk.z, chunkTag);
    }

    /** Runs on a worker. */
    private void write(int x, int z, CompoundTag chunkTag) throws IOException {
        Level level = this.level;
        // Before every attempt: once another game has opened the save, its chunks must stay.
        level.checkSession();
        DataOutputStream dataOutputStream = RegionFileCache.getChunkDataOutputStream(this.basePath, x, z);
        NbtIo.write(chunkTag, (DataOutput) dataOutputStream);
        dataOutputStream.close();

        LevelData levelData = level.getLevelData();
        long sizeDelta = RegionFileCache.getSizeDelta(this.basePath, x, z);
        levelData.setSize(levelData.getSize() + sizeDelta);
    }

    public void saveEntities(Level level, LevelChunk chunk) {
    }

    /** Tells the player when saving starts to fail, and when nothing is left unsaved. */
    public void tick() {
        boolean failing = !this.saves.failed.isEmpty();
        if (failing != this.wasFailing) {
            this.wasFailing = failing;
            ((ExInGameHud) Minecraft.instance.gui).addMessage(Node.text(failing
                ? "Failed to save chunks (see the log). They are kept until they can be saved."
                : "The chunks that failed to save are saved now."));
        }
    }

    /** Waits for all queued saves. Doesn't throw for those that failed: they are kept and logged. */
    public void flush() {
        this.saves.flush();
        if (this.saves.failed.isEmpty()) {
            UNSAVED.remove(this.basePath);
            return;
        }
        UNSAVED.put(this.basePath, this.saves.failed);
        ACMod.LOGGER.error(
            "{} chunks are not saved in {}. Until the game closes, opening and leaving the level tries again.",
            this.saves.failed.size(), this.basePath);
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
         * Opens the region and checks if it has the chunk, unless its last save failed.
         */
        public boolean hasChunk() {
            if (saves.failed.containsKey(ChunkCoord.pack(x, z))) {
                return true;
            }
            RegionFile regionFile = RegionFileCache.getRegionFile(basePath, x, z);
            return regionFile.hasChunk(x & 0x1F, z & 0x1F);
        }

        /**
         * Checks if the chunk exists only if the region is already open.
         */
        public boolean hasRegionButNotChunk() {
            if (saves.failed.containsKey(ChunkCoord.pack(x, z))) {
                return false;
            }
            RegionFile regionFile = ExRegionFileCache.tryGetRegionFile(basePath, x, z);
            return regionFile != null && !regionFile.hasChunk(x & 0x1F, z & 0x1F);
        }

        @Override
        public LevelChunk get() {
            var storage = AsyncMcRegionChunkStorage.this;
            // Newer than what the region has. Checked first: a retry writes the region before it
            // drops this data.
            CompoundTag compoundTag = saves.readFailed(x, z);
            if (compoundTag == null) {
                DataInputStream dataInputStream;
                try {
                    dataInputStream = RegionFileCache.getChunkDataInputStream(storage.basePath, x, z);
                }
                catch (UncheckedIOException ex) {
                    ACMod.LOGGER.error(
                        "The chunk at {} {} in {} can't be read. It may be damaged, or from a newer version. It is " +
                            "left as it is on disk; the game shows an empty chunk there, and changes to it are not saved.",
                        x, z, storage.basePath, ex);
                    return createPlaceholder(level, x, z);
                }
                if (dataInputStream == null) {
                    return null;
                }
                compoundTag = NbtIo.read((DataInput) dataInputStream);
            }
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
}
