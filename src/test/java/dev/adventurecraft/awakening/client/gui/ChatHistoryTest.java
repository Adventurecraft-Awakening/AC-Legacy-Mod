package dev.adventurecraft.awakening.client.gui;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChatHistoryTest {

    static ChatHistory open(int limit, Path file)
        throws IOException {
        var history = new ChatHistory(limit, file);
        history.load();
        return history;
    }

    @Test
    void stepsToTheOldestAndBackToTheDraft()
        throws IOException {
        var history = new ChatHistory(10, null);
        for (String line : List.of("/a", "/b", "/b", " ")) {
            history.add(line);
        }
        assertNull(history.newer());
        assertEquals("/b", history.older("draft"));
        assertEquals("/a", history.older("/b edited"));
        assertNull(history.older("/a"));
        assertEquals("/b", history.newer());
        assertEquals("draft", history.newer());
        assertNull(history.newer());
    }

    @Test
    void keepsLinesInTheFile(@TempDir Path dir)
        throws IOException {
        Path file = dir.resolve("chat_history", "Some save.txt");
        String line = "é §c \\n\nnext\r";
        open(10, file).add(line);

        assertEquals(List.of("é §c \\\\n\\nnext\\r"), Files.readAllLines(file));
        assertEquals(line, open(10, file).older(""));
    }

    @Test
    void cutsTheFileDownToTheLimit(@TempDir Path dir)
        throws IOException {
        Path file = dir.resolve("chat_history.txt");
        Files.write(file, List.of("/a", "/b", "/c"));
        open(2, file);
        assertEquals(List.of("/b", "/c"), Files.readAllLines(file));
    }

    @Test
    void turningOffKeepsTheLinesUntilCleared(@TempDir Path dir)
        throws IOException {
        Path file = dir.resolve("chat_history", "Some save.txt");
        assertTrue(ChatHistory.isOn(file, true));
        assertFalse(ChatHistory.isOn(file, false));

        ChatHistory.setOn(file, true);
        open(10, file).add("/a");
        ChatHistory.setOn(file, false);
        assertFalse(ChatHistory.isOn(file, true));
        ChatHistory.setOn(file, true);
        assertTrue(ChatHistory.isOn(file, false));
        assertEquals("/a", open(10, file).older(""));

        ChatHistory.setOn(file, false);
        ChatHistory.clear(file);
        assertFalse(ChatHistory.isOn(file, true));
        ChatHistory.setOn(file, true);
        assertNull(open(10, file).older(""));
    }

    @Test
    void loadsFilesEditedByHand(@TempDir Path dir)
        throws IOException {
        Path file = dir.resolve("chat_history.txt");
        Files.write(file, List.of("C:\\queue", "é"), StandardCharsets.ISO_8859_1);
        var history = open(10, file);
        assertEquals("\uFFFD", history.older(""));
        assertEquals("C:\\queue", history.older(""));
    }
}
