package dev.adventurecraft.awakening.client.gui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TextInputTest {

    @Test
    void allowsFormatCodesButNoControlChars() {
        assertTrue(TextInput.isAllowed('§'));
        assertTrue(TextInput.isAllowed('a'));
        assertFalse(TextInput.isAllowed('\0'));
        assertFalse(TextInput.isAllowed('\t'));
        assertFalse(TextInput.isAllowed('\n'));
    }
}
