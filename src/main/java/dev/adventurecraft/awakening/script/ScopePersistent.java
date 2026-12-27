package dev.adventurecraft.awakening.script;

/**
 * Marks plain data that {@link ScopeTag} saves. Sealed, so that a new class doesn't compile until it can be saved.
 * Has no methods, as scripts would see them.
 */
public sealed interface ScopePersistent permits ScriptVec3, ScriptVec4, ScriptVecRot {
}
