package dev.adventurecraft.awakening.chat;

import dev.adventurecraft.awakening.dom.ListNode;
import dev.adventurecraft.awakening.dom.Node;
import dev.adventurecraft.awakening.dom.Node.Walk;
import dev.adventurecraft.awakening.dom.Style;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LegacyFormatterTest {

    /** A piece of text and its color, or null without one. */
    record Piece(String text, Integer color) {
        static Piece plain(String text) {
            return new Piece(text, null);
        }

        static Piece of(String text, ChatFormat format) {
            return new Piece(text, format.color());
        }
    }

    /** Collects the pieces it is given, and stops at the one with the given text. */
    static final class Pieces extends LegacyFormatter {
        final List<Piece> pieces = new ArrayList<>();
        final String last;

        Pieces(boolean keepCodes, String last) {
            super(keepCodes);
            this.last = last;
        }

        protected @Override Walk accept(CharSequence text, int start, int end) {
            assertTrue(start < end, "pieces are never empty");
            Style style = this.style();
            assertFalse(style.get(Style.BOLD) || style.get(Style.ITALIC), "codes set no formats");
            String piece = text.subSequence(start, end).toString();
            this.pieces.add(new Piece(piece, style.isNull(Style.COLOR) ? null : style.get(Style.COLOR)));
            return piece.equals(this.last) ? Walk.STOP : Walk.CONTINUE;
        }
    }

    static List<Piece> pieces(Node node, boolean keepCodes) {
        var f = new Pieces(keepCodes, null);
        node.display(f);
        return f.pieces;
    }

    static List<Piece> cut(String text) {
        return pieces(Node.text(text), false);
    }

    static List<Piece> keep(String text) {
        return pieces(Node.text(text), true);
    }

    @Test
    void textWithoutCodesIsOnePiece() {
        assertEquals(List.of(Piece.plain("plain")), cut("plain"));
        assertEquals(List.of(Piece.plain("plain")), keep("plain"));
        assertEquals(List.of(), cut(""));
        assertEquals(List.of(), keep(""));
    }

    @Test
    void codeHoldsUntilTheNextOrReset() {
        assertEquals(
            List.of(
                Piece.plain("a"), Piece.of("b", ChatFormat.RED), Piece.of("c", ChatFormat.GREEN), Piece.plain("d")),
            cut("a§cb§Ac§rd")
        );
    }

    @Test
    void keptCodesStartTheirPiece() {
        assertEquals(
            List.of(
                Piece.plain("a"), Piece.of("§cb", ChatFormat.RED), Piece.of("§Ac", ChatFormat.GREEN),
                Piece.plain("§rd")),
            keep("a§cb§Ac§rd")
        );
    }

    @Test
    void lastOfAdjacentCodesWins() {
        assertEquals(List.of(Piece.of("a", ChatFormat.RED)), cut("§a§ca"));
        assertEquals(List.of(Piece.plain("a")), cut("§c§ra"));
        assertEquals(List.of(Piece.of("§a", ChatFormat.GREEN), Piece.of("§ca", ChatFormat.RED)), keep("§a§ca"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"§z", "§l", "§O", "§R", "§§", "§ "})
    void otherCodesTurnTheTextWhite(String code) {
        assertEquals(List.of(Piece.of("a", ChatFormat.RED), Piece.of("b", ChatFormat.WHITE)), cut("§ca" + code + "b"));
    }

    @Test
    void codesAloneHaveNoTextUnlessKept() {
        assertEquals(List.of(), cut("§c§r"));
        assertEquals(List.of(Piece.of("§c", ChatFormat.RED), Piece.plain("§r")), keep("§c§r"));
    }

    @Test
    void loneSectionSignAtTheEndIsCutUnlessKept() {
        // Its run ends before the next char, so it is no code even when kept.
        Node node = ListNode.of(Node.text("a§"), Node.text("cb"));
        assertEquals(List.of(Piece.plain("a"), Piece.plain("cb")), pieces(node, false));
        assertEquals(List.of(Piece.plain("a"), Piece.plain("§"), Piece.plain("cb")), pieces(node, true));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "§", "§§", "§§§", "§c", "a§cb§rc§", "§a§c§z§l", "a§§cb"})
    void keptPiecesAddUpToTheText(String text) {
        assertEquals(text, keep(text).stream().map(Piece::text).collect(Collectors.joining()));
    }

    @Test
    void stopEndsTheRunAndUndoesItsCodes() {
        var f = new Pieces(false, "b");
        Walk walk = ListNode.of(Node.text("a§cb§ac"), Node.text("d")).display(f);
        assertEquals(Walk.STOP, walk);
        assertEquals(List.of(Piece.plain("a"), Piece.of("b", ChatFormat.RED)), f.pieces);
        assertTrue(f.style().isNull(Style.COLOR));
    }
}
