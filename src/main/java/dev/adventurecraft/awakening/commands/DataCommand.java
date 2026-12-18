package dev.adventurecraft.awakening.commands;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.LiteralMessage;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.DynamicCommandExceptionType;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import dev.adventurecraft.awakening.common.CommandDescriptions;
import dev.adventurecraft.awakening.common.ServerCommandSource;
import dev.adventurecraft.awakening.dom.ListNode;
import dev.adventurecraft.awakening.dom.Node;
import dev.adventurecraft.awakening.dom.NumberNode;
import dev.adventurecraft.awakening.dom.StyleRule;
import dev.adventurecraft.awakening.extension.client.gui.ExInGameHud;
import dev.adventurecraft.awakening.extension.nbt.ExCompoundTag;
import dev.adventurecraft.awakening.extension.world.ExWorld;
import dev.adventurecraft.awakening.nbt.IntArrayTag;
import dev.adventurecraft.awakening.nbt.LongArrayTag;
import dev.adventurecraft.awakening.nbt.NbtPath;
import dev.adventurecraft.awakening.nbt.NodeBuilderTagVisitor;
import dev.adventurecraft.awakening.nbt.NumericTag;
import net.minecraft.nbt.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityIO;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.tile.entity.TileEntity;
import org.jetbrains.annotations.Nullable;

import java.util.List;

import static dev.adventurecraft.awakening.common.CommandUtils.argument;
import static dev.adventurecraft.awakening.common.CommandUtils.literal;

/**
 * {@code /data get}, like Minecraft's: prints the NBT of an entity or block entity, or of the tag
 * at a path inside it, and returns a number from it.
 * <ul>
 * <li>{@code /data get entity @s [path] [scale]}: the player running the command.</li>
 * <li>{@code /data get entity <id> [path] [scale]}: an entity by its numeric id.</li>
 * <li>{@code /data get block <x> <y> <z> [path] [scale]}: a block entity.</li>
 * </ul>
 * Not supported yet: target selectors, relative coordinates ({@code ~}), storage, and the
 * {@code merge}, {@code modify} and {@code remove} subcommands.
 */
public final class DataCommand {

    private static final DynamicCommandExceptionType NO_ENTITY =
        new DynamicCommandExceptionType(id -> new LiteralMessage("No entity with id " + id));
    private static final SimpleCommandExceptionType OUT_OF_WORLD =
        new SimpleCommandExceptionType(new LiteralMessage("That position is out of this world"));
    private static final SimpleCommandExceptionType NOT_LOADED =
        new SimpleCommandExceptionType(new LiteralMessage("That position is not loaded"));
    private static final SimpleCommandExceptionType NOT_BLOCK_ENTITY =
        new SimpleCommandExceptionType(new LiteralMessage("The target block is not a block entity"));
    private static final DynamicCommandExceptionType NOTHING_FOUND =
        new DynamicCommandExceptionType(path -> new LiteralMessage("Found no elements matching " + path));
    private static final DynamicCommandExceptionType NOT_NUMERIC =
        new DynamicCommandExceptionType(path -> new LiteralMessage(
            "Can't get " + path + "; only numeric tags are allowed"));

    /** Chat shows floats rounded, so that float noise such as 119.62000000476837 reads 119.62. */
    private static final StyleRule CHAT_NUMBERS = StyleRule.of(NumberNode.SIGNIFICANT_DIGITS, 6);

    /** What the command reads: its data and how to name it in the reply. */
    private record Target(String description, CompoundTag data) {
    }

    @FunctionalInterface
    private interface TargetResolver {
        Target resolve(CommandContext<ServerCommandSource> context) throws CommandSyntaxException;
    }

    public static void register(CommandDispatcher<ServerCommandSource> dispatcher, CommandDescriptions descs) {
        TargetResolver self = ctx -> entityTarget(ctx.getSource().getEntity());
        TargetResolver byId = ctx -> entityTarget(findEntity(ctx, IntegerArgumentType.getInteger(ctx, "id")));
        TargetResolver block = ctx -> blockTarget(
            ctx,
            IntegerArgumentType.getInteger(ctx, "x"),
            IntegerArgumentType.getInteger(ctx, "y"),
            IntegerArgumentType.getInteger(ctx, "z")
        );

        dispatcher.register(literal("data").then(literal("get")
            .then(literal("entity")
                .then(withPath(literal("@s"), self, descs, "Prints your NBT"))
                .then(withPath(argument("id", IntegerArgumentType.integer()), byId, descs, "Prints an entity's NBT")))
            .then(literal("block").then(argument("x", IntegerArgumentType.integer())
                .then(argument("y", IntegerArgumentType.integer())
                    .then(withPath(argument("z", IntegerArgumentType.integer()), block, descs, "Prints a block entity's NBT")))))));
    }

    /** Makes the node run the command, and adds the optional path and scale after it. */
    private static <B extends ArgumentBuilder<ServerCommandSource, B>> B withPath(
        B node,
        TargetResolver target,
        CommandDescriptions descs,
        String description
    ) {
        return node
            .executes(descs.attach(ctx -> get(ctx, target.resolve(ctx), null, null), description))
            .then(argument("path", NbtPathArgument.path())
                .executes(ctx -> get(ctx, target.resolve(ctx), ctx.getArgument("path", NbtPath.class), null))
                .then(argument("scale", DoubleArgumentType.doubleArg())
                    .executes(ctx -> get(
                        ctx,
                        target.resolve(ctx),
                        ctx.getArgument("path", NbtPath.class),
                        DoubleArgumentType.getDouble(ctx, "scale")
                    ))));
    }

    private static Target entityTarget(Entity entity) {
        var data = new CompoundTag();
        entity.saveWithoutId(data);
        Object type = EntityIO.classIdMap.get(entity.getClass());
        String name = type != null ? type.toString() : entity.getClass().getSimpleName();
        return new Target(name + " #" + entity.id + " has the following entity data: ", data);
    }

    private static Entity findEntity(CommandContext<ServerCommandSource> context, int id)
        throws CommandSyntaxException {
        @SuppressWarnings("unchecked")
        var entities = (List<Entity>) context.getSource().getLevel().entities;
        for (Entity entity : entities) {
            if (entity.id == id) {
                return entity;
            }
        }
        throw NO_ENTITY.create(id);
    }

    private static Target blockTarget(CommandContext<ServerCommandSource> context, int x, int y, int z)
        throws CommandSyntaxException {
        if (y < 0 || y >= 128) {
            throw OUT_OF_WORLD.create();
        }
        Level level = context.getSource().getLevel();
        if (!((ExWorld) level).ac$hasChunk(x >> 4, z >> 4)) {
            throw NOT_LOADED.create();
        }
        // Level.getTileEntity would create a missing block entity and log an error for other blocks.
        TileEntity tileEntity = ((ExWorld) level).ac$tryGetTileEntity(x, y, z, null);
        if (tileEntity == null) {
            throw NOT_BLOCK_ENTITY.create();
        }
        var data = new CompoundTag();
        tileEntity.save(data);
        return new Target(x + ", " + y + ", " + z + " has the following block data: ", data);
    }

    private static int get(
        CommandContext<ServerCommandSource> context,
        Target target,
        @Nullable NbtPath path,
        @Nullable Double scale
    ) throws CommandSyntaxException {
        Tag tag = target.data;
        if (path != null) {
            tag = path.get(target.data);
            if (tag == null) {
                throw NOTHING_FOUND.create(path);
            }
        }

        int result;
        if (scale != null) {
            if (!((Object) tag instanceof NumericTag number)) {
                throw NOT_NUMERIC.create(path);
            }
            result = (int) Math.floor(number.doubleValue() * scale);
        }
        else {
            result = path == null ? 1 : resultOf(tag);
        }

        Node value = new NodeBuilderTagVisitor(null, Node.text(' '), null)
            .resetAndBuild(tag)
            .withStyle(CHAT_NUMBERS);
        ((ExInGameHud) context.getSource().getClient().gui).addMessage(
            ListNode.of(Node.text(target.description), value));
        return result;
    }

    /** What Minecraft returns for a tag at a path: a number's value, else its size or length. */
    private static int resultOf(Tag tag) {
        if ((Object) tag instanceof NumericTag number) {
            return (int) Math.floor(number.doubleValue());
        }
        return switch (tag) {
            case CompoundTag compound -> ((ExCompoundTag) compound).keySet().size();
            case ListTag list -> list.size();
            case ByteArrayTag array -> array.data.length;
            case IntArrayTag array -> array.data.length;
            case LongArrayTag array -> array.data.length;
            case StringTag string -> string.contents.length();
            default -> throw new IllegalStateException("Unexpected tag in NBT data: " + tag);
        };
    }
}
