package dev.adventurecraft.awakening.mixin.world;

import it.unimi.dsi.fastutil.HashCommon;
import net.minecraft.world.level.TickNextTickData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(TickNextTickData.class)
public abstract class MixinTickNextTickData {

    @Shadow public int x;
    @Shadow public int y;
    @Shadow public int z;
    @Shadow public int priority;

    /**
     * Vanilla's hash is {@code x * 2^25 + z * 2^15 + y * 2^8 + priority}: it keeps 7 bits of x and lets
     * z overflow into them, so positions 128 blocks apart in x hash the same. Those collisions turn
     * {@code Level.tickNextTickSet} bins into trees, which must search with {@code equals} because
     * this class implements the raw {@link Comparable}.
     */
    @Overwrite
    public int hashCode() {
        long pos = ((long) this.x << 38) ^ ((long) this.z << 12) ^ (this.y & 0xFFF);
        return HashCommon.long2int(HashCommon.mix(pos)) ^ this.priority;
    }
}
