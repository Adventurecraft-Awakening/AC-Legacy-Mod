package dev.adventurecraft.awakening.nbt;

import com.mojang.brigadier.LiteralMessage;
import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import dev.adventurecraft.awakening.extension.nbt.ExCompoundTag;
import net.minecraft.nbt.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * A path to a tag inside NBT with keys separated by {@code .},
 * quoted keys for other characters ({@code "a key"}),
 * and {@code [n]} for an element of a list or array, counted from the end when negative.
 * <p>
 * Examples: {@code Pos[1]}, {@code Inventory[0].id}.
 * <p>
 * Not supported yet: {@code []} for all elements and {@code {...}} filters.
 */
public final class NbtPath {

    private static final SimpleCommandExceptionType EXPECTED_KEY =
        new SimpleCommandExceptionType(new LiteralMessage("Expected a key"));
    private static final SimpleCommandExceptionType EXPECTED_SEPARATOR =
        new SimpleCommandExceptionType(new LiteralMessage("Expected '.' or '['"));

    private sealed interface Segment permits Key, Index {
    }

    private record Key(String name) implements Segment {
    }

    private record Index(int index) implements Segment {
    }

    private final List<Segment> segments;
    private final String text;

    private NbtPath(List<Segment> segments, String text) {
        this.segments = segments;
        this.text = text;
    }

    /** Reads a path from the reader, up to the next space or the end. */
    public static NbtPath parse(StringReader reader) throws CommandSyntaxException {
        int start = reader.getCursor();
        var segments = new ArrayList<Segment>();
        segments.add(reader.canRead() && reader.peek() == '[' ? readIndex(reader) : readKey(reader));

        while (reader.canRead() && reader.peek() != ' ') {
            char c = reader.peek();
            if (c == '[') {
                segments.add(readIndex(reader));
            }
            else if (c == '.') {
                reader.skip();
                segments.add(readKey(reader));
            }
            else {
                throw EXPECTED_SEPARATOR.createWithContext(reader);
            }
        }
        return new NbtPath(List.copyOf(segments), reader.getString().substring(start, reader.getCursor()));
    }

    private static Index readIndex(StringReader reader) throws CommandSyntaxException {
        reader.expect('[');
        int index = reader.readInt();
        reader.expect(']');
        return new Index(index);
    }

    private static Key readKey(StringReader reader) throws CommandSyntaxException {
        if (reader.canRead() && StringReader.isQuotedStringStart(reader.peek())) {
            return new Key(reader.readQuotedString());
        }
        int start = reader.getCursor();
        while (reader.canRead() && isUnquotedKeyChar(reader.peek())) {
            reader.skip();
        }
        if (reader.getCursor() == start) {
            throw EXPECTED_KEY.createWithContext(reader);
        }
        return new Key(reader.getString().substring(start, reader.getCursor()));
    }

    private static boolean isUnquotedKeyChar(char c) {
        return switch (c) {
            case ' ', '.', '[', ']', '{', '}', '"', '\'' -> false;
            default -> true;
        };
    }

    /** The tag at this path, or null if there is none. */
    public @Nullable Tag get(Tag root) {
        Tag tag = root;
        for (Segment segment : this.segments) {
            tag = switch (segment) {
                case Key key -> tag instanceof CompoundTag compound ? ((ExCompoundTag) compound).getTag(key.name) : null;
                case Index index -> getElement(tag, index.index);
            };
            if (tag == null) {
                return null;
            }
        }
        return tag;
    }

    private static @Nullable Tag getElement(Tag tag, int index) {
        int size = switch (tag) {
            case ListTag list -> list.size();
            case ByteArrayTag array -> array.data.length;
            case IntArrayTag array -> array.data.length;
            case LongArrayTag array -> array.data.length;
            default -> -1;
        };
        if (size < 0) {
            return null;
        }
        int i = index < 0 ? size + index : index;
        if (i < 0 || i >= size) {
            return null;
        }
        return switch (tag) {
            case ListTag list -> list.get(i);
            case ByteArrayTag array -> new ByteTag(array.data[i]);
            case IntArrayTag array -> new IntTag(array.data[i]);
            case LongArrayTag array -> new LongTag(array.data[i]);
            default -> throw new IllegalStateException();
        };
    }

    /** The path as it was written. */
    public @Override @NotNull String toString() {
        return this.text;
    }
}
