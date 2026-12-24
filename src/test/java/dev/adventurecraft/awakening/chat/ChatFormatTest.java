package dev.adventurecraft.awakening.chat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChatFormatTest {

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
}
