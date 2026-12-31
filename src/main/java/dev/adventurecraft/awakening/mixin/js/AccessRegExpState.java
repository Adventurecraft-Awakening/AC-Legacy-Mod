package dev.adventurecraft.awakening.mixin.js;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(
    targets = "org.mozilla.javascript.regexp.CompilerState",
    remap = false
)
public interface AccessRegExpState {

    @Accessor("cpbegin")
    char[] getPattern();

    /** Where the parser is in the pattern. */
    @Accessor("cp")
    int getPosition();
}
