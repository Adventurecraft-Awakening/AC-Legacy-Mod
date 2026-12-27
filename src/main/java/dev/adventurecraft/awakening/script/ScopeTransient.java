package dev.adventurecraft.awakening.script;

/**
 * Marks objects that point at something live in the game. {@link ScopeTag} leaves them out of saves without a warning.
 * Has no methods, as scripts would see them.
 */
public interface ScopeTransient {
}
