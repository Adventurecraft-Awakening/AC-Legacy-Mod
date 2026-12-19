package dev.adventurecraft.awakening.extension.client.util;

import net.minecraft.world.phys.AABB;

public interface ExCameraView {

    boolean isBoundingBoxInFrustumFully(AABB var1);

    /** {@link ExFrustum#classifyBox} for a box in world block coordinates. */
    int classifyBox(long minX, long minY, long minZ, long maxX, long maxY, long maxZ);

    /** {@link #isBoundingBoxBeyondDepth} for a box in world block coordinates. */
    boolean isBoxBeyondDepth(long minX, long minY, long minZ, long maxX, long maxY, long maxZ, double depth);

    /** {@link ExFrustum#isBoxWithinDepth} for a box in world block coordinates. */
    boolean isBoxWithinDepth(long minX, long minY, long minZ, long maxX, long maxY, long maxZ, double depth);

    /** Whether every point of the box is further than {@code depth} in front of the near plane. */
    boolean isBoundingBoxBeyondDepth(AABB box, double depth);
}
