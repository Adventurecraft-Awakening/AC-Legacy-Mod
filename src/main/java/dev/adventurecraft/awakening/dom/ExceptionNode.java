package dev.adventurecraft.awakening.dom;

import org.jetbrains.annotations.NotNull;

import java.util.Objects;

/**
 * A node showing an exception. For now it shows the throwable's {@link Throwable#toString()}
 * (class and message); it is the place to show more later, such as causes and stack frames.
 */
public record ExceptionNode(Throwable exception) implements Node {

    public ExceptionNode {
        Objects.requireNonNull(exception);
    }

    public @Override Walk display(Formatter f) {
        return f.write(this.exception.toString());
    }

    public @Override @NotNull String toString() {
        return "exception{" + this.exception + "}";
    }
}
