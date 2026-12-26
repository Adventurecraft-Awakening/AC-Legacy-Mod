package dev.adventurecraft.awakening.extension;

import dev.adventurecraft.awakening.client.renderer.RenderSectionTree;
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

    /**
     * Returns whether a chunk whose build threw should be marked dirty to be built again. It should not if
     * a newer build was already started, the chunk was reset (moved or deleted) after the build started, or
     * the last few builds in a row failed too: that chunk stays as it is until a block change dirties it.
     */
    boolean ac$retryFailedBuild(int build);

    /**
     * If the section has been all air since its chunk was loaded, builds it as empty without
     * reading or meshing it, clears {@code dirty} and returns true; else does nothing and returns
     * false. An older build still in flight is dropped when it finishes. Main thread only.
     */
    boolean ac$buildIfAir();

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

    /** Sets what {@code cull} would have, for a section whose box is wholly in the frustum. */
    void ac$setInFrustumFully(boolean value);

    /** The box holding this section, told when the section may have become empty or non-empty. */
    void ac$setRenderBox(@Nullable RenderSectionTree.Box box);

    @Nullable
    List<ChunkMesh> getRenderList(int layer);
}
