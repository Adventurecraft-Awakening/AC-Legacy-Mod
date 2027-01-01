package dev.adventurecraft.awakening.extension.world;

import dev.adventurecraft.awakening.common.*;
import dev.adventurecraft.awakening.image.ImageBuffer;
import dev.adventurecraft.awakening.script.Script;
import dev.adventurecraft.awakening.util.UnsafeUtil;
import dev.adventurecraft.awakening.world.AC_LevelSource;
import dev.adventurecraft.awakening.world.BlockPos;
import dev.adventurecraft.awakening.world.level.LevelHeightAccessor;
import net.minecraft.util.ProgressListener;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.TickNextTickData;
import net.minecraft.world.level.chunk.ChunkPos;
import net.minecraft.world.level.dimension.Dimension;
import net.minecraft.world.level.storage.LevelIO;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.mozilla.javascript.Scriptable;

import java.io.File;
import java.util.ArrayList;

public interface ExWorld extends AC_LevelSource, LevelHeightAccessor {

    void initWorld(
        String mapName,
        LevelIO dimData,
        String saveName,
        long seed,
        Dimension dimension,
        @Nullable WorldGenProperties worldGenProps,
        ProgressListener progressListener
    );

    ImageBuffer loadMapTexture(String name);

    void loadBrightness();

    void loadMapTextures();

    void loadMapMusic();

    void ac$preTick();

    HitResult rayTraceBlocks2(
        Vec3 pointA,
        Vec3 pointB,
        boolean blockCollidableFlag,
        boolean useCollisionShapes,
        boolean collideWithClip
    );

    HitResult rayTraceBlocksCore(
        Vec3 pointA,
        Vec3 pointB,
        boolean blockCollidableFlag,
        boolean useCollisionShapes,
        boolean collideWithClip
    );

    void recordRayDebugList(double aX, double aY, double aZ, double bX, double bY, double bZ, HitResult hit);

    boolean outOfBounds(int x, int z);

    default boolean isOutsideSpawnableHeight(int y) {
        return y < -20000000 || y >= 20000000;
    }

    default boolean isInWorldBounds(int x, int y, int z) {
        return !this.isOutsideSpawnableHeight(y) && !this.outOfBounds(x, z);
    }

    default boolean isInWorldBounds(BlockPos pos) {
        return this.isInWorldBounds(pos.x(), pos.y(), pos.z());
    }

    boolean ac$hasChunk(int x, int z);

    /** Light updates waiting in the queue. */
    int ac$getLightUpdateCount();

    /** Times the light update queue overflowed and was dropped. */
    int ac$getLightUpdateDrops();

    default boolean hasChunk(ChunkPos pos) {
        return this.ac$hasChunk(pos.x, pos.z);
    }

    // TODO: get rid of this method
    @Deprecated
    boolean setBlockAndMetadataTemp(int x, int y, int z, int id, int meta);

    boolean ac$setTileAndDataNoUpdate(int x, int y, int z, int id, int meta, boolean dropItems);

    float getLightValue(int x, int y, int z);

    int getLightUpdateHash(int x, int y, int z);

    void ac$addToTickNextTick(int x, int y, int z, int tileId, int delay, int radius);

    boolean cancelBlockUpdate(TickNextTickData entry);

    Entity getEntityByID(int id);

    float getFogStart(float var1, float var2);

    float getFogEnd(float var1, float var2);

    float getTemperatureValue(int x, int z);

    void setTemperatureValue(int x, int z, float value);

    void resetCoordOrder();

    File getLevelDir();

    /** The save's folder, or null on a server or without a save. */
    @Nullable File getSaveDir();

    float getTimeOfDay();

    void setTimeOfDay(long value);

    float getSpawnYaw();

    void setSpawnYaw(float value);

    AC_UndoStack getUndoStack();

    /** The name of a file in the music or sound folder of a map, such as "music.cave" for "Cave.ogg". */
    static String getSoundName(String folder, String fileName) {
        return folder + "." + fileName.toLowerCase().replace(".ogg", "");
    }

    ArrayList<String> getMusicList();

    ArrayList<String> getSoundList();

    Script getScript();

    /** Sets the difficulty of this map or save, instead of the options of the player. */
    void ac$setDifficulty(int value);

    AC_JScriptHandler getScriptHandler();

    AC_MusicScripts getMusicScripts();

    Scriptable getScope();

    ArrayList<CollisionList> getCollisionDebugLists();

    ArrayList<RayDebugList> getRayDebugLists();

    static Level createWorld(
        String mapName,
        LevelIO dimData,
        String saveName,
        long seed,
        Dimension dimension,
        @Nullable WorldGenProperties worldGenProps,
        ProgressListener progressListener
    ) {
        var world = UnsafeUtil.allocateInstance(Level.class);
        ((ExWorld) world).initWorld(mapName, dimData, saveName, seed, dimension, worldGenProps, progressListener);
        return world;
    }

    static Level createWorld(
        String mapName,
        LevelIO dimData,
        String saveName,
        long seed,
        ProgressListener progressListener
    ) {
        return createWorld(mapName, dimData, saveName, seed, null, null, progressListener);
    }

    static Level createWorld(LevelIO dimData, String saveName, long seed, ProgressListener progressListener) {
        return createWorld(null, dimData, saveName, seed, null, null, progressListener);
    }
}
