package dev.adventurecraft.awakening.mixin.js;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import org.mozilla.javascript.RhinoInternals;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.Map;

@Mixin(
    targets = "org.mozilla.javascript.JavaMembers",
    remap = false
)
public abstract class MixinJavaMembers {

    /**
     * Rhino makes a property for every setter, and keeps it even if the setter turns out to take several arguments.
     * With {@code setBlockID(x, y, z, id)}, scripts would see a {@code blockID} that can't be read or written.
     */
    @ModifyReturnValue(
        method = "extractBeaning",
        at = @At("RETURN")
    )
    private static Map<String, ?> dropUnusableProperties(Map<String, ?> properties) {
        RhinoInternals.dropUnusableProperties(properties);
        return properties;
    }
}
