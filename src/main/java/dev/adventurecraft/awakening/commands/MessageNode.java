package dev.adventurecraft.awakening.commands;

import com.mojang.brigadier.Message;
import dev.adventurecraft.awakening.dom.Formatter;
import dev.adventurecraft.awakening.dom.Node;
import org.jetbrains.annotations.NotNull;

public record MessageNode(Node node) implements Node, Message {

    public @Override Walk visitChildren(Visitor visitor) {
        return this.node.visit(visitor);
    }

    public @Override Walk display(Formatter f) {
        return this.node.display(f);
    }

    public @Override String getString() {
        return Node.super.getString();
    }

    public @Override @NotNull String toString() {
        return "message{" + this.node + "}";
    }
}
