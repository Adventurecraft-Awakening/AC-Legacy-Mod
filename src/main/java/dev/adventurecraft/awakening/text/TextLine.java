package dev.adventurecraft.awakening.text;

/**
 * One line of a {@link TextLayout}: the chars {@code [start, end)} of its text, without the
 * newline that ended it.
 */
public record TextLine(int start, int end, int width) {
}
