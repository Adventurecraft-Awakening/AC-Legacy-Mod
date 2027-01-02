package dev.adventurecraft.awakening.mixin.client;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.sugar.Local;
import dev.adventurecraft.awakening.ACMainThread;
import dev.adventurecraft.awakening.ACMod;
import dev.adventurecraft.awakening.client.ScreenshotSaver;
import dev.adventurecraft.awakening.dom.ExceptionNode;
import dev.adventurecraft.awakening.dom.FilePathNode;
import dev.adventurecraft.awakening.dom.ListNode;
import dev.adventurecraft.awakening.dom.Node;
import dev.adventurecraft.awakening.client.gl.GLDevice;
import dev.adventurecraft.awakening.client.gui.AC_ChatScreen;
import dev.adventurecraft.awakening.client.gui.AC_InBedChatScreen;
import dev.adventurecraft.awakening.client.options.Config;
import dev.adventurecraft.awakening.client.WikiAssetExporter;
import dev.adventurecraft.awakening.client.renderer.BlockAllocator;
import dev.adventurecraft.awakening.client.renderer.PoolingBlockAllocator;
import dev.adventurecraft.awakening.common.*;
import dev.adventurecraft.awakening.common.gui.AC_GuiMapSelect;
import dev.adventurecraft.awakening.common.gui.AC_GuiStore;
import dev.adventurecraft.awakening.extension.block.ExBlock;
import dev.adventurecraft.awakening.extension.client.ExMinecraft;
import dev.adventurecraft.awakening.extension.client.entity.player.ExAbstractClientPlayerEntity;
import dev.adventurecraft.awakening.extension.client.gui.ExInGameHud;
import dev.adventurecraft.awakening.extension.client.gui.screen.ExScreen;
import dev.adventurecraft.awakening.extension.client.options.ExGameOptions;
import dev.adventurecraft.awakening.extension.client.render.ExWorldEventRenderer;
import dev.adventurecraft.awakening.extension.client.sound.ExSoundHelper;
import dev.adventurecraft.awakening.extension.entity.player.ExPlayerEntity;
import dev.adventurecraft.awakening.extension.inventory.ExPlayerInventory;
import dev.adventurecraft.awakening.extension.util.ExProgressListener;
import dev.adventurecraft.awakening.extension.world.ExWorld;
import dev.adventurecraft.awakening.extension.world.ExWorldProperties;
import dev.adventurecraft.awakening.extension.world.chunk.ExChunkCache;
import dev.adventurecraft.awakening.item.AC_ILeftClickItem;
import dev.adventurecraft.awakening.item.AC_IUseDelayItem;
import dev.adventurecraft.awakening.script.*;
import dev.adventurecraft.awakening.tile.AC_Blocks;
import dev.adventurecraft.awakening.util.MainThreadExecutor;
import dev.adventurecraft.awakening.util.MathF;
import net.fabricmc.loader.impl.util.Arguments;
import net.minecraft.client.*;
import net.minecraft.client.gamemode.CreativeMode;
import net.minecraft.client.gamemode.GameMode;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.player.input.KeyboardInput;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.Textures;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.stats.Stats;
import net.minecraft.stats.StatsCounter;
import net.minecraft.util.Mth;
import net.minecraft.util.Vec3i;
import net.minecraft.world.ItemInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.ChunkCache;
import net.minecraft.world.level.chunk.ChunkSource;
import net.minecraft.world.level.storage.LevelFormat;
import net.minecraft.world.level.storage.LevelIO;
import net.minecraft.world.level.tile.Tile;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.HitType;
import org.lwjgl.LWJGLException;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.*;
import org.lwjgl.sdl.SDLError;
import org.lwjgl.sdl.SDLVideo;
import org.mozilla.javascript.Context;
import org.mozilla.javascript.ContextFactory;
import org.mozilla.javascript.Scriptable;
import org.mozilla.javascript.ScriptableObject;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.io.*;
import java.net.URL;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.concurrent.*;

// TODO: clear RegionFileCache on world exit to not keep file handles alive

@Mixin(Minecraft.class)
public abstract class MixinMinecraft implements ExMinecraft {

    @Shadow private int orgWidth;
    @Shadow private int orgHeight;
    @Shadow private boolean fullscreen;
    @Shadow public static File workDir;
    @Shadow boolean wasDown;
    @Shadow public int width;
    @Shadow public int height;

    @Shadow
    protected abstract void resize(int i, int j);

    @Shadow public GameRenderer gameRenderer;
    @Shadow public Gui gui;
    @Shadow public LocalPlayer player;
    @Shadow public Level level;
    @Shadow public volatile boolean pause;
    @Shadow public volatile boolean running;
    @Shadow public GameMode gameMode;
    @Shadow public Textures textures;
    @Shadow public Font font;
    @Shadow public Screen screen;

    @Shadow
    public abstract void setScreen(Screen arg);

    @Shadow private int ticks;
    @Shadow private int missTime;

    @Shadow
    protected abstract void handleMouseDown(int i, boolean bl);

    @Shadow
    public abstract void toggleFullScreen();

    @Shadow
    public abstract void pauseGame();

    @Shadow
    protected abstract void reloadSound();

    @Shadow public Options options;
    @Shadow public LevelRenderer levelRenderer;

    @Shadow
    public abstract boolean isOnline();

    @Shadow long lastTickTime;
    @Shadow public boolean mouseGrabbed;

    @Shadow
    public abstract void grabMouse();

    @Shadow private int recheckPlayerIn;
    @Shadow public ParticleEngine particleEngine;

    // startLoginThread
    @Shadow
    protected abstract void method_2104();

    @Shadow
    public abstract void toggleDimension();

    @Shadow public Mob cameraEntity;

    @Shadow
    public abstract LevelFormat getLevelSource();

    @Shadow
    public abstract void setLevel(Level arg);

    @Shadow
    public static File getWorkingDirectory() {
        return null;
    }

    @Shadow
    protected abstract void convertWorld(String string, String string2);

    @Shadow public HitResult hitResult;
    @Shadow public StatsCounter statManager;

    @Shadow
    public abstract void setLevel(Level arg, String string);

    @Shadow public ProgressRenderer progressRenderer;
    @Shadow public SoundEngine soundEngine;

    @Shadow
    protected abstract void renderLoadingScreen();

    /** The most chunks out from the player that prepareLevel waits for. */
    @Unique private static final int PREPARE_MAX_DISTANCE = 48;
    @Unique private long previousNanoTime;
    @Unique private double deltaTime;
    @Unique private final int[] lastClickTicks = new int[8];
    @Unique public AC_CutsceneCamera cutsceneCamera;
    @Unique public AC_CutsceneCamera activeCutsceneCamera;
    @Unique public boolean cameraActive;
    @Unique public boolean cameraPause = true;
    @Unique public Mob cutsceneCameraEntity;
    @Unique public AC_GuiStore storeGUI = new AC_GuiStore();
    @Unique ItemInstance lastItemUsed;
    @Unique Entity lastEntityHit;
    @Unique ScriptVec3 lastBlockHit;
    @Unique private GLDevice glDevice;
    @Unique private BlockAllocator chunkBlockAllocator;
    @Unique private final MainThreadExecutor mainThreadExecutor = new MainThreadExecutor();

    @Unique private String loadingStep;
    @Unique private long loadingStepStart;
    /** The loading screen is redrawn for a new step at most this often. */
    @Unique private static final long LOADING_REDRAW_INTERVAL_NANOS = 40_000_000L;
    @Unique private boolean loadingScreenDrawn;
    @Unique private long loadingScreenDrawnAt;
    /** SoundEngine.init(options), running on its own thread while init() loads the rest. */
    @Unique private FutureTask<Void> soundEngineInit;

    @Overwrite(remap = false)
    public static void main(String[] args) {
        // Prevent AWT from creating an event dispatcher, among other things.
        // This also fixes the glfwPollEvents hang on MacOS.
        System.setProperty("java.awt.headless", "true");

        var arguments = new Arguments();
        arguments.parse(args);

        String username = arguments.getOrDefault("username", "Player");
        String sessionId = "";

        if (arguments.containsKey("session")) {
            // 1.6
            sessionId = arguments.get("session");
        }
        else if (arguments.getExtraArgs().size() == 2) {
            // pre 1.6
            username = arguments.getExtraArgs().get(0);
            sessionId = arguments.getExtraArgs().get(1);
        }

        ACMainThread.workDir = new File(arguments.getOrDefault("gameDir", "."));

        if (arguments.containsKey("mapsDir")) {
            ACMainThread.mapsDirectory = new File(arguments.get("mapsDir"));
        }

        ACMainThread.glDebugContext = arguments.getExtraArgs().contains("--glDebugContext");
        ACMainThread.checkChunkThreads = arguments.getExtraArgs().contains("--checkChunkThreads");

        ACMainThread.glDebugLogSeverity = ACMainThread.GlDebugSeverity.valueOf(arguments.getOrDefault("glDebugLogSeverity",
            ACMainThread.glDebugLogSeverity.name()
        ));

        ACMainThread.glDebugTraceSeverity = ACMainThread.GlDebugSeverity.valueOf(arguments.getOrDefault("glDebugTraceSeverity",
            ACMainThread.glDebugTraceSeverity.name()
        ));

        boolean fullscreen = arguments.getExtraArgs().contains("--fullscreen");
        int width = Integer.parseInt(arguments.getOrDefault("width", "854"));
        int height = Integer.parseInt(arguments.getOrDefault("height", "480"));

        var acThread = new ACMainThread(width, height, fullscreen);
        acThread.host = "www.minecraft.net";
        acThread.user = new User(username, sessionId);

        boolean doConnect = arguments.containsKey("server") && arguments.containsKey("port");
        if (doConnect) {
            String host = arguments.get("server");
            String port = arguments.get("port");
            acThread.connectTo(host, Integer.parseInt(port));
        }

        Thread thread = Thread.currentThread();
        thread.setName("Main");
        thread.setPriority(10);
        acThread.run();
    }

    @ModifyConstant(
        method = "init",
        constant = @Constant(stringValue = "Minecraft Minecraft Beta 1.7.3")
    )
    private String init_fixTitle(String constant) {
        return "Adventurecraft (Beta 1.7.3)";
    }

    @Inject(
        method = "init",
        at = @At("HEAD")
    )
    private void init_makeResizable(CallbackInfo ci) {
        // Display modes are in pixels; the starting size is in points, so that the window
        // is as large on a high-density display as on any other.
        float scale = Display.getPixelScaleFactor();
        this.orgWidth = this.width = Math.round(this.width * scale);
        this.orgHeight = this.height = Math.round(this.height * scale);
        Display.setResizable(true);
    }

    @Redirect(
        method = "init",
        at = @At(
            value = "INVOKE",
            target = "Lorg/lwjgl/opengl/Display;create()V",
            remap = false,
            ordinal = 0
        )
    )
    private void init_disableOriginalDisplay() {
    }

    @Inject(
        method = "init",
        at = @At(
            value = "FIELD",
            target = "Lnet/minecraft/client/Minecraft;options:Lnet/minecraft/client/Options;",
            shift = At.Shift.AFTER,
            ordinal = 0
        )
    )
    private void init_createDisplay(CallbackInfo ci)
        throws LWJGLException {
        int sampleCount = ((ExGameOptions) options).ofAaLevel();
        ACMod.LOGGER.info("MSAA Samples: {}x", sampleCount);

        // SDL has no error callback: failures come back through SDL_GetError,
        // which the injector puts into the exceptions it throws.

        // The video subsystem these attributes need is already up: Minecraft.init
        // calls Display.setTitle before this, which runs the injector's SDL_Init.

        // TODO: could come in handy for GL3 core experiment
        //setGLAttribute(SDLVideo.SDL_GL_CONTEXT_MAJOR_VERSION, 2);
        //setGLAttribute(SDLVideo.SDL_GL_CONTEXT_MINOR_VERSION, 1);
        //setGLAttribute(SDLVideo.SDL_GL_CONTEXT_PROFILE_MASK, SDLVideo.SDL_GL_CONTEXT_PROFILE_COMPATIBILITY);
        // Forward compatibility is a context flag in SDL; OR it with the debug flag below:
        //contextFlags |= SDLVideo.SDL_GL_CONTEXT_FORWARD_COMPATIBLE_FLAG;

        int contextFlags = 0;
        if (ACMainThread.glDebugContext) {
            contextFlags |= SDLVideo.SDL_GL_CONTEXT_DEBUG_FLAG;
        }
        setGLAttribute(SDLVideo.SDL_GL_CONTEXT_FLAGS, contextFlags);

        // Display.create asks for a high-density framebuffer (Retina) unless
        // -Dorg.lwjgl.opengl.Display.enableHighDPI=false.

        var pixelFormat = new PixelFormat();
        try {
            this.createDisplay(pixelFormat.withSamples(sampleCount), true);
        }
        catch (LWJGLException ex) {
            ACMod.LOGGER.warn("Error setting MSAA {}x: ", sampleCount, ex);
            this.createDisplay(pixelFormat, false);
        }

        // The loading screens draw at width x height before the first resize check; with a
        // high-density framebuffer the display is larger than the size Minecraft started with.
        this.width = Display.getWidth();
        this.height = Display.getHeight();

        var caps = GLContext.getCapabilities();
        Config.logOpenGlCaps(caps);

        this.glDevice = new GLDevice(caps);
        this.chunkBlockAllocator = new PoolingBlockAllocator(1024 * 64 * 4, 4);
    }

    @Unique
    private static void setGLAttribute(int attribute, int value)
        throws LWJGLException {
        if (!SDLVideo.SDL_GL_SetAttribute(attribute, value)) {
            throw new LWJGLException("SDL_GL_SetAttribute(" + attribute + ", " + value + "): " + SDLError.SDL_GetError());
        }
    }

    @Unique
    private void createDisplay(PixelFormat pixelFormat, boolean rethrowLast)
        throws LWJGLException {
        try {
            Display.create(pixelFormat.withDepthBits(32));
            return;
        }
        catch (LWJGLException e) {
            ACMod.LOGGER.warn("Falling back to 24-bit depth buffer since 32-bit failed: ", e);
        }

        try {
            Display.create(pixelFormat.withDepthBits(24));
            return;
        }
        catch (LWJGLException e) {
            ACMod.LOGGER.warn("Falling back to 16-bit depth buffer since 24-bit failed: ", e);
        }

        try {
            Display.create(pixelFormat.withDepthBits(16));
            return;
        }
        catch (LWJGLException e) {
            ACMod.LOGGER.warn("Falling back to 8-bit depth buffer since 16-bit failed: ", e);
        }

        try {
            Display.create(pixelFormat.withDepthBits(8));
        }
        catch (LWJGLException e) {
            ACMod.LOGGER.warn("Falling back to unspecified depth buffer since 8-bit failed: ", e);

            if (rethrowLast) {
                throw e;
            }
        }

        Display.create(pixelFormat.withDepthBits(0));
    }

    @Inject(
        method = "init",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/Textures;addDynamicTexture(Lnet/minecraft/client/renderer/ptexture/DynamicTexture;)V",
            ordinal = 0
        )
    )
    private void init_addFanTextureBinder(CallbackInfo ci) {
        this.textures.addDynamicTexture(new AC_TextureFanFX());
    }

    @Inject(
        method = "init",
        remap = false,
        at = @At("TAIL")
    )
    private void postInit(CallbackInfo ci) {
        this.setLoadingStep("Loading terrain textures");
        this.textures.loadTexture("/terrain.png");
        this.textures.loadTexture("/terrain2.png");
        this.textures.loadTexture("/terrain3.png");

        this.setLoadingStep("Starting script engine");
        ContextFactory.initGlobal(new Script.CustomContextFactory());

        this.setLoadingStep(null);

        if (WikiAssetExporter.isEnabled()) {
            String output = System.getProperty(WikiAssetExporter.OUTPUT_PROPERTY);
            if (output == null || output.isBlank()) {
                throw new IllegalArgumentException(
                    "Wiki asset export requires -D" + WikiAssetExporter.OUTPUT_PROPERTY + "=<directory>"
                );
            }
            try {
                WikiAssetExporter.export((Minecraft) (Object) this, Path.of(output));
            }
            catch (IOException e) {
                throw new UncheckedIOException("Failed to export wiki render assets", e);
            }
            this.running = false;
        }
    }

    @Inject(
        method = "init",
        at = @At(
            value = "FIELD",
            target = "Lnet/minecraft/client/Minecraft;font:Lnet/minecraft/client/gui/Font;",
            opcode = Opcodes.PUTFIELD,
            shift = At.Shift.AFTER
        )
    )
    private void init_stepColorMaps(CallbackInfo ci) {
        this.setLoadingStep("Loading color maps");
    }

    @Inject(
        method = "init",
        at = @At(value = "NEW", target = "net/minecraft/client/renderer/GameRenderer")
    )
    private void init_stepRenderers(CallbackInfo ci) {
        this.setLoadingStep("Creating renderers");
    }

    @Inject(
        method = "init",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/sounds/SoundEngine;init(Lnet/minecraft/client/Options;)V"
        )
    )
    private void init_stepSound(CallbackInfo ci) {
        this.setLoadingStep("Waiting for sound engine");
    }

    /**
     * Starts the sound engine as soon as options exist. Most of its startup is OpenAL opening
     * the audio device (~130 ms, on paulscode's command thread), which can overlap with main thread.
     */
    @Inject(
        method = "init",
        at = @At(
            value = "FIELD",
            target = "Lnet/minecraft/client/Minecraft;options:Lnet/minecraft/client/Options;",
            opcode = Opcodes.PUTFIELD,
            shift = At.Shift.AFTER
        )
    )
    private void init_startSoundEngine(CallbackInfo ci) {
        SoundEngine engine = this.soundEngine;
        Options options = this.options;
        this.soundEngineInit = new FutureTask<>(() -> engine.init(options), null);
        var thread = new Thread(this.soundEngineInit, "Sound engine init");
        thread.setDaemon(true);
        thread.start();
    }

    /**
     * Wait for the sound engine where init() used to start it,
     * so everything after sees the same state as before, including static fields.
     */
    @Redirect(
        method = "init",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/sounds/SoundEngine;init(Lnet/minecraft/client/Options;)V"
        )
    )
    private void init_waitForSoundEngine(SoundEngine engine, Options options) {
        try {
            this.soundEngineInit.get(50, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException("Interrupted while waiting for the sound engine", e);
        } catch (ExecutionException e) {
            throw new RuntimeException("Starting the sound engine failed", e.getCause());
        }
        catch (TimeoutException e) {
            throw new RuntimeException("Sound engine timed out", e);
        }
        this.soundEngineInit = null;
    }

    @Inject(
        method = "init",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/Textures;addDynamicTexture(Lnet/minecraft/client/renderer/ptexture/DynamicTexture;)V",
            ordinal = 0
        )
    )
    private void init_stepAnimatedTextures(CallbackInfo ci) {
        this.setLoadingStep("Loading animated textures");
    }

    @Inject(
        method = "init",
        at = @At(value = "NEW", target = "net/minecraft/client/renderer/LevelRenderer")
    )
    private void init_stepLevelRenderer(CallbackInfo ci) {
        this.setLoadingStep("Creating level renderer");
    }

    @Inject(
        method = "init",
        at = @At(value = "NEW", target = "net/minecraft/client/gui/Gui")
    )
    private void init_stepGui(CallbackInfo ci) {
        // Ends the level renderer step, which would otherwise also time the rest of init().
        this.setLoadingStep("Creating GUI and title screen");
    }

    /**
     * Logs how long the previous step took, then shows the logo screen with the new step.
     * The redraw also lets the display handle window events while init() runs.
     */
    @Unique
    private void setLoadingStep(String step) {
        long now = System.nanoTime();
        if (this.loadingStep != null) {
            ACMod.LOGGER.info("{} took {} ms", this.loadingStep, (now - this.loadingStepStart) / 1_000_000);
        }
        this.loadingStep = step;
        this.loadingStepStart = now;
        // Each redraw swaps buffers, which waits for the display's refresh when VSync is on, so a
        // step that starts soon after the last redraw keeps the previous label on screen.
        if (step != null && (!this.loadingScreenDrawn || now - this.loadingScreenDrawnAt >= LOADING_REDRAW_INTERVAL_NANOS)) {
            this.renderLoadingScreen();
            this.loadingScreenDrawn = true;
            this.loadingScreenDrawnAt = System.nanoTime();
        }
    }

    @Inject(
        method = "run",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/phys/AABB;resetPool()V",
            shift = At.Shift.BEFORE
        )
    )
    private void run_updateDeltaTime(CallbackInfo ci) {
        long nanoTime = System.nanoTime();
        this.deltaTime = (nanoTime - this.previousNanoTime) / (double) 1_000_000_000;
        this.previousNanoTime = nanoTime;
    }

    @Redirect(
        method = "run",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/sounds/SoundEngine;update(Lnet/minecraft/world/entity/Mob;F)V"
        )
    )
    private void run_setSoundListenerPos(SoundEngine instance, Mob f, float v) {
        if (this.cameraActive) {
            instance.update(this.cutsceneCameraEntity, v);
        }
        else {
            instance.update(f, v);
        }
    }

    /**
     * Takes a screenshot on F2 like vanilla, but saves it on a background thread, and says in
     * chat how the save went once it is done.
     */
    @Overwrite
    private void checkScreenshot() {
        if (!Keyboard.isKeyDown(Keyboard.KEY_F2)) {
            this.wasDown = false;
            return;
        }
        if (this.wasDown) {
            return;
        }
        this.wasDown = true;
        // Queued as a plain task rather than through whenCompleteAsync, which would keep an
        // exception from the report in a future nobody reads; the executor logs it.
        ScreenshotSaver.grab(workDir.toPath(), this.width, this.height)
            .whenComplete((path, error) -> this.mainThreadExecutor.execute(
                () -> this.reportSavedScreenshot(path, error)));
    }

    /** Reports a finished save on the main thread, since the chat is not thread-safe. */
    @Unique
    private void reportSavedScreenshot(Path path, Throwable error) {
        if (error == null) {
            ((ExInGameHud) this.gui).addMessage(ListNode.of(
                Node.text("Saved screenshot as "), new FilePathNode(path)));
            return;
        }
        Throwable cause = error;
        while ((cause instanceof CompletionException || cause instanceof UncheckedIOException) &&
            cause.getCause() != null) {
            cause = cause.getCause();
        }
        ((ExInGameHud) this.gui).addMessage(ListNode.of(
            Node.text("Failed to save screenshot: "), new ExceptionNode(cause)));
    }

    /**
     * Saves the level when the window is closed in the game. The setLevel(null) after this would do it,
     * but its progress screen throws once the game stops running, before the save, and destroy drops
     * that exception.
     */
    @Inject(
        method = "destroy",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/Minecraft;setLevel(Lnet/minecraft/world/level/Level;)V"
        )
    )
    private void destroy_saveLevel(CallbackInfo ci) {
        // Closed while the level still loads, its player is not in it, and saving would drop the player's data.
        if (this.running || this.level == null || !this.level.players.contains(this.player)) {
            return;
        }
        try {
            this.level.forceSave(null);
        }
        catch (Exception e) {
            ACMod.LOGGER.error("Failed to save the level on exit", e);
        }
        this.saveLevelIcon();
    }

    @Override
    public void saveLevelIcon() {
        File folder = this.level == null || this.isOnline() ? null : ((ExWorld) this.level).getSaveDir();
        if (folder == null) {
            return; // On a server, or while editing a map.
        }
        try {
            // The last frame has the pause menu, so draw one without it.
            this.gameRenderer.render(1.0F, 0L);
            if (!this.options.hideGui) {
                this.gui.render(1.0F, false, 0, 0);
            }
            ScreenshotSaver.saveIcon(folder.toPath(), this.width, this.height);
        }
        catch (RuntimeException e) {
            // Leaving the level matters more than its picture.
            ACMod.LOGGER.error("Failed to take a screenshot for the list of worlds", e);
        }
    }

    /**
     * Waits for screenshots before the game exits, which would stop the saver thread. The window is
     * closed by then; reporting them still writes the results to the log.
     */
    @Inject(
        method = "destroy",
        at = @At(
            value = "INVOKE",
            target = "Lorg/lwjgl/opengl/Display;destroy()V",
            remap = false,
            shift = At.Shift.AFTER
        )
    )
    private void destroy_finishScreenshots(CallbackInfo ci) {
        ScreenshotSaver.finish();
        this.mainThreadExecutor.runTasks();
    }

    /** Runs the tasks other threads queued for the main thread since the last frame. */
    @Inject(
        method = "run",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/Minecraft;checkScreenshot()V"
        )
    )
    private void run_runMainThreadTasks(CallbackInfo ci) {
        this.mainThreadExecutor.runTasks();
    }

    @Inject(
        method = "run",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/Minecraft;checkScreenshot()V",
            shift = At.Shift.AFTER
        )
    )
    private void fix_resize(CallbackInfo ci) {
        // In fullscreen too: on a MacBook with a notch it is shorter than the display mode,
        // which toggleFullScreen takes the size from.
        if (Display.getWidth() != this.width || Display.getHeight() != this.height) {
            this.width = Display.getWidth();
            this.height = Display.getHeight();
            if (this.width <= 0) {
                this.width = 1;
            }

            if (this.height <= 0) {
                this.height = 1;
            }

            this.resize(this.width, this.height);
        }
    }

    @Redirect(
        method = "run",
        remap = false,
        at = @At(
            value = "INVOKE",
            target = "Ljava/lang/Thread;yield()V",
            remap = false
        )
    )
    private void removeYield() {
    }

    @Redirect(
        method = "run",
        remap = false,
        at = @At(
            value = "INVOKE",
            target = "Lorg/lwjgl/opengl/Display;isActive()Z",
            remap = false
        )
    )
    private boolean disableDoubleToggle() {
        return true;
    }

    @WrapWithCondition(
        method = "run",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/Minecraft;renderFpsMeter(J)V"
        )
    )
    private boolean renderFrameTimeGraph(Minecraft instance, long time) {
        return !((ExGameOptions) this.options).ofFastDebugInfo();
    }

    @Inject(
        method = "run",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/Minecraft;emergencySave()V",
            shift = At.Shift.AFTER,
            ordinal = 0
        )
    )
    private void printStackOnOutOfMem(CallbackInfo ci, @Local OutOfMemoryError error) {
        error.printStackTrace();
    }

    @Redirect(
        method = {
            "setLevel(Lnet/minecraft/world/level/Level;Ljava/lang/String;Lnet/minecraft/world/entity/player/Player;)V",
            "run"
        },
        remap = false,
        at = @At(
            value = "FIELD",
            target = "Lnet/minecraft/client/Minecraft;level:Lnet/minecraft/world/level/Level;",
            opcode = Opcodes.PUTFIELD
        )
    )
    private void closeOnSetLevel(Minecraft instance, Level value) {
        if (this.level instanceof Closeable closeable) {
            try {
                closeable.close();
            }
            catch (IOException e) {
                ACMod.LOGGER.error("Failed to close level.", e);
            }
        }
        this.level = value;
    }

    @Redirect(
        method = "toggleFullScreen",
        at = @At(
            value = "FIELD",
            target = "Lnet/minecraft/client/Minecraft;orgWidth:I"
        )
    )
    private int fix_getWidthAfterFullscreen(Minecraft instance) {
        return Display.getWidth();
    }

    @Redirect(
        method = "toggleFullScreen",
        at = @At(
            value = "FIELD",
            target = "Lnet/minecraft/client/Minecraft;orgHeight:I"
        )
    )
    private int fix_getHeightAfterFullscreen(Minecraft instance) {
        return Display.getHeight();
    }

    @Inject(
        method = "toggleFullScreen",
        at = @At(
            value = "INVOKE",
            target = "Lorg/lwjgl/opengl/Display;setFullscreen(Z)V",
            remap = false,
            shift = At.Shift.AFTER
        )
    )
    private void fix_restoreSizeAfterFullscreen(CallbackInfo ci)
        throws LWJGLException {
        if (!this.fullscreen && !Display.isMaximized()) {
            Display.setDisplayMode(new DisplayMode(this.orgWidth, this.orgHeight));
        }
    }

    @Inject(
        method = "resize",
        at = @At("TAIL")
    )
    private void updateStoreGuiOnResize(int var1, int var2, CallbackInfo ci) {
        updateStoreGUI();
    }

    @Inject(
        method = "init",
        at = @At(
            value = "FIELD",
            target = "Lnet/minecraft/client/Minecraft;textures:Lnet/minecraft/client/renderer/Textures;",
            opcode = Opcodes.PUTFIELD,
            ordinal = 0,
            shift = At.Shift.AFTER
        )
    )
    private void addEarlierLoadingScreen(CallbackInfo ci) {
        // No text yet: the font is the first thing loaded.
        this.setLoadingStep("Loading font");
    }

    @Redirect(
        method = "renderLoadingScreen",
        at = @At(
            value = "INVOKE",
            target = "Lorg/lwjgl/opengl/Display;swapBuffers()V",
            remap = false
        )
    )
    private void updateDisplayAfterLoad()
        throws LWJGLException {
        if (this.loadingStep != null && this.font != null) {
            var size = new ScreenSizeCalculator(this.options, this.width, this.height);
            int x = (size.getWidth() - this.font.width(this.loadingStep)) / 2;
            this.font.draw(this.loadingStep, x, size.getHeight() - 16, 0x404040);
        }
        Display.update(false);
    }

    /**
     * @author Cryect
     * (Kiroto added Javadoc)
     * @reason Different things done on tick
     */
    @Overwrite
    public void tick() {
        if (this.ticks == 6000) {
            this.method_2104();
        }

        this.gui.tick();
        this.gameRenderer.pick(1.0F);

        if (this.player != null) {
            ChunkSource worldSource = this.level.getChunkSource();
            if (worldSource instanceof ChunkCache chunkCache) {
                int chunkX = Mth.floor(this.player.x) >> 4;
                int chunkZ = Mth.floor(this.player.z) >> 4;
                chunkCache.centerOn(chunkX, chunkZ);
            }
            if (worldSource instanceof ExChunkCache cache) {
                // A cutscene camera shows chunks that may be far from the player. The camera
                // entity has the position of the last rendered frame.
                if (this.cameraActive) {
                    cache.ac$keepLoadedAround(
                        Mth.floor(this.cutsceneCameraEntity.x) >> 4,
                        Mth.floor(this.cutsceneCameraEntity.z) >> 4);
                }
                else {
                    cache.ac$stopKeepingLoadedAround();
                }
            }
            // Bed safety leave
            if (this.player.isSleeping() && this.player.getSleepTimer() >= 100) {
                if (((ExWorldProperties) this.level.levelData).getTimeRate() == 0) {
                    this.player.stopSleepInBed(true, false, false);
                }
                else {
                    ((ExWorld) this.level).setTimeOfDay(10000);
                }
            }
        }

        if (!this.pause && this.level != null) {
            this.gameMode.tick();
        }

        GL11.glBindTexture(GL11.GL_TEXTURE_2D, this.textures.loadTexture("/terrain.png"));
        if (!this.pause) {
            this.textures.tick();
        }

        if (this.screen == null && this.player != null) {
            if (this.player.health <= 0) {
                this.setScreen(null);
            }
            else if (this.player.isSleeping() && this.level != null && this.level.isClientSide) {
                this.setScreen(new AC_InBedChatScreen(this.player));
            }
        }
        else if (this.screen != null && this.screen instanceof AC_InBedChatScreen && !this.player.isSleeping()) {
            this.setScreen(null);
        }

        if (this.screen != null && !((ExScreen) this.screen).isDisabledInputGrabbing()) {
            // TODO: reset all values?
            this.lastClickTicks[0] = this.ticks + 10000;

            this.screen.updateEvents();
            if (this.screen != null) {
                this.screen.particles.tick();
                this.screen.tick();
            }
        }

        if (this.screen == null || this.screen.passEvents || ((ExScreen) this.screen).isDisabledInputGrabbing()) {
            //noinspection StatementWithEmptyBody
            while (this.processInput()) {
            }
        }

        if (this.level != null) {
            this.tickLevel();
        }

        this.lastTickTime = System.currentTimeMillis();
    }

    @Override
    public boolean ac$pressFunctionKey(int eventKey) {
        if (eventKey == Keyboard.KEY_F3) {
            this.options.renderDebug = !this.options.renderDebug;
            return true;
        }
        if (this.level == null) {
            return false;
        }

        if (eventKey == Keyboard.KEY_F1) {
            this.options.hideGui = !this.options.hideGui;
        }
        else if (eventKey == Keyboard.KEY_F4) {
            AC_DebugMode.active = !AC_DebugMode.active;
            if (AC_DebugMode.active) {
                ((ExInGameHud) this.gui).addMessage(Node.text("Debug Mode Active"));
            }
            else {
                ((ExInGameHud) this.gui).addMessage(Node.text("Debug Mode Deactivated"));
            }
            ((ExWorldEventRenderer) this.levelRenderer).updateAllTheRenderers();
        }
        else if (eventKey == Keyboard.KEY_F5) {
            this.options.thirdPersonView = !this.options.thirdPersonView;
        }
        else {
            return false;
        }
        return true;
    }

    @Unique
    private boolean processInput() {
        long clickDelta;
        do {
            if (Mouse.next()) {
                clickDelta = System.currentTimeMillis() - this.lastTickTime;
                continue;
            }

            if (this.missTime > 0) {
                --this.missTime;
            }

            while (true) {
                do {
                    if (Keyboard.next()) {
                        this.player.setKey(Keyboard.getEventKey(), Keyboard.getEventKeyState());
                        continue;
                    }

                    boolean handle = this.screen == null || ((ExScreen) this.screen).isDisabledInputGrabbing();
                    if (handle) {
                        for (int i = 0; i < this.lastClickTicks.length; i++) {
                            int delta = this.ticks - this.lastClickTicks[i];
                            if (Mouse.isButtonDown(i) && delta >= 0 && this.mouseGrabbed) {
                                this.handleMouseClick(i);
                            }
                        }
                    }
                    this.handleMouseDown(0, handle && Mouse.isButtonDown(0) && this.mouseGrabbed);
                    return false;
                }
                while (!Keyboard.getEventKeyState());

                int eventKey = Keyboard.getEventKey();
                boolean isShiftPressed =
                    Keyboard.isKeyDown(Keyboard.KEY_LSHIFT) || Keyboard.isKeyDown(Keyboard.KEY_RSHIFT);
                boolean isControlPressed =
                    Keyboard.isKeyDown(Keyboard.KEY_LCONTROL) || Keyboard.isKeyDown(Keyboard.KEY_RCONTROL);

                if (eventKey == Keyboard.KEY_F11) {
                    this.toggleFullScreen();
                }
                else {
                    if (this.screen != null && !((ExScreen) this.screen).isDisabledInputGrabbing()) {
                        // TODO: fix doubled events (one for key press, one for text input)
                        this.screen.keyboardEvent();
                    }
                    else {
                        // Not compile time constants, else-if is a must.
                        // Trust me, I tried to use a switch here.
                        if (eventKey == Keyboard.KEY_ESCAPE) {
                            this.pauseGame();
                        }
                        else if (eventKey == Keyboard.KEY_S && Keyboard.isKeyDown(Keyboard.KEY_F3)) {
                            this.reloadSound();
                        }
                        else if (this.ac$pressFunctionKey(eventKey)) {
                            // Handled, also while a menu is open.
                        }
                        else if (eventKey == Keyboard.KEY_F7 ||
                            (AC_DebugMode.active && eventKey == this.options.keyInventory.key && isShiftPressed)) {
                            ((ExAbstractClientPlayerEntity) this.player).displayGUIPalette();
                        }
                        else if (eventKey == this.options.keyInventory.key) {
                            this.setScreen(new InventoryScreen(this.player));
                        }
                        else if (eventKey == this.options.keyDrop.key) {
                            this.player.drop();
                        }
                        else if (eventKey == Keyboard.KEY_F10 ||
                            ((this.isOnline() || AC_DebugMode.active) && eventKey == this.options.keyChat.key)) {
                            // Without debug mode, the chat key is left to the scripts of maps.
                            this.setScreen(new AC_ChatScreen(this.player));
                        }
                        else if (AC_DebugMode.active && isControlPressed) {
                            var mc = (Minecraft) (Object) this;
                            if (eventKey == Keyboard.KEY_Z) { // Undo
                                ServerCommands.cmdUndo(new ServerCommandSource(mc, this.level, this.player), null);
                            }
                            else if (eventKey == Keyboard.KEY_Y) { // Redo
                                ServerCommands.cmdRedo(new ServerCommandSource(mc, this.level, this.player), null);
                            }
                        }
                    }

                    int currentSlot = 0;

                    while (true) {
                        if (currentSlot >= 9) {
                            // TODO: fix RENDER_DISTANCE toggle?
                            //if (eventKey == this.options.keyFog.key) {
                            //    this.options.toggle(Option.RENDER_DISTANCE, !isShiftPressed ? 1 : -1);
                            //}
                            break;
                        }

                        if (eventKey == Keyboard.KEY_1 + currentSlot) {
                            if (!isControlPressed) {
                                if (currentSlot == ((ExPlayerInventory) this.player.inventory).getOffhandSlot()) {
                                    ((ExPlayerInventory) this.player.inventory).setOffhandSlot(this.player.inventory.selected);
                                }

                                this.player.inventory.selected = currentSlot;
                            }
                            else {
                                if (currentSlot == this.player.inventory.selected) {
                                    this.player.inventory.selected = ((ExPlayerInventory) this.player.inventory).getOffhandSlot();
                                }

                                ((ExPlayerInventory) this.player.inventory).setOffhandSlot(currentSlot);
                            }
                        }

                        ++currentSlot;
                    }
                }

                if (this.level != null) {
                    ((ExWorld) this.level).getScript().keyboard.processKeyPress(eventKey);
                }
            }

        }
        while (clickDelta > 200L);

        int wheelDelta = Mouse.getEventDWheel();
        if (wheelDelta != 0) {
            boolean ctrlDown = Keyboard.isKeyDown(Keyboard.KEY_LCONTROL) || Keyboard.isKeyDown(Keyboard.KEY_RCONTROL);
            boolean menuDown = Keyboard.isKeyDown(Keyboard.KEY_LMENU) || Keyboard.isKeyDown(Keyboard.KEY_RMENU);

            // TODO: are these clamps appropriate?
            if (wheelDelta > 0) {
                wheelDelta = 1;
            }
            if (wheelDelta < 0) {
                wheelDelta = -1;
            }

            if (AC_DebugMode.active && menuDown) {
                AC_DebugMode.reachDistance += wheelDelta;
                AC_DebugMode.reachDistance = MathF.clamp(AC_DebugMode.reachDistance, 2, 100);
                ((ExInGameHud) this.gui).addMessage(Node.text(String.format("Reach Changed to %d", AC_DebugMode.reachDistance)));
            }
            else {
                if (ctrlDown) {
                    ((ExPlayerInventory) this.player.inventory).swapOffhandWithMain();
                }

                this.player.inventory.swapPaint(wheelDelta);
                if (ctrlDown) {
                    ((ExPlayerInventory) this.player.inventory).swapOffhandWithMain();
                }

                if (this.options.discreteMouseScroll) {
                    this.options.accumulatedScroll += (float) wheelDelta * 0.25F;
                }
            }
        }

        if (this.screen != null && !((ExScreen) this.screen).isDisabledInputGrabbing()) {
            if (this.screen != null) {
                this.screen.mouseEvent();
            }
        }
        else if (!this.mouseGrabbed && Mouse.getEventButtonState()) {
            this.grabMouse();
        }
        else {
            if (Mouse.getEventButtonState()) {
                this.handleMouseClick(Mouse.getEventButton());
            }
        }
        return true;
    }

    @Unique
    private void tickLevel() {
        if (this.player != null) {
            ++this.recheckPlayerIn;
            if (this.recheckPlayerIn == 30) {
                this.recheckPlayerIn = 0;
                this.level.ensureAdded(this.player);
            }
        }

        Integer savedDifficulty = ((ExWorldProperties) this.level.levelData).getDifficulty();
        this.level.difficulty = savedDifficulty != null ? savedDifficulty : this.options.difficulty;
        if (this.level.isClientSide) {
            this.level.difficulty = 3;
        }

        if (!this.pause) {
            this.gameRenderer.tick();
        }

        if (!this.pause) {
            this.levelRenderer.tick();
        }

        if (!this.pause || this.isOnline()) {
            ((ExWorld) this.level).ac$preTick();
        }

        if (!this.pause) {
            if (this.level.skyFlashTime > 0) {
                --this.level.skyFlashTime;
            }

            this.level.tickEntities();
        }

        if (!this.pause || this.isOnline()) {
            this.level.setSpawnSettings(this.level.difficulty > 0, true);
            this.level.tick();
        }

        if (!this.pause && this.level != null) {
            this.level.animateTick(Mth.floor(this.player.x), Mth.floor(this.player.y), Mth.floor(this.player.z));
        }

        if (!this.pause) {
            this.particleEngine.tick();
        }
    }

    @Overwrite
    private void pickBlock() {
        var hit = this.hitResult;
        if (hit == null) {
            return;
        }

        int id = this.level.getTile(hit.x, hit.y, hit.z);
        int meta = this.level.getData(hit.x, hit.y, hit.z);

        Inventory inv = this.player.inventory;
        int slotId = ((ExPlayerInventory) inv).getSlot(id, meta);
        if (slotId >= 0 && slotId < 9) {
            ((ExPlayerInventory) inv).selectSlot(slotId);
            return;
        }

        ItemInstance handItem = inv.getItem(inv.selected);

        ItemInstance pickItem;
        if (slotId == -1) {
            // Only grant items in debug mode.
            if (!AC_DebugMode.active) {
                return;
            }
            pickItem = new ItemInstance(id, -64, meta);
        }
        else {
            pickItem = inv.getItem(slotId);
            // Swap hand item into found slot.
            inv.setItem(slotId, handItem);
            handItem = null;
        }

        inv.setItem(inv.selected, pickItem);
        if (handItem != null) {
            if (!inv.add(handItem)) {
                this.player.drop(handItem);
            }
        }
    }

    @Redirect(
        method = {"handleMouseDown", "grabMouse"},
        at = @At(
            value = "FIELD",
            target = "Lnet/minecraft/client/Minecraft;missTime:I",
            ordinal = 0
        )
    )
    private void keepAttackCooldown(Minecraft instance, int value) {
    }

    @Redirect(
        method = "grabMouse",
        at = @At(
            value = "FIELD",
            target = "Lnet/minecraft/client/Minecraft;lastClickTick:I"
        )
    )
    private void setLastClickTickOnGrab(Minecraft instance, int value) {
        this.lastClickTicks[0] = value;
    }

    @Overwrite
    private void handleMouseClick(int mouseButton) {
        if (mouseButton >= this.lastClickTicks.length) {
            return;
        }

        if (mouseButton == 0 && this.missTime > 0) {
            return;
        }

        if (mouseButton == 2) {
            this.pickBlock();
            return;
        }

        var exWorld = (ExWorld) this.level;
        boolean hasRecording = AC_DebugMode.active;
        if (hasRecording) {
            exWorld.getUndoStack().pushLayer();
        }

        boolean swapOffhand = false;
        ItemInstance stack = this.player.inventory.getSelected();
        if (!AC_DebugMode.active) {
            if (mouseButton == 0) {
                stack = ((ExPlayerInventory) this.player.inventory).getOffhandItemStack();
                ((ExPlayerInventory) this.player.inventory).swapOffhandWithMain();
                swapOffhand = true;
                ((ExPlayerEntity) this.player).setSwappedItems(true);
            }

            int useDelay = 5;
            if (stack != null && Item.items[stack.id] instanceof AC_IUseDelayItem useDelayItem) {
                useDelay = useDelayItem.getItemUseDelay();
            }

            this.lastClickTicks[mouseButton] = this.ticks + useDelay;

            if (stack != null && (Item.items[stack.id] instanceof AC_ILeftClickItem leftClickItem) &&
                leftClickItem.mainActionLeftClick()) {
                mouseButton = 0;
            }
            else {
                mouseButton = 1;
            }
        }
        else {
            Arrays.fill(this.lastClickTicks, this.ticks + 5);
        }

        if (mouseButton == 0) {
            this.player.swing();
        }

        boolean useOnBlock = true;
        if (this.hitResult == null) {
            if (mouseButton == 0 && !(this.gameMode instanceof CreativeMode)) {
                this.missTime = 10;
            }
        }
        else if (this.hitResult.hitType == HitType.ENTITY) {
            if (mouseButton == 0) {
                this.gameMode.attack(this.player, this.hitResult.entity);
            }

            if (mouseButton == 1) {
                this.gameMode.interact(this.player, this.hitResult.entity);
            }
        }
        else if (this.hitResult.hitType == HitType.TILE) {
            int bX = this.hitResult.x;
            int bY = this.hitResult.y;
            int bZ = this.hitResult.z;
            int bSide = this.hitResult.face;
            Tile block = Tile.tiles[this.level.getTile(bX, bY, bZ)];
            if (block != null) {
                if (!AC_DebugMode.active && (block.id == Tile.CHEST.id || block.id == AC_Blocks.store.id)) {
                    mouseButton = 1;
                }

                if (!AC_DebugMode.active) {
                    int var11 = ((ExBlock) block).alwaysUseClick(this.level, bX, bY, bZ);
                    if (var11 != -1) {
                        mouseButton = var11;
                    }
                }

                if (mouseButton == 0) {
                    this.gameMode.startDestroyBlock(bX, bY, bZ, this.hitResult.face);
                    if (stack != null && Item.items[stack.id] instanceof AC_ILeftClickItem leftClickItem) {
                        leftClickItem.onItemUseLeftClick(stack, this.player, this.level, bX, bY, bZ, bSide);
                    }
                }
                else if (mouseButton == 1) {
                    int count = stack == null ? 0 : stack.count;
                    if (this.gameMode.useItemOn(this.player, this.level, stack, bX, bY, bZ, bSide)) {
                        useOnBlock = false;
                        this.player.swing();
                    }

                    if (stack == null) {
                        this.endMouseClick(swapOffhand, exWorld, hasRecording);
                        return;
                    }

                    if (stack.count == 0 && stack == this.player.inventory.items[this.player.inventory.selected]) {
                        this.player.inventory.items[this.player.inventory.selected] = null;
                    }
                    else if (stack.count != count) {
                        this.gameRenderer.itemInHandRenderer.itemPlaced();
                    }
                }
            }
        }

        if (useOnBlock && mouseButton == 0 && stack != null) {
            if (Item.items[stack.id] instanceof AC_ILeftClickItem leftClickItem) {
                leftClickItem.onItemLeftClick(stack, this.level, this.player);
            }
        }

        if (useOnBlock && mouseButton == 1 && stack != null && this.gameMode.useItem(this.player, this.level, stack)) {
            this.gameRenderer.itemInHandRenderer.itemUsed();
        }
        // Hitblock and hitEntity sets
        Scriptable globalScope = exWorld.getScript().globalScope;
        // lastItemUsed
        if (stack != null) {
            if (this.lastItemUsed != stack) {
                var tmp = Context.javaToJS(new ScriptItem(stack), globalScope);
                ScriptableObject.putProperty(globalScope, "lastItemUsed", tmp);
                this.lastItemUsed = stack;
            }
        }
        else {
            var tmp = Context.javaToJS(null, globalScope);
            ScriptableObject.putProperty(globalScope, "lastItemUsed", tmp);
            this.lastItemUsed = null;
        }
        // Hit result sets
        if (this.hitResult == null) {
            // Hit Air
            if (this.lastEntityHit != null) {
                this.lastEntityHit = null;
                var tmp = Context.javaToJS(null, globalScope);
                ScriptableObject.putProperty(globalScope, "hitEntity", tmp);
            }

            if (this.lastBlockHit != null) {
                this.lastBlockHit = null;
                var tmp = Context.javaToJS(null, globalScope);
                ScriptableObject.putProperty(globalScope, "hitBlock", tmp);
            }
        }
        else if (this.hitResult.hitType == HitType.ENTITY) {
            // Hit an entity
            if (this.lastEntityHit != this.hitResult.entity) {
                this.lastEntityHit = this.hitResult.entity;
                var tmp = Context.javaToJS(ScriptEntity.getEntityClass(this.hitResult.entity), globalScope);
                ScriptableObject.putProperty(globalScope, "hitEntity", tmp);
            }

            if (this.lastBlockHit != null) {
                this.lastBlockHit = null;
                var tmp = Context.javaToJS(null, globalScope);
                ScriptableObject.putProperty(globalScope, "hitBlock", tmp);
            }
        }
        else if (this.hitResult.hitType != HitType.TILE) {
            // Hit ???
            if (this.lastEntityHit != null) {
                this.lastEntityHit = null;
                var tmp = Context.javaToJS(null, globalScope);
                ScriptableObject.putProperty(globalScope, "hitEntity", tmp);
            }

            if (this.lastBlockHit != null) {
                this.lastBlockHit = null;
                var tmp = Context.javaToJS(null, globalScope);
                ScriptableObject.putProperty(globalScope, "hitBlock", tmp);
            }
        }
        else {
            // Hit a block
            if (this.lastBlockHit == null || this.lastBlockHit.x != (double) this.hitResult.x ||
                this.lastBlockHit.y != (double) this.hitResult.y || this.lastBlockHit.z != (double) this.hitResult.z) {

                this.lastBlockHit = new ScriptVec3(
                    (float) this.hitResult.x,
                    (float) this.hitResult.y,
                    (float) this.hitResult.z
                );
                var tmp = Context.javaToJS(this.lastBlockHit, globalScope);
                ScriptableObject.putProperty(globalScope, "hitBlock", tmp);
            }

            if (this.lastEntityHit != null) {
                this.lastEntityHit = null;
                var tmp = Context.javaToJS(null, globalScope);
                ScriptableObject.putProperty(globalScope, "hitEntity", tmp);
            }
        }
        // Trigger item scripts
        String scriptName;
        if (stack != null) {
            scriptName = stack.isStackedByData()
                ? String.format("item_%d_%d.js", stack.id, stack.getAuxValue())
                : String.format("item_%d.js", stack.id);
        }
        else {
            scriptName = "item_0.js";
        }
        exWorld.getScriptHandler().runScript(scriptName, exWorld.getScope(), false);

        this.endMouseClick(swapOffhand, exWorld, hasRecording);
    }

    @Unique
    private void endMouseClick(boolean swapOffhand, ExWorld exWorld, boolean hasRecording) {
        if (swapOffhand) {
            ((ExPlayerInventory) this.player.inventory).swapOffhandWithMain();
            ((ExPlayerEntity) this.player).setSwappedItems(false);
        }

        if (hasRecording) {
            exWorld.getUndoStack().popLayer();
        }
    }

    @Inject(
        method = "setLevel(Lnet/minecraft/world/level/Level;Ljava/lang/String;Lnet/minecraft/world/entity/player/Player;)V",
        at = @At("HEAD")
    )
    private void resetStateOnInit(Level level, String stage, Player newPlayer, CallbackInfo ci) {
        ((ExInGameHud) this.gui).getScriptUI().clear();
        ScriptModel.clearAll();
        this.setCameraActive(false);

        if (level == null) {
            ((ExSoundHelper) this.soundEngine).stopMusic(null);
            ((ExGameOptions) this.options).resetScriptView();
            this.gameRenderer.fov = 0.0F;
        }
    }

    @Inject(
        method = "setLevel(Lnet/minecraft/world/level/Level;Ljava/lang/String;Lnet/minecraft/world/entity/player/Player;)V",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gamemode/GameMode;initLevel(Lnet/minecraft/world/level/Level;)V"
        )
    )
    private void loadMapTexOnInit(Level level, String stage, Player newPlayer, CallbackInfo ci) {
        ((ExWorld) level).loadMapTextures();
    }

    @Inject(
        method = "setLevel(Lnet/minecraft/world/level/Level;Ljava/lang/String;Lnet/minecraft/world/entity/player/Player;)V",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gamemode/GameMode;initPlayer(Lnet/minecraft/world/entity/player/Player;)V"
        )
    )
    private void initPlayerOnInit(Level level, String stage, Player newPlayer, CallbackInfo ci) {
        this.cutsceneCamera = new AC_CutsceneCamera(level);
        this.cutsceneCameraEntity = this.gameMode.createPlayer(level);
        ((ExWorld) level).getScript().initPlayer(this.player);
    }

    @Overwrite
    private void prepareLevel(String string) {
        this.progressRenderer.setHeader(string);
        this.progressRenderer.progressStage("Building terrain");

        ChunkSource chunkSource = this.level.getChunkSource();
        Vec3i spawn = this.level.getSpawnPos();
        double px = spawn.x;
        double pz = spawn.z;
        if (this.player != null) {
            px = this.player.x;
            pz = this.player.z;
        }
        else {
            // Opening a saved world, setLevel loads the player only after preparing; prepared
            // around the spawn instead, the chunks would be unloaded as soon as the player is in.
            CompoundTag saved = this.level.levelData.getPlayer();
            if (saved != null && saved.hasKey("Pos")) {
                ListTag savedPos = saved.getList("Pos");
                px = ((DoubleTag) savedPos.get(0)).data;
                pz = ((DoubleTag) savedPos.get(2)).data;
            }
        }
        // Floor, not truncate: they differ for negative coordinates.
        int cx = Mth.floor(px) >> 4;
        int cz = Mth.floor(pz) >> 4;
        int n = 2;
        if (chunkSource instanceof ChunkCache chunkCache) {
            chunkCache.centerOn(cx, cz);
            // Wait for at most 75% of the load distance, and 48 chunks; the rest loads in play.
            // But at least the simulation distance, which the first tick reads synchronously.
            var options = (ExGameOptions) this.options;
            int loadDistance = options.ofChunkLoadDistance();
            n = Math.max(1, Math.min(loadDistance * 3 / 4, PREPARE_MAX_DISTANCE));
            n = Math.max(n, options.ofChunkSimulationDistance());
        }

        int count = 0;
        int max = n * 2;
        max *= max;

        for (int x = -n; x < n; x++) {
            // Update in parts, even with async, to not accumulate too many light updates.
            if (this.level.chunkSource instanceof ExChunkCache cache) {
                this.ac$reportPrepareProgress(count, max);
                cache.ac$requestChunks(cx + x, cz - n, cx + x, cz + n - 1, true);

                //noinspection StatementWithEmptyBody
                while (this.level.updateLights()) {
                }
                count += n * 2;
                this.ac$reportPrepareProgress(count, max);
            }
            else {
                for (int z = -n; z < n; z++) {
                    this.ac$reportPrepareProgress(count, max);
                    this.level.getChunk(cx + x, cz + z);

                    //noinspection StatementWithEmptyBody
                    while (this.level.updateLights()) {
                    }
                    count++;
                    this.ac$reportPrepareProgress(count, max);
                }
            }
        }
        this.progressRenderer.progressStage("Simulating world for a bit");
        this.level.prepare();
    }

    @Unique
    private void ac$reportPrepareProgress(int count, int max) {
        String stage = String.format("%4d / %4d", count, max);
        ((ExProgressListener) this.progressRenderer).notifyProgress(stage, count / (double) max, false);
    }

    @Overwrite
    public void respawnPlayer(boolean var1, int var2) {
        if (!this.level.isClientSide && !this.level.dimension.mayRespawn()) {
            this.toggleDimension();
        }

        ChunkSource worldSource = this.level.getChunkSource();
        if (worldSource instanceof ChunkCache chunkCache) {
            Vec3i spawnPos = this.level.getSpawnPos();
            chunkCache.centerOn(spawnPos.x >> 4, spawnPos.z >> 4);
        }

        this.level.removeAllPendingEntityRemovals();
        int playerId = 0;
        if (this.player != null) {
            playerId = this.player.id;
            this.level.removeEntity(this.player);
        }
        else {
            this.player = (LocalPlayer) this.gameMode.createPlayer(this.level);
            ((ExWorld) this.level).getScript().initPlayer(this.player);
        }

        ((ExWorldEventRenderer) this.levelRenderer).resetForDeath();
        Vec3i spawnPos = this.level.getSpawnPos();
        this.player.resetPos();
        this.player.moveTo((double) spawnPos.x + 0.5D, spawnPos.y, (double) spawnPos.z + 0.5D, 0.0F, 0.0F);
        this.cameraEntity = this.player;
        this.player.resetPos();
        this.gameMode.initPlayer(this.player);
        this.level.loadPlayer(this.player);
        this.player.input = new KeyboardInput(this.options);
        this.player.id = playerId;
        this.player.method_494();
        this.player.setRot(((ExWorld) this.level).getSpawnYaw(), 0.0F);
        this.gameMode.adjustPlayer(this.player);
        this.prepareLevel("Respawning");
        if (this.screen instanceof DeathScreen) {
            this.setScreen(null);
        }
    }

    @Overwrite
    public void selectLevel(String worldName, String saveName, long seed) {
        String mapName = this.getMapUsed(worldName);
        if (Mth.isStringInvalid(mapName)) {
            this.setScreen(new AC_GuiMapSelect(null, worldName));
        }
        else {
            this.startWorld(worldName, saveName, seed, mapName);
        }
    }

    @Override
    public Level getWorld(String saveName, long seed, String mapName, WorldGenProperties worldGenProps) {
        this.setLevel(null);
        LevelIO dimData = this.getLevelSource().method_1009(saveName, false);
        Level world = ExWorld.createWorld(mapName, dimData, saveName, seed, null, worldGenProps, this.progressRenderer);
        return world;
    }

    @Override
    public void startWorld(String worldName, String saveName, long seed, String mapName) {
        this.setLevel(null);
        System.gc();
        if (worldName != null && this.getLevelSource().requiresConversion(worldName)) {
            this.convertWorld(worldName, saveName);
        }
        else {
            // TODO: reset global state in consistent matter
            AC_DebugMode.active = false;
            AC_DebugMode.levelEditing = false;
            LevelIO dimData = null;
            if (worldName != null) {
                dimData = this.getLevelSource().method_1009(worldName, false);
            }

            if (saveName == null) {
                saveName = "Map Editing";
            }

            // TODO: ask user if save should be loaded when map is missing
            Level world = ExWorld.createWorld(mapName, dimData, saveName, seed, this.progressRenderer);
            if (world.isNew) {
                this.statManager.addStat(Stats.CREATE_WORLD, 1);
                this.statManager.addStat(Stats.START_GAME, 1);
                this.setLevel(world, "Generating level");
            }
            else {
                this.statManager.addStat(Stats.LOAD_WORLD, 1);
                this.statManager.addStat(Stats.START_GAME, 1);
                this.setLevel(world, "Loading level");
            }
        }

        this.setScreen(null);
    }

    @Override
    public File getWorldFolder(String worldName) {
        File gameFolder = getWorkingDirectory();
        File savesFolder = new File(gameFolder, "saves");
        File worldFolder = new File(savesFolder, worldName);
        return worldFolder;
    }

    @Override
    public String getMapUsed(String worldName) {
        File worldFolder = this.getWorldFolder(worldName);
        File mapNameFile = new File(worldFolder, "map.txt");
        try (var reader = new BufferedReader(new FileReader(mapNameFile))) {
            return reader.readLine();
        }
        catch (FileNotFoundException ex) {
            ACMod.LOGGER.error("Missing map link.", ex);
        }
        catch (IOException ex) {
            ACMod.LOGGER.error("Failed to read map link.", ex);
        }
        return null;
    }

    /**
     * Runs commands of the game itself. Chat asks this first, and sends the message to the server if not.
     */
    @Overwrite
    public boolean isCommand(String message) {
        return ((ExAbstractClientPlayerEntity) this.player).ac$runCommand(message);
    }

    @Override
    public void saveMapUsed(String worldName, String mapName) {
        File worldFolder = this.getWorldFolder(worldName);
        if (worldFolder.mkdirs()) {
            try {
                AC_ChatScreen.deleteSaveHistory(worldFolder);
            }
            catch (IOException ex) {
                ACMod.LOGGER.error("Failed to delete the chat history of an earlier save.", ex);
            }
        }
        try {
            File mapNameFile = new File(worldFolder, "map.txt");
            mapNameFile.delete();
            mapNameFile.createNewFile();

            try (var writer = new BufferedWriter(new FileWriter(mapNameFile))) {
                writer.write(mapName);
            }
            catch (IOException ex) {
                ACMod.LOGGER.error("Failed to save map link.", ex);
            }
        }
        catch (IOException ex) {
            ACMod.LOGGER.error("Failed to create map link.", ex);
        }
    }

    @Override
    public void loadSoundFromDir(String path, URL url) {
        int n = path.indexOf("/");
        String firstDir = path.substring(0, n);
        String id = path.substring(n + 1);

        var sound = (ExSoundHelper) this.soundEngine;
        if (firstDir.equalsIgnoreCase("sound")) {
            sound.addSound(id, url);
        }
        else if (firstDir.equalsIgnoreCase("newsound")) {
            sound.addSound(id, url);
        }
        else if (firstDir.equalsIgnoreCase("streaming")) {
            sound.addStreaming(id, url);
        }
        else if (firstDir.equalsIgnoreCase("music")) {
            sound.addMusic(id, url);
        }
        else if (firstDir.equalsIgnoreCase("newmusic")) {
            sound.addMusic(id, url);
        }
    }

    @Override
    public double getFrameTime() {
        return this.deltaTime;
    }

    @Override
    public void updateStoreGUI() {
        var scaler = new ScreenSizeCalculator(this.options, this.width, this.height);
        int width = scaler.getWidth();
        int height = scaler.getHeight();
        this.storeGUI.init((Minecraft) (Object) this, width, height);
    }

    @Override
    public boolean isCameraActive() {
        return this.cameraActive;
    }

    @Override
    public void setCameraActive(boolean value) {
        this.cameraActive = value;
    }

    @Override
    public boolean isCameraPause() {
        return this.cameraPause;
    }

    @Override
    public void setCameraPause(boolean value) {
        this.cameraPause = value;
    }

    @Override
    public AC_CutsceneCamera getCutsceneCamera() {
        return this.cutsceneCamera;
    }

    @Override
    public void setCutsceneCamera(AC_CutsceneCamera value) {
        this.cutsceneCamera = value;
    }

    @Override
    public AC_CutsceneCamera getActiveCutsceneCamera() {
        return this.activeCutsceneCamera;
    }

    @Override
    public void setActiveCutsceneCamera(AC_CutsceneCamera value) {
        this.activeCutsceneCamera = value;
    }

    @Override
    public Mob getCutsceneCameraEntity() {
        return this.cutsceneCameraEntity;
    }

    @Override
    public AC_GuiStore getStoreGUI() {
        return this.storeGUI;
    }

    public @Override GLDevice getGlDevice() {
        return this.glDevice;
    }

    public @Override BlockAllocator getChunkBlockAllocator() {
        return this.chunkBlockAllocator;
    }

    public @Override Executor getMainExecutor() {
        return this.mainThreadExecutor;
    }
}
