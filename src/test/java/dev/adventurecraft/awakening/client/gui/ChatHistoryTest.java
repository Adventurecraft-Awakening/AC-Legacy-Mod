package dev.adventurecraft.awakening.client.gui;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class ChatHistoryTest {

    static ChatHistory of(int limit, String... lines)
        throws IOException {
        var history = new ChatHistory(limit, null);
        for (String line : lines) {
            history.add(line);
        }
        return history;
    }

    @Test
    void emptyHistoryHasNothingToRecall()
        throws IOException {
        var history = of(10);
        assertNull(history.older("draft"));
        assertNull(history.newer());
    }

    @Test
    void stepsToTheOldestAndBackToTheDraft()
        throws IOException {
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
    void editingARecalledLineKeepsTheDraftAndTheHistory()
        throws IOException {
        var history = of(10, "/a", "/b");
        history.older("draft");
        assertEquals("/a", history.older("/b edited"));
        assertEquals("/b", history.newer());
        assertEquals("draft", history.newer());
    }

    @Test
    void skipsBlankLinesAndRepeatsInARow()
        throws IOException {
        var history = of(10, "/a", "/a", "", "  ", "/b", "/a");
        assertEquals("/a", history.older(""));
        assertEquals("/b", history.older(""));
        assertEquals("/a", history.older(""));
        assertNull(history.older(""));
    }

    @Test
    void addAndRewindStartFromTheNewestWithoutADraft()
        throws IOException {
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
    void dropsTheOldestLinePastTheLimit()
        throws IOException {
        var history = of(2, "/a", "/b", "/c");
        assertEquals("/c", history.older(""));
        assertEquals("/b", history.older(""));
        assertNull(history.older(""));
    }

    static ChatHistory open(int limit, Path file)
        throws IOException {
        var history = new ChatHistory(limit, file);
        history.load();
        return history;
    }

    @Test
    void keepsLinesInTheFile(@TempDir Path dir)
        throws IOException {
        Path file = dir.resolve("chat_history", "Some save.txt");
        var history = open(10, file);
        history.add("/a");
        history.add("/a");
        history.add(" ");
        history.add("é §c \\n\nnext\r");

        assertEquals(List.of("/a", "é §c \\\\n\\nnext\\r"), Files.readAllLines(file));
        var reopened = open(10, file);
        assertNull(reopened.newer());
        assertEquals("é §c \\n\nnext\r", reopened.older(""));
        assertEquals("/a", reopened.older(""));
        assertNull(reopened.older(""));
    }

    @Test
    void cutsTheFileDownToTheLimit(@TempDir Path dir)
        throws IOException {
        Path file = dir.resolve("chat_history.txt");
        Files.write(file, List.of("/a", "/b", "/c"));
        var history = open(2, file);
        assertEquals("/c", history.older(""));
        assertEquals("/b", history.older(""));
        assertNull(history.older(""));
        assertEquals(List.of("/b", "/c"), Files.readAllLines(file));
    }

    @Test
    void takesLinesWithUnknownEscapesAsTheyAre(@TempDir Path dir)
        throws IOException {
        Path file = dir.resolve("chat_history.txt");
        Files.write(file, List.of("C:\\queue"));
        assertEquals("C:\\queue", open(2, file).older(""));
    }

    @Test
    void recallsTheOtherLinesOfAFileThatIsNotUtf8(@TempDir Path dir)
        throws IOException {
        Path file = dir.resolve("chat_history.txt");
        Files.write(file, List.of("/a", "é", "/b"), StandardCharsets.ISO_8859_1);
        var history = open(10, file);
        assertEquals("/b", history.older(""));
        assertEquals("\uFFFD", history.older(""));
        assertEquals("/a", history.older(""));
    }
}
