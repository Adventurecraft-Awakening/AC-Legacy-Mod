package dev.adventurecraft.awakening.dom;

import org.jetbrains.annotations.NotNull;

import java.nio.file.Path;
import java.util.Objects;

/** A node showing a file or directory by its name, underlined, with a {@link Style#LINK} to its full path. */
public record FilePathNode(Path path) implements Node {

    public FilePathNode {
        Objects.requireNonNull(path);
    }

    public @Override Walk display(Formatter f) {
        Path name = this.path.getFileName();
        // A root has no name.
        String text = (name == null ? this.path : name).toString();
        f.push(Style.LINK, this.path.toUri());
        f.push(Style.UNDERLINED, true);
        Walk walk = f.write(text);
        f.pop(2);
        return walk;
    }

    public @Override @NotNull String toString() {
        return "path{" + this.path + "}";
    }
}
