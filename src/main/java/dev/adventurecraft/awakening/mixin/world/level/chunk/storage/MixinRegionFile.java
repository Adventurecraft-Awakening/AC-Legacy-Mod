package dev.adventurecraft.awakening.mixin.world.level.chunk.storage;

import com.llamalad7.mixinextras.sugar.Local;
import dev.adventurecraft.awakening.ACMod;
import dev.adventurecraft.awakening.util.BufferOutputStream;
import net.jpountz.lz4.LZ4BlockInputStream;
import net.jpountz.lz4.LZ4BlockOutputStream;
import net.minecraft.world.level.chunk.storage.RegionFile;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.io.*;
import java.util.ArrayList;
import java.util.Collections;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;

@Mixin(RegionFile.class)
public abstract class MixinRegionFile {

    private static final int ID_LZ4 = 4;
    private static final int ID_CUSTOM = 127;

    private static final String NAME_ZSTD = ACMod.MOD_ID + ":zstd";

    @Unique
    private static boolean writeLz4 = true;

    @Shadow private RandomAccessFile file;
    @Shadow @Final private int[] offsets;
    @Shadow private ArrayList<Boolean> sectors; // whether each sector is free
    @Shadow private int sizeDelta;

    @Shadow
    protected abstract boolean outOfBounds(int x, int z);

    @Shadow
    protected abstract void write(int sector, byte[] data, int length);

    @Shadow
    protected abstract void setTime(int x, int z, int seconds);

    @Shadow
    protected abstract void debugln(String type, int x, int z, String reason);

    @Inject(
        method = "readChunk",
        cancellable = true,
        at = @At(
            value = "INVOKE_ASSIGN",
            target = "Ljava/io/RandomAccessFile;readByte()B"))
    private void createDecompressor(
        int x, int z,
        CallbackInfoReturnable<DataInputStream> cir,
        @Local(ordinal = 5) int length,
        @Local(ordinal = 6) int id)
        throws IOException {

        switch (id) {
            // Check for LZ4 introduced in 24w04a.
            case ID_LZ4 -> {
                var byStream = readBytesIntoArray(length);
                cir.setReturnValue(new DataInputStream(new LZ4BlockInputStream(byStream)));
            }

            // Check for custom compression ID introduced in 24w05a.
            case ID_CUSTOM -> {
                var byStream = readBytesIntoArray(length);
                String idName = DataInputStream.readUTF(new DataInputStream(byStream));
                // if (!idName.equals(ID_ZSTD))
                {
                    this.debugln("READ", x, z, "unknown id name " + idName);
                    cir.setReturnValue(null);
                    return;
                }
            }
        }
    }

    /**
     * Throws when the chunk could not be written. Vanilla prints an IOException, and skips a chunk
     * that is too big without a word. The chunk's old copy also stays usable until the new one is
     * complete: vanilla frees its sectors first, so after a failure another chunk could overwrite it.
     */
    @Overwrite
    public synchronized void write(int x, int z, byte[] data, int length) throws IOException {
        int slot = x + z * 32;
        int oldSector = this.offsets[slot] >> 8;
        int oldCount = this.offsets[slot] & 0xFF;
        int count = (length + 5) / 4096 + 1;
        if (count > 0xFF) {
            throw new IOException("Chunk needs " + count + " sectors, but a region can only store 255");
        }

        if (oldSector != 0 && oldCount == count) {
            this.write(oldSector, data, length);
        }
        else {
            int sector = this.findFreeSectors(count);
            this.write(sector, data, length);
            int offset = sector << 8 | count;
            this.file.seek(slot * 4L);
            this.file.writeInt(offset);
            this.offsets[slot] = offset;
            // Neither holds for a chunk without an old copy, or with a damaged offset.
            if (oldSector != 0 && oldSector + oldCount <= this.sectors.size()) {
                Collections.fill(this.sectors.subList(oldSector, oldSector + oldCount), true);
            }
            Collections.fill(this.sectors.subList(sector, sector + count), false);
        }
        this.setTime(x, z, (int) (System.currentTimeMillis() / 1000L));
    }

    /** Finds a run of free sectors, growing the file if there is none. They stay marked as free. */
    @Unique
    private int findFreeSectors(int count) throws IOException {
        int run = 0;
        for (int i = 0; i < this.sectors.size(); i++) {
            run = this.sectors.get(i) ? run + 1 : 0;
            if (run == count) {
                return i - count + 1;
            }
        }
        int sector = this.sectors.size();
        this.file.seek(sector * 4096L);
        this.file.write(new byte[count * 4096]);
        this.sectors.addAll(Collections.nCopies(count, true));
        this.sizeDelta += count * 4096;
        return sector;
    }

    public @Overwrite DataOutputStream open(int x, int z) {
        if (this.outOfBounds(x, z)) {
            return null;
        }
        var out = ((RegionFile) (Object) this).new ChunkBuffer(x, z);
        if (writeLz4) {
            return new DataOutputStream(new LZ4BlockOutputStream(out));
        }
        var deflater = new Deflater(); // TODO: use faster compression level based on saves vs. mapedit?
        var deflaterOut = new DeflaterOutputStream(out, deflater, 512);
        return new DataOutputStream(new BufferOutputStream(deflaterOut, 1024));
    }

    @ModifyArg(
        method = "write(I[BI)V",
        at = @At(value = "INVOKE", target = "Ljava/io/RandomAccessFile;writeByte(I)V"))
    private int writeCompressionId(int value) {
        if (writeLz4) {
            return ID_LZ4;
        }
        return value;
    }

    @Unique
    private ByteArrayInputStream readBytesIntoArray(int length) throws IOException {
        var byArray = new byte[length - 1];
        this.file.readFully(byArray);
        return new ByteArrayInputStream(byArray);
    }
}
