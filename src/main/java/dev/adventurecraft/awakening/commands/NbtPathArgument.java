package dev.adventurecraft.awakening.commands;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.adventurecraft.awakening.nbt.NbtPath;

import java.util.Collection;
import java.util.List;

/** A command argument holding an {@link NbtPath}, which ends at the next space. */
public final class NbtPathArgument implements ArgumentType<NbtPath> {

    private static final List<String> EXAMPLES = List.of("foo", "foo.bar", "foo[0]", "\"a key\"[-1]");

    public static NbtPathArgument path() {
        return new NbtPathArgument();
    }

    public @Override NbtPath parse(StringReader reader) throws CommandSyntaxException {
        return NbtPath.parse(reader);
    }

    public @Override Collection<String> getExamples() {
        return EXAMPLES;
    }
}
