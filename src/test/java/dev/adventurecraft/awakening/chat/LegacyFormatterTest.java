package dev.adventurecraft.awakening.chat;

import dev.adventurecraft.awakening.dom.ListNode;
import dev.adventurecraft.awakening.dom.Node;
import dev.adventurecraft.awakening.dom.Style;
import dev.adventurecraft.awakening.text.StyleSchema;
import dev.adventurecraft.awakening.text.TextLayout;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class LegacyFormatterTest {

    static final StyleSchema SCHEMA = new StyleSchema(List.of(Style.COLOR, Style.BOLD, Style.ITALIC));

    /** A piece of text and its color, or null without one. */
    record Piece(String text, Integer color) {
        static Piece plain(String text) {
            return new Piece(text, null);
        }

        static Piece of(String text, ChatFormat format) {
            return new Piece(text, format.color());
        }
    }

    /** The spans of the layout. */
    static List<Piece> pieces(TextLayout layout) {
        var pieces = new ArrayList<Piece>();
        var styles = layout.styles();
        for (int i = 0; i < layout.spanCount(); i++) {
            assertFalse(styles.get(i, Style.BOLD) || styles.get(i, Style.ITALIC), "codes set no formats");
            String text = layout.text().substring(layout.spanStart(i), layout.spanEnd(i));
            pieces.add(new Piece(text, styles.isNull(i, Style.COLOR) ? null : styles.get(i, Style.COLOR)));
        }
        return pieces;
    }

    static List<Piece> cut(String text) {
        return pieces(LegacyFormatter.layout(Node.text(text), SCHEMA, false));
    }

    static List<Piece> keep(String text) {
        return pieces(LegacyFormatter.layout(Node.text(text), SCHEMA, true));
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
        assertEquals(List.of(Piece.plain("acb")), pieces(LegacyFormatter.layout(node, SCHEMA, false)));
        assertEquals(List.of(Piece.plain("a§cb")), pieces(LegacyFormatter.layout(node, SCHEMA, true)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "§", "§§", "§§§", "§c", "a§cb§rc§", "§a§c§z§l", "a§§cb"})
    void keptPiecesAddUpToTheText(String text) {
        assertEquals(text, keep(text).stream().map(Piece::text).collect(Collectors.joining()));
    }
}
