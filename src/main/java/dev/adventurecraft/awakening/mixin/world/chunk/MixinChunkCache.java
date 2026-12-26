package dev.adventurecraft.awakening.mixin.world.chunk;

import dev.adventurecraft.awakening.ACMainThread;
import dev.adventurecraft.awakening.ACMod;
import dev.adventurecraft.awakening.extension.client.options.ExGameOptions;
import dev.adventurecraft.awakening.extension.world.ExWorldProperties;
import dev.adventurecraft.awakening.extension.world.chunk.ExChunk;
import dev.adventurecraft.awakening.extension.world.chunk.ExChunkCache;
import dev.adventurecraft.awakening.extension.world.level.chunk.ExDataLayer;
import dev.adventurecraft.awakening.primitives.ChunkCoord;
import dev.adventurecraft.awakening.util.MathF;
import dev.adventurecraft.awakening.world.level.chunk.ChunkCacheStats;
import dev.adventurecraft.awakening.world.level.chunk.ChunkTicket;
import dev.adventurecraft.awakening.world.level.chunk.CompletionChunkTicket;
import dev.adventurecraft.awakening.world.level.storage.AsyncChunkSource;
import dev.adventurecraft.awakening.world.level.storage.AsyncChunkStorage;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMaps;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.util.ProgressListener;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.ChunkCache;
import net.minecraft.world.level.chunk.ChunkSource;
import net.minecraft.world.level.chunk.EmptyLevelChunk;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.storage.ChunkStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

@Mixin(ChunkCache.class)
public abstract class MixinChunkCache implements ExChunkCache, AsyncChunkSource {

    @Shadow int xLast;
    @Shadow int zLast;
    @Shadow private int xCenter;
    /** The centre chunk z (mapped as y). */
    @Shadow private int yCenter;
    @Shadow private LevelChunk last;

    @Shadow private LevelChunk emptyChunk;
    @Shadow private Level level;

    @Shadow private ChunkStorage storage;
    @Shadow private ChunkSource source;

    @Shadow private LevelChunk[] chunks;

    @Unique int mask;
    @Unique int chunksWide;

    @Unique private AsyncChunkStorage asyncStorage;
    @Unique private AsyncChunkSource asyncSource;

    @Unique private Long2ObjectMap<ChunkTicket> loadQueue;

    /** Chunks this far beyond the load distance stay loaded, so chunks at the edge don't flicker. */
    @Unique private static final int UNLOAD_MARGIN = 2;
    /** Slots the unload sweep looks at per tick. */
    @Unique private static final int SWEEP_SLOTS_PER_TICK = 4096;
    /** Chunks the unload sweep evicts per tick at most, to spread out a backlog of saves. */
    @Unique private static final int SWEEP_UNLOADS_PER_TICK = 256;
    /**
     * Ticks a chunk must go unused before the sweep may evict it: 10 s at 20 ticks per second.
     * Chunks that something far from the player still reads (a cutscene camera, entities
     * there) are not evicted and reloaded on the very next tick.
     */
    @Unique private static final int SWEEP_MIN_AGE_TICKS = 10 * 20;

    @Unique private int sweepCursor;
    /** Counts {@code tick()} calls, so it stands still while the game is paused. */
    @Unique private int cacheTicks;

    /** A second centre whose surroundings the sweep leaves alone, such as a cutscene camera. */
    @Unique private boolean hasKeepCentre;
    @Unique private int keepX;
    @Unique private int keepZ;

    @Shadow
    public abstract boolean save(boolean bl, ProgressListener arg);

    @Shadow
    public abstract boolean fits(int i, int j);

    @Shadow
    protected abstract void saveChunk(LevelChunk chunk);

    @Shadow
    protected abstract void saveEntities(LevelChunk chunk);

    @Override
    public void init(Level level, ChunkStorage storage, ChunkSource source) {
        this.resize();
        this.emptyChunk = new EmptyLevelChunk(level, new byte[32768], 0, 0);
        this.level = level;
        this.storage = storage;
        this.source = source;

        this.asyncStorage = storage instanceof AsyncChunkStorage acs ? acs : null;

        this.asyncSource = source instanceof AsyncChunkSource acs ? acs : null;

        this.loadQueue = new Long2ObjectOpenHashMap<>();
    }

    @Override
    public void resize() {
        var options = (ExGameOptions) Minecraft.instance.options;
        int dist = options.ofChunkLoadDistance() * 2;
        int newMask = MathF.roundUpToPow2Mask(dist);
        if (this.mask == newMask) {
            return;
        }
        ACMod.LOGGER.info("Resizing chunk cache from {} to {}", this.mask + 1, newMask + 1);

        this.xLast = -999999999;
        this.zLast = -999999999;

        LevelChunk[] chunks = this.chunks;
        if (chunks != null) {
            this.save(true, null);
        }

        this.mask = newMask;
        this.chunksWide = newMask + 1;
        this.chunks = new LevelChunk[this.chunksWide * this.chunksWide];

        if (chunks != null) {
            // A chunk that no longer fits, or loses its new slot to a chunk nearer the centre,
            // leaves the level like any evicted chunk.
            for (LevelChunk chunk : chunks) {
                if (chunk == null || chunk == this.emptyChunk) {
                    continue;
                }
                if (!this.fits(chunk.x, chunk.z)) {
                    this.unloadAndSave(chunk);
                    continue;
                }
                int cx = chunk.x & this.mask;
                int cz = chunk.z & this.mask;
                int ci = cx + cz * this.chunksWide;
                LevelChunk other = this.chunks[ci];
                if (other == null) {
                    this.chunks[ci] = chunk;
                }
                else if (this.distanceToCenter(chunk) < this.distanceToCenter(other)) {
                    this.chunks[ci] = chunk;
                    this.unloadAndSave(other);
                }
                else {
                    this.unloadAndSave(chunk);
                }
            }
        }
    }

    @Override
    public void ac$keepLoadedAround(int x, int z) {
        this.hasKeepCentre = true;
        this.keepX = x;
        this.keepZ = z;
    }

    @Override
    public void ac$stopKeepingLoadedAround() {
        this.hasKeepCentre = false;
    }

    @Override
    public ChunkCacheStats ac$getStats() {
        int loadDistance = ((ExGameOptions) Minecraft.instance.options).ofChunkLoadDistance();
        int loaded = 0;
        int far = 0;
        long loadedBytes = 0;
        for (LevelChunk chunk : this.chunks) {
            if (chunk != null && chunk != this.emptyChunk) {
                loaded++;
                loadedBytes += chunkArrayBytes(chunk);
                int distance = this.distanceToCenter(chunk);
                if (distance > loadDistance) {
                    far++;
                }
            }
        }

        long readyBytes = 0;
        for (ChunkTicket ticket : this.loadQueue.values()) {
            // Lazy tickets hold nothing until taken. A failed ticket throws when putChunk takes it;
            // here it only isn't counted.
            if (ticket instanceof CompletionChunkTicket(var stage)) {
                CompletableFuture<LevelChunk> future = stage.toCompletableFuture();
                if (future.isDone() && !future.isCompletedExceptionally()) {
                    readyBytes += chunkArrayBytes(future.join());
                }
            }
        }
        return new ChunkCacheStats(loaded, far, this.chunks.length, loadedBytes, readyBytes);
    }

    @Override
    public void ac$forEachLoaded(Consumer<LevelChunk> action) {
        if (this.chunks == null) {
            return;
        }
        for (LevelChunk chunk : this.chunks) {
            if (chunk != null && chunk != this.emptyChunk) {
                action.accept(chunk);
            }
        }
    }

    @Unique
    private static long chunkArrayBytes(LevelChunk chunk) {
        return (long) chunk.blocks.length + ((ExDataLayer) chunk.data).ac$bytes() +
            ((ExDataLayer) chunk.skyLight).ac$bytes() + ((ExDataLayer) chunk.blockLight).ac$bytes() +
            chunk.heightMap.length;
    }

    /** Chunks from the cache's centre to (x, z), along the further axis. */
    @Unique
    private int distanceToCenter(int x, int z) {
        return Math.max(Math.abs(x - this.xCenter), Math.abs(z - this.yCenter));
    }

    @Unique
    private boolean isNearKeepCentre(LevelChunk chunk, int maxDistance) {
        return this.hasKeepCentre &&
            Math.max(Math.abs(chunk.x - this.keepX), Math.abs(chunk.z - this.keepZ)) <= maxDistance;
    }

    @Unique
    private int distanceToCenter(LevelChunk chunk) {
        return this.distanceToCenter(chunk.x, chunk.z);
    }

    @Override
    public int getCapacity() {
        if (this.chunks == null) {
            return 0;
        }
        return this.chunks.length;
    }

    @ModifyConstant(
        method = "fits",
        constant = @Constant(intValue = 15)
    )
    private int useMask0(int value) {
        return this.mask;
    }

    @Unique
    private static void checkMainThread() {
        if (ACMainThread.checkChunkThreads && Thread.currentThread() != ACMainThread.MAIN_THREAD) {
            throw new AssertionError("Chunk cache accessed outside the main thread.");
        }
    }

    @Overwrite
    public boolean hasChunk(int x, int z) {
        checkMainThread();
        if (!this.fits(x, z)) {
            return false;
        }
        if (x == this.xLast && z == this.zLast && this.last != null) {
            return true;
        }
        int cx = x & this.mask;
        int cz = z & this.mask;
        LevelChunk chunk = this.chunks[cx + cz * this.chunksWide];
        return chunk != null && (chunk == this.emptyChunk || chunk.isAt(x, z));
    }

    @Redirect(
        method = "postProcess",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/level/chunk/ChunkSource;postProcess(Lnet/minecraft/world/level/chunk/ChunkSource;II)V"
        )
    )
    private void setChunkDecorating(ChunkSource instance, ChunkSource worldSource, int x, int z) {
        // Decoration writes into the +x and +z neighbours too. Those writes mark the neighbours
        // unsaved like any other change: vanilla marks only chunk (x, z), so an already saved
        // neighbour lost them when it was next saved by an autosave or on quit.
        boolean wasDecorating = ACMod.chunkIsDecorating;
        ACMod.chunkIsDecorating = true;
        try {
            instance.postProcess(worldSource, x, z);
        } finally {
            ACMod.chunkIsDecorating = wasDecorating;
        }
    }

    @Overwrite
    public LevelChunk getChunk(int x, int z) {
        checkMainThread();
        if (x == this.xLast && z == this.zLast && this.last != null) {
            return this.last;
        }
        if (!this.level.isFindingSpawn && !this.fits(x, z)) {
            return this.emptyChunk;
        }
        if (!this.hasChunk(x, z)) {
            this.putChunk(x, z);
        }
        int cx = x & this.mask;
        int cz = z & this.mask;
        int ci = cx + cz * this.chunksWide;
        this.xLast = x;
        this.zLast = z;
        LevelChunk chunk = this.chunks[ci];
        // Only here, where `last` missed: a chunk read again and again through the fast path above
        // is the one the caller is busy with, and the next switch to another chunk stamps it.
        ((ExChunk) chunk).ac$setLastUsedTick(this.cacheTicks);
        this.last = chunk;
        return chunk;
    }

    @Unique
    private void putChunk(int x, int z) {
        if (Thread.currentThread() != ACMainThread.MAIN_THREAD) {
            throw new AssertionError("Requesting chunks outside the main-thread is currently not implemented.");
        }

        int cx = x & this.mask;
        int cz = z & this.mask;
        int ci = cx + cz * this.chunksWide;

        this.evict(ci);

        long chunkKey = ChunkCoord.pack(x, z);
        var chunkTask = this.loadQueue.remove(chunkKey);
        if (chunkTask == null) {
            chunkTask = this.createTicket(chunkKey);
        }
        LevelChunk newChunk = chunkTask.get();
        // Before decoration, whose writes clear the flags of the sections they touch.
        ((ExChunk) newChunk).ac$findAirSections();
        this.chunks[ci] = newChunk;
        ((ExChunk) newChunk).ac$setLastUsedTick(this.cacheTicks);
        newChunk.lightLava();
        newChunk.load();

        if (!newChunk.terrainPopulated && this.hasChunk(x + 1, z + 1) && this.hasChunk(x, z + 1) &&
            this.hasChunk(x + 1, z)) {
            this.postProcess(this, x, z);
        }
        if (this.hasChunk(x - 1, z) && !this.getChunk(x - 1, z).terrainPopulated && this.hasChunk(x - 1, z + 1) &&
            this.hasChunk(x, z + 1) && this.hasChunk(x - 1, z)) {
            this.postProcess(this, x - 1, z);
        }
        if (this.hasChunk(x, z - 1) && !this.getChunk(x, z - 1).terrainPopulated && this.hasChunk(x + 1, z - 1) &&
            this.hasChunk(x, z - 1) && this.hasChunk(x + 1, z)) {
            this.postProcess(this, x, z - 1);
        }
        if (this.hasChunk(x - 1, z - 1) && !this.getChunk(x - 1, z - 1).terrainPopulated &&
            this.hasChunk(x - 1, z - 1) && this.hasChunk(x, z - 1) && this.hasChunk(x - 1, z)) {
            this.postProcess(this, x - 1, z - 1);
        }

        this.finishChunksAround(x, z);
    }

    /** Unloads and saves the chunk in slot {@code ci}, if any, and empties the slot. */
    @Unique
    private void evict(int ci) {
        LevelChunk chunk = this.chunks[ci];
        if (chunk == null) {
            return;
        }
        this.chunks[ci] = null;
        if (chunk == this.last) {
            this.last = null;
            this.xLast = -999999999;
            this.zLast = -999999999;
        }
        this.unloadAndSave(chunk);
    }

    @Unique
    private void unloadAndSave(LevelChunk chunk) {
        chunk.unload();
        this.saveChunk(chunk);
        this.saveEntities(chunk);
    }

    /**
     * Evicts chunks further than the load distance (plus {@link #UNLOAD_MARGIN}) from the centre,
     * along either axis, once they have gone unused for {@link #SWEEP_MIN_AGE_TICKS}. Each tick it
     * looks at the next {@link #SWEEP_SLOTS_PER_TICK} slots. Chunks that far from the centre but
     * within that distance of the keep centre ({@code ac$keepLoadedAround}) stay.
     * Queued tickets that far away are discarded at once, without that age: a render section
     * requests its chunks and reads them in the same frame, before any tick, so a ticket still
     * queued at the next tick was requested for nothing. An age would only keep loaded chunks
     * nothing will take for longer.
     */
    @Inject(method = "tick", at = @At("HEAD"))
    private void sweepFarChunks(CallbackInfoReturnable<Boolean> cir) {
        checkMainThread();
        this.cacheTicks++;
        LevelChunk[] chunks = this.chunks;
        int maxDistance = ((ExGameOptions) Minecraft.instance.options).ofChunkLoadDistance() + UNLOAD_MARGIN;
        int slots = Math.min(SWEEP_SLOTS_PER_TICK, chunks.length);
        int ci = this.sweepCursor % chunks.length;
        int unloads = 0;
        for (int i = 0; i < slots && unloads < SWEEP_UNLOADS_PER_TICK; i++) {
            LevelChunk chunk = chunks[ci];
            if (chunk != null && chunk != this.emptyChunk) {
                int distance = this.distanceToCenter(chunk);
                int age = this.cacheTicks - ((ExChunk) chunk).ac$lastUsedTick();
                if (distance > maxDistance &&
                    age >= SWEEP_MIN_AGE_TICKS &&
                    !this.isNearKeepCentre(chunk, maxDistance)) {
                    this.evict(ci);
                    unloads++;
                }
            }
            if (++ci == chunks.length) {
                ci = 0;
            }
        }
        this.sweepCursor = ci;

        // The queue holds a few thousand tickets at most, so look at all of them.
        var tickets = Long2ObjectMaps.fastIterator(this.loadQueue);
        while (tickets.hasNext()) {
            var entry = tickets.next();
            int x = ChunkCoord.unpackX(entry.getLongKey());
            int z = ChunkCoord.unpackZ(entry.getLongKey());
            if (this.distanceToCenter(x, z) > maxDistance) {
                // The fast iterator reuses its entry, so take the ticket before removing it.
                ChunkTicket ticket = entry.getValue();
                tickets.remove();
                ticket.discard(x, z);
            }
        }
    }

    /**
     * Does what chunks had to put off until their neighbours were there. Loading (x, z), and the
     * decoration that follows, can complete that for the chunks in x-1..x+1 by z-1..z+1.
     * <ul>
     * <li>Light is finished once world generation is done with the chunk. Decorating chunk (x, z)
     * writes into x..x+1 by z..z+1, so that takes the chunk and its -x, -z and -x-z neighbours.
     * <li>Blocks from older AC versions are upgraded once all 8 neighbours are loaded.
     * </ul>
     */
    @Unique
    private void finishChunksAround(int x, int z) {
        for (int cz = z - 1; cz <= z + 1; cz++) {
            for (int cx = x - 1; cx <= x + 1; cx++) {
                if (!this.hasChunk(cx, cz)) {
                    continue;
                }
                LevelChunk levelChunk = this.getChunk(cx, cz);
                if (levelChunk == this.emptyChunk) {
                    continue;
                }
                var chunk = (ExChunk) levelChunk;
                if (chunk.ac$isLightPending() && this.isDoneDecorating(cx, cz)) {
                    chunk.ac$finishLight();
                }
                if (chunk.getAcVersion() == ExWorldProperties.AC_VERSION_0 && this.hasNeighbours(cx, cz)) {
                    chunk.ac$upgradeFromVersion0();
                }
            }
        }
    }

    /** Whether the 8 chunks around (x, z) are loaded. */
    @Unique
    private boolean hasNeighbours(int x, int z) {
        for (int cz = z - 1; cz <= z + 1; cz++) {
            for (int cx = x - 1; cx <= x + 1; cx++) {
                if (!this.hasChunk(cx, cz)) {
                    return false;
                }
            }
        }
        return true;
    }

    /** Whether no decoration can write into chunk (x, z) anymore. */
    @Unique
    private boolean isDoneDecorating(int x, int z) {
        for (int dz = -1; dz <= 0; dz++) {
            for (int dx = -1; dx <= 0; dx++) {
                if (!this.hasChunk(x + dx, z + dz)) {
                    return false;
                }
                LevelChunk chunk = this.getChunk(x + dx, z + dz);
                if (chunk != this.emptyChunk && !chunk.terrainPopulated) {
                    return false;
                }
            }
        }
        return true;
    }

    @Override
    public void ac$requestChunks(int x0, int z0, int x1, int z1, boolean wait) {
        if (this.asyncStorage == null) {
            return;
        }

        for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) {
                this.requestChunk(x, z);
            }
        }

        if (wait) {
            for (int x = x0; x <= x1; x++) {
                for (int z = z0; z <= z1; z++) {
                    this.getChunk(x, z);
                }
            }
        }
    }

    @Unique
    private void requestChunk(int x, int z) {
        if (this.asyncStorage == null) {
            return;
        }
        if (!this.level.isFindingSpawn && !this.fits(x, z)) {
            return;
        }
        if (this.hasChunk(x, z)) {
            return;
        }
        this.loadQueue.computeIfAbsent(ChunkCoord.pack(x, z), this::createTicket);
    }

    @Unique
    private ChunkTicket createTicket(long key) {
        int x = ChunkCoord.unpackX(key);
        int z = ChunkCoord.unpackZ(key);
        var loadStage = this.asyncStorage.loadAsync(this.level, x, z);

        if (this.asyncSource == null) {
            return new CompletionChunkTicket(loadStage).thenApply(c -> {
                if (c != null) {
                    return c;
                }
                if (this.source == null) {
                    return this.emptyChunk;
                }
                return onSourceLoad(this.source.loadChunk(x, z));
            });
        }

        return new CompletionChunkTicket(loadStage.thenCompose(c -> {
            if (c != null) {
                return CompletableFuture.completedStage(c);
            }
            return this.asyncSource.loadAsync(this.level, x, z).thenApply(MixinChunkCache::onSourceLoad);
        }));
    }

    @Unique
    private static LevelChunk onSourceLoad(LevelChunk chunk) {
        chunk.onLoad();
        return chunk;
    }
}