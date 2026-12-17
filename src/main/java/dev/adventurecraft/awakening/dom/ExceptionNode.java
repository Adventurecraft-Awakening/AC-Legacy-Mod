package dev.adventurecraft.awakening.dom;

import org.jetbrains.annotations.NotNull;

import java.util.Objects;
import java.util.Optional;

/**
 * A node showing an exception. For now it shows the throwable's {@link Throwable#toString()}
 * (class and message); it is the place to show more later, such as causes and stack frames.
 */
public record ExceptionNode(Throwable exception) implements Node {

    public ExceptionNode {
        Objects.requireNonNull(exception);
    }

    public @Override <T> Optional<T> visit(NodeConsumer<T> consumer) {
        return consumer.accept(this.exception.toString());
    }

    public @Override <T> Optional<T> visit(StyledConsumer<T> consumer, Style style) {
        return consumer.accept(this.exception.toString(), style);
    }

    public @Override @NotNull String toString() {
        return "exception{" + this.exception + "}";
    }
}
