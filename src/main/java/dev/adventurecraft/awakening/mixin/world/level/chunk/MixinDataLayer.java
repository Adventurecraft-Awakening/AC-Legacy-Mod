package dev.adventurecraft.awakening.mixin.world.level.chunk;

import dev.adventurecraft.awakening.extension.world.level.chunk.ExDataLayer;
import dev.adventurecraft.awakening.util.NibbleBuffer;
import dev.adventurecraft.awakening.world.level.chunk.NibbleSections;
import net.minecraft.world.level.chunk.DataLayer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Arrays;
import java.util.Objects;

/**
 * Stores the layer per section of 16 heights ({@link NibbleSections}): one value where the whole
 * section has it, else 2,048 bytes. A uniform section expands on the first write of another
 * value, and becomes uniform again only when the whole layer is replaced ({@link #ac$setFlat}).
 * <p>
 * No static fields here: with a static initializer in a mixin, Mixin stopped merging that mixin's
 * instance field initializers (seen in {@code MixinChunk}).
 */
@Mixin(DataLayer.class)
public abstract class MixinDataLayer implements ExDataLayer {

    /** Null once constructed: the values are in {@link #sections}, so a reader of the array fails at once. */
    @Shadow @Final @Mutable public byte[] data;

    /** Per section, its values, or null where the section is one value, kept in {@link #uniform}. */
    @Unique private byte[][] sections;
    /** The value of each uniform section {@code s}, at bits {@code 4s}. */
    @Unique private int uniform;
    /** How many {@link #sections} are expanded, so that {@link #ac$bytes} needn't look. */
    @Unique private int expanded;

    @Inject(
        method = "<init>(I)V",
        at = @At("TAIL")
    )
    private void initEmpty(int size, CallbackInfo ci) {
        if (size != FLAT_BYTES * 2) {
            throw new IllegalArgumentException("a layer of " + size + " values; expected " + FLAT_BYTES * 2);
        }
        this.sections = new byte[NibbleSections.COUNT][];
        this.data = null;
    }

    @Inject(
        method = "<init>([B)V",
        at = @At("TAIL")
    )
    private void initFromFlat(byte[] flat, CallbackInfo ci) {
        this.sections = new byte[NibbleSections.COUNT][];
        if (flat != NO_DATA) {
            if (flat.length != FLAT_BYTES) {
                throw new IllegalArgumentException("a layer of " + flat.length + " bytes; expected " + FLAT_BYTES);
            }
            this.uniform = NibbleSections.fromFlat(flat, this.sections);
            this.expanded = NibbleSections.countExpanded(this.sections);
        }
        this.data = null;
    }

    /** Throws for y outside 0-127, where vanilla read or wrote a neighbouring column. */
    @Overwrite
    public int get(int x, int y, int z) {
        int s = y >> 4;
        byte[] section = this.sections[s];
        if (section == null) {
            return NibbleSections.uniformValue(this.uniform, s);
        }
        int i = x << 8 | z << 4 | (y & 15);
        return (section[i >> 1] >> ((i & 1) << 2)) & 15;
    }

    /** Throws for y outside 0-127, where vanilla read or wrote a neighbouring column. */
    @Overwrite
    public void set(int x, int y, int z, int value) {
        int s = y >> 4;
        byte[] section = this.sections[s];
        if (section == null) {
            int current = NibbleSections.uniformValue(this.uniform, s);
            if ((value & 15) == current) {
                return;
            }
            section = NibbleSections.expand(current);
            this.sections[s] = section;
            this.expanded++;
        }
        int i = x << 8 | z << 4 | (y & 15);
        int shift = (i & 1) << 2;
        int b = i >> 1;
        section[b] = (byte) ((section[b] & (0xF0 >> shift)) | ((value & 15) << shift));
    }

    /** Always true: vanilla's check is for a missing array, and the layer keeps none. */
    @Overwrite
    public boolean isValid() {
        return true;
    }

    @Override
    public void ac$copyFlat(byte[] dst) {
        NibbleSections.toFlat(this.sections, this.uniform, dst);
    }

    @Override
    public void ac$setFlat(byte[] src) {
        this.uniform = NibbleSections.fromFlat(src, this.sections);
        this.expanded = NibbleSections.countExpanded(this.sections);
    }

    @Override
    public void ac$fill(int value) {
        Arrays.fill(this.sections, null);
        this.uniform = NibbleSections.repeat(value);
        this.expanded = 0;
    }

    @Override
    public void ac$copyColumn(int x, int z, int y0, int n, NibbleBuffer dst) {
        int end = y0 + n;
        int y = y0;
        while (y < end) {
            int s = y >> 4;
            int count = Math.min(end, (s + 1) << 4) - y;
            byte[] section = this.sections[s];
            if (section == null) {
                dst.repeat(NibbleSections.uniformValue(this.uniform, s), count);
            }
            else {
                dst.put(section, (x << 8 | z << 4) + (y & 15), count);
            }
            y += count;
        }
    }

    /**
     * Section by section, so that each section is looked up once for all the columns. Where every
     * column's part of a section is whole bytes of {@code dst}, as in the mesh copy, writes those
     * bytes directly ({@link NibbleSections#copyColumns}); otherwise nibbles through {@code dst}.
     */
    @Override
    public void ac$copyColumns(
        int x0, int z0, int x1, int z1, int y0, int y1,
        NibbleBuffer dst, int dstIndex, int strideX, int strideZ) {
        if (x0 >= x1 || z0 >= z1 || y0 >= y1) {
            return;
        }
        byte[] array = dst.array();
        int first = dst.arrayOffset() + dstIndex;
        if (array != null && ((first | strideX | strideZ | y0 | y1) & 1) == 0) {
            int last = dstIndex + (x1 - x0 - 1) * strideX + (z1 - z0 - 1) * strideZ + (y1 - y0);
            Objects.checkFromToIndex(dstIndex, last, dst.limit());
            NibbleSections.copyColumns(
                this.sections, this.uniform, x0, z0, x1, z1, y0, y1,
                array, first >> 1, strideX >> 1, strideZ >> 1);
            return;
        }

        int y = y0;
        while (y < y1) {
            int s = y >> 4;
            int count = Math.min(y1, (s + 1) << 4) - y;
            int start = dstIndex + (y - y0);
            byte[] section = this.sections[s];
            if (section == null) {
                int value = NibbleSections.uniformValue(this.uniform, s);
                for (int x = x0; x < x1; x++) {
                    int index = start + (x - x0) * strideX;
                    for (int z = z0; z < z1; z++) {
                        dst.position(index);
                        dst.repeat(value, count);
                        index += strideZ;
                    }
                }
            }
            else {
                for (int x = x0; x < x1; x++) {
                    int index = start + (x - x0) * strideX;
                    for (int z = z0; z < z1; z++) {
                        dst.position(index);
                        dst.put(section, (x << 8 | z << 4) + (y & 15), count);
                        index += strideZ;
                    }
                }
            }
            y += count;
        }
    }

    @Override
    public void ac$copyColumnBytes(int x, int z, byte[] dst) {
        NibbleSections.columnToFlat(this.sections, this.uniform, x, z, dst);
    }

    @Override
    public long ac$bytes() {
        return (long) this.expanded * NibbleSections.SECTION_BYTES;
    }
}
