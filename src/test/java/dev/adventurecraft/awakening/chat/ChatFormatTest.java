package dev.adventurecraft.awakening.chat;

import dev.adventurecraft.awakening.dom.Formatter;
import dev.adventurecraft.awakening.dom.Node;
import dev.adventurecraft.awakening.dom.Node.Walk;
import dev.adventurecraft.awakening.dom.Style;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChatFormatTest {

    /** A run of text and its color, or null without one. */
    record Run(String text, Integer color) {
        static Run plain(String text) {
            return new Run(text, null);
        }

        static Run of(String text, ChatFormat format) {
            return new Run(text, format.color());
        }
    }

    /** The runs of a parsed string, checking that codes set nothing but colors. */
    static List<Run> parse(String text) {
        var runs = new ArrayList<Run>();
        Node node = ChatFormat.parseLegacy(text);
        node.display(new Formatter() {
            protected @Override Walk accept(CharSequence run) {
                Style style = this.style();
                assertFalse(style.get(Style.BOLD) || style.get(Style.ITALIC), "codes set no formats");
                runs.add(new Run(run.toString(), style.isNull(Style.COLOR) ? null : style.get(Style.COLOR)));
                return Walk.CONTINUE;
            }
        });
        return runs;
    }

    @ParameterizedTest
    @EnumSource
    void everyCodeIsFoundInEitherCase(ChatFormat format) {
        assertSame(format, ChatFormat.getByCode(format.code()));
        assertSame(format, ChatFormat.getByCode(Character.toUpperCase(format.code())));
    }

    @ParameterizedTest
    @ValueSource(chars = {'g', 'j', 'p', 'q', 's', 'v', 'w', 'z', '/', ':', '@', '`', '{', '§', ' ', '\0', '\uffff'})
    void otherCharsHaveNoFormat(char c) {
        assertNull(ChatFormat.getByCode(c));
        assertSame(ChatFormat.WHITE, ChatFormat.getByLegacyCode(c));
    }

    /** What vanilla b1.7.3 does, plus a lowercase {@code §r}. */
    @ParameterizedTest
    @EnumSource
    void legacyCodesAreColorsAndReset(ChatFormat format) {
        int vanilla = "0123456789abcdef".indexOf(format.code());
        ChatFormat expected = ChatFormat.values()[vanilla < 0 ? 15 : vanilla];
        assertSame(format == ChatFormat.RESET ? format : expected, ChatFormat.getByLegacyCode(format.code()));
        assertSame(expected, ChatFormat.getByLegacyCode(Character.toUpperCase(format.code())));
    }

    @Test
    void codeNeedsACharBeforeTheEnd() {
        assertTrue(ChatFormat.isLegacyCode("a§c", 1, 3));
        assertFalse(ChatFormat.isLegacyCode("a§c", 1, 2));
        assertFalse(ChatFormat.isLegacyCode("a§c", 0, 3));
        assertFalse(ChatFormat.isLegacyCode("a§", 1, 2));
    }

    @Test
    void textWithoutCodesIsOneNode() {
        assertEquals(Node.text("plain"), ChatFormat.parseLegacy("plain"));
        assertEquals(Node.text(""), ChatFormat.parseLegacy(""));
    }

    @Test
    void codeHoldsUntilTheNextOrReset() {
        assertEquals(
            List.of(
                Run.plain("a"), Run.of("b", ChatFormat.RED), Run.of("c", ChatFormat.GREEN), Run.plain("d")),
            parse("a§cb§Ac§rd")
        );
    }

    @Test
    void lastOfAdjacentCodesWins() {
        assertEquals(List.of(Run.of("a", ChatFormat.RED)), parse("§a§ca"));
        assertEquals(List.of(Run.plain("a")), parse("§c§ra"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"§z", "§l", "§O", "§R", "§§", "§ "})
    void otherCodesTurnTheTextWhite(String code) {
        assertEquals(List.of(Run.of("a", ChatFormat.RED), Run.of("b", ChatFormat.WHITE)), parse("§ca" + code + "b"));
    }

    @Test
    void codesAloneHaveNoText() {
        assertEquals(List.of(), parse("§c"));
        assertEquals(List.of(), parse("§c§r"));
    }

    @Test
    void loneSectionSignAtTheEndStaysInTheText() {
        assertEquals(List.of(Run.of("a§", ChatFormat.RED)), parse("§ca§"));
        assertEquals(List.of(Run.plain("§")), parse("§"));
    }
}
