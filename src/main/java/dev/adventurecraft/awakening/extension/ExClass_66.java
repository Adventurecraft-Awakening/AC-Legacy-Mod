package dev.adventurecraft.awakening.extension;

import dev.adventurecraft.awakening.client.renderer.ChunkBuilder;
import dev.adventurecraft.awakening.client.renderer.ChunkMesh;
import net.minecraft.client.renderer.Tesselator;

import javax.annotation.Nullable;
import java.util.List;

public interface ExClass_66 {

    void ac$renderQueryBox(Tesselator ts, double x, double y, double z);

    void ac$rebuild(ChunkBuilder builder);

    /** Numbers a new mesh build of this chunk; pass the result to {@link #ac$acceptBuild} when it finishes. */
    int ac$startBuild();

    /**
     * Returns whether the finished build may be submitted. It may not if a newer build was already
     * accepted, or if the chunk was reset (moved or deleted) after the build started.
     */
    boolean ac$acceptBuild(int build);

    void ac$readWorldData(ChunkBuilder builder);

    void ac$generateMesh(ChunkBuilder builder);

    void ac$submitMesh(ChunkBuilder builder);

    void setVisibleFromPosition(double x, double y, double z, boolean value);

    boolean isVisibleFromPosition();

    void isVisibleFromPosition(boolean value);

    double visibleFromX();

    double visibleFromY();

    double visibleFromZ();

    boolean isInFrustrumFully();

    @Nullable
    List<ChunkMesh> getRenderList(int layer);
}
