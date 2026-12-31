package dev.adventurecraft.awakening.mixin.js;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Map;

@Mixin(
    targets = "org.mozilla.javascript.JavaMembers",
    remap = false
)
public interface AccessJavaMembers {

    @Accessor
    Map<String, Object> getMembers();
}
