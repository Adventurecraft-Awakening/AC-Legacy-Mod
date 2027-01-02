package dev.adventurecraft.awakening.common;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.*;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.tree.CommandNode;
import dev.adventurecraft.awakening.chat.ChatFormat;
import dev.adventurecraft.awakening.client.gui.AC_ChatScreen;
import dev.adventurecraft.awakening.client.gui.ChatHistory;
import dev.adventurecraft.awakening.common.gui.AC_GuiMapEditHUD;
import dev.adventurecraft.awakening.common.gui.AC_GuiScriptStats;
import dev.adventurecraft.awakening.common.gui.AC_GuiTextureAtlas;
import dev.adventurecraft.awakening.common.gui.AC_GuiWorldConfig;
import dev.adventurecraft.awakening.commands.DataCommand;
import dev.adventurecraft.awakening.dom.ArrayListNode;
import dev.adventurecraft.awakening.dom.ExceptionNode;
import dev.adventurecraft.awakening.dom.ListNode;
import dev.adventurecraft.awakening.dom.Node;
import dev.adventurecraft.awakening.dom.StyleRule;
import dev.adventurecraft.awakening.extension.client.ExMinecraft;
import dev.adventurecraft.awakening.extension.client.gui.ExInGameHud;
import dev.adventurecraft.awakening.extension.client.render.ExWorldEventRenderer;
import dev.adventurecraft.awakening.extension.entity.ExEntity;
import dev.adventurecraft.awakening.extension.entity.ExMob;
import dev.adventurecraft.awakening.extension.entity.player.ExPlayerEntity;
import dev.adventurecraft.awakening.extension.world.ExWorld;
import dev.adventurecraft.awakening.extension.world.ExWorldProperties;
import dev.adventurecraft.awakening.js.CodeSite;
import dev.adventurecraft.awakening.js.ScopeInspector;

import java.io.IOException;
import java.util.*;

import dev.adventurecraft.awakening.world.GameRules;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;

import static dev.adventurecraft.awakening.common.CommandUtils.*;

public class ServerCommands {

    private static final StyleRule HEADER_STYLE = ChatFormat.DARK_GREEN.toStyle();
    private static final StyleRule DESCRIPTION_STYLE = ChatFormat.YELLOW.toStyle();
    private static final StyleRule ERROR_STYLE = ChatFormat.RED.toStyle();
    private static final StyleRule BRACKET_STYLE = ChatFormat.GREEN.toStyle();
    private static final StyleRule ARGUMENT_STYLE = ChatFormat.GRAY.toStyle();
    private static final StyleRule TYPE_STYLE = ChatFormat.DARK_AQUA.toStyle();

    /** The command that runs a script. Its argument is code, which chat has its own suggestions for. */
    public static final String EVAL = "eval";

    /** Commands that the game runs itself on a server too, instead of sending them. */
    public static void registerClientCommands(
        CommandDispatcher<ServerCommandSource> dispatcher,
        CommandDescriptions descs
    ) {
        dispatcher.register(literal("chathistory")
            .executes(descs.attach(
                ServerCommands::cmdChatHistory,
                "Get the state of chat history"
            ))
            .then(literal("enable").executes(descs.attach(
                ctx -> cmdSetChatHistory(ctx, true),
                "Enable chat history. May keep sensitive information"
            )))
            .then(literal("disable").executes(descs.attach(
                ctx -> cmdSetChatHistory(ctx, false),
                "Disable chat history. Does not clear previous history"
            )))
            .then(literal("clear").executes(descs.attach(
                ServerCommands::cmdChatHistoryClear,
                "Clears chat history"
            ))));
    }

    public static void registerCommands(CommandDispatcher<ServerCommandSource> dispatcher, CommandDescriptions descs) {

        dispatcher.register(literal("config").executes(descs.attach(
            ServerCommands::cmdConfig,
            "Opens world configuration"
        )));

        dispatcher.register(literal("test").executes(ServerCommands::cmdTest));

        dispatcher.register(literal(EVAL).then(argument("code", StringArgumentType.greedyString())
            .executes(descs.attach(ServerCommands::cmdEval, "Runs JavaScript code"))));

        dispatcher.register(literal("scriptstats").executes(ServerCommands::cmdScriptStats));

        dispatcher.register(literal("textureatlas").executes(ServerCommands::cmdTextureAtlas));

        dispatcher.register(literal("day").executes(descs.attach(ServerCommands::cmdDay, "Changes time to daytime")));

        dispatcher.register(literal("night").executes(descs.attach(
            ServerCommands::cmdNight,
            "Changes time to nighttime"
        )));

        dispatcher.register(literal("removemobs").executes(descs.attach(
            ServerCommands::cmdRemoveMobs,
            "Sets all mobs except the player as dead"
        )));

        dispatcher.register(literal("resetblocks").executes(descs.attach(
            ServerCommands::cmdResetBlocks,
            "Resets all blocks in loaded chunks"
        )));

        dispatcher.register(literal("cameraclear").executes(ServerCommands::cmdCameraClear));

        dispatcher.register(literal("fullbright").executes(ServerCommands::cmdFullBright));

        dispatcher.register(literal("scriptstatreset").executes(ServerCommands::cmdScriptStatReset));
    }

    public static void registerCommandsWithArgs(
        CommandDispatcher<ServerCommandSource> dispatcher,
        CommandDescriptions descs
    ) {

        DataCommand.register(dispatcher, descs);

        dispatcher.register(optionalArg(
            literal("health"),
            "amount",
            IntegerArgumentType.integer(1),
            descs.attach(ServerCommands::cmdHealth, "Sets health and max health")
        ));

        dispatcher.register(optionalArg(
            literal("undo"),
            "amount",
            IntegerArgumentType.integer(1),
            ServerCommands::cmdUndo
        ));

        dispatcher.register(optionalArg(
            literal("redo"),
            "amount",
            IntegerArgumentType.integer(1),
            ServerCommands::cmdRedo
        ));

        dispatcher.register(optionalArg(
            literal("mapedit"),
            "value",
            BoolArgumentType.bool(),
            descs.attach(ServerCommands::cmdMapEdit, "Toggles map editing mode")
        ));

        dispatcher.register(optionalArg(
            literal("renderpaths"),
            "value",
            BoolArgumentType.bool(),
            ServerCommands::cmdRenderPaths
        ));

        dispatcher.register(optionalArg(
            literal("renderfov"),
            "value",
            BoolArgumentType.bool(),
            ServerCommands::cmdRenderFov
        ));

        dispatcher.register(optionalArg(
            literal("rendercollisions"),
            "value",
            BoolArgumentType.bool(),
            ServerCommands::cmdRenderCollisions
        ));

        dispatcher.register(optionalArg(
            literal("renderrays"),
            "value",
            BoolArgumentType.bool(),
            ServerCommands::cmdRenderRays
        ));

        dispatcher.register(optionalArg(
            literal("fluidcollision"),
            "value",
            BoolArgumentType.bool(),
            ServerCommands::cmdFluidCollision
        ));

        dispatcher.register(optionalArg(
            literal("fly"),
            "value",
            BoolArgumentType.bool(),
            descs.attach(ServerCommands::cmdFly, "Toggles flying")
        ));

        dispatcher.register(requiredArg(
            literal("fly"),
            "speed",
            FloatArgumentType.floatArg(0, 1000),
            descs.attach(ServerCommands::cmdFlightSpeed, "Sets flight speed")
        ));

        dispatcher.register(optionalArg(
            literal("noclip"),
            "value",
            BoolArgumentType.bool(),
            descs.attach(ServerCommands::cmdNoClip, "Toggles no clip")
        ));

        dispatcher.register(requiredArg(
            literal("cameraadd"),
            "time",
            FloatArgumentType.floatArg(),
            ServerCommands::cmdCameraAdd
        ));

        {
            var node = dispatcher.register(optionalArg(
                literal("help"), "page", IntegerArgumentType.integer(1), descs.attach(
                    (ctx, page) -> ServerCommands.cmdHelp(ctx, dispatcher, descs, page),
                    "Gets the first page of available commands"
                )
            ));
            descs.attach(node.getChild("page").getCommand(), "Gets a page of available commands");
        }

        var helpNode = dispatcher.register(requiredArg(
            literal("help"),
            "path",
            StringArgumentType.greedyString(),
            (ctx, name) -> ServerCommands.cmdHelp(ctx, dispatcher, descs, name)
        ));
        descs.attach(helpNode.getChild("path").getCommand(), "Gets the description of a command node");

        {
            var builder = literal("gamerule").executes( //
                (ctx) -> ServerCommands.cmdHelp(ctx, dispatcher, descs, "gamerule"));

            for (var entry : GameRules.internalEntries()) {
                var key = entry.getKey();
                String name = key.id().split(":")[1]; // FIXME: proper registry ID

                //noinspection unchecked
                var argType = (ArgumentType<Object>) entry.getValue().getArgumentType();
                var ruleBuilder = optionalArg(
                    literal(name),
                    "value",
                    argType,
                    (ctx, val) -> cmdSetGameRule(ctx, key, val)
                );
                builder = builder.then(ruleBuilder);
            }
            dispatcher.register(builder);
        }

        // TODO: save/restore for undostacks
        dispatcher.register(literal("undostack")
            .executes(descs.attach(ServerCommands::cmdUndoStack, "Gets info about the undo stack"))
            .then(literal("clear").executes(descs.attach(ServerCommands::cmdUndoStackClear, "Clears the undo stack"))));
    }

    public static int cmdEval(CommandContext<ServerCommandSource> context) {
        var source = context.getSource();
        String code = StringArgumentType.getString(context, "code");
        var gui = (ExInGameHud) source.getClient().gui;
        var script = ((ExWorld) source.getLevel()).getScript();
        script.runString(CodeSite.preferObject(code), "<cmd>", value -> {
            var result = new ScopeInspector(script.getContext(), script.runScope).describeResult(value);
            gui.addMessage(ListNode.of(Node.text("(JS) "), result));
        });
        return Command.SINGLE_SUCCESS;
    }

    public static int cmdChatHistory(CommandContext<ServerCommandSource> context) {
        var client = context.getSource().getClient();
        ((ExInGameHud) client.gui).addMessage(Node.text(AC_ChatScreen.isHistoryOn(client.player)
            ? "Chat history is enabled."
            : "Chat history is disabled."));
        return Command.SINGLE_SUCCESS;
    }

    private static int cmdSetChatHistory(CommandContext<ServerCommandSource> context, boolean on) {
        var client = context.getSource().getClient();
        try {
            ChatHistory.setOn(AC_ChatScreen.getHistoryFile(client.player), on);
        }
        catch (IOException ex) {
            return failChatHistory(context, (on ? "enable" : "disable") + " chat history", ex);
        }
        return cmdChatHistory(context);
    }

    private static int cmdChatHistoryClear(CommandContext<ServerCommandSource> context) {
        var client = context.getSource().getClient();
        try {
            ChatHistory.clear(AC_ChatScreen.getHistoryFile(client.player));
        }
        catch (IOException ex) {
            return failChatHistory(context, "clear chat history", ex);
        }
        ((ExInGameHud) client.gui).addMessage(Node.text("Chat history cleared."));
        return Command.SINGLE_SUCCESS;
    }

    private static int failChatHistory(CommandContext<ServerCommandSource> context, String action, IOException ex) {
        ((ExInGameHud) context.getSource().getClient().gui).addMessage(ListNode.of(
            Node.text("Failed to " + action + ": "), new ExceptionNode(ex)
        ).withStyle(ERROR_STYLE)); // Also logs it.
        return 0;
    }

    public static int cmdConfig(CommandContext<ServerCommandSource> context) {
        var source = context.getSource();
        var world = source.getLevel();
        if (world != null) {
            source.getClient().setScreen(new AC_GuiWorldConfig(world));
            return Command.SINGLE_SUCCESS;
        }
        return 0;
    }

    public static int cmdTest(CommandContext<ServerCommandSource> context) {
        var source = context.getSource();
        var world = source.getLevel();
        if (world != null) {
            source.getClient().setScreen(new AC_GuiMapEditHUD(world));
            return Command.SINGLE_SUCCESS;
        }
        return 0;
    }

    public static int cmdScriptStats(CommandContext<ServerCommandSource> context) {
        var source = context.getSource();
        var world = source.getLevel();
        if (world != null) {
            source.getClient().setScreen(new AC_GuiScriptStats(world));
            return Command.SINGLE_SUCCESS;
        }
        return 0;
    }

    public static int cmdTextureAtlas(CommandContext<ServerCommandSource> context) {
        var source = context.getSource();
        source.getClient().setScreen(new AC_GuiTextureAtlas());
        return Command.SINGLE_SUCCESS;
    }

    public static int cmdDay(CommandContext<ServerCommandSource> context) {
        var world = context.getSource().getLevel();
        if (world instanceof ExWorld exWorld) {
            exWorld.setTimeOfDay(0L);
            return Command.SINGLE_SUCCESS;
        }
        return 0;
    }

    public static int cmdNight(CommandContext<ServerCommandSource> context) {
        var world = context.getSource().getLevel();
        if (world instanceof ExWorld exWorld) {
            exWorld.setTimeOfDay(14000L);
            return Command.SINGLE_SUCCESS;
        }
        return 0;
    }

    public static int cmdRemoveMobs(CommandContext<ServerCommandSource> context) {
        var source = context.getSource();
        var world = source.getLevel();
        if (world == null) {
            return 0;
        }

        int mobCount = 0;
        int count = 0;
        var entities = (List<Entity>) world.entities;
        //noinspection ForLoopReplaceableByForEach - iterator ConcurrentModification
        for (int i = 0; i < entities.size(); i++) {
            Entity entity = entities.get(i);
            if (entity instanceof Mob && !(entity instanceof Player)) {
                mobCount++;
                if (!entity.removed) {
                    entity.remove();
                    count++;
                }
            }
        }

        ((ExInGameHud) source.getClient().gui).addMessage(Node.text(String.format("Removed %d out of %d mobs", count, mobCount)));
        return count;
    }

    public static int cmdResetBlocks(CommandContext<ServerCommandSource> context) {
        var source = context.getSource();
        if (source.getLevel() != null) {
            var client = source.getClient();
            ((ExWorldEventRenderer) client.levelRenderer).resetAll();

            ((ExInGameHud) client.gui).addMessage(Node.text("Reset all blocks in loaded chunks"));
            return Command.SINGLE_SUCCESS;
        }
        return 0;
    }

    public static int cmdCameraClear(CommandContext<ServerCommandSource> context) {
        var client = context.getSource().getClient();
        var activeCamera = ((ExMinecraft) client).getActiveCutsceneCamera();
        if (activeCamera != null) {
            int pointCount = activeCamera.cameraPoints.size();
            activeCamera.clearPoints();
            activeCamera.loadCameraEntities();

            ((ExInGameHud) client.gui).addMessage(Node.text(String.format("Cleared %d camera points", pointCount)));
            return pointCount;
        }
        ((ExInGameHud) client.gui).addMessage(Node.text("Need to be editing a camera block"));
        return 0;
    }

    public static int cmdFullBright(CommandContext<ServerCommandSource> context) {
        var source = context.getSource();
        var world = source.getLevel();
        if (world != null) {
            for (int i = 0; i < 16; ++i) {
                world.dimension.brightnessRamp[i] = 1.0F;
            }
            ((ExWorldEventRenderer) source.getClient().levelRenderer).updateAllTheRenderers();

            return Command.SINGLE_SUCCESS;
        }
        return 0;
    }

    public static int cmdScriptStatReset(CommandContext<ServerCommandSource> context) {
        var source = context.getSource();
        var world = source.getLevel();
        if (world instanceof ExWorld exWorld) {
            var infos = exWorld.getScriptHandler().getScripts();
            int count = infos.size();
            for (AC_JScriptInfo info : infos) {
                info.clear();
            }

            ((ExInGameHud) source.getClient().gui).addMessage(Node.text(String.format("Reset %d script stats", count)));
            return count;
        }
        return 0;
    }

    public static int cmdHealth(CommandContext<ServerCommandSource> context, Integer amount) {
        var source = context.getSource();
        var entity = source.getEntity();
        if (entity instanceof Mob livingEntity) {
            int health = amount != null ? amount : 12;
            livingEntity.health = health;
            ((ExMob) livingEntity).setMaxHealth(health);
            if (livingEntity instanceof ExPlayerEntity exPlayer) {
                exPlayer.setHeartPiecesCount(0);
            }

            return Command.SINGLE_SUCCESS;
        }
        return 0;
    }

    public static int cmdUndo(CommandContext<ServerCommandSource> context, Integer amount) {
        return cmdUndo(context.getSource(), amount);
    }

    public static int cmdUndo(ServerCommandSource source, Integer amount) {
        var world = source.getLevel();
        if (world instanceof ExWorld exWorld) {
            var undoStack = exWorld.getUndoStack();
            int reqCount = amount != null ? amount : 1;
            int count = Math.min(reqCount, undoStack.undoStack.size());
            for (int i = 0; i < count; i++) {
                undoStack.undo(world);
            }

            ((ExInGameHud) source.getClient().gui).addMessage(Node.text(String.format(
                "Undone %d actions (Undos left: %d, Redos left: %d)",
                count,
                undoStack.undoStack.size(),
                undoStack.redoStack.size()
            )));
            return count;
        }
        return 0;
    }

    public static int cmdRedo(CommandContext<ServerCommandSource> context, Integer amount) {
        return cmdRedo(context.getSource(), amount);
    }

    public static int cmdRedo(ServerCommandSource source, Integer amount) {
        var world = source.getLevel();
        if (world instanceof ExWorld exWorld) {
            var undoStack = exWorld.getUndoStack();
            int reqCount = amount != null ? amount : 1;
            int count = Math.min(reqCount, undoStack.redoStack.size());
            for (int i = 0; i < count; i++) {
                undoStack.redo(world);
            }

            ((ExInGameHud) source.getClient().gui).addMessage(Node.text(String.format(
                "Redone %d actions (Undos left: %d, Redos left: %d)",
                count,
                undoStack.undoStack.size(),
                undoStack.redoStack.size()
            )));
            return count;
        }
        return 0;
    }

    public static int cmdMapEdit(CommandContext<ServerCommandSource> context, Boolean value) {
        var client = context.getSource().getClient();
        AC_DebugMode.levelEditing = value != null ? value : !AC_DebugMode.levelEditing;

        ((ExInGameHud) client.gui).addMessage(Node.text(String.format("Level Editing: %b", AC_DebugMode.levelEditing)));
        return Command.SINGLE_SUCCESS;
    }

    public static int cmdRenderPaths(CommandContext<ServerCommandSource> context, Boolean value) {
        var client = context.getSource().getClient();
        AC_DebugMode.renderPaths = value != null ? value : !AC_DebugMode.renderPaths;

        ((ExInGameHud) client.gui).addMessage(Node.text(String.format("Render Paths: %b", AC_DebugMode.renderPaths)));
        return Command.SINGLE_SUCCESS;
    }

    public static int cmdRenderFov(CommandContext<ServerCommandSource> context, Boolean value) {
        var client = context.getSource().getClient();
        AC_DebugMode.renderFov = value != null ? value : !AC_DebugMode.renderFov;

        ((ExInGameHud) client.gui).addMessage(Node.text(String.format("Render FOV: %b", AC_DebugMode.renderFov)));
        return Command.SINGLE_SUCCESS;
    }

    public static int cmdRenderCollisions(CommandContext<ServerCommandSource> context, Boolean value) {
        var client = context.getSource().getClient();
        AC_DebugMode.renderCollisions = value != null ? value : !AC_DebugMode.renderCollisions;

        ((ExInGameHud) client.gui).addMessage(Node.text(String.format("Render Collisions: %b", AC_DebugMode.renderCollisions)));
        return Command.SINGLE_SUCCESS;
    }

    public static int cmdRenderRays(CommandContext<ServerCommandSource> context, Boolean value) {
        var client = context.getSource().getClient();
        AC_DebugMode.renderRays = value != null ? value : !AC_DebugMode.renderRays;

        ((ExInGameHud) client.gui).addMessage(Node.text(String.format("Render Rays: %b", AC_DebugMode.renderRays)));
        return Command.SINGLE_SUCCESS;
    }

    public static int cmdFluidCollision(CommandContext<ServerCommandSource> context, Boolean value) {
        var client = context.getSource().getClient();
        AC_DebugMode.isFluidHittable = value != null ? value : !AC_DebugMode.isFluidHittable;

        ((ExInGameHud) client.gui).addMessage(Node.text(String.format("Fluid Collision: %b", AC_DebugMode.isFluidHittable)));
        return Command.SINGLE_SUCCESS;
    }

    public static int cmdFly(CommandContext<ServerCommandSource> context, Boolean value) {
        var source = context.getSource();
        var entity = source.getEntity();
        if (entity instanceof ExEntity exEntity) {
            exEntity.setIsFlying(value != null ? value : !exEntity.getIsFlying());

            ((ExInGameHud) source.getClient().gui).addMessage(Node.text(String.format(
                "Flying: %b (speed: %s)",
                exEntity.getIsFlying(),
                exEntity.getFlightSpeed()
            )));
            return Command.SINGLE_SUCCESS;
        }
        return 0;
    }

    public static int cmdFlightSpeed(CommandContext<ServerCommandSource> context, Float value) {
        var source = context.getSource();
        var entity = source.getEntity();
        if (entity instanceof ExEntity exEntity) {
            if (value != null) {
                exEntity.setFlightSpeed(value);
            }
            ((ExInGameHud) source.getClient().gui).addMessage(Node.text(String.format("Flight speed: %s", exEntity.getFlightSpeed())));
            return Command.SINGLE_SUCCESS;
        }
        return 0;
    }

    public static int cmdNoClip(CommandContext<ServerCommandSource> context, Boolean value) {
        var source = context.getSource();
        var entity = source.getEntity();
        if (entity instanceof ExEntity exEntity) {
            entity.noPhysics = value != null ? value : !entity.noPhysics;
            if (entity.noPhysics) {
                exEntity.setIsFlying(true);
            }

            ((ExInGameHud) source.getClient().gui).addMessage(Node.text(String.format("NoClip: %b", entity.noPhysics)));
            return Command.SINGLE_SUCCESS;
        }
        return 0;
    }

    public static int cmdSetGameRule(CommandContext<ServerCommandSource> context, GameRules.Key<?> key, Object value) {
        var source = context.getSource();
        var world = source.getLevel();
        if (world == null) {
            return 0;
        }

        var props = (ExWorldProperties) world.levelData;
        var rule = props.getGameRules().find(key);
        if (value != null) {
            rule.set(value);
        }
        ((ExInGameHud) source.getClient().gui).addMessage(Node.text(String.format("%s = %b", key.id(), rule.get())));
        return Command.SINGLE_SUCCESS;
    }

    public static int cmdCameraAdd(CommandContext<ServerCommandSource> context, float time) {
        var source = context.getSource();
        var client = source.getClient();
        var entity = source.getEntity();

        AC_CutsceneCamera activeCamera = ((ExMinecraft) client).getActiveCutsceneCamera();
        if (activeCamera != null) {
            float x = (float) entity.x;
            float y = (float) (entity.y - (double) entity.heightOffset + 1.62D);
            float z = (float) entity.z;
            activeCamera.addCameraPoint(time, x, y, z, entity.yRot, entity.xRot, AC_CutsceneCameraBlendType.QUADRATIC);
            activeCamera.loadCameraEntities();

            ((ExInGameHud) client.gui).addMessage(Node.text("Camera point added"));
            return Command.SINGLE_SUCCESS;
        }
        ((ExInGameHud) client.gui).addMessage(Node.text("Need to be editing a camera block"));
        return 0;
    }

    public static int cmdHelp(
        CommandContext<ServerCommandSource> context,
        CommandDispatcher<ServerCommandSource> dispatcher,
        CommandDescriptions descriptions,
        Integer page
    ) {

        int commandsPerPage = 8;
        int currentPage = page != null ? (page - 1) : 0;
        var source = context.getSource();
        var client = source.getClient();

        var usageMap = dispatcher.getSmartUsage(dispatcher.getRoot(), source);
        int pageCount = (usageMap.size() + commandsPerPage - 1) / commandsPerPage;
        ((ExInGameHud) client.gui).addMessage(
            Node.text(String.format("Help page %d out of %d:", currentPage + 1, pageCount), HEADER_STYLE));

        int logCount = usageMap
            .keySet()
            .stream()
            .skip((long) currentPage * commandsPerPage)
            .limit(commandsPerPage)
            .map(node -> {
                var lines = new ArrayList<Node>();
                var stack = new ArrayDeque<CommandNode<ServerCommandSource>>();
                stack.push(node);

                Node usage = ListNode.of(Node.text("/"), colorizeUsage(usageMap.get(node)));
                lines.add(withDescription(usage, descriptions.getDescription(stack)));

                for (var child : node.getChildren()) {
                    stack.push(child);
                    createCommandTree(stack, descriptions, "  ", lines);
                    stack.pop();
                }

                ((ExInGameHud) client.gui).addMessage(joinLines(lines));
                return 1;
            })
            .reduce(0, Integer::sum);
        return logCount;
    }

    private static void createCommandTree(
        Deque<CommandNode<ServerCommandSource>> nodeStack,
        CommandDescriptions descriptions,
        String prefix,
        List<Node> output
    ) {
        var node = nodeStack.peek();
        for (var child : node.getChildren()) {
            nodeStack.push(child);
            createCommandTree(nodeStack, descriptions, "  " + prefix, output);
            nodeStack.pop();
        }

        String description = descriptions.getDescription(nodeStack);
        if (!description.isEmpty()) {
            Node usage = ListNode.of(Node.text(prefix), colorizeUsage(node.getUsageText()));
            output.add(withDescription(usage, description));
        }
    }

    /** Colors the arguments in a usage, such as {@code <page:int>}. */
    private static Node colorizeUsage(String usage) {
        var out = new ArrayListNode();
        StyleRule style = StyleRule.EMPTY;
        int start = 0;
        for (int i = 0; i < usage.length(); i++) {
            char c = usage.charAt(i);
            if (c != '<' && c != ':' && c != '>') {
                continue;
            }
            out.add(Node.text(usage.substring(start, i), style));
            out.add(Node.text(c, c == ':' ? StyleRule.EMPTY : BRACKET_STYLE));
            style = switch (c) {
                case '<' -> ARGUMENT_STYLE;
                case ':' -> TYPE_STYLE;
                default -> StyleRule.EMPTY;
            };
            start = i + 1;
        }
        out.add(Node.text(usage.substring(start), style));
        return out;
    }

    private static Node withDescription(Node usage, String description) {
        return description.isEmpty() ? usage : ListNode.of(usage, Node.text(" - " + description, DESCRIPTION_STYLE));
    }

    private static Node joinLines(List<Node> lines) {
        var out = new ArrayListNode();
        for (Node line : lines) {
            if (!out.isEmpty()) {
                out.add(Node.text("\n"));
            }
            out.add(line);
        }
        return out;
    }

    public static int cmdHelp(
        CommandContext<ServerCommandSource> context,
        CommandDispatcher<ServerCommandSource> dispatcher,
        CommandDescriptions descriptions,
        String path
    ) {
        var source = context.getSource();
        var client = source.getClient();
        var lines = new ArrayList<Node>();
        int result;

        var stack = new ArrayDeque<CommandNode<ServerCommandSource>>();
        findNode(dispatcher.getRoot(), Arrays.asList(path.split(" ")), stack);

        if (!stack.isEmpty()) {
            Node header = ListNode.of(
                Node.text("Command help for \"", HEADER_STYLE), Node.text(path), Node.text("\"", HEADER_STYLE));
            lines.add(withDescription(header, descriptions.getDescription(stack)));

            var usageMap = dispatcher.getSmartUsage(stack.peek(), source);
            result = usageMap.keySet().stream().map(node -> {
                stack.push(node);
                lines.add(withDescription(colorizeUsage(usageMap.get(node)), descriptions.getDescription(stack)));
                stack.pop();
                return 1;
            }).reduce(0, Integer::sum);
        }
        else {
            lines.add(ListNode.of(
                Node.text("No command node for \"", ERROR_STYLE), Node.text(path), Node.text("\"", ERROR_STYLE)));
            result = 0;
        }
        ((ExInGameHud) client.gui).addMessage(joinLines(lines));
        return result;
    }

    public static int cmdUndoStack(CommandContext<ServerCommandSource> context) {
        var source = context.getSource();
        var world = source.getLevel();
        if (world instanceof ExWorld exWorld) {
            var undoStack = exWorld.getUndoStack();

            ((ExInGameHud) source.getClient().gui).addMessage(Node.text(String.format(
                "Undos left: %d, Redos left: %d",
                undoStack.undoStack.size(),
                undoStack.redoStack.size()
            )));
            return Command.SINGLE_SUCCESS;
        }
        return 0;
    }

    public static int cmdUndoStackClear(CommandContext<ServerCommandSource> context) {
        var source = context.getSource();
        var world = source.getLevel();
        if (world instanceof ExWorld exWorld) {
            var undoStack = exWorld.getUndoStack();
            int undoCount = undoStack.undoStack.size();
            int redoCount = undoStack.redoStack.size();
            undoStack.clear();

            ((ExInGameHud) source.getClient().gui).addMessage(Node.text(String.format(
                "Undos cleared: %d, Redos cleared: %d",
                undoCount,
                redoCount
            )));
            return Command.SINGLE_SUCCESS;
        }
        return 0;
    }

    private static <S> int findNode(CommandNode<S> root, Collection<String> path, Deque<CommandNode<S>> stack) {
        int count = 0;
        for (String name : path) {
            root = root.getChild(name);
            if (root == null) {
                break;
            }
            stack.push(root);
            count++;
        }
        return count;
    }
}

