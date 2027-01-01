package dev.adventurecraft.awakening.checks;

import com.mojang.brigadier.context.StringRange;
import com.mojang.brigadier.suggestion.Suggestion;
import dev.adventurecraft.awakening.ACMod;
import dev.adventurecraft.awakening.client.ScreenshotSaver;
import dev.adventurecraft.awakening.client.gui.AC_ChatScreen;
import dev.adventurecraft.awakening.client.gui.EditSelection;
import dev.adventurecraft.awakening.client.gui.components.AC_EditBox;
import dev.adventurecraft.awakening.client.gui.components.SuggestionPopup;
import dev.adventurecraft.awakening.common.AC_ChatMessage;
import dev.adventurecraft.awakening.common.AC_DebugMode;
import dev.adventurecraft.awakening.common.AC_MapInfo;
import dev.adventurecraft.awakening.common.gui.AC_GuiMapSelect;
import dev.adventurecraft.awakening.dom.Node;
import dev.adventurecraft.awakening.extension.client.gui.screen.ExSignEditScreen;
import dev.adventurecraft.awakening.extension.client.render.ExTextRenderer;
import dev.adventurecraft.awakening.extension.world.ExWorld;
import dev.adventurecraft.awakening.js.CodeTree;
import dev.adventurecraft.awakening.layout.IntPoint;
import dev.adventurecraft.awakening.layout.IntRect;
import dev.adventurecraft.awakening.text.LineBreaker;
import dev.adventurecraft.awakening.text.StyleSchema;
import dev.adventurecraft.awakening.text.TextLayout;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Option;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.OptionButton;
import net.minecraft.client.gui.screens.OptionsScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.SignEditScreen;
import net.minecraft.client.multiplayer.MultiplayerLocalPlayer;
import net.minecraft.client.renderer.Tesselator;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.tile.Tile;
import net.minecraft.world.level.tile.entity.SignTileEntity;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.IntPredicate;
import java.util.function.IntSupplier;
import java.util.stream.IntStream;

/**
 * Checks chat in the running game: its keys, {@code /eval} and the suggestions. Also signs and the difficulty. Logs
 * "chatcheck:" lines, takes screenshots and then closes the game. Needs an empty map "chatcheck", and no saves or chat history of it.
 */
public final class ChatCheck {
    private static final String MAP = "chatcheck", SAVE = MAP + " - Save 1";
    private static final List<IntPredicate> steps = new ArrayList<>();
    private static Minecraft mc;
    private static int index, frames, ticks, fails, passes, count;

    private static void log(String s, Object... a) { ACMod.LOGGER.info("chatcheck: " + s.formatted(a)); }
    private static void expect(boolean ok, String what, Object seen) {
        if (ok) passes++; else fails++;
        log("%s %s | saw: %s", ok ? "PASS" : "FAIL", what, seen);
    }
    private static void once(Runnable r) { steps.add(i -> { r.run(); return true; }); }
    /** Waits until the last change is on the screen. */
    private static void drawn() { steps.add(i -> i >= 1); }
    /** Only for what the game itself does in ticks, since they are much slower than frames. */
    private static void waitTicks(int n) { steps.add(i -> ticks >= n); }
    /** Waits until the suggestions and the result for the text are there and drawn. */
    private static void settle() {
        drawn(); // Drawing is what asks for the result.
        steps.add(i -> !(mc.screen instanceof AC_ChatScreen) ||
            !(Boolean) get(CS, suggestions(), "isPending") && !(Boolean) get(CS, suggestions(), "isResultPending"));
        drawn();
    }

    public static void tick() { ticks++; }

    /** Runs the steps between frames. Each gets the number of frames that it has waited for. */
    public static void afterRender(Minecraft minecraft) {
        mc = minecraft;
        if (steps.isEmpty()) addSteps();
        if (index >= steps.size()) return;
        try {
            // As many steps as don't have to wait.
            while (index < steps.size() && steps.get(index).test(frames++)) { index++; frames = ticks = 0; }
            if (ticks > 1200) throw new IllegalStateException("step timed out");
        }
        catch (Throwable ex) {
            // Later steps build on this one, so stop here.
            fails++;
            ACMod.LOGGER.error("chatcheck: FAIL step {} threw, the rest did not run", index, ex);
            index = steps.size();
        }
        if (index >= steps.size()) { finish(); mc.stop(); }
    }

    /** Tells runGameChecks the result, as the exit code of the game is 0 even after a crash. */
    private static void finish() {
        String result = "%d passed, %d failed".formatted(passes, fails);
        log("done, " + result);
        try { Files.writeString(Minecraft.getWorkingDirectory().toPath().resolve("result.txt"), result); }
        catch (IOException ex) { throw new UncheckedIOException(ex); }
    }

    // Reflection into protected members, so that the real screens handle the input.

    private static Object get(Class<?> c, Object o, String name) {
        try { var f = c.getDeclaredField(name); f.setAccessible(true); return f.get(o); }
        catch (ReflectiveOperationException ex) { throw new RuntimeException(ex); }
    }
    private static void set(Class<?> c, Object o, String name, Object value) {
        try { var f = c.getDeclaredField(name); f.setAccessible(true); f.set(o, value); }
        catch (ReflectiveOperationException ex) { throw new RuntimeException(ex); }
    }
    private static Object call(Class<?> c, Object o, String name, Class<?>[] types, Object... args) {
        try { var m = c.getDeclaredMethod(name, types); m.setAccessible(true); return m.invoke(o, args); }
        catch (ReflectiveOperationException ex) { throw new RuntimeException(ex); }
    }
    private static void key(char c, int key) {
        call(Screen.class, mc.screen, "keyPressed", new Class<?>[] {char.class, int.class}, c, key);
    }
    private static void press(int id) {
        for (Object o : mc.screen.buttons) {
            if (o instanceof Button b && b.id == id) {
                call(Screen.class, mc.screen, "buttonClicked", new Class<?>[] {Button.class}, b);
                return;
            }
        }
        throw new IllegalStateException("no button " + id + " in " + mc.screen);
    }
    private static String box() { return ((AC_EditBox) get(AC_ChatScreen.class, mc.screen, "messageBox")).getValue(); }

    @SuppressWarnings("unchecked")
    private static ArrayDeque<AC_ChatMessage> messages() {
        return (ArrayDeque<AC_ChatMessage>) get(mc.gui.getClass(), mc.gui, "chatMessages");
    }
    private static String lastMessage() {
        var all = messages();
        return all.isEmpty() ? "" : all.getFirst().content.getString();
    }

    // Chat.

    private static void openChat() { once(() -> mc.setScreen(new AC_ChatScreen(mc.player))); }
    /** Whether the box takes keys. The real mouse and keyboard can prevent it, such as when switching to another app. */
    private static boolean takesKeys(int waited) {
        var box = (AC_EditBox) get(AC_ChatScreen.class, mc.screen, "messageBox");
        var held = IntStream.of(Keyboard.KEY_LCONTROL, Keyboard.KEY_RCONTROL, Keyboard.KEY_LMETA, Keyboard.KEY_RMETA)
            .filter(Keyboard::isKeyDown).mapToObj(Keyboard::getKeyName).toList();
        boolean isBlocked = !box.isActive() || !held.isEmpty();
        if (isBlocked && waited == 1) log("waiting to type, focused: %s, held: %s", box.isActive(), held);
        return !isBlocked && box.getTickCount() >= 1;
    }
    private static void type(String line) {
        steps.add(ChatCheck::takesKeys);
        once(() -> {
            for (char c : line.toCharArray()) key(c, Keyboard.KEY_NONE);
            if (!box().equals(line)) throw new IllegalStateException("typed " + line + ", box has " + box());
        });
    }
    private static void enter() { once(() -> key('\r', Keyboard.KEY_RETURN)); }
    private static void send(String line) { openChat(); type(line); enter(); }
    /** Of the last two messages. */
    private static void messageBefore(String what, String part, String last) {
        message("the result after " + what, last);
        once(() -> {
            String text = messages().stream().skip(1).findFirst().map(m -> m.content.getString()).orElse("");
            expect(text.contains(part), what + ": message has \"" + part + "\"", text);
        });
    }
    private static void message(String what, String part) {
        // It may come a few ticks later.
        steps.add(i -> {
            boolean isThere = lastMessage().contains(part);
            if (!isThere && ticks < 20) return false;
            expect(isThere, what + ": message has \"" + part + "\"", lastMessage());
            return true;
        });
    }

    // Menus.

    private static void title() { steps.add(i -> mc.level == null && mc.screen instanceof TitleScreen && i > 10); }
    private static void inWorld(String save) {
        steps.add(i -> mc.level != null && mc.player != null && i > 10);
        once(() -> log("== in %s, save folder %s", save, ((ExWorld) mc.level).getSaveDir()));
    }
    private static void quit() { once(() -> { mc.setLevel(null); mc.setScreen(new TitleScreen()); }); }
    private static void pickMap() {
        steps.add(i -> mc.screen instanceof AC_GuiMapSelect && i > 4);
        once(() -> {
            var list = get(AC_GuiMapSelect.class, mc.screen, "listWidget");
            var maps = (List<?>) get(list.getClass(), list, "maps");
            for (int i = 0; i < maps.size(); i++) {
                if (((AC_MapInfo) maps.get(i)).name.equals(MAP)) {
                    call(list.getClass(), list, "entryClicked", new Class<?>[] {int.class, int.class, boolean.class}, i, 0, false);
                    press(6);
                    return;
                }
            }
            throw new IllegalStateException("map not found");
        });
    }
    private static void newSave(String want) {
        title(); once(() -> press(6)); pickMap(); inWorld("new save");
        once(() -> {
            String name = ((ExWorld) mc.level).getSaveDir().getName();
            expect(name.equals(want), "new save gets the name " + want, name);
        });
    }
    // Suggestions, through the private parts of the chat screen.

    private static final Class<?> CS; static { try { CS = Class.forName("dev.adventurecraft.awakening.client.gui.ChatSuggestions"); } catch (ClassNotFoundException ex) { throw new RuntimeException(ex); } }
    private static Object suggestions() { return get(AC_ChatScreen.class, mc.screen, "suggestions"); }
    private static SuggestionPopup popup() {
        return (SuggestionPopup) get(CS, suggestions(), "popup");
    }
    private static String picked() { var s = popup().getSelected(); return s == null ? "" : s.getText(); }
    private static int listed() { return ((List<?>) get(popup().getClass(), popup(), "items")).size(); }
    private static String hint() {
        Object hint = get(CS, suggestions(), "hint");
        var text = (TextLayout) get(hint.getClass(), hint, "text");
        return text == null ? null : text.text();
    }
    private static String shownResult() {
        var text = (TextLayout) get(CS, suggestions(), "result");
        return text == null ? null : text.text();
    }
    private static void result(String line, String want) {
        put(line);
        once(() -> expect(Objects.equals(want, shownResult()), "\"" + line + "\" shows " + want, shownResult()));
    }
    private static void mistake(String line, String want) {
        result(line, null);
        shownMistake("\"" + line + "\"", want);
    }
    private static void shownMistake(String what, String want) {
        once(() -> {
            var mistake = (CodeTree.Mistake) call(CS, suggestions(), "findMistake", new Class<?>[0]);
            String text = mistake == null ? null : mistake.message();
            expect(Objects.equals(want, text), what + " has the mistake " + want, text);
        });
    }
    private static void select(int start, int end) {
        call(AC_EditBox.class, get(AC_ChatScreen.class, mc.screen, "messageBox"), "setSelection", new Class<?>[] {EditSelection.class}, new EditSelection(start, end));
    }
    private static void tap(int key) { once(() -> key((char) 0, key)); settle(); }
    private static void clear() { once(() -> { ((AC_EditBox) get(AC_ChatScreen.class, mc.screen, "messageBox")).setValue(""); call(CS, suggestions(), "close", new Class<?>[0]); }); }
    private static void pick(String line, String want) {
        clear(); type(line); settle();
        once(() -> expect(want.equals(picked()), "\"" + line + "\" suggests \"" + want + "\"", picked() + " of " + listed()));
    }
    private static void more(String text) { once(() -> keys(text)); }
    private static void keys(String text) { for (char c : text.toCharArray()) key(c, Keyboard.KEY_NONE); }
    /** Of the last drawn frame, so what was changed since needs {@link #drawn} first. It is saved in the background. */
    private static void shot(String what) {
        once(() -> ScreenshotSaver.grab(Minecraft.getWorkingDirectory().toPath(), mc.width, mc.height)
            .whenComplete((path, ex) -> log("shot of %s: %s %s", what, path, ex)));
    }

    private static final IntPoint IN_LIST() {
        var r = (IntRect) get(popup().getClass(), popup(), "bounds");
        return new IntPoint(r.x + 5, r.y + 25); // the third row
    }
    private static boolean mouse(String what, Object... args) {
        var types = Arrays.stream(args).map(a -> a instanceof Integer ? int.class : a.getClass()).toArray(Class<?>[]::new);
        return (Boolean) call(CS, suggestions(), what, types, args);
    }
    private static void boxIs(String want, String what) { once(() -> expect(want.equals(box()), what, box())); }
    private static void put(String line) { clear(); type(line); settle(); }
    private static String[] name = new String[3];

    private static int colors(String line) {
        return ((TextLayout) call(CS, suggestions(), "highlight", new Class<?>[] {String.class}, line)).spanCount();
    }
    /** Through the event queue of the keyboard, so that the game itself decides what the key does. */
    private static void pressKey(IntSupplier key, boolean opens, String what) {
        once(() -> mc.setScreen(null));
        once(() -> {
            Object keyboard = get(Keyboard.class, null, "implementation");
            var types = new Class<?>[] {int.class, byte.class, int.class, long.class, boolean.class};
            for (byte down = 1; down >= 0; down--) {
                call(keyboard.getClass(), keyboard, "putKeyboardEvent", types, key.getAsInt(), down, 0, System.nanoTime(), false);
            }
        });
        waitTicks(2);
        once(() -> expect(opens ? mc.screen instanceof AC_ChatScreen && box().isEmpty() : mc.screen == null, what + (opens ? " opens chat" : " does nothing"), mc.screen));
    }

    @SuppressWarnings("unchecked")
    private static void addSteps() {
        newSave(SAVE);
        send("/eval 1 + 2"); message("/eval", "(JS) 3");
        once(() -> expect(!AC_DebugMode.active, "debug mode is off", ""));
        pressKey(() -> mc.options.keyChat.key, false, "T with debug mode off");
        once(() -> AC_DebugMode.active = true);
        pressKey(() -> mc.options.keyChat.key, true, "T in debug mode");
        pressKey(() -> Keyboard.KEY_F10, true, "F10 in debug mode");
        once(() -> AC_DebugMode.active = false);
        pressKey(() -> Keyboard.KEY_F10, true, "F10 with debug mode off"); type("4 + 5"); enter();
        once(() -> expect(lastMessage().equals("<" + mc.player.name + "> 4 + 5"), "plain text is a message", lastMessage()));
        send("var leaked = 1"); send("/eval typeof leaked"); message("plain text runs nothing", "(JS) \"undefined\"");
        send("/eval ({name: 'Bob', age: 5, tags: ['a', true, null], deep: {pos: [1.5, -2]}, 'odd key': undefined})");
        message("an object", "{name: \"Bob\", age: 5, tags: [\"a\", true, null], deep: {pos: [1.5, -2]}, \"odd key\": undefined}");
        send("/eval world"); message("a Java object", "(JS) World");
        send("/eval (function add(a, b) { return a + 'x' + b; })"); message("a function", "return a + 'x' + b;");
        once(() -> count = messages().size());
        send("/eval nope.x"); message("an error", "(JS) ReferenceError: \"nope\" is not defined");
        send("/eval 1 +"); message("a syntax error", "(JS) Unexpected end of file");
        send("/eval ({*"); message("code that Rhino fails on", "(JS) java.lang.IllegalArgumentException");
        once(() -> expect(messages().size() == count + 3, "one message for each error", messages().size() - count));
        send("/eval function inner() { late.x; } function outer() { time.sleep(0.05); inner(); } outer()");
        message("an error after sleeping", "(JS) ReferenceError: \"late\" is not defined");
        send("/eval time.sleep(0.05); time.sleep(0.05); 'awake'"); message("a result after sleeping twice", "(JS) \"awake\"");
        once(() -> expect(messages().size() == count + 5, "also one message for each that sleeps", messages().size() - count));
        send("/eval setTimeout(function() { timed.x; }, 50); 'set'"); message("a result before a timer", "(JS) \"set\"");
        message("an error of a timer", "(JS) ReferenceError: \"timed\" is not defined");
        send("/eval var got = 0; Promise.resolve(7).then(function(v) { got = v; }); 'sent'"); message("a result with a promise", "(JS) \"sent\"");
        send("/eval got"); message("the callback of a promise ran", "(JS) 7");
        send("/eval null"); message("null", "(JS) null");
        send("/eval var bad = new Error('x'); bad.toString = function() { late.x; }; bad"); message("an error while showing the result", "(JS) ReferenceError: \"late\" is not defined");
        send("/eval Promise.reject(new TypeError('lost')); 1"); messageBefore("an error in a promise", "(JS) Uncaught (in promise) TypeError: lost", "(JS) 1");
        send("/eval var odd = new Error('x'); odd.message = Symbol('q'); Promise.reject(odd); 1"); messageBefore("an error in a promise that has no text", "(JS) TypeError: ", "(JS) 1");
        drawn(); shot("results");
        send("/eval var mine = {deep: 1}"); send("/eval mine.deep"); message("/eval keeps variables", "(JS) 1");
        once(() -> {
            var font = (ExTextRenderer) mc.font;
            var layout = TextLayout.of(Node.text("hello world\nfoo"), StyleSchema.DRAWN);
            var lines = LineBreaker.split(layout, font, font.measureText("hello world").width());
            expect(lines.size() == 2, "a line that just fits before a line break stays whole", lines);
        });
        openChat();
        put("world.sp"); once(() -> expect(listed() == 0, "plain text opens no list", listed()));
        tap(Keyboard.KEY_TAB); once(() -> expect(listed() == 0, "nor does Tab", listed())); boxIs("world.sp", "and Tab types nothing");
        put("world.rayTraceBlocks("); once(() -> expect(hint() == null, "plain text has no hint", hint()));
        put("var x = 'a'"); once(() -> expect(colors("var x = 'a'") == 1 && colors("/eval var x = 'a'") > 1, "only /eval has colors", colors("/eval var x = 'a'")));
        put("world.ra"); tap(Keyboard.KEY_UP); boxIs("/eval mine.deep", "Up is history in plain text");
        tap(Keyboard.KEY_UP); boxIs("/eval var mine = {deep: 1}", "Up again"); tap(Keyboard.KEY_DOWN); tap(Keyboard.KEY_DOWN); boxIs("world.ra", "Down to the draft");
        // /eval
        put("/eval "); once(() -> expect(listed() > 2, "/eval and a space open the list", listed()));
        put("/eval world.r"); once(() -> { name[0] = picked(); expect(listed() > 2, "/eval opens the list", picked() + " of " + listed()); }); shot("eval");
        tap(Keyboard.KEY_TAB); once(() -> expect(box().equals("/eval world." + name[0]) && listed() > 2, "Tab accepts and keeps the list", box()));
        tap(Keyboard.KEY_TAB); once(() -> { name[1] = picked(); expect(!name[1].equals(name[0]) && box().equals("/eval world." + name[1]), "Tab takes the next", box()); });
        tap(Keyboard.KEY_UP); once(() -> expect(picked().equals(name[0]) && box().equals("/eval world." + name[1]), "Up selects without typing", picked() + ", " + box()));
        tap(Keyboard.KEY_TAB); boxIs2(0, "Tab then accepts that one");
        tap(Keyboard.KEY_ESCAPE); once(() -> expect(listed() == 0 && mc.screen != null, "Escape hides the list", listed()));
        put("/eval 'a' + world.spawnEntity('Pig', 1, 100, 1).entityI"); once(() -> expect(picked().equals("entityID"), "after a call", picked()));
        put("/eval f(mi"); once(() -> expect(picked().equals("mine"), "variables", picked()));
        put("/eval world.rayTraceBlocks("); once(() -> expect(hint() != null && hint().contains("pointA"), "hint", hint())); shot("eval hint");
        once(() -> name[0] = hint()); tap(Keyboard.KEY_DOWN); once(() -> expect(hint() != null && !hint().equals(name[0]) && box().equals("/eval world.rayTraceBlocks("), "Down selects the next overload", hint())); shot("next overload");
        once(() -> name[0] = hint()); more("1"); settle(); once(() -> expect(name[0].equals(hint()), "it stays while typing", hint()));
        tap(Keyboard.KEY_ESCAPE); more("2"); settle(); once(() -> expect(hint() == null && mc.screen != null, "Escape hides the hint of the argument", hint()));
        more(","); settle(); once(() -> expect(hint() != null, "the next argument shows it again", hint()));
        put("/eval 'a'.at("); once(() -> expect("String.at(a0)".equals(hint()), "hint of a built-in", hint())); shot("built-in hint");
        pick("/eval `a`.len", "length"); shot("template string");
        put("a`b`"); boxIs("a`b`", "backticks in a message");
        // The result while typing.
        result("/eval 2 * 2", "4"); shot("result");
        result("/eval 'a'.at(1)", null); result("/eval mine.deep = 5", null); result("2 * 2", null);
        result("/eval mine.deep", "1"); result("/eval player.entityID >= 0", "true");
        mistake("/eval world.getBlockID(1 2, 3)", "missing ) after argument list"); shot("mistakes");
        mistake("/eval 1 # 2", "illegal character: #"); shot("mistake"); mistake("/eval /a**/.test('a')", "Invalid quantifier *"); shot("mistake in regexp"); mistake("/eval world.getBlockID(1, 2", null); mistake("1 # 2", null);
        mistake("/eval mine(1 2); /a**/", "missing ) after argument list");
        once(() -> select(20, 20)); shownMistake("the cursor in the regexp", "Invalid quantifier *"); drawn(); shot("mistake at the cursor");
        put("/eval {a: 1, b: mine}."); once(() -> expect(picked().equals("a"), "an object at the start has members", picked()));
        mistake("/eval {a: 1, b: 2 3}", "missing } after property list");
        put("/eval {a: Math.PI, b: world.spawnEntity, c: new Vec3(1), d: player.position.x, e: nope.x}"); shot("colors of names");
        put("/eval mine.de"); tap(Keyboard.KEY_TAB); once(() -> expect("1".equals(shownResult()), "Tab updates the result", box()));
        put("/eval [0, 1, 2, 3, 4, 5, 6, 7, 8, 9].join(' and so on and on and on ')"); shot("long result");
        put("/eval world.getBlockID(1, 2, 3) + mine.deep"); once(() -> select(6, 20)); drawn(); shot("selection");
        // Codes are shown, and measured as they are drawn.
        for (String line : List.of("/eval 1*§§§§1111§§aa§§", "a§cred§rb§§")) {
            put(line); once(() -> {
                var state = ((ExTextRenderer) mc.font).createState();
                var colored = (TextLayout) call(CS, suggestions(), "highlight", new Class<?>[] {String.class}, line);
                state.begin(Tesselator.instance); int drawn = state.drawText(colored, 0, 0, -1).width(); state.end();
                expect(drawn == state.measure(colored) && drawn > state.measureText(line).width(), "\"" + line + "\" is as wide as it is drawn", drawn + " and " + state.measure(colored));
                select(line.length() - 2, line.length() - 2);
            }); drawn(); shot("codes");
        }
        once(() -> { var seen = (TextLayout) get(AC_EditBox.class, new AC_EditBox(IntRect.zero, "a§cred"), "coloredValue"); expect(seen.spanCount() == 2, "a new box has the colors of codes", seen); });
        // The mouse, in a long list.
        put("/eval player."); shot("long list");
        once(() -> { name[0] = picked(); expect(mouse("scroll", IN_LIST(), 5) && picked().equals(name[0]) && (Integer) get(popup().getClass(), popup(), "scroll") == 5, "the wheel scrolls, not selects", get(popup().getClass(), popup(), "scroll")); });
        drawn(); shot("scrolled"); once(() -> { expect(mouse("click", IN_LIST()), "click", ""); expect(!picked().equals(name[0]) && box().equals("/eval player." + picked()), "a click accepts", box()); });
        put("/eval player."); once(() -> {
            var last = IN_LIST().add(new IntPoint(0, 50));
            popup().open(List.of(new Suggestion(StringRange.at(0), "only")), s -> new SuggestionPopup.Row(TextLayout.of(Node.text(s.getText()), StyleSchema.DRAWN), TextLayout.of(Node.EMPTY, StyleSchema.DRAWN)));
            expect(!mouse("click", last) && picked().equals("only"), "a click on a row that is gone does nothing", picked());
        });
        put("/eval wo"); steps.add(ChatCheck::takesKeys); once(() -> { key('r', Keyboard.KEY_NONE); boolean isOver = mouse("click", IN_LIST().add(new IntPoint(0, -20))); expect(isOver && box().equals("/eval wor"), "a click right after typing doesn't use the old list", box()); });
        put("/eval player."); tap(Keyboard.KEY_UP); once(() -> expect((Integer) get(popup().getClass(), popup(), "scroll") > 100, "Up wraps to the end", picked()));  shot("wrapped");
        for (String line : List.of("/eval UIS", "/eval Ite", "/eval world.rayT", "/eval Model().addBoxE")) {
            put(line); shot("panel of " + line.substring(6)); once(() -> {
                var list = (IntRect) get(popup().getClass(), popup(), "bounds"); Object panel = get(popup().getClass(), popup(), "panel");
                var bounds = panel == null ? null : (IntRect) get(panel.getClass(), panel, "bounds");
                expect(bounds != null && bounds.bot() <= list.top() && bounds.left() >= 0 && bounds.top() >= 0 && bounds.right() <= mc.screen.width, "\"" + line + "\" has a panel above the list", picked() + ", " + bounds + " and " + list);
            });
        }
        put("/eval player."); once(() -> {
            var text = TextLayout.of(Node.text("(int a, int b)"), StyleSchema.DRAWN);
            popup().open(java.util.Collections.nCopies(12, new Suggestion(StringRange.at(0), "many")), s -> new SuggestionPopup.Row(text, text, text, java.util.Collections.nCopies(40, text)));
        }); drawn(); shot("many overloads"); once(() -> {
            Object panel = get(popup().getClass(), popup(), "panel"); var bounds = (IntRect) get(panel.getClass(), panel, "bounds");
            expect(bounds.top() >= 0 && mouse("scroll", new IntPoint(bounds.x + 5, bounds.y + 5), 2) && (Integer) get(popup().getClass(), popup(), "scroll") == 0, "the wheel over the panel leaves the list", bounds);
        }); drawn(); once(() -> expect((Integer) get(popup().getClass(), popup(), "panelScroll") == 2, "the wheel scrolls the panel", get(popup().getClass(), popup(), "panelScroll")));
        once(() -> { Object panel = get(popup().getClass(), popup(), "panel"); var bounds = (IntRect) get(panel.getClass(), panel, "bounds"); mouse("scroll", new IntPoint(bounds.x + 5, bounds.y + 5), 1000); }); drawn(); shot("end of many overloads"); once(() -> expect((Integer) get(popup().getClass(), popup(), "panelScroll") < 40, "not past the end", get(popup().getClass(), popup(), "panelScroll")));
        for (String line : List.of("/health 20", "/fly true", "/undostack clear", "/help eval", "/data get entity @s Pos[1]", "/health many", "/nope 1", "/")) {
            put(line); shot("colors of " + line); once(() -> {
                String seen = ((TextLayout) call(CS, suggestions(), "highlight", new Class<?>[] {String.class}, line)).text();
                expect(seen.equals(line), "\"" + line + "\" has all of its text", seen);
            });
        }
        put("/undostack "); once(() -> { // The rows are only described when they are drawn.
            popup().open((List<? extends Suggestion>) get(popup().getClass(), popup(), "items"), (Function<? super Suggestion, SuggestionPopup.Row>) get(popup().getClass(), popup(), "describer"));
            ((AC_EditBox) get(AC_ChatScreen.class, mc.screen, "messageBox")).setValue("/");
        }); drawn(); once(() -> expect(listed() > 0, "the old list is drawn for a shorter text", listed()));
        put("/say a§cred§rb"); once(() -> expect(colors("/say a§cred§rb") == 3, "codes in commands have their color", colors("/say a§cred§rb"))); shot("codes in a command");
        for (String line : List.of("a", "/say a", "/eval 'a")) {
            pick(line + "§", "§0"); once(() -> expect(listed() == 17, "all codes are listed", listed())); shot("list of codes");
            tap(Keyboard.KEY_TAB); boxIs(line + "§0", "Tab types the code"); tap(Keyboard.KEY_TAB); boxIs(line + "§1", "Tab takes the next code");
            more("b"); settle(); once(() -> expect(listed() == 0, "the list closes after the code", listed()));
        }
        put("/eval world.rayTraceBlocks('§"); once(() -> expect(hint() != null && picked().equals("§0"), "the hint stays with the codes", hint()));
        // As on a server, which disconnects players who send a §.
        put("a"); once(() -> {
            var local = mc.player; var sent = new String[1];
            var remote = new MultiplayerLocalPlayer(mc, mc.level, mc.user, null) { public @Override void chat(String text) { sent[0] = text; } };
            set(CS, suggestions(), "player", remote);
            key('§', Keyboard.KEY_NONE); key('`', Keyboard.KEY_NONE); expect(box().equals("a"), "no § or backtick in a message to a server", box());
            ((AC_EditBox) get(AC_ChatScreen.class, mc.screen, "messageBox")).append("§cb");
            mc.player = remote;
            try {
                call(AC_ChatScreen.class, mc.screen, "submitMessage", new Class<?>[0]);
                expect("acb".equals(sent[0]), "a pasted § isn't sent to a server", sent[0]);
                sent[0] = null; ((AC_EditBox) get(AC_ChatScreen.class, mc.screen, "messageBox")).setValue("§");
                call(AC_ChatScreen.class, mc.screen, "submitMessage", new Class<?>[0]);
                expect(sent[0] == null, "a message of only § isn't sent to a server", sent[0]);
            }
            finally { mc.player = local; set(CS, suggestions(), "player", local); }
        });
        put("/gam"); once(() -> expect(picked().equals("gamerule"), "commands", picked())); shot("ghost text");
        put("/ev"); once(() -> expect(picked().equals("eval"), "/eval is suggested", picked()));
        put("/eval world."); once(() -> { key((char) 0, Keyboard.KEY_ESCAPE); key((char) 0, Keyboard.KEY_ESCAPE); expect(mc.screen == null, "Escape twice closes chat", mc.screen); });
        openChat(); put("world."); tap(Keyboard.KEY_ESCAPE); once(() -> expect(mc.screen == null, "once for plain text", mc.screen));
        signs();
        difficulty();
        quit(); title();
    }
    private static Button difficultyButton() {
        mc.setScreen(new OptionsScreen(null, mc.options));
        for (Object o : mc.screen.buttons) {
            if (o instanceof OptionButton b && b.getOption() == Option.DIFFICULTY) return b;
        }
        throw new IllegalStateException("no button for the difficulty");
    }
    /** Long enough for the tooltip. */
    private static void hoverDifficulty() {
        once(() -> Mouse.setCursorPosition(mc.width / 2 - 100, mc.height - 275)); waitTicks(20); drawn();
    }
    private static void difficultyIs(int level, int options, String what) {
        waitTicks(2); // Each tick sets the one of the level.
        once(() -> expect(mc.level.difficulty == level && mc.options.difficulty == options, what, mc.level.difficulty + ", options: " + mc.options.difficulty));
    }
    private static void difficulty() {
        once(() -> mc.options.difficulty = 1); difficultyIs(1, 1, "a save without a difficulty follows the options");
        send("/eval world.difficultyLock = true"); once(() -> mc.options.difficulty = 2); difficultyIs(1, 2, "a lock keeps the difficulty");
        send("/eval world.difficultyLock = false"); once(() -> mc.options.difficulty = 1);
        once(() -> { var button = difficultyButton(); press(button.id); expect(button.message.endsWith("Normal"), "the button shows the new difficulty", button.message); });
        difficultyIs(2, 1, "the button changes only the save");
        send("/eval world.difficulty = 3"); difficultyIs(3, 1, "a script changes only the save");
        send("/eval world.difficulty = 4"); message("a wrong difficulty", "must be from 0 to 3"); difficultyIs(3, 1, "a wrong difficulty changes nothing");
        send("/eval world.difficultyLock = true");
        once(() -> { var button = difficultyButton(); press(button.id); expect(!button.active && button.message.endsWith("Hard"), "a script locks the button", button.message); });
        drawn(); hoverDifficulty(); shot("locked difficulty"); difficultyIs(3, 1, "the locked button changes nothing");
        quit(); title();
        once(() -> { var button = difficultyButton(); expect(button.active && button.message.endsWith("Easy"), "the title screen has the one of the options", button.message); }); hoverDifficulty(); shot("difficulty in the title screen"); once(() -> mc.setScreen(new TitleScreen()));
        once(() -> mc.selectLevel(SAVE, SAVE, 0)); inWorld("the same save");
        difficultyIs(3, 1, "the difficulty is saved"); once(() -> expect(!difficultyButton().active, "the lock is saved", ""));
    }
    private static void signs() {
        var sign = new SignTileEntity[1];
        IntSupplier x = () -> (int) Math.floor(mc.player.x), y = () -> (int) Math.floor(mc.player.y), z = () -> (int) Math.floor(mc.player.z) - 2;
        BooleanSupplier use = () -> Tile.SIGN.use(mc.level, x.getAsInt(), y.getAsInt(), z.getAsInt(), mc.player);
        once(() -> {
            mc.level.setTile(x.getAsInt(), y.getAsInt() - 1, z.getAsInt(), Tile.STONE.id);
            mc.level.setTileAndData(x.getAsInt(), y.getAsInt(), z.getAsInt(), Tile.SIGN.id, 0);
            sign[0] = (SignTileEntity) mc.level.getTileEntity(x.getAsInt(), y.getAsInt(), z.getAsInt());
            mc.player.yRot = 180; mc.player.xRot = 0;
            AC_DebugMode.active = false; expect(!use.getAsBoolean() && mc.screen == null, "a sign does nothing without debug mode", mc.screen);
            AC_DebugMode.active = true; expect(use.getAsBoolean() && mc.screen instanceof SignEditScreen, "a click on a sign edits it in debug mode", mc.screen);
        });
        more("§a0123456789abcdef"); once(() -> key('\r', Keyboard.KEY_RETURN)); more("x§cred§"); drawn();
        once(() -> expect(List.of(sign[0].messages).equals(List.of("§a0123456789abcde", "x§cred§", "", "")), "codes don't count, Enter starts a line", List.of(sign[0].messages))); shot("sign");
        once(() -> Arrays.fill(sign[0].messages, "")); drawn(); // As when a server sends the new sign after typing began.
        once(() -> {
            expect(sign[0].messages[1].equals("x§cred§"), "the text stays when the sign is sent again", List.of(sign[0].messages));
            key((char) 0, Keyboard.KEY_UP);
            var box = ((ExSignEditScreen) mc.screen).ac$getSignBox(); expect(box.caretLine() == 0 && box.caretColumn() == 7, "Up keeps the column", box.getSelection());
            box.expandSelection(box.getSelection(), 15);
        }); drawn(); shot("selection on a sign");
        once(() -> { press(0); expect(mc.screen == null && sign[0].selectedLine == -1, "Done closes the sign", mc.screen); });
        once(() -> {
            var before = List.of(sign[0].messages); use.getAsBoolean(); keys("new"); var typed = List.of(sign[0].messages); key((char) 0, Keyboard.KEY_ESCAPE);
            expect(mc.screen == null && !typed.equals(before) && List.of(sign[0].messages).equals(before), "Escape closes the sign and puts its text back", typed + " and " + List.of(sign[0].messages));
        });
        once(() -> {
            var tag = new CompoundTag(); sign[0].save(tag); var loaded = new SignTileEntity(); loaded.load(tag);
            expect(Arrays.equals(loaded.messages, sign[0].messages), "the whole line is loaded", List.of(loaded.messages));
            tag.putString("Text1", "§a0123456789abcdef"); loaded.load(tag); expect(loaded.messages[0].equals("§a0123456789abcde"), "a longer one is cut", loaded.messages[0]);
        }); waitTicks(5); drawn(); shot("sign in the world");
    }
    private static void boxIs2(int i, String what) { once(() -> expect(box().equals("/eval world." + name[i]), what, box())); }
}
