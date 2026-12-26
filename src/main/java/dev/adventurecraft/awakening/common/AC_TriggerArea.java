package dev.adventurecraft.awakening.common;

import dev.adventurecraft.awakening.layout.IntBox;
import dev.adventurecraft.awakening.math.IntVec3;
import dev.adventurecraft.awakening.util.HashCode;
import dev.adventurecraft.awakening.world.BlockPos;
import net.minecraft.nbt.CompoundTag;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public final class AC_TriggerArea {

    public final BlockPos min;
    public final BlockPos max;

    public AC_TriggerArea(@NotNull BlockPos min, @NotNull BlockPos max) {
        this.min = min.freeze();
        this.max = max.freeze();
    }

    public AC_TriggerArea(@NotNull BlockPos value) {
        BlockPos f = value.freeze();
        this(f, f);
    }

    public boolean isPointInside(int x, int y, int z) {
        return BlockPos.contains( x, y, z, this.min, this.max);
    }

    public boolean isPointInside(IntVec3 vec) {
        return this.isPointInside(vec.x(), vec.y(), vec.z());
    }

    /** Whether any block of the area, whose max is inclusive, is in the box, whose end is exclusive. */
    public boolean intersects(IntBox box) {
        return this.min.x() < box.x1 && this.max.x() >= box.x0
            && this.min.y() < box.y1 && this.max.y() >= box.y0
            && this.min.z() < box.z1 && this.max.z() >= box.z0;
    }

    public @Override boolean equals(@Nullable Object o) {
        if (o instanceof AC_TriggerArea area) {
            return this.min.equals(area.min) && this.max.equals(area.max);
        }
        return false;
    }

    public @Override int hashCode() {
        return HashCode.combine(this.min.hashCode(), this.max.hashCode());
    }

    public @Override String toString() {
        return "{" + "min=" + this.min + ", max=" + this.max + '}';
    }

    public CompoundTag getTagCompound() {
        var tag = new CompoundTag();
        tag.putInt("minX", this.min.x());
        tag.putInt("minY", this.min.y());
        tag.putInt("minZ", this.min.z());
        tag.putInt("maxX", this.max.x());
        tag.putInt("maxY", this.max.y());
        tag.putInt("maxZ", this.max.z());
        return tag;
    }

    public static AC_TriggerArea getFromTagCompound(CompoundTag tag) {
        var min = new BlockPos(tag.getInt("minX"), tag.getInt("minY"), tag.getInt("minZ"));
        var max = new BlockPos(tag.getInt("maxX"), tag.getInt("maxY"), tag.getInt("maxZ"));
        return new AC_TriggerArea(min, max);
    }
}
