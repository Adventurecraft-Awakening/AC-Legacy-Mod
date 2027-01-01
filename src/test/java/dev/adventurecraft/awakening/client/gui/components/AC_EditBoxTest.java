package dev.adventurecraft.awakening.client.gui.components;

import dev.adventurecraft.awakening.layout.IntRect;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AC_EditBoxTest {

    @Test
    void fullBoxTakesTextForItsSelection() {
        var box = new AC_EditBox(IntRect.zero, "abcd");
        box.setMaxLength(4);
        box.setActive(true);
        box.append("x");
        assertEquals("abcd", box.getValue());
        box.expandSelection(box.getSelection(), -3);
        box.append("12345");
        assertEquals("a123", box.getValue());
        box.expandSelection(box.getSelection(), -1);
        box.append('z');
        assertEquals("a12z", box.getValue());
    }
}
