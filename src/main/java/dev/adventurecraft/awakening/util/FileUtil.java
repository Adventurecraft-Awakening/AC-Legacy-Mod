package dev.adventurecraft.awakening.util;

import dev.adventurecraft.awakening.ACMod;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

public final class FileUtil {

    /** The files directly in a folder, in no particular order. Maps don't need to have each folder. */
    public static List<Path> listFiles(File folder) {
        if (!folder.isDirectory()) {
            return List.of();
        }
        try (Stream<Path> stream = Files.list(folder.toPath())) {
            return stream.filter(Files::isRegularFile).toList();
        }
        catch (IOException | UncheckedIOException ex) {
            ACMod.LOGGER.warn("Failed to list files in \"{}\".", folder, ex);
            return List.of();
        }
    }
}
