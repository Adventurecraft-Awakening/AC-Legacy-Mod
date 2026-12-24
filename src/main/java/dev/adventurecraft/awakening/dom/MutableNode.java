package dev.adventurecraft.awakening.dom;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * A node whose content can be replaced from any thread, such as a chat message that shows the
 * progress of a background task. Each replacement bumps {@link #revision()}, so whoever laid out
 * the old content can tell that it is stale.
 */
public final class MutableNode implements Node {

    private volatile Node content;
    private final AtomicInteger revision = new AtomicInteger();
    private final List<Consumer<Node>> listeners = new CopyOnWriteArrayList<>();

    public MutableNode(Node content) {
        this.content = content;
    }

    public Node get() {
        return this.content;
    }

    /** Replaces the content and tells the listeners. Safe to call from any thread. */
    public void set(Node content) {
        // Content first: a reader that sees the new revision also sees the new content.
        this.content = content;
        this.revision.incrementAndGet();
        for (Consumer<Node> listener : this.listeners) {
            listener.accept(content);
        }
    }

    /** Calls the listener with the new content after each {@link #set}, on the thread that set it. */
    public void addListener(Consumer<Node> listener) {
        this.listeners.add(listener);
    }

    /** Read this before the content, so a concurrent set is caught by the next check. */
    public int revision() {
        return this.revision.get();
    }

    public @Override <T> Optional<T> visit(NodeConsumer<T> consumer) {
        return this.content.visit(consumer);
    }

    public @Override <T> Optional<T> visit(StyledConsumer<T> consumer, Style style) {
        return this.content.visit(consumer, style);
    }

    public @Override String toString() {
        return "mutable(" + this.content + ")";
    }
}
