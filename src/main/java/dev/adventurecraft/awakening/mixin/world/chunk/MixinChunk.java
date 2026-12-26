package dev.adventurecraft.awakening.mixin.world.chunk;

import com.llamalad7.mixinextras.injector.WrapWithCondition;
import com.llamalad7.mixinextras.sugar.Local;
import dev.adventurecraft.awakening.ACMod;
import dev.adventurecraft.awakening.common.AC_BlockEditAction;
import dev.adventurecraft.awakening.common.AC_TriggerManager;
import dev.adventurecraft.awakening.common.AC_UndoStack;
import dev.adventurecraft.awakening.extension.block.ExBlock;
import dev.adventurecraft.awakening.extension.entity.ExBlockEntity;
import dev.adventurecraft.awakening.extension.world.ExWorld;
import dev.adventurecraft.awakening.extension.world.ExWorldProperties;
import dev.adventurecraft.awakening.extension.world.chunk.ExChunk;
import dev.adventurecraft.awakening.extension.world.level.biome.ExBiomeSource;
import dev.adventurecraft.awakening.extension.world.level.chunk.ExDataLayer;
import dev.adventurecraft.awakening.tile.AC_Blocks;
import dev.adventurecraft.awakening.util.BufferUtil;
import dev.adventurecraft.awakening.util.NibbleBuffer;
import dev.adventurecraft.awakening.world.level.chunk.AirSections;
import dev.adventurecraft.awakening.world.level.chunk.ChunkLight;
import dev.adventurecraft.awakening.world.level.chunk.SavedEntities;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.LightUpdate;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.dimension.Dimension;
import net.minecraft.world.level.tile.Tile;
import net.minecraft.world.level.tile.entity.TileEntity;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import javax.annotation.Nullable;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

@Mixin(LevelChunk.class)
public abstract class MixinChunk implements ExChunk {

    @Shadow public boolean loaded;
    @Shadow public byte[] heightMap;
    @Shadow public byte[] blocks;
    @Shadow public DataLayer data;
    @Shadow public DataLayer skyLight;
    @Shadow public DataLayer blockLight;
    @Shadow public Level level;

    @Shadow @Final public int x;
    @Shadow @Final public int z;
    @Shadow public Map<Integer, TileEntity> tileEntities = new Int2ObjectOpenHashMap<>();

    @Unique public short[] temperatures;
    @Unique public long lastUpdated;
    @Unique private int lastUsedTick;

    @Unique private int lightHash;
    @Unique private int acVersion;

    @Unique private List<LightUpdate> worldGenLight = new ArrayList<>();
    /**
     * World generation may still change this chunk, so its light is not kept up to date; it is
     * computed in full by {@link #ac$finishLight} once generation is done with the chunk. Saved
     * with the chunk.
     */
    @Unique private boolean lightPending;
    /** Bit {@code s} set while section {@code s} holds only air; see {@link #ac$findAirSections}. */
    @Unique private byte airSections;
    @Unique private @Nullable SavedEntities savedEntities;

    @Shadow
    protected abstract void lightGaps(int x, int z);

    @Shadow
    protected abstract void recalcHeight(int x, int y, int z);

    @Shadow
    public abstract int getTile(int x, int y, int z);

    @Shadow
    public abstract int getData(int x, int y, int z);

    @Shadow
    public abstract void markUnsaved();

    @Shadow
    public abstract void recalcHeightmapOnly();

    @Inject(
        method = "<init>(Lnet/minecraft/world/level/Level;II)V",
        at = @At("TAIL")
    )
    private void doInit(Level level, int x, int y, CallbackInfo ci) {
        // Chunks are constructed on IO and world generation workers too, and level.random is not thread-safe.
        this.lightHash = ThreadLocalRandom.current().nextInt();
    }

    /** A new chunk's layers start as all 0 without allocating their flat arrays. */
    @Redirect(
        method = "<init>(Lnet/minecraft/world/level/Level;[BII)V",
        at = @At(
            value = "NEW",
            target = "(I)Lnet/minecraft/world/level/chunk/DataLayer;"
        ),
        require = 3
    )
    private static DataLayer newEmptyLayer(int size) {
        if (size != ExDataLayer.FLAT_BYTES * 2) {
            throw new IllegalArgumentException("a layer of " + size + " values; expected " + ExDataLayer.FLAT_BYTES * 2);
        }
        return ExDataLayer.createEmpty();
    }

    /** First, because {@code load} then adds the chunk's entities to the level. */
    @Inject(
        method = "load",
        at = @At("HEAD")
    )
    private void buildSavedEntities(CallbackInfo ci) {
        if (this.savedEntities != null) {
            this.savedEntities.build((LevelChunk) (Object) this);
        }
    }

    @Inject(
        method = "load",
        at = @At("TAIL")
    )
    private void doPostLoad(CallbackInfo ci) {
        this.worldGenLight.forEach(u -> this.level.updateLight(u.type, u.x0, u.y0, u.z0, u.x1, u.y1, u.z1));
        this.worldGenLight = null;

        // Neighbours may have changed or been generated while this chunk was not loaded.
        if (!this.lightPending) {
            this.ac$updateLightAcrossBorder(-1, 0);
            this.ac$updateLightAcrossBorder(1, 0);
            this.ac$updateLightAcrossBorder(0, -1);
            this.ac$updateLightAcrossBorder(0, 1);
        }
    }

    /**
     * Starts the full heightmap scans at 128 instead of 127, so that a block at y 127 counts:
     * its column gets height 128, as {@code recalcHeight} already gives it when the block is
     * placed. From 127, the column's height ended below that block, as if it were open sky.
     * Ordinal 0 is where the lowest height starts, 1 where each column's scan starts; 2, in
     * {@code recalcHeightmap}, is the top of the column sky light, which stays.
     */
    @ModifyConstant(
        method = {"recalcHeightmapOnly", "recalcHeightmap"},
        constant = {@Constant(intValue = 127, ordinal = 0), @Constant(intValue = 127, ordinal = 1)}
    )
    private int scanFromTop(int y) {
        return ChunkLight.HEIGHT;
    }

    /**
     * Skips the column sky light in {@code recalcHeightmap} while the chunk is not loaded:
     * {@link #spreadSkyLightBeforeLoad} replaces the whole layer right after, with
     * {@link ChunkLight#sky}, which walks the columns itself. Written block by block, the column
     * walk expanded every section from the top down to the ground, most of them only to become
     * uniform again.
     */
    @Redirect(
        method = "recalcHeightmap",
        at = @At(
            value = "FIELD",
            target = "Lnet/minecraft/world/level/dimension/Dimension;hasCeiling:Z"
        )
    )
    private boolean skipColumnSkyLightBeforeLoad(Dimension dimension) {
        return dimension.hasCeiling || !this.loaded;
    }

    /**
     * Ends terrain generation of a chunk that is not loaded yet (possibly on a worker thread): its
     * light is pending until world generation is done with it. Sky light is spread within the chunk
     * meanwhile, so that it looks about right until {@link #ac$finishLight}.
     * <p>
     * {@link ChunkLight#sky} computes the whole layer from the blocks and the heightmap, column
     * light and spread, without reading the layer; {@code recalcHeightmap} skipped writing the
     * column light ({@link #skipColumnSkyLightBeforeLoad}).
     */
    @Inject(
        method = "recalcHeightmap",
        at = @At("TAIL")
    )
    private void spreadSkyLightBeforeLoad(CallbackInfo ci) {
        if (this.loaded) {
            return;
        }
        this.lightPending = true;
        if (!this.level.dimension.hasCeiling) {
            byte[] sky = ChunkLight.flatScratch()[0];
            ChunkLight.sky(this.blocks, this.heightMap, sky);
            ((ExDataLayer) this.skyLight).ac$setFlat(sky);
        }
    }

    @Override
    public @Nullable SavedEntities ac$savedEntities() {
        return this.savedEntities;
    }

    @Override
    public void ac$setSavedEntities(SavedEntities entities) {
        this.savedEntities = entities;
    }

    @Override
    public boolean ac$isLightPending() {
        return this.lightPending;
    }

    @Override
    public void ac$setLightPending(boolean pending) {
        this.lightPending = pending;
    }

    @Override
    public void ac$finishLight() {
        this.lightPending = false;
        // The heightmap needs no recalculation: generation computed it and setTileAndData kept it
        // up to date since.
        this.ac$relight();
        int bx = this.x << 4;
        int bz = this.z << 4;
        this.level.setTilesDirty(bx - 1, 0, bz - 1, bx + 16, ChunkLight.HEIGHT - 1, bz + 16);

        this.ac$updateLightAcrossBorder(-1, 0);
        this.ac$updateLightAcrossBorder(1, 0);
        this.ac$updateLightAcrossBorder(0, -1);
        this.ac$updateLightAcrossBorder(0, 1);
    }

    @Override
    public void ac$relight() {
        int bx = this.x << 4;
        int bz = this.z << 4;
        boolean sky = !this.level.dimension.hasCeiling;
        byte[][] scratch = ChunkLight.flatScratch();
        ChunkLight.finish(
            this.blocks,
            this.heightMap,
            ChunkLight.emissionTable(),
            i -> ((ExBlock) Tile.tiles[this.blocks[i] & 0xFF]).getBlockLightValue(
                this.level, bx + (i >> 11), i & 127, bz + ((i >> 7) & 15)),
            sky,
            scratch[0],
            scratch[1]
        );
        if (sky) {
            ((ExDataLayer) this.skyLight).ac$setFlat(scratch[0]);
        }
        ((ExDataLayer) this.blockLight).ac$setFlat(scratch[1]);
        this.updateLightHash();
        // Or the new light, and a pending flag cleared by ac$finishLight, would be lost on reload.
        this.markUnsaved();
    }

    @Override
    public void ac$updateLightAcrossBorder(int dx, int dz) {
        if (!this.level.dimension.hasCeiling) {
            this.updateLightAcrossBorder(LightLayer.SKY, dx, dz);
        }
        this.updateLightAcrossBorder(LightLayer.BLOCK, dx, dz);
    }

    /**
     * Queues light updates where light has to cross the border with the neighbouring chunk at
     * ({@code dx}, {@code dz}), if it is loaded and its light is finished. A pending neighbour does
     * both sides when it finishes, so that no light from its temporary state leaks into this one.
     * <p>
     * Both sides were spread within their own chunk and hold no light from the other, so a border
     * block can only rise, and only from the block facing it: when that one's light minus this
     * block's opacity is brighter. Only the heights where that happens are queued, on the side
     * that rises; the spread from there follows through the level's light updates. Where no block
     * would rise, a light update of the border would change nothing.
     */
    @Unique
    private void updateLightAcrossBorder(LightLayer layer, int dx, int dz) {
        int nx = this.x + dx;
        int nz = this.z + dz;
        if (!((ExWorld) this.level).ac$hasChunk(nx, nz)) {
            return;
        }
        LevelChunk other = this.level.getChunk(nx, nz);
        if (((ExChunk) other).ac$isLightPending()) {
            return;
        }

        // Local coordinate of the border row, across the border, in this chunk and in the other.
        int edge = dx + dz < 0 ? 0 : 15;
        int otherEdge = 15 - edge;

        boolean sky = layer == LightLayer.SKY;
        var lightLayer = (ExDataLayer) (sky ? this.skyLight : this.blockLight);
        var otherLightLayer = (ExDataLayer) (sky ? other.skyLight : other.blockLight);
        byte[] light = new byte[ExDataLayer.COLUMN_BYTES];
        byte[] otherLight = new byte[ExDataLayer.COLUMN_BYTES];

        int yEnd = ChunkLight.HEIGHT;
        if (sky) {
            // At and above the highest column, both sides are open sky (15) and neither can rise.
            int top = 0;
            for (int i = 0; i < 16; i++) {
                int index = dx != 0 ? (i << 4 | edge) : (edge << 4 | i);
                int otherIndex = dx != 0 ? (i << 4 | otherEdge) : (otherEdge << 4 | i);
                top = Math.max(top, this.heightMap[index] & 0xFF);
                top = Math.max(top, other.heightMap[otherIndex] & 0xFF);
            }
            yEnd = top;
        }

        int y0 = ChunkLight.HEIGHT;
        int y1 = -1;
        int otherY0 = ChunkLight.HEIGHT;
        int otherY1 = -1;
        // A column's light is 64 bytes in a row. Where both sides' bytes are equal, both blocks
        // in each pair have the same light and neither can rise, so only differing bytes are read.
        int bytes = (yEnd + 1) >> 1;
        for (int i = 0; i < 16; i++) {
            int x = dx != 0 ? edge : i;
            int z = dx != 0 ? i : edge;
            int otherX = dx != 0 ? otherEdge : i;
            int otherZ = dx != 0 ? i : otherEdge;
            int column = x << 11 | z << 7;
            int otherColumn = otherX << 11 | otherZ << 7;
            lightLayer.ac$copyColumnBytes(x, z, light);
            otherLightLayer.ac$copyColumnBytes(otherX, otherZ, otherLight);
            int pos = 0;
            while (pos < bytes) {
                int mismatch = Arrays.mismatch(light, pos, bytes, otherLight, pos, bytes);
                if (mismatch < 0) {
                    break;
                }
                pos += mismatch;
                for (int y = pos << 1; y < Math.min((pos << 1) + 2, yEnd); y++) {
                    int a = ChunkLight.getNibble(light, y);
                    int b = ChunkLight.getNibble(otherLight, y);
                    if (b - ChunkLight.opacity(this.blocks[column + y]) > a) {
                        y0 = Math.min(y0, y);
                        y1 = Math.max(y1, y);
                    }
                    if (a - ChunkLight.opacity(other.blocks[otherColumn + y]) > b) {
                        otherY0 = Math.min(otherY0, y);
                        otherY1 = Math.max(otherY1, y);
                    }
                }
                pos++;
            }
        }

        int bx = this.x << 4;
        int bz = this.z << 4;
        if (dx != 0) {
            int wx = bx + edge;
            if (y0 <= y1) {
                this.level.updateLight(layer, wx, y0, bz, wx, y1, bz + 15);
            }
            if (otherY0 <= otherY1) {
                this.level.updateLight(layer, wx + dx, otherY0, bz, wx + dx, otherY1, bz + 15);
            }
        }
        else {
            int wz = bz + edge;
            if (y0 <= y1) {
                this.level.updateLight(layer, bx, y0, wz, bx + 15, y1, wz);
            }
            if (otherY0 <= otherY1) {
                this.level.updateLight(layer, bx, otherY0, wz + dz, bx + 15, otherY1, wz + dz);
            }
        }
    }

    /**
     * Skips {@code lightGap} while the chunk is not loaded. It reads the height of a neighbouring
     * column from the level, which can be in another chunk, and world generation may run on a
     * worker thread that must not touch the level. {@link #ac$finishLight} covers what it would do.
     */
    @Inject(
        method = "lightGap",
        at = @At("HEAD"),
        cancellable = true
    )
    private void skipLightGapBeforeLoad(int x, int z, int height, CallbackInfo ci) {
        if (!this.loaded) {
            ci.cancel();
        }
    }

    @Override
    public void ac$upgradeFromVersion0() {
        // First, because a very wide door can load more chunks, and each looks for chunks to upgrade.
        this.acVersion = ExWorldProperties.AC_VERSION_CURRENT;
        for (int i = 0; i < this.blocks.length; i++) {
            int x = (this.x << 4) + (i >> 11);
            int z = (this.z << 4) + (i >> 7 & 15);
            AC_Blocks.upgradeDoorMetadataTile(this.level, x, i & 127, z, ExChunk.widenByte(this.blocks[i]));
        }
    }

    /** Only the light hash: a block change marks its chunk unsaved in {@link #ac$setTileAndData}. */
    @Redirect(
        method = {"recalcHeightmap", "lightGap", "recalcHeight"},
        at = @At(
            value = "FIELD",
            target = "Lnet/minecraft/world/level/chunk/LevelChunk;unsaved:Z"
        )
    )
    private void updateHashInsteadOfUnsaved(LevelChunk instance, boolean value) {
        this.updateLightHash();
    }

    /**
     * Light from a block near a border also changes the neighbouring chunk. If that chunk isn't saved
     * too, it loads with its old light, and the border check on load doesn't find every difference.
     */
    @Redirect(
        method = "setBrightness",
        at = @At(
            value = "FIELD",
            target = "Lnet/minecraft/world/level/chunk/LevelChunk;unsaved:Z"
        )
    )
    private void markLightUnsaved(LevelChunk instance, boolean value) {
        this.updateLightHash();
        this.markUnsaved();
    }

    @Redirect(
        method = "recalcHeight",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;updateLight(Lnet/minecraft/world/level/LightLayer;IIIIII)V"
        )
    )
    private void loadAwareUpdateLight(Level instance, LightLayer type, int x0, int y0, int z0, int x1, int y1, int z1) {
        if (this.loaded) {
            // TODO: move behind configurable flag
            //if (Thread.currentThread() != ACMainThread.MAIN_THREAD) {
            //    throw new AssertionError();
            //}
            instance.updateLight(type, x0, y0, z0, x1, y1, z1);
        }
        else {
            this.recordLightUpdate(type, x0, y0, z0, x1, y1, z1);
        }
    }

    @Unique
    private void recordLightUpdate(LightLayer type, int x0, int y0, int z0, int x1, int y1, int z1) {
        // TODO: optimize lightGaps to do batched call?
        int n = Math.min(5, this.worldGenLight.size());
        for (int i = 0; i < n; i++) {
            LightUpdate update = this.worldGenLight.get(this.worldGenLight.size() - i - 1);
            if (update.type == type && update.expandToContain(x0, y0, z0, x1, y1, z1)) {
                return;
            }
        }
        this.worldGenLight.add(new LightUpdate(type, x0, y0, z0, x1, y1, z1));
    }

    @Overwrite
    public boolean setTileAndData(int x, int y, int z, int id, int meta) {
        return this.ac$setTileAndData(x, y, z, id, meta, true);
    }

    @Override
    public boolean ac$setTileAndData(int x, int y, int z, int id, int meta, boolean dropItems) {
        int prevId = this.getTile(x, y, z);
        int prevMeta = this.getData(x, y, z);
        if (prevId == id && prevMeta == meta) {
            // TODO: expose flag that recreates TileEntity here?
            return false;
        }

        AC_UndoStack undoStack = ((ExWorld) this.level).getUndoStack();
        if (undoStack.isRecording()) {
            this.recordChange(x, y, z, prevId, prevMeta, id, meta, undoStack);
        }

        int newId = id & 0xff;
        this.blocks[x << 11 | z << 7 | y] = ExChunk.narrowByte(newId);
        this.clearAirSection(y, newId);

        int bX = (this.x << 4) + x;
        int bZ = (this.z << 4) + z;
        if (prevId != 0 && !this.level.isClientSide) {
            // Tiles that update their neighbours would remove themselves again and again if they still found their id.
            // Levers, buttons, plates and piston heads read the old metadata to know which way they faced.
            ((ExBlock) Tile.tiles[prevId]).ac$onRemove(this.level, bX, y, bZ, dropItems);
        }
        this.data.set(x, y, z, meta);

        int height = this.heightMap[z << 4 | x] & 0xff;
        if (this.lightPending) {
            // Light is computed in full by ac$finishLight; world generation still reads the heightmap.
            if (Tile.lightBlock[newId] != 0) {
                if (y >= height) {
                    this.recalcHeightOnly(x, y + 1, z);
                }
            }
            else if (y == height - 1) {
                this.recalcHeightOnly(x, y, z);
            }
        }
        else {
            if (Tile.lightBlock[newId] != 0) {
                if (y >= height) {
                    this.recalcHeight(x, y + 1, z);
                }
            }
            else if (y == height - 1) {
                this.recalcHeight(x, y, z);
            }
            this.loadAwareUpdateLight(this.level, LightLayer.SKY, bX, y, bZ, bX, y, bZ);
            this.loadAwareUpdateLight(this.level, LightLayer.BLOCK, bX, y, bZ, bX, y, bZ);
            this.lightGaps(x, z);
        }

        if (id != 0 && !this.level.isClientSide) {
            Tile.tiles[id].onPlace(this.level, bX, y, bZ);
        }

        if (ACMod.chunkIsNotPopulating) {
            this.markUnsaved();
        }
        return true;
    }

    /**
     * The heightmap part of {@code recalcHeight}: no light, no render or light updates, and no
     * {@code minHeight}, which nothing reads.
     */
    @Unique
    private void recalcHeightOnly(int x, int y, int z) {
        int index = z << 4 | x;
        int prev = this.heightMap[index] & 0xFF;
        int height = Math.max(y, prev);
        int column = x << 11 | z << 7;
        while (height > 0 && Tile.lightBlock[this.blocks[column + height - 1] & 0xFF] == 0) {
            height--;
        }
        this.heightMap[index] = (byte) height;
    }

    @Overwrite
    public boolean setTile(int x, int y, int z, int id) {
        return this.setTileAndData(x, y, z, id, 0);
    }

    @Overwrite
    public void setData(int x, int y, int z, int newMeta) {
        // TODO: record block regions
        AC_UndoStack undoStack = ((ExWorld) this.level).getUndoStack();
        if (undoStack.isRecording()) {
            int id = this.getTile(x, y, z);
            int prevMeta = this.getData(x, y, z);
            this.recordChange(x, y, z, id, prevMeta, id, newMeta, undoStack);
        }

        this.data.set(x, y, z, newMeta);
        if (ACMod.chunkIsNotPopulating) {
            this.markUnsaved();
        }
    }

    /**
     * Multiplayer block data from the server (vanilla's layout and result), with meta and light
     * written through the layers instead of into their arrays.
     */
    @Overwrite
    public int setBlocksAndData(byte[] chunkData, int x0, int y0, int z0, int x1, int y1, int z1, int size) {
        for (int x = x0; x < x1; x++) {
            for (int z = z0; z < z1; z++) {
                System.arraycopy(chunkData, size, this.blocks, x << 11 | z << 7 | y0, y1 - y0);
                size += y1 - y0;
            }
        }
        for (int y = y0; y < y1; y++) {
            this.clearAirSection(y, -1);
        }
        this.recalcHeightmapOnly();

        size = setLayerColumns(this.data, chunkData, size, x0, y0, z0, x1, y1, z1);
        size = setLayerColumns(this.blockLight, chunkData, size, x0, y0, z0, x1, y1, z1);
        return setLayerColumns(this.skyLight, chunkData, size, x0, y0, z0, x1, y1, z1);
    }

    @Unique
    private static int setLayerColumns(
        DataLayer layer, byte[] chunkData, int size, int x0, int y0, int z0, int x1, int y1, int z1
    ) {
        var exLayer = (ExDataLayer) layer;
        byte[] flat = new byte[ExDataLayer.FLAT_BYTES];
        exLayer.ac$copyFlat(flat);
        int bytes = (y1 - y0) / 2;
        for (int x = x0; x < x1; x++) {
            for (int z = z0; z < z1; z++) {
                System.arraycopy(chunkData, size, flat, (x << 11 | z << 7 | y0) >> 1, bytes);
                size += bytes;
            }
        }
        exLayer.ac$setFlat(flat);
        return size;
    }

    @Unique
    private void recordChange(
        int x,
        int y,
        int z,
        int prevTile,
        int prevMeta,
        int newTile,
        int newMeta,
        AC_UndoStack stack
    ) {
        TileEntity entity = this.ac$tryGetTileEntity(x, y, z, null);
        CompoundTag prevNbt = null;
        if (entity != null) {
            prevNbt = new CompoundTag();
            entity.save(prevNbt);
        }

        int bX = x + (this.x << 4);
        int bZ = z + (this.z << 4);

        var action = new AC_BlockEditAction(bX, y, bZ, prevTile, prevMeta, prevNbt, newTile, newMeta, null);
        stack.recordAction(action);
    }

    @WrapWithCondition(
        method = "addEntity",
        at = @At(
            value = "FIELD",
            target = "Lnet/minecraft/world/level/chunk/LevelChunk;lastSaveHadEntities:Z"
        )
    )
    private boolean guardWrite_field969(LevelChunk instance, boolean value, @Local(argsOnly = true) Entity var1) {
        return !(var1 instanceof Player);
    }

    @Overwrite
    public void setTileEntity(int x, int y, int z, TileEntity entity) {
        int eX = (this.x << 4) + x;
        int eZ = (this.z << 4) + z;

        entity.level = this.level;
        entity.x = eX;
        entity.y = y;
        entity.z = eZ;

        int id = this.getTile(x, y, z);
        if (!Tile.isEntityTile[id]) {
            logUnexpectedTileEntityError(eX, y, eZ, id, entity);
            return;
        }
        entity.clearRemoved();
        this.ac$tileEntities().put(this.ac$tileEntityKey(eX, y, eZ), entity);
    }

    @Unique
    private static void logUnexpectedTileEntityError(int x, int y, int z, int id, @Nullable TileEntity entity) {
        Tile tile = Tile.tiles[id];
        String tName = tile != null ? tile.getName() : "<null>";
        String eName = entity != null ? ((ExBlockEntity) entity).getClassName() : "<null>";
        ACMod.LOGGER.error("Unexpected {} (#{}) for entity {} at XYZ {} {} {}", tName, id, eName, x, y, z);
    }

    @Unique
    private void initTemperatureMap() {
        var source = (ExBiomeSource) this.level.getBiomeSource();
        this.temperatures = source.getTemperatureBlockF16(this.temperatures, this.x * 16, this.z * 16, 16, 16);
    }

    @Redirect(
        method = "unload",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/level/tile/entity/TileEntity;setRemoved()V"
        )
    )
    private void killOnSave(TileEntity instance) {
        ((ExBlockEntity) instance).setKilledFromSaving(true);
        instance.setRemoved();
    }

    @Override
    public boolean setBlockIDWithMetadataTemp(int x, int y, int z, int id, int meta) {
        this.blocks[x << 11 | z << 7 | y] = ExChunk.narrowByte(id);
        this.clearAirSection(y, id & 0xff);
        this.data.set(x, y, z, meta);
        return true;
    }

    @Unique
    public @Override Int2ObjectMap<TileEntity> ac$tileEntities() {
        return (Int2ObjectMap<TileEntity>) this.tileEntities;
    }

    @Unique
    public @Override int ac$tileEntityKey(int x, int y, int z) {
        return ExChunk.ac$tileEntityKey(x, y, z, this.x, this.z);
    }

    public @Override <E extends TileEntity> E ac$tryGetTileEntity(int x, int y, int z, @Nullable Class<E> type) {
        var entity = this.ac$tileEntities().get(this.ac$tileEntityKey(x, y, z));
        if (type == null) {
            //noinspection unchecked
            return (E) entity;
        }
        return type.isInstance(entity) ? type.cast(entity) : null;
    }

    public @Override <E extends TileEntity> E ac$getTileEntity(int x, int y, int z, @Nullable Class<E> type) {
        int eX = x + (this.x << 4);
        int eZ = z + (this.z << 4);
        int key = this.ac$tileEntityKey(eX, y, eZ);
        Int2ObjectMap<TileEntity> map = this.ac$tileEntities();

        TileEntity entity = map.get(key);
        if (entity == null || (type != null && !type.isInstance(entity))) {
            int id = this.getTile(x, y, z);
            // Asking for a tile without an entity is fine; pistons do it for each tile they push.
            if (entity != null) {
                logUnexpectedTileEntityError(eX, y, eZ, id, entity);
            }
            if (!Tile.isEntityTile[id]) {
                return null;
            }

            Tile.tiles[id].onPlace(this.level, eX, y, eZ);
            entity = map.get(key);
            if (type != null && !type.isInstance(entity)) {
                // The caller expects another tile than the one that is here.
                return null;
            }
        }

        if (entity != null && entity.isRemoved()) {
            map.remove(key);
            return null;
        }
        //noinspection unchecked
        return (E) entity;
    }

    @Overwrite
    public TileEntity getTileEntity(int x, int y, int z) {
        return this.ac$getTileEntity(x, y, z, null);
    }

    @Overwrite
    public void removeTileEntity(int x, int y, int z) {
        if (!this.loaded) {
            return;
        }
        TileEntity entity = this.ac$tileEntities().remove(this.ac$tileEntityKey(x, y, z));
        if (entity != null) {
            entity.setRemoved();
        }
    }

    public @Override AC_TriggerManager getTriggerManager() {
        return ((ExWorld) this.level).getTriggerManager();
    }

    public @Override void getTileColumn(ByteBuffer buffer, int x, int y0, int z, int y1) {
        // Fill the entire requested range with values; out of bounds is zero.
        if (y0 < 0) {
            BufferUtil.repeatZero(buffer, -y0);
            y0 = 0;
        }
        buffer.put(this.blocks, (x << 11 | z << 7) + y0, Math.min(y1, 128) - y0);
        if (y1 > 128) {
            BufferUtil.repeatZero(buffer, y1 - 128);
        }
    }

    public @Override void getDataColumn(DataType type, NibbleBuffer buffer, int x, int y0, int z, int y1) {
        // Fill the entire requested range with values; out of bounds is zero, except sky light
        // above the world, which is open sky (15), as in Region.getRawBrightness.
        if (y0 < 0) {
            buffer.repeat(0, -y0);
            y0 = 0;
        }
        DataLayer layer = switch (type) {
            case BLOCK_META -> this.data;
            case BLOCK_LIGHT -> this.blockLight;
            case SKY_LIGHT -> this.skyLight;
        };
        ((ExDataLayer) layer).ac$copyColumn(x, z, y0, Math.min(y1, 128) - y0, buffer);
        if (y1 > 128) {
            int above = type == DataType.SKY_LIGHT ? 15 : 0;
            buffer.repeat(above, y1 - 128);
        }
    }

    @Override
    public float getTemperatureValue(int x, int z) {
        if (this.temperatures == null) {
            this.initTemperatureMap();
        }
        return Float.float16ToFloat(this.temperatures[z << 4 | x]);
    }

    @Override
    public void setTemperatureValue(int x, int z, float value) {
        if (this.temperatures == null) {
            this.initTemperatureMap();
        }
        this.temperatures[z << 4 | x] = Float.floatToFloat16(value);
    }

    @Override
    public long getLastUpdated() {
        return this.lastUpdated;
    }

    @Override
    public void setLastUpdated(long value) {
        this.lastUpdated = value;
    }

    @Override
    public int ac$lastUsedTick() {
        return this.lastUsedTick;
    }

    @Override
    public void ac$setLastUsedTick(int tick) {
        this.lastUsedTick = tick;
    }

    @Override
    public int getLightUpdateHash(int x, int y, int z) {
        int hash = this.lightHash;
        hash = (7302013 * hash) + x;
        hash = (7302013 * hash) + y;
        hash = (7302013 * hash) + z;

        // Not needed (until lightmaps); chunk updates affect this.lightHash
        //hash = (7302013 * hash) + this.level.skyDarken * 1430287;

        return hash;
    }

    @Override
    public void ac$findAirSections() {
        this.airSections = (byte) AirSections.find(this.blocks);
    }

    @Override
    public boolean ac$isSectionAir(int s) {
        return (this.airSections & (1 << s)) != 0;
    }

    /** Clears the air flag of the section holding height {@code y}, unless {@code id} is air. */
    @Unique
    private void clearAirSection(int y, int id) {
        if (id != 0) {
            this.airSections &= (byte) ~(1 << (y >> 4));
        }
    }

    @Override
    public void updateLightHash() {
        this.lightHash += 1;
    }

    @Override
    public int getAcVersion() {
        return acVersion;
    }

    @Override
    public void setAcVersion(int acVersion) {
        this.acVersion = acVersion;
    }
}
