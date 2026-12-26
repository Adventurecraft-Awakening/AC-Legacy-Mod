package dev.adventurecraft.awakening.client.gui;

import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;

/**
 * The lines the player submitted in chat, and the position while stepping through them.
 * With a file, each new line is added to its end as UTF-8, with line breaks and backslashes escaped.
 */
public final class ChatHistory {

    private final int limit;
    private final @Nullable Path file;
    private final ArrayList<String> lines = new ArrayList<>();

    /** The line shown; the size of the list stands for the draft. */
    private int index;
    private String draft = "";

    /** @param file where to keep the lines, or null to keep them only in memory */
    public ChatHistory(int limit, @Nullable Path file) {
        this.limit = limit;
        this.file = file;
    }

    /** The file that holds the lines while the history is off. */
    private static Path getOffFile(Path file) {
        return file.resolveSibling(file.getFileName() + ".off");
    }

    /** @param byDefault whether a history with no file yet is on */
    public static boolean isOn(Path file, boolean byDefault) {
        return Files.exists(file) || byDefault && !Files.exists(getOffFile(file));
    }

    /** Turns the history on or off by renaming its file, so its lines are there again when it is turned on. */
    public static void setOn(Path file, boolean on)
        throws IOException {
        Path from = on ? getOffFile(file) : file;
        Path to = on ? file : getOffFile(file);
        if (Files.exists(from)) {
            Files.move(from, to, StandardCopyOption.REPLACE_EXISTING);
        }
        else if (!Files.exists(to)) {
            Files.createDirectories(file.toAbsolutePath().getParent());
            Files.createFile(to);
        }
    }

    /** Deletes the lines of a history, and leaves it on or off. */
    public static void clear(Path file)
        throws IOException {
        for (Path path : List.of(file, getOffFile(file))) {
            if (Files.exists(path)) {
                Files.write(path, new byte[0]);
            }
        }
    }

    /** Deletes a history, and whether it was on. */
    public static void delete(Path file)
        throws IOException {
        Files.deleteIfExists(file);
        Files.deleteIfExists(getOffFile(file));
    }

    /** Reads the newest lines of the file, if there is one, and cuts it down to them if it has more. */
    public void load()
        throws IOException {
        if (this.file == null || !Files.exists(this.file)) {
            return;
        }
        // Not readAllLines: it throws on anything that is not UTF-8, such as an edit saved in another encoding.
        List<String> saved = new String(Files.readAllBytes(this.file), StandardCharsets.UTF_8).lines().toList();
        List<String> newest = saved.subList(Math.max(0, saved.size() - this.limit), saved.size());
        this.lines.clear();
        for (String line : newest) {
            this.lines.add(unescape(line));
        }
        this.rewind();

        if (newest.size() < saved.size()) {
            Path temp = this.file.resolveSibling(this.file.getFileName() + ".tmp");
            Files.write(temp, newest);
            Files.move(temp, this.file, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    /**
     * Stores a submitted line, unless it is blank or repeats the last one, and starts over from the newest.
     *
     * @throws IOException if the line could not be written to the file; it can still be recalled
     */
    public void add(String line)
        throws IOException {
        boolean isNew = !line.isBlank() && (this.lines.isEmpty() || !this.lines.getLast().equals(line));
        if (isNew) {
            if (this.lines.size() >= this.limit) {
                this.lines.removeFirst();
            }
            this.lines.add(line);
        }
        this.rewind();

        if (isNew && this.file != null) {
            Files.createDirectories(this.file.toAbsolutePath().getParent());
            Files.write(this.file, List.of(escape(line)), StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        }
    }

    private static String escape(String line) {
        return line.replace("\\", "\\\\").replace("\n", "\\n").replace("\r", "\\r");
    }

    private static String unescape(String line) {
        try {
            return line.translateEscapes();
        }
        catch (IllegalArgumentException ex) {
            // Not written by escape, so someone edited the file. Take the line as it is.
            return line;
        }
    }

    /** Goes back to an empty draft, after the newest line. */
    public void rewind() {
        this.index = this.lines.size();
        this.draft = "";
    }

    /**
     * Steps to the previous line.
     *
     * @param current the text being typed, kept as the draft when leaving it
     * @return the line, or null at the oldest one
     */
    public @Nullable String older(String current) {
        if (this.index == 0) {
            return null;
        }
        if (this.index == this.lines.size()) {
            this.draft = current;
        }
        return this.lines.get(--this.index);
    }

    /**
     * Steps to the next line, and after the newest one to the draft.
     *
     * @return the line, or null if already at the draft
     */
    public @Nullable String newer() {
        if (this.index == this.lines.size()) {
            return null;
        }
        this.index++;
        return this.index == this.lines.size() ? this.draft : this.lines.get(this.index);
    }
}
