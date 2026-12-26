package dev.adventurecraft.awakening.client.gui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class ChatHistoryTest {

    static ChatHistory of(int limit, String... lines) {
        var history = new ChatHistory(limit);
        for (String line : lines) {
            history.add(line);
        }
        return history;
    }

    @Test
    void emptyHistoryHasNothingToRecall() {
        var history = of(10);
        assertNull(history.older("draft"));
        assertNull(history.newer());
    }

    @Test
    void stepsToTheOldestAndBackToTheDraft() {
        var history = of(10, "/a", "/b");
        assertNull(history.newer());
        assertEquals("/b", history.older("draft"));
        assertEquals("/a", history.older("/b"));
        assertNull(history.older("/a"));
        assertEquals("/b", history.newer());
        assertEquals("draft", history.newer());
        assertNull(history.newer());
    }

    @Test
    void editingARecalledLineKeepsTheDraftAndTheHistory() {
        var history = of(10, "/a", "/b");
        history.older("draft");
        assertEquals("/a", history.older("/b edited"));
        assertEquals("/b", history.newer());
        assertEquals("draft", history.newer());
    }

    @Test
    void skipsBlankLinesAndRepeatsInARow() {
        var history = of(10, "/a", "/a", "", "  ", "/b", "/a");
        assertEquals("/a", history.older(""));
        assertEquals("/b", history.older(""));
        assertEquals("/a", history.older(""));
        assertNull(history.older(""));
    }

    @Test
    void addAndRewindStartFromTheNewestWithoutADraft() {
        var history = of(10, "/a", "/b");
        history.older("draft");
        history.older("");
        history.add("/b");
        assertNull(history.newer());
        assertEquals("/b", history.older(""));

        history.rewind();
        assertNull(history.newer());
        assertEquals("/b", history.older(""));
        assertEquals("", history.newer());
    }

    @Test
    void dropsTheOldestLinePastTheLimit() {
        var history = of(2, "/a", "/b", "/c");
        assertEquals("/c", history.older(""));
        assertEquals("/b", history.older(""));
        assertNull(history.older(""));
    }
}
