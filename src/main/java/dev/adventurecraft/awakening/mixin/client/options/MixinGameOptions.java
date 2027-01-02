package dev.adventurecraft.awakening.mixin.client.options;

import com.llamalad7.mixinextras.sugar.Local;
import dev.adventurecraft.awakening.client.gl.GLMipMode;
import dev.adventurecraft.awakening.client.options.Config;
import dev.adventurecraft.awakening.client.options.ConnectedGrassOption;
import dev.adventurecraft.awakening.client.options.OptionOF;
import dev.adventurecraft.awakening.extension.client.options.ExGameOptions;
import dev.adventurecraft.awakening.extension.client.render.ExWorldEventRenderer;
import dev.adventurecraft.awakening.extension.world.ExWorld;
import dev.adventurecraft.awakening.extension.world.chunk.ExChunk;
import dev.adventurecraft.awakening.extension.world.chunk.ExLoadedChunks;
import dev.adventurecraft.awakening.util.MathF;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Option;
import net.minecraft.client.Options;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.locale.I18n;
import net.minecraft.util.Language;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.ChunkSource;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.tile.Tile;
import org.lwjgl.opengl.Display;
import org.lwjgl.opengl.GLContext;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import javax.annotation.Nullable;
import java.io.BufferedReader;
import java.io.File;
import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.List;

@Mixin(Options.class)
public abstract class MixinGameOptions implements ExGameOptions {

    /**
     * Version of the options file; bump it when a saved value changes meaning, and convert the
     * old value in {@link #upgradeOptions}. Files without a version are version 0.
     */
    @Unique private static final int OPTIONS_VERSION = 1;

    @Unique private static final int MIN_CHUNK_RENDER_DISTANCE = 2;
    @Unique private static final int MAX_CHUNK_RENDER_DISTANCE = 124;
    /** As far as vanilla's default, "Far": 256 blocks each way. */
    @Unique private static final int DEFAULT_CHUNK_RENDER_DISTANCE = 32;
    @Unique private static final int MAX_CHUNK_SIMULATION_DISTANCE = 9;

    @Unique private static final int MAX_CHAT_BUFFER_LIMIT = 10000;
    @Unique private static final int MAX_PARTICLE_LIMIT = 1024 * 32;

    @Final @Shadow private static String[] DIFFICULTIES;
    @Final @Shadow private static String[] GUI_SCALES;
    @Final @Shadow private static String[] PERFORMANCE_OPTIONS;

    @Shadow public int viewDistance;
    @Shadow public boolean advancedOpengl;
    @Shadow public int fpsLimit;
    @Shadow public boolean fancyGraphics;
    @Shadow public boolean ao;
    @Shadow public KeyMapping keyUp;
    @Shadow public KeyMapping keyLeft;
    @Shadow public KeyMapping keyDown;
    @Shadow public KeyMapping keyRight;
    @Shadow public KeyMapping keyJump;
    @Shadow public KeyMapping keyInventory;
    @Shadow public KeyMapping keyDrop;
    @Shadow public KeyMapping keyChat;
    @Shadow public KeyMapping keyFog;
    @Shadow public KeyMapping keySneak;
    @Shadow protected Minecraft minecraft;
    @Shadow public int difficulty;
    @Shadow public int guiScale;
    @Shadow public boolean hideGui;
    @Shadow public boolean thirdPersonView;

    @Unique private int loadedOptionsVersion = 0;

    @Unique public boolean ofFogFancy = true;
    @Unique public float ofFogStart = 0.8F;
    @Unique public int ofMipmapLevel = 0;
    @Unique public boolean ofMipmapLinear = false;
    @Unique public boolean ofOcclusionFancy = true;
    @Unique public float ofBrightness = 0.0F;
    @Unique public float ofAoLevel = 0.0F;
    @Unique public int ofAaLevel = 0;
    @Unique public int ofAfLevel = 1;
    @Unique public int ofClouds = 0;
    @Unique public float ofCloudsHeight = 0.0F;
    @Unique public int ofTrees = 0;
    @Unique public int ofGrass = 0;
    @Unique public int ofRain = 0;
    @Unique public int ofWater = 0;
    @Unique public ConnectedGrassOption ofConnectedGrass = ConnectedGrassOption.OFF;
    @Unique public int ofAutoSaveTicks = 4000;
    @Unique public boolean ofFastDebugInfo = true;
    @Unique public boolean ofWeather = true;
    @Unique public boolean ofSky = true;
    @Unique public boolean ofStars = true;
    @Unique public boolean ofChunkUpdatesDynamic = true;
    @Unique public int ofTime = 0;
    @Unique public boolean ofClearWater = false;
    @Unique public int ofAnimatedWater = 0;
    @Unique public int ofAnimatedLava = 0;
    @Unique public boolean ofAnimatedFire = true;
    @Unique public boolean ofAnimatedPortal = true;
    @Unique public boolean ofAnimatedRedstone = true;
    @Unique public boolean ofAnimatedExplosion = true;
    @Unique public boolean ofAnimatedFlame = true;
    @Unique public boolean ofAnimatedSmoke = true;
    @Unique public KeyMapping ofKeyBindZoom;
    @Unique public List<KeyMapping> keyBindings;
    @Unique public boolean grass3d = true;
    @Unique public int chatMessageBufferLimit = 1000;
    @Unique public int particleLimit = 1024 * 16;
    @Unique public boolean allowJavaInScript = false;
    @Unique public volatile boolean improvedWorldFormat = false; // read by the workers that save chunks
    @Unique public float chatWidth = 0.5f;

    // Whether a script turned these on, rather than the player with F1 or F5. Never saved.
    @Unique private boolean guiHiddenByScript;
    @Unique private boolean thirdPersonByScript;

    @Shadow
    public abstract float getProgressValue(Option option);

    @Shadow
    public abstract boolean getBooleanValue(Option option);

    // Vanilla's default of 0 means "Far", but here the field is a width in chunks.
    // This replaces the field initializer, so it runs before load() reads a saved value.
    @Redirect(
        method = "<init>*",
        at = @At(
            value = "FIELD",
            target = "Lnet/minecraft/client/Options;viewDistance:I",
            opcode = Opcodes.PUTFIELD
        )
    )
    private void setDefaultViewDistance(Options instance, int value) {
        instance.viewDistance = DEFAULT_CHUNK_RENDER_DISTANCE;
    }

    @Inject(
        method = "<init>(Lnet/minecraft/client/Minecraft;Ljava/io/File;)V",
        at = @At("TAIL")
    )
    private void init(Minecraft file, File par2, CallbackInfo ci) {
        this.sharedInit();
    }

    @Inject(
        method = "<init>()V",
        at = @At("TAIL")
    )
    private void init(CallbackInfo ci) {
        this.sharedInit();
    }

    @Redirect(
        method = "<init>*",
        at = @At(
            value = "FIELD",
            target = "Lnet/minecraft/client/Options;advancedOpengl:Z",
            opcode = Opcodes.PUTFIELD
        )
    )
    private void setDefaultAdvancedOpengl(Options instance, boolean value) {
        instance.advancedOpengl = true;
    }

    private void sharedInit() {
        this.keyBindings = new ArrayList<>();
        this.ofKeyBindZoom = new KeyMapping("key.ofZoom", 46);

        this.keyBindings.add(this.keyUp);
        this.keyBindings.add(this.keyLeft);
        this.keyBindings.add(this.keyDown);
        this.keyBindings.add(this.keyRight);
        this.keyBindings.add(this.keyJump);
        this.keyBindings.add(this.keySneak);
        this.keyBindings.add(this.keyDrop);
        this.keyBindings.add(this.keyInventory);
        this.keyBindings.add(this.keyChat);
        this.keyBindings.add(this.keyFog);
        this.keyBindings.add(this.ofKeyBindZoom);
    }

    @Inject(
        method = "set",
        at = @At("TAIL")
    )
    private void setFloatOptionOF(Option option, float value, CallbackInfo ci) {
        if (option == OptionOF.BRIGHTNESS) {
            this.ofBrightness = value;
            this.updateWorldLightLevels();
        }
        else if (option == OptionOF.CLOUD_HEIGHT) {
            this.ofCloudsHeight = value;
        }
        else if (option == OptionOF.AO_LEVEL) {
            this.ofAoLevel = value;
            this.ao = this.ofAoLevel > 0.0F;
            this.minecraft.levelRenderer.allChanged();
        }
        else if (option == OptionOF.CHAT_MESSAGE_BUFFER_LIMIT) {
            this.chatMessageBufferLimit = (int) MathF.lerp(value, 1, MAX_CHAT_BUFFER_LIMIT);
        }
        else if (option == OptionOF.PARTICLE_LIMIT) {
            this.particleLimit = (int) (value * MAX_PARTICLE_LIMIT);
        }
        else if (option == OptionOF.CHAT_WIDTH) {
            this.chatWidth = value;
        }
        else if (option == OptionOF.CHUNK_RENDER_DISTANCE) {
            this.viewDistance = (int) MathF.lerp(value, MIN_CHUNK_RENDER_DISTANCE, MAX_CHUNK_RENDER_DISTANCE);
        }
    }

    private void updateWorldLightLevels() {
        if (this.minecraft.level != null) {
            ((ExWorld) this.minecraft.level).loadBrightness();
            ((ExWorldEventRenderer) this.minecraft.levelRenderer).updateAllTheRenderers();
        }
    }

    private void updateWaterOpacity() {
        int waterOpacity = 3;
        if (this.ofClearWater) {
            waterOpacity = 1;
        }

        Tile.WATER.setLightBlock(waterOpacity);
        Tile.FLOWING_WATER.setLightBlock(waterOpacity);

        if (this.minecraft.level == null) {
            return;
        }
        ChunkSource source = this.minecraft.level.chunkSource;
        if (source == null) {
            return;
        }
        List<LevelChunk> chunks = new ArrayList<>();
        ((ExLoadedChunks) source).ac$forEachLoaded(chunks::add);
        // Relit as when world generation finishes a chunk: each chunk on its own, then the light
        // across the borders between them, each border once, from the chunk on its -x or -z side.
        // A chunk whose light is still pending gets the new opacity when it finishes, and a
        // neighbour that isn't loaded crosses its border when it loads.
        List<ExChunk> relit = new ArrayList<>(chunks.size());
        for (LevelChunk chunk : chunks) {
            var exChunk = (ExChunk) chunk;
            if (!exChunk.ac$isLightPending()) {
                exChunk.ac$relight();
                relit.add(exChunk);
            }
        }
        for (ExChunk chunk : relit) {
            chunk.ac$updateLightAcrossBorder(1, 0);
            chunk.ac$updateLightAcrossBorder(0, 1);
        }

        this.minecraft.levelRenderer.allChanged();
    }

    /** The open map or save, or null in the title screen and on servers. */
    @Unique
    private @Nullable Level getLocalLevel() {
        Level level = this.minecraft.level;
        return level != null && !level.isClientSide ? level : null;
    }

    /** Maps and saves have their own difficulty, and the one in the options is for those that never set it. */
    @Inject(method = "toggle", at = @At("HEAD"), cancellable = true)
    private void toggleLevelDifficulty(Option option, int value, CallbackInfo ci) {
        Level level = this.getLocalLevel();
        if (option == Option.DIFFICULTY && level != null) {
            ((ExWorld) level).ac$setDifficulty((level.difficulty + value) & 3);
            ci.cancel();
        }
    }

    @Redirect(
        method = "toggle",
        at = @At(
            value = "FIELD",
            opcode = Opcodes.PUTFIELD,
            target = "Lnet/minecraft/client/Options;advancedOpengl:Z",
            ordinal = 0
        )
    )
    private void setIntOptionOF_ADVANCED_OPENGL(Options instance, boolean value) {
        if (!GLContext.getCapabilities().GL_ARB_occlusion_query) {
            this.ofOcclusionFancy = false;
            this.advancedOpengl = false;
        }
        else if (!this.advancedOpengl) {
            this.advancedOpengl = true;
            this.ofOcclusionFancy = false;
        }
        else if (!this.ofOcclusionFancy) {
            this.ofOcclusionFancy = true;
        }
        else {
            this.ofOcclusionFancy = false;
            this.advancedOpengl = false;
        }

        ((ExWorldEventRenderer) this.minecraft.levelRenderer).setAllRenderersVisible();
    }

    @Redirect(
        method = "toggle",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/LevelRenderer;allChanged()V",
            ordinal = 0
        )
    )
    private void disableChangeEventForAdvancedOpenGL(LevelRenderer instance) {
    }

    @Redirect(
        method = "toggle",
        at = @At(
            value = "FIELD",
            opcode = Opcodes.PUTFIELD,
            target = "Lnet/minecraft/client/Options;fpsLimit:I",
            ordinal = 0
        )
    )
    private void setIntOptionPutFpsLimit(Options instance, int value, @Local(argsOnly = true) int i) {
        this.fpsLimit = (this.fpsLimit + i) % 4;
        Display.setVSyncEnabled(this.fpsLimit == 3);
    }

    @Inject(
        method = "toggle",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/Options;save()V",
            shift = At.Shift.BEFORE
        )
    )
    private void setIntOptionOF(Option option, int value, CallbackInfo ci) {
        if (option == OptionOF.FOG_FANCY) {
            if (!GLContext.getCapabilities().GL_NV_fog_distance) {
                this.ofFogFancy = false;
            }
            else {
                this.ofFogFancy = !this.ofFogFancy;
            }
        }

        if (option == OptionOF.FOG_START) {
            this.ofFogStart += 0.2F;
            if (this.ofFogStart > 0.81F) {
                this.ofFogStart = 0.2F;
            }
        }

        if (option == OptionOF.MIPMAP_LEVEL) {
            ++this.ofMipmapLevel;
            if (this.ofMipmapLevel > 4) {
                this.ofMipmapLevel = 0;
            }

            this.minecraft.textures.reloadAll();
        }

        if (option == OptionOF.MIPMAP_TYPE) {
            this.ofMipmapLinear = !this.ofMipmapLinear;
            this.minecraft.textures.reloadAll();
        }

        if (option == OptionOF.CLOUDS) {
            ++this.ofClouds;
            if (this.ofClouds > 3) {
                this.ofClouds = 0;
            }
        }

        if (option == OptionOF.LEAVES) {
            ++this.ofTrees;
            if (this.ofTrees > 2) {
                this.ofTrees = 0;
            }

            this.minecraft.levelRenderer.allChanged();
        }

        if (option == OptionOF.GRASS) {
            ++this.ofGrass;
            if (this.ofGrass > 2) {
                this.ofGrass = 0;
            }

            this.minecraft.levelRenderer.allChanged();
        }

        if (option == OptionOF.RAIN) {
            ++this.ofRain;
            if (this.ofRain > 3) {
                this.ofRain = 0;
            }
        }

        if (option == OptionOF.WATER) {
            ++this.ofWater;
            if (this.ofWater > 2) {
                this.ofWater = 0;
            }
        }

        if (option == OptionOF.ANIMATED_WATER) {
            ++this.ofAnimatedWater;
            if (this.ofAnimatedWater > 2) {
                this.ofAnimatedWater = 0;
            }

            this.minecraft.textures.reloadAll();
        }

        if (option == OptionOF.ANIMATED_LAVA) {
            ++this.ofAnimatedLava;
            if (this.ofAnimatedLava > 2) {
                this.ofAnimatedLava = 0;
            }

            this.minecraft.textures.reloadAll();
        }

        if (option == OptionOF.ANIMATED_FIRE) {
            this.ofAnimatedFire = !this.ofAnimatedFire;
            this.minecraft.textures.reloadAll();
        }

        if (option == OptionOF.ANIMATED_PORTAL) {
            this.ofAnimatedPortal = !this.ofAnimatedPortal;
            this.minecraft.textures.reloadAll();
        }

        if (option == OptionOF.ANIMATED_REDSTONE) {
            this.ofAnimatedRedstone = !this.ofAnimatedRedstone;
        }

        if (option == OptionOF.ANIMATED_EXPLOSION) {
            this.ofAnimatedExplosion = !this.ofAnimatedExplosion;
        }

        if (option == OptionOF.ANIMATED_FLAME) {
            this.ofAnimatedFlame = !this.ofAnimatedFlame;
        }

        if (option == OptionOF.ANIMATED_SMOKE) {
            this.ofAnimatedSmoke = !this.ofAnimatedSmoke;
        }

        if (option == OptionOF.FAST_DEBUG_INFO) {
            this.ofFastDebugInfo = !this.ofFastDebugInfo;
        }

        if (option == OptionOF.AUTOSAVE_TICKS) {
            this.ofAutoSaveTicks *= 10;
            if (this.ofAutoSaveTicks > 40000) {
                this.ofAutoSaveTicks = 40;
            }
        }

        if (option == OptionOF.CONNECTED_GRASS) {
            ofConnectedGrass = switch (this.ofConnectedGrass) {
                case OFF -> ConnectedGrassOption.FAST;
                case FAST -> ConnectedGrassOption.FANCY;
                case FANCY -> ConnectedGrassOption.OFF;
            };
            this.minecraft.levelRenderer.allChanged();
        }

        if (option == OptionOF.WEATHER) {
            this.ofWeather = !this.ofWeather;
        }

        if (option == OptionOF.IMPROVED_WORLD_FORMAT) {
            this.improvedWorldFormat = !this.improvedWorldFormat;
        }

        if (option == OptionOF.SKY) {
            this.ofSky = !this.ofSky;
        }

        if (option == OptionOF.STARS) {
            this.ofStars = !this.ofStars;
        }

        if (option == OptionOF.CHUNK_UPDATES_DYNAMIC) {
            this.ofChunkUpdatesDynamic = !this.ofChunkUpdatesDynamic;
        }

        if (option == OptionOF.TIME) {
            ++this.ofTime;
            if (this.ofTime > 2) {
                this.ofTime = 0;
            }
        }

        if (option == OptionOF.CLEAR_WATER) {
            this.ofClearWater = !this.ofClearWater;
            this.updateWaterOpacity();
        }

        if (option == OptionOF.AA_LEVEL) {
            int[] var3 = new int[] {0, 2, 4, 6, 8, 12, 16};
            boolean var4 = false;

            for (int i = 0; i < var3.length - 1; ++i) {
                if (this.ofAaLevel == var3[i]) {
                    this.ofAaLevel = var3[i + 1];
                    var4 = true;
                    break;
                }
            }

            if (!var4) {
                this.ofAaLevel = 0;
            }
        }

        if (option == OptionOF.AF_LEVEL) {
            this.ofAfLevel *= 2;
            if (this.ofAfLevel > 16) {
                this.ofAfLevel = 1;
            }

            this.ofAfLevel = Config.limit(this.ofAfLevel, 1, 16);
            this.minecraft.textures.reloadAll();
        }

        if (option == OptionOF.GRASS_3D) {
            this.grass3d = !this.grass3d;
            this.minecraft.levelRenderer.allChanged();
        }
    }

    @Inject(
        method = "getProgressValue",
        at = @At("HEAD"),
        cancellable = true
    )
    private void getFloatValueOF(Option option, CallbackInfoReturnable<Float> cir) {
        if (option == OptionOF.BRIGHTNESS) {
            cir.setReturnValue(this.ofBrightness);
        }
        else if (option == OptionOF.CLOUD_HEIGHT) {
            cir.setReturnValue(this.ofCloudsHeight);
        }
        else if (option == OptionOF.AO_LEVEL) {
            cir.setReturnValue(this.ofAoLevel);
        }
        else if (option == OptionOF.CHAT_MESSAGE_BUFFER_LIMIT) {
            cir.setReturnValue((float) MathF.inverseLerp(this.chatMessageBufferLimit, 1, MAX_CHAT_BUFFER_LIMIT));
        }
        else if (option == OptionOF.PARTICLE_LIMIT) {
            cir.setReturnValue((float) ((double) this.particleLimit / MAX_PARTICLE_LIMIT));
        }
        else if (option == OptionOF.CHAT_WIDTH) {
            cir.setReturnValue(this.chatWidth);
        }
        else if (option == OptionOF.CHUNK_RENDER_DISTANCE) {
            cir.setReturnValue((float) MathF.inverseLerp(
                this.viewDistance,
                MIN_CHUNK_RENDER_DISTANCE,
                MAX_CHUNK_RENDER_DISTANCE
            ));
        }
    }

    @Inject(
        method = "getBooleanValue",
        at = @At("HEAD"),
        cancellable = true
    )
    private void getBooleanValueOF(Option option, CallbackInfoReturnable<Boolean> cir) {
        if (option == OptionOF.GRASS_3D) {
            cir.setReturnValue(this.grass3d);
        }
        else if (option == OptionOF.ALLOW_JAVA_IN_SCRIPT) {
            cir.setReturnValue(this.allowJavaInScript);
        }
        else if (option == OptionOF.IMPROVED_WORLD_FORMAT) {
            cir.setReturnValue(this.improvedWorldFormat);
        }
    }

    @Overwrite
    public String getMessage(Option option) {
        I18n ts = I18n.getInstance();
        String name = ts.get(option.getCaptionId());
        if (name == null) {
            name = option.getCaptionId();
        }

        String prefix = name + ": ";
        if (option.isProgress()) {
            float value = this.getProgressValue(option);
            if (option == OptionOF.CHAT_MESSAGE_BUFFER_LIMIT) {
                return prefix + (int) MathF.lerp(value, 1, MAX_CHAT_BUFFER_LIMIT);
            }
            else if (option == OptionOF.CHUNK_RENDER_DISTANCE) {
                return prefix + this.viewDistance;
            }
            if (option == Option.SENSITIVITY) {
                if (value == 0.0F) {
                    return prefix + ts.get("options.sensitivity.min");
                }
                if (value == 1.0F) {
                    return prefix + ts.get("options.sensitivity.max");
                }
                return prefix + (int) (value * 200.0F) + "%";
            }
            if (value == 0.0F) {
                return prefix + ts.get("options.off");
            }
            return prefix + (int) (value * 100.0F) + "%";
        }
        else if (option == Option.ADVANCED_OPENGL) {
            if (!this.advancedOpengl) {
                return prefix + "OFF";
            }
            return this.ofOcclusionFancy ? prefix + "Fancy" : prefix + "Fast";
        }
        else if (option.isBoolean()) {
            boolean value = this.getBooleanValue(option);
            if (value) {
                return prefix + ts.get("options.on");
            }
            return prefix + ts.get("options.off");
        }
        else if (option == Option.DIFFICULTY) {
            Level level = this.getLocalLevel();
            return prefix + ts.get(DIFFICULTIES[level != null ? level.difficulty : this.difficulty]);
        }
        else if (option == Option.GUI_SCALE) {
            return prefix + ts.get(GUI_SCALES[this.guiScale]);
        }
        else if (option == Option.FRAMERATE_LIMIT) {
            if (this.fpsLimit == 3) {
                return prefix + "VSync";
            }
            return prefix + Language.getOrDefault(PERFORMANCE_OPTIONS[this.fpsLimit]);
        }
        else if (option == OptionOF.FOG_FANCY) {
            return this.ofFogFancy ? prefix + "Fancy" : prefix + "Fast";
        }
        else if (option == OptionOF.FOG_START) {
            return prefix + this.ofFogStart;
        }
        else if (option == OptionOF.MIPMAP_LEVEL) {
            return prefix + this.ofMipmapLevel;
        }
        else if (option == OptionOF.MIPMAP_TYPE) {
            return this.ofMipmapLinear ? prefix + "Linear" : prefix + "Nearest";
        }
        else if (option == OptionOF.CLOUDS) {
            return switch (this.ofClouds) {
                case 1 -> prefix + "Fast";
                case 2 -> prefix + "Fancy";
                case 3 -> prefix + "OFF";
                default -> prefix + "Default";
            };
        }
        else if (option == OptionOF.LEAVES) {
            return switch (this.ofTrees) {
                case 1 -> prefix + "Fast";
                case 2 -> prefix + "Fancy";
                default -> prefix + "Default";
            };
        }
        else if (option == OptionOF.GRASS) {
            return switch (this.ofGrass) {
                case 1 -> prefix + "Fast";
                case 2 -> prefix + "Fancy";
                default -> prefix + "Default";
            };
        }
        else if (option == OptionOF.RAIN) {
            return switch (this.ofRain) {
                case 1 -> prefix + "Fast";
                case 2 -> prefix + "Fancy";
                case 3 -> prefix + "OFF";
                default -> prefix + "Default";
            };
        }
        else if (option == OptionOF.WATER) {
            return switch (this.ofWater) {
                case 1 -> prefix + "Fast";
                case 2 -> prefix + "Fancy";
                case 3 -> prefix + "OFF";
                default -> prefix + "Default";
            };
        }
        else if (option == OptionOF.ANIMATED_WATER) {
            return switch (this.ofAnimatedWater) {
                case 1 -> prefix + "Dynamic";
                case 2 -> prefix + "OFF";
                default -> prefix + "ON";
            };
        }
        else if (option == OptionOF.ANIMATED_LAVA) {
            return switch (this.ofAnimatedLava) {
                case 1 -> prefix + "Dynamic";
                case 2 -> prefix + "OFF";
                default -> prefix + "ON";
            };
        }
        else if (option == OptionOF.ANIMATED_FIRE) {
            return this.ofAnimatedFire ? prefix + "ON" : prefix + "OFF";
        }
        else if (option == OptionOF.ANIMATED_PORTAL) {
            return this.ofAnimatedPortal ? prefix + "ON" : prefix + "OFF";
        }
        else if (option == OptionOF.ANIMATED_REDSTONE) {
            return this.ofAnimatedRedstone ? prefix + "ON" : prefix + "OFF";
        }
        else if (option == OptionOF.ANIMATED_EXPLOSION) {
            return this.ofAnimatedExplosion ? prefix + "ON" : prefix + "OFF";
        }
        else if (option == OptionOF.ANIMATED_FLAME) {
            return this.ofAnimatedFlame ? prefix + "ON" : prefix + "OFF";
        }
        else if (option == OptionOF.ANIMATED_SMOKE) {
            return this.ofAnimatedSmoke ? prefix + "ON" : prefix + "OFF";
        }
        else if (option == OptionOF.FAST_DEBUG_INFO) {
            return this.ofFastDebugInfo ? prefix + "ON" : prefix + "OFF";
        }
        else if (option == OptionOF.AUTOSAVE_TICKS) {
            if (this.ofAutoSaveTicks <= 40) {
                return prefix + "Default (2s)";
            }
            if (this.ofAutoSaveTicks <= 400) {
                return prefix + "20s";
            }
            if (this.ofAutoSaveTicks <= 4000) {
                return prefix + "3min";
            }
            return prefix + "30min";
        }
        else if (option == OptionOF.CONNECTED_GRASS) {
            return switch (this.ofConnectedGrass) {
                case FAST -> prefix + "Fast";
                case FANCY -> prefix + "Fancy";
                default -> prefix + "OFF";
            };
        }
        else {
            if (option == OptionOF.WEATHER) {
                return this.ofWeather ? prefix + "ON" : prefix + "OFF";
            }
            if (option == OptionOF.SKY) {
                return this.ofSky ? prefix + "ON" : prefix + "OFF";
            }
            if (option == OptionOF.STARS) {
                return this.ofStars ? prefix + "ON" : prefix + "OFF";
            }
            if (option == OptionOF.CHUNK_UPDATES_DYNAMIC) {
                return this.ofChunkUpdatesDynamic ? prefix + "ON" : prefix + "OFF";
            }
            if (option == OptionOF.TIME) {
                if (this.ofTime == 1) {
                    return prefix + "Day Only";
                }
                if (this.ofTime == 2) {
                    return prefix + "Night Only";
                }
                return prefix + "Default";
            }
            if (option == OptionOF.CLEAR_WATER) {
                return this.ofClearWater ? prefix + "ON" : prefix + "OFF";
            }
            if (option == OptionOF.AA_LEVEL) {
                if (this.ofAaLevel == 0) {
                    return prefix + "OFF";
                }
                return prefix + this.ofAaLevel;
            }
            if (option == OptionOF.AF_LEVEL) {
                if (this.ofAfLevel == 1) {
                    return prefix + "OFF";
                }
                return prefix + this.ofAfLevel;
            }
            if (option == Option.GRAPHICS) {
                if (this.fancyGraphics) {
                    return prefix + ts.get("options.graphics.fancy");
                }
                return prefix + ts.get("options.graphics.fast");
            }
            return prefix;
        }
    }

    @Inject(
        method = "load",
        at = @At(
            value = "FIELD",
            target = "Lnet/minecraft/client/Options;fpsLimit:I",
            shift = At.Shift.AFTER
        )
    )
    private void load_fpsLimit(CallbackInfo ci) {
        Display.setVSyncEnabled(this.fpsLimit == 3);
    }

    @Inject(
        method = "load",
        at = @At(
            value = "FIELD",
            target = "Lnet/minecraft/client/Options;ao:Z",
            shift = At.Shift.AFTER
        )
    )
    private void load_ao(CallbackInfo ci) {
        if (this.ao) {
            this.ofAoLevel = 1.0F;
        }
        else {
            this.ofAoLevel = 0.0F;
        }
    }

    @Inject(
        method = "load",
        at = @At(
            value = "INVOKE",
            target = "Ljava/lang/String;equals(Ljava/lang/Object;)Z",
            shift = At.Shift.BEFORE,
            ordinal = 0
        )
    )
    private void loadOF(CallbackInfo ci, @Local BufferedReader reader, @Local String[] parts) {
        if (parts.length < 2) {
            return;
        }

        String name = parts[0];
        String value = parts[1];

        switch (name) {
            case "optionsVersion" -> this.loadedOptionsVersion = Integer.parseInt(value);
            case "ofFogFancy" -> this.ofFogFancy = Boolean.parseBoolean(value);
            case "ofFogStart" -> {
                this.ofFogStart = Float.parseFloat(value);
                if (this.ofFogStart < 0.2F) {
                    this.ofFogStart = 0.2F;
                }
                if (this.ofFogStart > 0.81F) {
                    this.ofFogStart = 0.8F;
                }
            }
            case "ofMipmapLevel" -> {
                this.ofMipmapLevel = Integer.parseInt(value);
                if (this.ofMipmapLevel < 0) {
                    this.ofMipmapLevel = 0;
                }
                if (this.ofMipmapLevel > 4) {
                    this.ofMipmapLevel = 4;
                }
            }
            case "ofMipmapLinear" -> this.ofMipmapLinear = Boolean.parseBoolean(value);
            case "ofOcclusionFancy" -> this.ofOcclusionFancy = Boolean.parseBoolean(value);
            case "ofBrightness" -> {
                this.ofBrightness = Float.parseFloat(value);
                this.ofBrightness = Config.limit(this.ofBrightness, 0.0F, 1.0F);
                this.updateWorldLightLevels();
            }
            case "ofAoLevel" -> {
                this.ofAoLevel = Float.parseFloat(value);
                this.ofAoLevel = Config.limit(this.ofAoLevel, 0.0F, 1.0F);
                this.ao = this.ofAoLevel > 0.0F;
            }
            case "ofClouds" -> {
                this.ofClouds = Integer.parseInt(value);
                this.ofClouds = Config.limit(this.ofClouds, 0, 3);
            }
            case "ofCloudsHeight" -> {
                this.ofCloudsHeight = Float.parseFloat(value);
                this.ofCloudsHeight = Config.limit(this.ofCloudsHeight, 0.0F, 1.0F);
            }
            case "ofTrees" -> {
                this.ofTrees = Integer.parseInt(value);
                this.ofTrees = Config.limit(this.ofTrees, 0, 2);
            }
            case "ofGrass" -> {
                this.ofGrass = Integer.parseInt(value);
                this.ofGrass = Config.limit(this.ofGrass, 0, 2);
            }
            case "ofRain" -> {
                this.ofRain = Integer.parseInt(value);
                this.ofRain = Config.limit(this.ofRain, 0, 3);
            }
            case "ofWater" -> {
                this.ofWater = Integer.parseInt(value);
                this.ofWater = Config.limit(this.ofWater, 0, 3);
            }
            case "ofAnimatedWater" -> {
                this.ofAnimatedWater = Integer.parseInt(value);
                this.ofAnimatedWater = Config.limit(this.ofAnimatedWater, 0, 2);
            }
            case "ofAnimatedLava" -> {
                this.ofAnimatedLava = Integer.parseInt(value);
                this.ofAnimatedLava = Config.limit(this.ofAnimatedLava, 0, 2);
            }
            case "ofAnimatedFire" -> this.ofAnimatedFire = Boolean.parseBoolean(value);
            case "ofAnimatedPortal" -> this.ofAnimatedPortal = Boolean.parseBoolean(value);
            case "ofAnimatedRedstone" -> this.ofAnimatedRedstone = Boolean.parseBoolean(value);
            case "ofAnimatedExplosion" -> this.ofAnimatedExplosion = Boolean.parseBoolean(value);
            case "ofAnimatedFlame" -> this.ofAnimatedFlame = Boolean.parseBoolean(value);
            case "ofAnimatedSmoke" -> this.ofAnimatedSmoke = Boolean.parseBoolean(value);
            case "ofFastDebugInfo" -> this.ofFastDebugInfo = Boolean.parseBoolean(value);
            case "ofAutoSaveTicks" -> {
                this.ofAutoSaveTicks = Integer.parseInt(value);
                this.ofAutoSaveTicks = Config.limit(this.ofAutoSaveTicks, 40, 40000);
            }
            case "ofConnectedGrass" -> {
                try {
                    this.ofConnectedGrass = ConnectedGrassOption.valueOf(value);
                }
                catch (IllegalArgumentException e) {
                    this.ofConnectedGrass = ConnectedGrassOption.OFF;
                }
            }
            case "ofWeather" -> this.ofWeather = Boolean.parseBoolean(value);
            case "ofSky" -> this.ofSky = Boolean.parseBoolean(value);
            case "ofStars" -> this.ofStars = Boolean.parseBoolean(value);
            case "ofChunkUpdatesDynamic" -> this.ofChunkUpdatesDynamic = Boolean.parseBoolean(value);
            case "ofTime" -> {
                this.ofTime = Integer.parseInt(value);
                this.ofTime = Config.limit(this.ofTime, 0, 2);
            }
            case "ofClearWater" -> {
                this.ofClearWater = Boolean.parseBoolean(value);
                this.updateWaterOpacity();
            }
            case "ofAaLevel" -> {
                this.ofAaLevel = Integer.parseInt(value);
                this.ofAaLevel = Config.limit(this.ofAaLevel, 0, 16);
            }
            case "ofAfLevel" -> {
                this.ofAfLevel = Integer.parseInt(value);
                this.ofAfLevel = Config.limit(this.ofAfLevel, 1, 16);
            }
            case "grass3d" -> this.grass3d = Boolean.parseBoolean(value);
            case "chatMessageBufferLimit" -> {
                this.chatMessageBufferLimit = Integer.parseInt(value);
                this.chatMessageBufferLimit = Config.limit(this.chatMessageBufferLimit, 1, MAX_CHAT_BUFFER_LIMIT);
            }
            case "particleLimit" -> {
                this.particleLimit = Integer.parseInt(value);
                this.particleLimit = Config.limit(this.particleLimit, 0, MAX_PARTICLE_LIMIT);
            }
            case "allowJavaInScript" -> this.allowJavaInScript = Boolean.parseBoolean(value);
            case "improvedWorldFormat" -> this.improvedWorldFormat = Boolean.parseBoolean(value);
            case "chatWidth" -> this.chatWidth = Float.parseFloat(value);
        }
    }

    // Not reached when there is no options file: load() returns early then.
    @Inject(method = "load", at = @At("TAIL"))
    private void upgradeOptions(CallbackInfo ci) {
        if (this.loadedOptionsVersion < 1 && this.viewDistance < 4) {
            // Vanilla's Far, Normal, Short and Tiny (0 to 3), each half as far as the one before.
            this.viewDistance = DEFAULT_CHUNK_RENDER_DISTANCE >> Math.max(0, this.viewDistance);
        }
    }

    @Inject(
        method = "save",
        at = @At(
            value = "INVOKE",
            target = "Ljava/io/PrintWriter;close()V",
            shift = At.Shift.BEFORE
        )
    )
    private void saveOptionsOF(CallbackInfo ci, @Local PrintWriter writer) {
        writer.println("optionsVersion:" + OPTIONS_VERSION);
        writer.println("ofFogFancy:" + this.ofFogFancy);
        writer.println("ofFogStart:" + this.ofFogStart);
        writer.println("ofMipmapLevel:" + this.ofMipmapLevel);
        writer.println("ofMipmapLinear:" + this.ofMipmapLinear);
        writer.println("ofOcclusionFancy:" + this.ofOcclusionFancy);
        writer.println("ofBrightness:" + this.ofBrightness);
        writer.println("ofAoLevel:" + this.ofAoLevel);
        writer.println("ofClouds:" + this.ofClouds);
        writer.println("ofCloudsHeight:" + this.ofCloudsHeight);
        writer.println("ofTrees:" + this.ofTrees);
        writer.println("ofGrass:" + this.ofGrass);
        writer.println("ofRain:" + this.ofRain);
        writer.println("ofWater:" + this.ofWater);
        writer.println("ofAnimatedWater:" + this.ofAnimatedWater);
        writer.println("ofAnimatedLava:" + this.ofAnimatedLava);
        writer.println("ofAnimatedFire:" + this.ofAnimatedFire);
        writer.println("ofAnimatedPortal:" + this.ofAnimatedPortal);
        writer.println("ofAnimatedRedstone:" + this.ofAnimatedRedstone);
        writer.println("ofAnimatedExplosion:" + this.ofAnimatedExplosion);
        writer.println("ofAnimatedFlame:" + this.ofAnimatedFlame);
        writer.println("ofAnimatedSmoke:" + this.ofAnimatedSmoke);
        writer.println("ofFastDebugInfo:" + this.ofFastDebugInfo);
        writer.println("ofAutoSaveTicks:" + this.ofAutoSaveTicks);
        writer.println("ofConnectedGrass:" + this.ofConnectedGrass);
        writer.println("ofWeather:" + this.ofWeather);
        writer.println("ofSky:" + this.ofSky);
        writer.println("ofStars:" + this.ofStars);
        writer.println("ofChunkUpdatesDynamic:" + this.ofChunkUpdatesDynamic);
        writer.println("ofTime:" + this.ofTime);
        writer.println("ofClearWater:" + this.ofClearWater);
        writer.println("ofAaLevel:" + this.ofAaLevel);
        writer.println("ofAfLevel:" + this.ofAfLevel);
        writer.println("grass3d:" + this.grass3d);
        writer.println("chatMessageBufferLimit:" + this.chatMessageBufferLimit);
        writer.println("particleLimit:" + this.particleLimit);
        writer.println("allowJavaInScript:" + this.allowJavaInScript);
        writer.println("improvedWorldFormat:" + this.improvedWorldFormat);
        writer.println("chatWidth:" + this.chatWidth);
    }

    @Override
    public boolean ofFogFancy() {
        return ofFogFancy;
    }

    @Override
    public float ofFogStart() {
        return ofFogStart;
    }

    @Override
    public int ofMipmapLevel() {
        return ofMipmapLevel;
    }

    @Override
    public GLMipMode ofMipmapMode() {
        return ofMipmapLinear ? GLMipMode.LINEAR : GLMipMode.NEAREST;
    }

    @Override
    public int ofChunkRenderDistance() {
        return Math.max(1, this.viewDistance);
    }

    @Override
    public int ofChunkSimulationDistance() {
        return Math.min(this.ofChunkRenderDistance(), MAX_CHUNK_SIMULATION_DISTANCE);
    }

    @Override
    public int ofChunkLoadDistance() {
        return this.ofChunkRenderDistance() + CHUNK_DISTANCE_BORDER;
    }

    @Override
    public boolean ofOcclusionFancy() {
        return ofOcclusionFancy;
    }

    @Override
    public boolean isOcclusionEnabled() {
        return advancedOpengl;
    }

    @Override
    public boolean isOcclusionFancy() {
        if (!isOcclusionEnabled()) {
            return false;
        }
        return ofOcclusionFancy();
    }

    @Override
    public float ofBrightness() {
        return ofBrightness;
    }

    @Override
    public float ofAoLevel() {
        return ofAoLevel;
    }

    @Override
    public int ofAaLevel() {
        return ofAaLevel;
    }

    @Override
    public int ofAfLevel() {
        return ofAfLevel;
    }

    @Override
    public int ofClouds() {
        return ofClouds;
    }

    @Override
    public boolean isCloudsOff() {
        return ofClouds() == 3;
    }

    @Override
    public boolean isCloudsFancy() {
        if (ofClouds() == 0) {
            return fancyGraphics;
        }
        return ofClouds() == 2;
    }

    @Override
    public float ofCloudsHeight() {
        return ofCloudsHeight;
    }

    @Override
    public int ofLeaves() {
        return ofTrees;
    }

    @Override
    public boolean isLeavesFancy() {
        if (ofLeaves() == 0) {
            return fancyGraphics;
        }
        return ofLeaves() == 2;
    }

    @Override
    public int ofGrass() {
        return ofGrass;
    }

    @Override
    public boolean isGrassFancy() {
        if (ofGrass() == 0) {
            return fancyGraphics;
        }
        return ofGrass() == 2;
    }

    @Override
    public int ofRain() {
        return ofRain;
    }

    @Override
    public boolean isRainOff() {
        return ofRain() == 3;
    }

    @Override
    public boolean isRainFancy() {
        if (ofRain() == 0) {
            return fancyGraphics;
        }
        return ofRain() == 2;
    }

    @Override
    public int ofWater() {
        return ofWater;
    }

    @Override
    public boolean isWaterFancy() {
        if (ofWater() == 0) {
            return fancyGraphics;
        }
        return ofWater() == 2;
    }

    @Override
    public ConnectedGrassOption ofConnectedGrass() {
        return ofConnectedGrass;
    }

    @Override
    public int ofAutoSaveTicks() {
        return ofAutoSaveTicks;
    }

    @Override
    public boolean ofFastDebugInfo() {
        return ofFastDebugInfo;
    }

    @Override
    public boolean ofWeather() {
        return ofWeather;
    }

    @Override
    public boolean ofSky() {
        return ofSky;
    }

    @Override
    public boolean ofStars() {
        return ofStars;
    }

    @Override
    public boolean ofChunkUpdatesDynamic() {
        return ofChunkUpdatesDynamic;
    }

    @Override
    public int ofTime() {
        return ofTime;
    }

    @Override
    public boolean isTimeDayOnly() {
        return ofTime() == 1;
    }

    @Override
    public boolean isTimeNightOnly() {
        return ofTime() == 2;
    }

    @Override
    public boolean ofClearWater() {
        return ofClearWater;
    }

    @Override
    public int ofAnimatedWater() {
        return ofAnimatedWater;
    }

    @Override
    public int ofAnimatedLava() {
        return ofAnimatedLava;
    }

    @Override
    public boolean ofAnimatedFire() {
        return ofAnimatedFire;
    }

    @Override
    public boolean ofAnimatedPortal() {
        return ofAnimatedPortal;
    }

    @Override
    public boolean ofAnimatedRedstone() {
        return ofAnimatedRedstone;
    }

    @Override
    public boolean ofAnimatedExplosion() {
        return ofAnimatedExplosion;
    }

    @Override
    public boolean ofAnimatedFlame() {
        return ofAnimatedFlame;
    }

    @Override
    public boolean ofAnimatedSmoke() {
        return ofAnimatedSmoke;
    }

    @Override
    public KeyMapping ofKeyBindZoom() {
        return ofKeyBindZoom;
    }

    @Override
    public boolean isGrass3d() {
        return this.grass3d;
    }

    @Override
    public int getChatMessageBufferLimit() {
        return this.chatMessageBufferLimit;
    }

    @Override
    public int getParticleLimit() {
        return this.particleLimit;
    }

    @Override
    public boolean getAllowJavaInScript() {
        return this.allowJavaInScript;
    }

    @Override
    public boolean getImprovedWorldFormat() {
        return this.improvedWorldFormat;
    }

    @Override
    public float getChatWidth() {
        return this.chatWidth;
    }

    @Override
    public void setGuiHiddenByScript(boolean hidden) {
        this.hideGui = hidden;
        this.guiHiddenByScript = hidden;
    }

    @Override
    public void setThirdPersonByScript(boolean thirdPerson) {
        this.thirdPersonView = thirdPerson;
        this.thirdPersonByScript = thirdPerson;
    }

    @Override
    public void resetScriptView() {
        this.hideGui &= !this.guiHiddenByScript;
        this.thirdPersonView &= !this.thirdPersonByScript;
        this.guiHiddenByScript = false;
        this.thirdPersonByScript = false;
    }
}
