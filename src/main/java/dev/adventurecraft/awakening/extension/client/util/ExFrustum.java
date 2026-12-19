package dev.adventurecraft.awakening.extension.client.util;

public interface ExFrustum {

    boolean isBoxInFrustumFully(double minX, double minY, double minZ, double maxX, double maxY, double maxZ);

    /** Whether every point of the box is further than {@code depth} in front of the near plane. */
    boolean isBoxBeyondDepth(double minX, double minY, double minZ, double maxX, double maxY, double maxZ, double depth);
}
