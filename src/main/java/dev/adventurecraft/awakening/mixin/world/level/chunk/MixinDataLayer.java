package dev.adventurecraft.awakening.mixin.world.level.chunk;

import dev.adventurecraft.awakening.extension.world.level.chunk.ExDataLayer;
import dev.adventurecraft.awakening.util.NibbleBuffer;
import net.minecraft.world.level.chunk.DataLayer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

import java.util.Arrays;

@Mixin(DataLayer.class)
public abstract class MixinDataLayer implements ExDataLayer {

    @Shadow @Final public byte[] data;

    @Override
    public void ac$copyFlat(byte[] dst) {
        System.arraycopy(this.data, 0, dst, 0, FLAT_BYTES);
    }

    @Override
    public void ac$setFlat(byte[] src) {
        System.arraycopy(src, 0, this.data, 0, FLAT_BYTES);
    }

    @Override
    public void ac$fill(int value) {
        Arrays.fill(this.data, (byte) ((value & 15) * 0x11));
    }

    @Override
    public void ac$copyColumn(int x, int z, int y0, int n, NibbleBuffer dst) {
        dst.put(this.data, (x << 11 | z << 7) + y0, n);
    }

    @Override
    public void ac$copyColumnBytes(int x, int z, byte[] dst) {
        System.arraycopy(this.data, (x << 11 | z << 7) >> 1, dst, 0, COLUMN_BYTES);
    }

    @Override
    public long ac$bytes() {
        return this.data.length;
    }
}
