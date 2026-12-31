package dev.adventurecraft.awakening.client.gui;

import com.mojang.brigadier.context.StringRange;
import com.mojang.brigadier.suggestion.Suggestion;
import dev.adventurecraft.awakening.client.gui.components.SuggestionPopup;
import dev.adventurecraft.awakening.layout.IntPoint;
import org.junit.jupiter.api.Test;

import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

class SuggestionPopupTest {

    private static SuggestionPopup open(int size) {
        var popup = new SuggestionPopup();
        popup.open(
            IntStream.range(0, size).mapToObj(i -> new Suggestion(StringRange.at(0), "item" + i)).toList(),
            suggestion -> fail("only needed for drawing")
        );
        return popup;
    }

    @Test
    void selectsTheFirstAndWrapsAround() {
        var popup = open(3);
        assertEquals("item0", popup.getSelected().getText());
        popup.moveSelection(-1);
        assertEquals("item2", popup.getSelected().getText());
        popup.moveSelection(2);
        assertEquals("item1", popup.getSelected().getText());
    }

    @Test
    void doesNothingWhileClosed() {
        var popup = open(3);
        popup.close();
        popup.moveSelection(1);
        assertNull(popup.getSelected());
        assertFalse(popup.isOpen());
        assertFalse(popup.scroll(new IntPoint(0, 0), 1));
        assertFalse(popup.selectAt(new IntPoint(0, 0)));
    }
}
