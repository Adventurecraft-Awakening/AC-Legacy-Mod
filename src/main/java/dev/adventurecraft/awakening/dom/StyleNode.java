package dev.adventurecraft.awakening.dom;

import org.jetbrains.annotations.NotNull;

public record StyleNode(Node node, StyleRule style) implements Node, StyleSource {

    public @Override Walk visitChildren(Visitor visitor) {
        return this.node.visit(visitor);
    }

    public @Override Walk display(Formatter f) {
        return f.display(this.node, this.style);
    }

    public @Override @NotNull String toString() {
        return "style{" + this.node + "}";
    }
}
