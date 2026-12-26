package dev.adventurecraft.awakening.extension.world.chunk;

import dev.adventurecraft.awakening.world.AC_LevelSource;
import dev.adventurecraft.awakening.world.level.chunk.SavedEntities;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import net.minecraft.world.level.tile.entity.TileEntity;

import javax.annotation.Nullable;

public interface ExChunk extends AC_LevelSource {

    Int2ObjectMap<TileEntity> ac$tileEntities();

    boolean ac$setTileAndData(int x, int y, int z, int id, int meta, boolean dropItems);

    boolean setBlockIDWithMetadataTemp(int x, int y, int z, int id, int meta);

    float getTemperatureValue(int x, int z);

    void setTemperatureValue(int x, int z, float value);

    long getLastUpdated();

    void setLastUpdated(long value);

    /** The chunk cache's tick count when the chunk was last put into or fetched from the cache. */
    int ac$lastUsedTick();

    void ac$setLastUsedTick(int tick);

    int getLightUpdateHash(int x, int y, int z);

    void updateLightHash();

    int getAcVersion();

    void setAcVersion(int version);

    /**
     * Brings blocks saved by an older AC version up to date. Until then the chunk keeps its old version,
     * also when saved. Called once all 8 neighbours are loaded, since doors can cross chunk borders.
     * Main thread only.
     */
    void ac$upgradeFromVersion0();

    int ac$tileEntityKey(int x, int y, int z);

    /** The chunk's entities read from disk that are not built; null for a chunk not read from disk. */
    @Nullable SavedEntities ac$savedEntities();

    void ac$setSavedEntities(SavedEntities entities);

    /** Whether world generation may still change this chunk, so its light is not kept up to date yet. */
    boolean ac$isLightPending();

    void ac$setLightPending(boolean pending);

    /**
     * Computes the chunk's sky and block light in full and queues light updates across its borders
     * with loaded neighbours. Called once world generation is done with the chunk. Main thread only.
     */
    void ac$finishLight();

    /**
     * Recomputes the chunk's sky and block light from its blocks, as {@link #ac$finishLight} does,
     * but without the light updates across its borders: follow with
     * {@link #ac$updateLightAcrossBorder} once the neighbours are relit too. Main thread only.
     */
    void ac$relight();

    /**
     * Queues light updates where light has to cross the border with the neighbour at
     * ({@code dx}, {@code dz}), if it is loaded and its light is finished. Both chunks' light must
     * hold no light from the other yet. Main thread only.
     */
    void ac$updateLightAcrossBorder(int dx, int dz);

    /**
     * Finds the sections that are all air, once, when the chunk is put in the cache. Writing any
     * other id into such a section clears its flag; nothing sets it again during play.
     */
    void ac$findAirSections();

    /** Whether section {@code s} (heights {@code 16s} to {@code 16s + 15}) has held only air since {@link #ac$findAirSections}. */
    boolean ac$isSectionAir(int s);

    static byte narrowByte(int id) {
        return (byte) (id & 0xff);
    }

    static int widenByte(byte id) {
        return id & 0xff;
    }

    static int ac$tileEntityKey(int x, int y, int z, int cX, int cZ) {
        int bX = (x - (cX << 4)) & 0xF;
        int bZ = (z - (cZ << 4)) & 0xF;
        int bY = y & 0xFF;
        return (bY << 8) | (bZ << 4) | bX;
    }
}
