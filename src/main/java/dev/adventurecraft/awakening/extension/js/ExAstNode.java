package dev.adventurecraft.awakening.extension.js;

/** A kind of syntax node that long chains are made of, such as "a + b + c". It can keep its position in the script. */
public interface ExAstNode {

    /** @return -1 if none was kept */
    int getKeptPosition();

    void keepPosition(int position);
}
