package dev.adventurecraft.awakening.extension.client.render;

import net.minecraft.client.renderer.ItemInHandRenderer;

public interface ExGameRenderer {

    ItemInHandRenderer getOffHandItemRenderer();

    /**
     * Eye depth beyond which terrain is all fog in this frame, or {@link Float#POSITIVE_INFINITY}
     * when the fog has no such end (the exponential fog of water, lava and thick fog).
     */
    float ac$getTerrainFogEnd();

    /** Like {@link #ac$getTerrainFogEnd()}, for the sky pass of this frame. */
    float ac$getSkyFogEnd();
}
