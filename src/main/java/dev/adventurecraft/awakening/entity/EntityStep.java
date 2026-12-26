package dev.adventurecraft.awakening.entity;

public final class EntityStep {

    /**
     * Limits the offset that smooths a step up to the height that was climbed.
     * <p>
     * Vanilla takes how far the feet are into their block. That equals the height climbed
     * only when the step starts at the bottom of the block; from a slab to soul sand
     * it is 0.875 for a climb of 0.375, which puts the entity below the slab.
     *
     * @param offset  How far the feet are into their block after the step.
     * @param climbed The height between the ground and the feet after the step.
     */
    public static double limitOffset(double offset, double climbed) {
        // Under a low ceiling, a step can end below the ground. That is not a climb.
        if (climbed < 0.0) {
            return offset;
        }
        return Math.min(offset, climbed);
    }
}
