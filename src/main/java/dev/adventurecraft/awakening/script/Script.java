package dev.adventurecraft.awakening.script;

import dev.adventurecraft.awakening.ACMod;
import dev.adventurecraft.awakening.dom.ExceptionNode;
import dev.adventurecraft.awakening.dom.ListNode;
import dev.adventurecraft.awakening.dom.Node;
import dev.adventurecraft.awakening.dom.Style;
import dev.adventurecraft.awakening.dom.StyleNode;
import dev.adventurecraft.awakening.dom.StyleRule;
import dev.adventurecraft.awakening.extension.client.gui.ExInGameHud;
import dev.adventurecraft.awakening.extension.client.options.ExGameOptions;
import dev.adventurecraft.awakening.extension.world.ExWorldProperties;
import dev.adventurecraft.awakening.js.CodeColors;
import dev.adventurecraft.awakening.js.EcmaErrorNode;
import dev.adventurecraft.awakening.primitives.TickTime;
import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import org.mozilla.javascript.*;

import java.io.Closeable;
import java.util.*;
import java.util.function.Consumer;
import java.util.function.Supplier;

@SuppressWarnings("unused")
public class Script implements Closeable {

    static final String SCRIPT_PACKAGE = "dev.adventurecraft.awakening.script";

    private static final Set<String> allowedClassNames = new ObjectOpenHashSet<>();

    static {
        allowedClassNames.add("java.lang.Object");
        allowedClassNames.add("java.lang.Character");
        allowedClassNames.add("java.lang.String");
        allowedClassNames.add("java.lang.Float");
        allowedClassNames.add("java.lang.Double");
        allowedClassNames.add("java.lang.Boolean");
        allowedClassNames.add("java.lang.Byte");
        allowedClassNames.add("java.lang.Short");
        allowedClassNames.add("java.lang.Integer");
        allowedClassNames.add("java.lang.Long");
        allowedClassNames.add("org.mozilla.javascript.ConsString");
    }

    public final Scriptable globalScope;
    Scriptable curScope;
    /** Where the lines typed in chat run. */
    public final Scriptable runScope;
    final Context cx;

    public final ScopeTag scopeTag;

    private final Timers timers;

    final ScriptTime time;
    final ScriptWorld world;
    ScriptEntityPlayer player;
    final ScriptChat chat;
    final ScriptWeather weather;
    final ScriptEffect effect;
    final ScriptParticle particle;
    final ScriptSound sound;
    final ScriptUI ui;
    final ScriptRenderer renderer;
    final ScriptScript script;
    public final ScriptKeyboard keyboard;
    final List<ScriptContinuation> continuations = new ArrayList<>();
    final List<ScriptContinuation> newContinuations = new ArrayList<>();

    public static class CustomContextFactory extends ContextFactory {

        @Override
        protected Context makeContext() {
            Context cx = super.makeContext();
            cx.setLanguageVersion(Context.VERSION_ECMASCRIPT);
            cx.setInterpretedMode(true);
            cx.setClassShutter(CustomContextFactory::isVisibleToScripts);
            return cx;
        }

        /**
         * Lets JSON.stringify write the fields of vectors, as it only gives the toString of Java objects otherwise.
         *
         * @param scope has the prototype for their copies, which a replacer function can get to see
         */
        static void convertVectorsToJson(Context cx, Scriptable scope) {
            var toJson = cx.getJavaToJSONConverter();
            cx.setJavaToJSONConverter(object ->
                object instanceof ScopePersistent data ? copyFields(data, cx.newObject(scope)) : toJson.apply(object));
        }

        /** Into an object of JavaScript, as a Java map isn't visible to scripts. */
        private static Scriptable copyFields(ScopePersistent data, Scriptable object) {
            ScopePersistent.fieldsOf(data).forEach((name, value) -> object.put(name, object, value));
            return object;
        }

        private static boolean isVisibleToScripts(String className) {
            // Rhino also asks for the classes of arrays, such as "[Ljava.lang.Object;".
            String name = className.startsWith("[L")
                ? className.substring(2, className.length() - 1)
                : className;
            return name.startsWith(SCRIPT_PACKAGE) || allowedClassNames.contains(name);
        }
    }

    public Script(Level level) {
        var gameOptions = (ExGameOptions) Minecraft.instance.options;

        this.scopeTag = new ScopeTag(() -> ((ExWorldProperties) level.levelData).getExtendedScriptPersistence());
        this.cx = ContextFactory.getGlobal().enterContext();
        this.cx.setTrackUnhandledPromiseRejections(true);

        this.globalScope = gameOptions.getAllowJavaInScript()
            ? this.cx.initStandardObjects(null, false)
            : this.cx.initSafeStandardObjects(null, false);
        CustomContextFactory.convertVectorsToJson(this.cx, this.globalScope);
        this.curScope = this.globalScope;
        this.runScope = this.cx.newObject(this.globalScope);
        this.runScope.setParentScope(this.globalScope);

        this.timers = new Timers() {
            protected @Override long getTimeMillis() {
                return time.getTickCount() * TickTime.MILLIS_PER_TICK;
            }

            protected @Override void runCallback(Supplier<Object> callback) {
                Script.this.finish(Script.this.run(callback, globalScope), null);
            }
        };
        this.timers.install(this.globalScope);

        this.time = new ScriptTime(level);
        this.world = new ScriptWorld(level);
        this.chat = new ScriptChat();
        this.weather = new ScriptWeather(level);
        this.effect = new ScriptEffect(level, Minecraft.instance.levelRenderer);
        this.particle = new ScriptParticle(Minecraft.instance.levelRenderer);
        this.sound = new ScriptSound(level, Minecraft.instance.soundEngine);
        this.ui = new ScriptUI();
        this.script = new ScriptScript(level);
        this.keyboard = new ScriptKeyboard(level, Minecraft.instance.options, this.getNewScope());
        this.renderer = new ScriptRenderer(Minecraft.instance.levelRenderer);

        this.addObject("time", this.time);
        this.addObject("world", this.world);
        this.addObject("chat", this.chat);
        this.addObject("weather", this.weather);
        this.addObject("effect", this.effect);
        this.addObject("particle", this.particle);
        this.addObject("sound", this.sound);
        this.addObject("ui", this.ui);
        this.addObject("screen", ((ExInGameHud) Minecraft.instance.gui).getScriptUI());
        this.addObject("script", this.script);
        this.addObject("keyboard", this.keyboard);
        this.addObject("hitEntity", null);
        // Not enumerable, so that ScopeTag doesn't save the last click. It stays so when the value changes.
        ScriptableObject.defineProperty(this.globalScope, "hitBlock", null, ScriptableObject.DONTENUM);
        this.addObject("renderer", this.renderer);

        if (gameOptions.getAllowJavaInScript()) {
            // Alias our package as `net.minecraft.script` for back-compat.
            String initStr = String.join(
                "\n", new String[] {
                    String.format("net = { minecraft: { script: Packages.%s } };", SCRIPT_PACKAGE),
                }
            );
            this.runString(initStr, "<init>", this.globalScope);
        }

        defineClass("Item", ScriptItem.class);
        defineClass("UILabel", ScriptUILabel.class);
        defineClass("UISprite", ScriptUISprite.class);
        defineClass("UIRect", ScriptUIRect.class);
        defineClass("UIContainer", ScriptUIContainer.class);
        defineClass("Model", ScriptModel.class);
        defineClass("ModelBlockbench", ScriptModelBlockbench.class);
        defineClass("Vec3", ScriptVec3.class);
        defineClass("Vec4", ScriptVec4.class);
        defineClass("VecRot", ScriptVecRot.class);
    }

    public Context getContext() {
        return this.cx;
    }

    private <T> void defineClass(String name, Class<T> clazz) {
        var instance = new NativeJavaClass(this.globalScope, clazz);
        ScriptableObject.putProperty(this.globalScope, name, instance);
    }

    public void addObject(String name, Object value) {
        Object tmp = Context.javaToJS(value, this.globalScope);
        ScriptableObject.putProperty(this.globalScope, name, tmp);
    }

    public void initPlayer(LocalPlayer player) {
        this.player = new ScriptEntityPlayer(player);
        Object tmp = Context.javaToJS(this.player, this.globalScope);
        ScriptableObject.putProperty(this.globalScope, "player", tmp);
    }

    /**
     * Runs code from chat. Errors are shown there.
     *
     * @param onDone gets the value of the code, unless it fails. If the code sleeps, that is only once it is done.
     */
    public void runString(String sourceCode, String sourceName, Consumer<Object> onDone) {
        org.mozilla.javascript.Script script;
        try {
            script = this.cx.compileString(sourceCode, sourceName, 1, null);
        }
        catch (RuntimeException ex) {
            // Not only a RhinoException, as Rhino itself fails on some nonsense, such as "({*".
            this.printError(ex, true);
            return;
        }
        // TODO: is runScope needed? why not just run in globalScope?
        var result = this.run(() -> this.cx.executeScriptWithContinuations(script, this.runScope), this.runScope);
        this.finish(result, onDone);
    }

    private @Nullable Object runString(String sourceCode, String sourceName, Scriptable scope) {
        org.mozilla.javascript.Script script = this.compileString(sourceCode, sourceName);
        if (script == null) {
            return null;
        }
        return this.runScript(script, scope);
    }

    public org.mozilla.javascript.Script compileString(String sourceCode, String sourceName) {
        try {
            return this.cx.compileString(sourceCode, sourceName, 1, null);
        }
        catch (Exception e) {
            Minecraft.instance.gui.addMessage("(JS) Compile: " + e.getMessage());
            return null;
        }
    }

    public Scriptable getNewScope() {
        Scriptable scope = this.cx.newObject(this.globalScope);
        scope.setParentScope(this.globalScope);
        return scope;
    }

    /**
     * Runs a script. Errors are shown in chat.
     *
     * @return the value of the script, or null if it failed or sleeps
     */
    public Object runScript(org.mozilla.javascript.Script script, Scriptable scope) {
        // TODO: move AC_JScriptInfo into here?
        //       it makes more sense, and allows us to track <init> and <cmd> scripts
        Scriptable target = scope != null ? scope : this.curScope;
        var result = this.run(() -> this.cx.executeScriptWithContinuations(script, target), target);
        this.finish(result, null);
        return result instanceof ScriptResult.Done(var value) ? value : null;
    }

    /** Starts or resumes a script, and runs the callbacks of promises after it. Pass the result to {@link #finish}. */
    private ScriptResult run(Supplier<Object> code, Scriptable scope) {
        Scriptable prevScope = this.curScope;
        try {
            this.curScope = scope;
            return new ScriptResult.Done(code.get());
        }
        catch (ContinuationPending c) {
            var continuation = new ScriptContinuation(c, (long) c.getApplicationState(), scope);
            this.newContinuations.add(continuation);
            return continuation;
        }
        catch (RhinoException e) {
            return new ScriptResult.Failed(e);
        }
        finally {
            try {
                this.runPromiseCallbacks();
            }
            finally {
                this.curScope = prevScope;
            }
        }
    }

    /**
     * Shows the error of a script that failed.
     *
     * @param onDone gets the value of the script, now or once it no longer sleeps
     */
    private void finish(ScriptResult result, @Nullable Consumer<Object> onDone) {
        switch (result) {
            case ScriptContinuation continuation -> continuation.onDone = onDone;
            case ScriptResult.Failed(var error) -> this.printError(error, onDone != null);
            case ScriptResult.Done(var value) -> {
                if (onDone == null) {
                    return;
                }
                try {
                    onDone.accept(value);
                }
                catch (RhinoException ex) {
                    this.printError(ex, true); // Such as from a toString of the script, to show the value.
                }
            }
        }
    }

    /**
     * Runs the callbacks of settled promises, and shows the errors that no callback handles. Rhino leaves this to
     * whoever runs a script. After a script that runs inside another, they wait for the outer one to end.
     */
    private void runPromiseCallbacks() {
        if (ScriptRuntime.hasTopCall(this.cx)) {
            return;
        }
        this.cx.processMicrotasks();

        var tracker = this.cx.getUnhandledPromiseTracker();
        List<Object> errors = tracker.enumerate();
        tracker.process(error -> {
        });
        // Only now, as turning an error into text can run a script that adds another one.
        for (Object error : errors) {
            try {
                this.printPromiseError(error);
            }
            catch (RhinoException ex) {
                this.printError(ex, false); // It can't be turned into text, such as with a Symbol as its message.
            }
        }
    }

    public void processContinuations() {
        this.continuations.addAll(this.newContinuations);
        this.newContinuations.clear();

        if (!this.continuations.isEmpty()) {
            this.executeContinuations(this.time.getTickCount());
        }

        this.timers.runTimers(this.cx, this.globalScope);
        this.runPromiseCallbacks();
    }

    private void executeContinuations(long currentTime) {
        var iterator = this.continuations.iterator();
        while (iterator.hasNext()) {
            var item = iterator.next();
            if (item.wakeUp > currentTime) {
                continue;
            }

            iterator.remove();
            Object frames = item.pending.getContinuation();
            var result = this.run(() -> this.cx.resumeContinuation(frames, item.scope, null), item.scope);
            this.finish(result, item.onDone);
        }
    }

    public void sleep(float seconds) {
        int ticks = (int) (20.0F * seconds);
        if (ticks <= 0) {
            return;
        }

        ContinuationPending continuation = this.cx.captureContinuation();
        continuation.setApplicationState(this.time.getTickCount() + (long) ticks); // When to wake up.
        throw continuation;
    }

    @Override
    public void close() {
        this.cx.close();
    }

    /** @param error anything that a script can throw */
    private void printPromiseError(Object error) {
        String message = new JavaScriptException(error, null, 0).getMessage();
        var text = new StyleNode(Node.text(message), StyleRule.of(Style.COLOR, CodeColors.ERROR));
        ((ExInGameHud) Minecraft.instance.gui).addMessage(ListNode.of(Node.text("(JS) Uncaught (in promise) "), text)); // Also logs it.

        // An error that a script made only has its place in its stack.
        if (error instanceof Scriptable object && object.getClassName().equals("Error") &&
            ScriptableObject.getProperty(object, "stack") instanceof String stack && !stack.isEmpty()) {
            ACMod.JS_LOGGER.warn("The error in a promise is from:\n{}", stack.stripTrailing());
        }
    }

    /**
     * Shows an exception in chat, which also logs it with the calls between scripts.
     *
     * @param logJavaFrames whether to log the frames of Java as well. Not for all, as a script can fail in each tick.
     */
    private void printError(RuntimeException ex, boolean logJavaFrames) {
        var node = ex instanceof RhinoException error
            ? new EcmaErrorNode(error, logJavaFrames || ACMod.JS_LOGGER.isTraceEnabled())
            : new ExceptionNode(ex);
        var text = new StyleNode(node, StyleRule.of(Style.COLOR, CodeColors.ERROR));
        ((ExInGameHud) Minecraft.instance.gui).addMessage(ListNode.of(Node.text("(JS) "), text));
    }
}
