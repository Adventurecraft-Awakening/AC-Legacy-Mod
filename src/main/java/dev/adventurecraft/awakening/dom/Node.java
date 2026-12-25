package dev.adventurecraft.awakening.dom;

public interface Node {

    Node EMPTY = new Node() {
        public @Override String toString() {
            return "empty";
        }
    };

    /**
     * Visits this node and its descendants.
     *
     * @return {@link Walk#STOP} if the visitor stopped the walk.
     */
    default Walk visit(Visitor visitor) {
        Walk walk = visitor.enter(this);
        if (walk == Walk.STOP) {
            return Walk.STOP;
        }
        if (walk == Walk.CONTINUE && this.visitChildren(visitor) == Walk.STOP) {
            return Walk.STOP;
        }
        return visitor.leave(this);
    }

    /**
     * Visits this node's children in order.
     * {@link #visit} calls {@link Visitor#enter} then {@link Visitor#leave}.
     *
     * @return {@link Walk#STOP} if the visitor stopped the walk.
     */
    default Walk visitChildren(Visitor visitor) {
        return Walk.CONTINUE;
    }

    /**
     * Formats this node as rendered text.
     * For a structural visit, use {@link visit}.
     *
     * @return {@link Walk#STOP} if the formatter stopped the walk.
     */
    default Walk display(Formatter f) {
        return Walk.CONTINUE;
    }

    default Node withStyle(StyleRule style) {
        if (style.isEmpty()) {
            return this;
        }
        return new StyleNode(this, style);
    }

    default String getString() {
        var builder = new StringBuilder();
        this.getString(builder, Integer.MAX_VALUE);
        return builder.toString();
    }

    default void getString(StringBuilder builder, int limit) {
        this.display(new StringFormatter(builder, limit));
    }

    static TextNode text(String value) {
        return TextNode.of(value);
    }

    static TextNode text(char value) {
        return text(String.valueOf(value));
    }

    static TextNode text(String value, StyleRule style) {
        return TextNode.of(value, style);
    }

    static TextNode text(char value, StyleRule style) {
        return text(String.valueOf(value), style);
    }

    static Node repeat(Node content, int amount) {
        // TODO: return a RepeatNode regardless of amount?
        return switch (amount) {
            case 0 -> EMPTY;
            case 1 -> content;
            default -> new RepeatNode(content, amount);
        };
    }

    enum Walk {
        CONTINUE,
        SKIP_CHILDREN,
        STOP,
    }

    @FunctionalInterface
    interface Visitor {
        Walk enter(Node node);

        /** Called after children, or after enter skipped them. */
        default Walk leave(Node node) {
            return Walk.CONTINUE;
        }
    }
}
