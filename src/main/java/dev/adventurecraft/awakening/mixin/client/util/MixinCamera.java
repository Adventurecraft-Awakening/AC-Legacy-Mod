package dev.adventurecraft.awakening.mixin.client.util;

import dev.adventurecraft.awakening.extension.client.util.ExCameraView;
import dev.adventurecraft.awakening.extension.client.util.ExFrustum;
import net.minecraft.client.renderer.culling.FrustumCuller;
import net.minecraft.client.renderer.culling.FrustumData;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(FrustumCuller.class)
public abstract class MixinCamera implements ExCameraView {

    @Shadow
    private FrustumData frustum;
    @Shadow
    private double xOff;
    @Shadow
    private double yOff;
    @Shadow
    private double zOff;

    public boolean isBoxInFrustumFully(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
        return ((ExFrustum) this.frustum).isBoxInFrustumFully(minX - this.xOff, minY - this.yOff, minZ - this.zOff, maxX - this.xOff, maxY - this.yOff, maxZ - this.zOff);
    }

    @Override
    public boolean isBoundingBoxInFrustumFully(AABB var1) {
        return this.isBoxInFrustumFully(var1.x0, var1.y0, var1.z0, var1.x1, var1.y1, var1.z1);
    }

    @Override
    public int classifyBox(long minX, long minY, long minZ, long maxX, long maxY, long maxZ) {
        return ((ExFrustum) this.frustum).classifyBox(
            minX - this.xOff, minY - this.yOff, minZ - this.zOff,
            maxX - this.xOff, maxY - this.yOff, maxZ - this.zOff
        );
    }

    @Override
    public boolean isBoxWithinDepth(long minX, long minY, long minZ, long maxX, long maxY, long maxZ, double depth) {
        return ((ExFrustum) this.frustum).isBoxWithinDepth(
            minX - this.xOff, minY - this.yOff, minZ - this.zOff,
            maxX - this.xOff, maxY - this.yOff, maxZ - this.zOff,
            depth
        );
    }

    @Override
    public boolean isBoxBeyondDepth(long minX, long minY, long minZ, long maxX, long maxY, long maxZ, double depth) {
        return ((ExFrustum) this.frustum).isBoxBeyondDepth(
            minX - this.xOff, minY - this.yOff, minZ - this.zOff,
            maxX - this.xOff, maxY - this.yOff, maxZ - this.zOff,
            depth
        );
    }

    @Override
    public boolean isBoundingBoxBeyondDepth(AABB box, double depth) {
        return ((ExFrustum) this.frustum).isBoxBeyondDepth(
            box.x0 - this.xOff, box.y0 - this.yOff, box.z0 - this.zOff,
            box.x1 - this.xOff, box.y1 - this.yOff, box.z1 - this.zOff,
            depth
        );
    }
}
