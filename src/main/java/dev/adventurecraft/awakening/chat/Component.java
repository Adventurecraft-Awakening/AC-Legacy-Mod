package dev.adventurecraft.awakening.chat;

import com.mojang.brigadier.Message;
import dev.adventurecraft.awakening.dom.Formatter;
import dev.adventurecraft.awakening.dom.Node;
import dev.adventurecraft.awakening.dom.NumberNode;
import dev.adventurecraft.awakening.dom.StyleRule;
import dev.adventurecraft.awakening.dom.TextNode;

import java.util.ArrayList;
import java.util.List;

public interface Component extends Node, Message {

    Node contents();

    List<Component> siblings();

    StyleRule style();

    default MutComponent copy() {
        List<Component> siblings = this.siblings();
        return new MutComponent(this.contents(), siblings.isEmpty() ? null : new ArrayList<>(siblings), this.style());
    }

    default @Override String getString() {
        return Node.super.getString();
    }

    default @Override Walk visitChildren(Visitor visitor) {
        if (this.contents().visit(visitor) == Walk.STOP) {
            return Walk.STOP;
        }
        for (Component sibling : this.siblings()) {
            if (sibling.visit(visitor) == Walk.STOP) {
                return Walk.STOP;
            }
        }
        return Walk.CONTINUE;
    }

    /** The style applies to the contents and to each sibling. */
    default @Override Walk display(Formatter f) {
        StyleRule style = this.style();
        if (f.display(this.contents(), style) == Walk.STOP) {
            return Walk.STOP;
        }
        for (Component sibling : this.siblings()) {
            if (f.display(sibling, style) == Walk.STOP) {
                return Walk.STOP;
            }
        }
        return Walk.CONTINUE;
    }

    static MutComponent empty() {
        return of(TextNode.EMPTY);
    }

    static MutComponent of(Node content) {
        return new MutComponent(content, new ArrayList<>(), StyleRule.EMPTY);
    }

    static MutComponent number(Number value) {
        return of(NumberNode.ofUnbox(value));
    }

    static MutComponent literal(String value) {
        return of(TextNode.of(value));
    }

    static MutComponent literal(char value) {
        return of(TextNode.of(String.valueOf(value)));
    }

    static MutComponent repeat(Node content, int amount) {
        return of(Node.repeat(content, amount));
    }
}
