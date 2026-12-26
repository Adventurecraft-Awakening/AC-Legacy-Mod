package dev.adventurecraft.awakening.client.gui;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;

/**
 * The lines the player submitted in chat, and the position while stepping through them.
 * Never written to disk, since lines can hold private messages.
 */
public final class ChatHistory {

    private final int limit;
    private final ArrayList<String> lines = new ArrayList<>();

    /** The line shown; the size of the list stands for the draft. */
    private int index;
    private String draft = "";

    public ChatHistory(int limit) {
        this.limit = limit;
    }

    /** Stores a submitted line, unless it is blank or repeats the last one, and starts over from the newest. */
    public void add(String line) {
        if (!line.isBlank() && (this.lines.isEmpty() || !this.lines.getLast().equals(line))) {
            if (this.lines.size() >= this.limit) {
                this.lines.removeFirst();
            }
            this.lines.add(line);
        }
        this.rewind();
    }

    /** Goes back to an empty draft, after the newest line. */
    public void rewind() {
        this.index = this.lines.size();
        this.draft = "";
    }

    /**
     * Steps to the previous line.
     *
     * @param current the text being typed, kept as the draft when leaving it
     * @return the line, or null at the oldest one
     */
    public @Nullable String older(String current) {
        if (this.index == 0) {
            return null;
        }
        if (this.index == this.lines.size()) {
            this.draft = current;
        }
        return this.lines.get(--this.index);
    }

    /**
     * Steps to the next line, and after the newest one to the draft.
     *
     * @return the line, or null if already at the draft
     */
    public @Nullable String newer() {
        if (this.index == this.lines.size()) {
            return null;
        }
        this.index++;
        return this.index == this.lines.size() ? this.draft : this.lines.get(this.index);
    }
}
