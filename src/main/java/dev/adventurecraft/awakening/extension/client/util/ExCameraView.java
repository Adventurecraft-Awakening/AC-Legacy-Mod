package dev.adventurecraft.awakening.extension.client.util;

import net.minecraft.world.phys.AABB;

public interface ExCameraView {

    boolean isBoundingBoxInFrustumFully(AABB var1);

    /** Whether every point of the box is further than {@code depth} in front of the near plane. */
    boolean isBoundingBoxBeyondDepth(AABB box, double depth);
}
