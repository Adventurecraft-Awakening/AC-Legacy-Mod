package dev.adventurecraft.awakening.dom;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public interface TextNode extends Node {

    TextNode EMPTY = new TextNode() {
        public @Override String text() {
            return "";
        }

        public @Override String toString() {
            return "empty";
        }
    };

    String text();

    static TextNode of(String value) {
        return value.isEmpty() ? EMPTY : new Text(value);
    }

    static TextNode of(String value, StyleRule style) {
        return value.isEmpty() ? EMPTY : new StyledText(value, style);
    }

    static @Nullable TextNode ofOrNull(@Nullable String value) {
        if (value == null || value.isEmpty()) {
            return null;
        }
        return new Text(value);
    }

    record Text(String text) implements TextNode {

        public @Override Walk display(Formatter f) {
            return f.write(this.text);
        }

        public @Override @NotNull String toString() {
            return "text{" + this.text + "}";
        }
    }

    record StyledText(String text, StyleRule style) implements TextNode, StyleSource {

        public @Override Walk display(Formatter f) {
            return f.write(this.text, this.style);
        }

        public @Override @NotNull String toString() {
            return "text{" + this.text + "}";
        }
    }
}
