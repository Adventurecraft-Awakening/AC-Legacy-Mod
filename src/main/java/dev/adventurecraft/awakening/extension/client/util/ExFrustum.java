package dev.adventurecraft.awakening.extension.client.util;

public interface ExFrustum {

    /** {@link #classifyBox}: every corner is outside one plane, as {@code cubeInFrustum} decides. */
    int OUTSIDE = 0;
    /** {@link #classifyBox}: neither outside nor inside. */
    int PARTIAL = 1;
    /** {@link #classifyBox}: every corner is strictly inside all 6 planes. */
    int INSIDE = 2;

    /**
     * Returns {@link #OUTSIDE}, {@link #PARTIAL} or {@link #INSIDE}. Every box within an inside box
     * passes {@code cubeInFrustum} and {@link #isBoxInFrustumFully}.
     */
    int classifyBox(double minX, double minY, double minZ, double maxX, double maxY, double maxZ);

    boolean isBoxInFrustumFully(double minX, double minY, double minZ, double maxX, double maxY, double maxZ);

    /** Whether every point of the box is further than {@code depth} in front of the near plane. */
    boolean isBoxBeyondDepth(double minX, double minY, double minZ, double maxX, double maxY, double maxZ, double depth);

    /** Whether no point of the box is further than {@code depth} in front of the near plane. */
    boolean isBoxWithinDepth(double minX, double minY, double minZ, double maxX, double maxY, double maxZ, double depth);
}
