package dev.adventurecraft.awakening.chat;

import dev.adventurecraft.awakening.dom.ListNode;
import dev.adventurecraft.awakening.dom.Node;
import dev.adventurecraft.awakening.dom.Node.Walk;
import dev.adventurecraft.awakening.dom.Style;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LegacyFormatterTest {

    /** Collects the pieces it is given and stops at one of them. */
    static final class Pieces extends LegacyFormatter {
        final List<String> pieces = new ArrayList<>();
        final String last;

        Pieces(String last) {
            this.last = last;
        }

        protected @Override Walk accept(CharSequence text, int start, int end) {
            String piece = text.subSequence(start, end).toString();
            this.pieces.add(piece);
            return piece.equals(this.last) ? Walk.STOP : Walk.CONTINUE;
        }
    }

    @Test
    void piecesAreNeverEmpty() {
        var f = new Pieces(null);
        ListNode.of(Node.text(""), Node.text("§c§aa§r§r"), Node.text("§"), Node.text("b§")).display(f);
        assertEquals(List.of("a", "b"), f.pieces);
    }

    @Test
    void stopEndsTheRunAndUndoesItsCodes() {
        var f = new Pieces("b");
        Walk walk = ListNode.of(Node.text("a§cb§ac"), Node.text("d")).display(f);
        assertEquals(Walk.STOP, walk);
        assertEquals(List.of("a", "b"), f.pieces);
        assertTrue(f.style().isNull(Style.COLOR));
    }
}
