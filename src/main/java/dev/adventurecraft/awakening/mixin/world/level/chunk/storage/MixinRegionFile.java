package dev.adventurecraft.awakening.mixin.world.level.chunk.storage;

import com.llamalad7.mixinextras.sugar.Local;
import dev.adventurecraft.awakening.ACMod;
import dev.adventurecraft.awakening.extension.client.options.ExGameOptions;
import dev.adventurecraft.awakening.util.BufferOutputStream;
import dev.adventurecraft.awakening.util.ZstdUtil;
import net.minecraft.client.Minecraft;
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

    private static final int ID_GZIP = 1;
    private static final int ID_ZLIB = 2;
    private static final int ID_CUSTOM = 127;

    private static final String NAME_ZSTD = ACMod.MOD_ID + ":zstd";
    private static final int ZSTD_LEVEL = 7;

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
        @Local(ordinal = 6) int id) {

        try {
            switch (id) {
                case ID_GZIP, ID_ZLIB -> {
                    // Read by vanilla.
                }

                // Check for custom compression ID introduced in 24w05a.
                case ID_CUSTOM -> {
                    var byStream = readBytesIntoArray(length);
                    String idName = DataInputStream.readUTF(new DataInputStream(byStream));
                    if (!idName.equals(NAME_ZSTD)) {
                        throw new IOException("Unknown compression name " + idName);
                    }
                    byte[] data = ZstdUtil.decompress(byStream.readAllBytes());
                    cir.setReturnValue(new DataInputStream(new ByteArrayInputStream(data)));
                }

                default -> throw new IOException("Unknown compression id " + id);
            }
        }
        catch (IOException ex) {
            // Vanilla would catch it and return null, so the chunk would be generated anew and saved
            // over the one on disk.
            throw new UncheckedIOException(ex);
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

    public @Overwrite DataOutputStream open(int x, int z) throws IOException {
        if (this.outOfBounds(x, z)) {
            return null;
        }
        var out = ((RegionFile) (Object) this).new ChunkBuffer(x, z);
        if (((ExGameOptions) Minecraft.instance.options).getImprovedWorldFormat()) {
            new DataOutputStream(out).writeUTF(NAME_ZSTD);
            return new DataOutputStream(ZstdUtil.compressTo(out, ZSTD_LEVEL));
        }
        var deflater = new Deflater(); // TODO: use faster compression level based on saves vs. mapedit?
        var deflaterOut = new DeflaterOutputStream(out, deflater, 512);
        return new DataOutputStream(new BufferOutputStream(deflaterOut, 1024));
    }

    @ModifyArg(
        method = "write(I[BI)V",
        at = @At(value = "INVOKE", target = "Ljava/io/RandomAccessFile;writeByte(I)V"))
    private int writeCompressionId(int value, @Local(argsOnly = true) byte[] data) {
        // Not from the option, which may have changed since. The name starts with the high byte of its
        // length, 0, which zlib data never starts with.
        return data[0] == 0 ? ID_CUSTOM : value;
    }

    @Unique
    private ByteArrayInputStream readBytesIntoArray(int length) throws IOException {
        var byArray = new byte[length - 1];
        this.file.readFully(byArray);
        return new ByteArrayInputStream(byArray);
    }
}
