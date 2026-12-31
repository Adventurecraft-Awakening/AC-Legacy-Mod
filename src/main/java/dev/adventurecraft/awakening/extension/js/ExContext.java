package dev.adventurecraft.awakening.extension.js;

import org.mozilla.javascript.ScriptStackElement;

public interface ExContext {

    /** Whether a script is about to start, maybe inside another one, and has no frame yet. */
    boolean isStartingScript();

    /** Where the scripts around the running one are, from the inside out. One array for each run of the interpreter. */
    ScriptStackElement[][] locateOuterScripts();
}
