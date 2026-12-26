package dev.adventurecraft.awakening.mixin.world;

import com.llamalad7.mixinextras.sugar.Local;
import dev.adventurecraft.awakening.extension.nbt.ExCompoundTag;
import dev.adventurecraft.awakening.extension.world.chunk.ExChunk;
import dev.adventurecraft.awakening.tile.AC_Blocks;
import dev.adventurecraft.awakening.extension.world.ExWorldProperties;
import dev.adventurecraft.awakening.extension.world.level.chunk.ExDataLayer;
import dev.adventurecraft.awakening.world.level.chunk.SavedEntities;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.storage.OldChunkStorage;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(OldChunkStorage.class)
public abstract class MixinWorldManager {

    /** Set on chunks saved before world generation was done with them; see {@link ExChunk#ac$isLightPending}. */
    @Unique private static final String LIGHT_PENDING_TAG = "AcLightPending";

    @Inject(
        method = "save(Lnet/minecraft/world/level/chunk/LevelChunk;Lnet/minecraft/world/level/Level;Lnet/minecraft/nbt/CompoundTag;)V",
        at = @At("TAIL")
    )
    private static void markAsAC(LevelChunk chunk, Level world, CompoundTag tag, CallbackInfo ci) {
        tag.putInt(ExWorldProperties.AC_VERSION_TAG, ExWorldProperties.AC_VERSION_CURRENT);
        if (((ExChunk) chunk).ac$isLightPending()) {
            tag.putBoolean(LIGHT_PENDING_TAG, true);
        }
        SavedEntities savedEntities = ((ExChunk) chunk).ac$savedEntities();
        if (savedEntities != null) {
            savedEntities.appendTo(tag);
        }
    }

    /**
     * Skips the entities and tile entities, since chunks are read on workers:
     * {@link SavedEntities} builds them once the chunk enters the level.
     */
    @Redirect(
        method = "load(Lnet/minecraft/world/level/Level;Lnet/minecraft/nbt/CompoundTag;)Lnet/minecraft/world/level/chunk/LevelChunk;",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/nbt/CompoundTag;getList(Ljava/lang/String;)Lnet/minecraft/nbt/ListTag;"
        ),
        require = 2
    )
    private static ListTag skipEntities(CompoundTag tag, String key) {
        // Vanilla takes null for no list.
        return null;
    }

    /**
     * Saves a flat copy of each of the chunk's meta and light layers instead of the layer's own
     * array, so that the tag can be written on another thread while the chunk changes.
     */
    @Redirect(
        method = "save(Lnet/minecraft/world/level/chunk/LevelChunk;Lnet/minecraft/world/level/Level;Lnet/minecraft/nbt/CompoundTag;)V",
        at = @At(
            value = "FIELD",
            opcode = Opcodes.GETFIELD,
            target = "Lnet/minecraft/world/level/chunk/DataLayer;data:[B"
        ),
        require = 3
    )
    private static byte[] copyLayer(DataLayer layer) {
        byte[] flat = new byte[ExDataLayer.FLAT_BYTES];
        ((ExDataLayer) layer).ac$copyFlat(flat);
        return flat;
    }

    @Inject(
        method = "load(Lnet/minecraft/world/level/Level;Lnet/minecraft/nbt/CompoundTag;)Lnet/minecraft/world/level/chunk/LevelChunk;",
        at = @At(
            value = "FIELD",
            target = "Lnet/minecraft/world/level/chunk/LevelChunk;blocks:[B",
            shift = At.Shift.AFTER,
            ordinal = 0
        )
    )
    private static void importBlocksFromAC(
        Level level,
        CompoundTag tag,
        CallbackInfoReturnable<LevelChunk> cir,
        @Local LevelChunk chunk
    ) {
        var versionTag = ((ExCompoundTag) tag).findInt(ExWorldProperties.AC_VERSION_TAG);
        if (versionTag.isEmpty() && ((ExWorldProperties) level.levelData).isOriginallyFromAC()) {
            AC_Blocks.convertACVersion(chunk.blocks);
        }

        var exChunk = (ExChunk) chunk;
        versionTag.ifPresent(exChunk::setAcVersion);
        exChunk.ac$setLightPending(tag.getBoolean(LIGHT_PENDING_TAG));
        exChunk.ac$setSavedEntities(new SavedEntities(tag));
    }
}
