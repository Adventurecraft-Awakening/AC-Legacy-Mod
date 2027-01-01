package dev.adventurecraft.awakening.mixin.client.texture;

import dev.adventurecraft.awakening.ACMod;
import dev.adventurecraft.awakening.client.gl.*;
import dev.adventurecraft.awakening.client.render.AC_TextureBinder;
import dev.adventurecraft.awakening.client.render.MissingTexture;
import dev.adventurecraft.awakening.common.AC_TextureAnimated;
import dev.adventurecraft.awakening.extension.client.ExTextureManager;
import dev.adventurecraft.awakening.extension.client.options.ExGameOptions;
import dev.adventurecraft.awakening.extension.client.render.ExWorldEventRenderer;
import dev.adventurecraft.awakening.extension.world.ExWorld;
import dev.adventurecraft.awakening.image.*;
import dev.adventurecraft.awakening.layout.IntRect;
import dev.adventurecraft.awakening.layout.Size;
import dev.adventurecraft.awakening.util.MathF;
import net.minecraft.client.MemoryTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.renderer.HttpTexture;
import net.minecraft.client.renderer.Textures;
import net.minecraft.client.renderer.ptexture.DynamicTexture;
import net.minecraft.client.skins.TexturePack;
import net.minecraft.client.skins.TexturePackRepository;
import org.apache.commons.lang3.NotImplementedException;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GLContext;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.awt.Color;
import java.awt.Graphics;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.nio.file.Paths;
import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.Stream;

// TODO: improve texture management and lookups.
//       do to not use strings and IDs at random

@Mixin(Textures.class)
public abstract class MixinTextureManager implements ExTextureManager {

    private static final ImageLoadOptions LOAD_RGBA_U8 = ImageLoadOptions.withFormat(ImageFormat.RGBA_U8);

    private static final int GL_TEXTURE_MAX_ANISOTROPY_EXT = 0x84FE;
    private static final int GL_MAX_TEXTURE_MAX_ANISOTROPY_EXT = 0x84FF;

    @Shadow public static boolean MIPMAP;
    @Shadow public HashMap<String, Integer> idMap;
    @Shadow private Options options;
    @Shadow public TexturePackRepository skins;
    @Shadow private IntBuffer ib;
    @Shadow private ByteBuffer pixels;
    @Shadow private List<DynamicTexture> dynamicTextures;
    @Shadow private boolean clamp;
    @Shadow private boolean blur;
    @Shadow private Map<String, HttpTexture> htt;
    @Shadow private HashMap<String, int[]> pixelMap;

    @Unique private boolean strip;
    @Unique private HashMap<String, String> replacedTextures = new HashMap<>();
    @Unique private HashMap<String, AC_TextureAnimated> textureAnimations = new HashMap<>();
    /** Images uploaded by {@link #registerTexture(ImageBuffer)}, in place of vanilla's loadedImages. */
    @Unique private final HashMap<Integer, ImageBuffer> loadedBuffers = new HashMap<>();
    /** The tiles for 3D grass, in pixels of the terrain texture. */
    @Unique private IntRect grassTiles = IntRect.zero;
    /** How much of them is empty at the top. This and the next are read by the threads that build chunks. */
    @Unique private volatile float grassTop;
    /** Whether an animation may have drawn on them. One that is removed leaves its last frame. */
    @Unique private volatile boolean isGrassAnimated;

    // The constructor draws vanilla's missingTex with Java2D. Skip every step of it; missingTex stays null.

    // A @Redirect of NEW may not return null, so wrap it instead and never call the original.
    @WrapOperation(method = "<init>", at = @At(value = "NEW", target = "java/awt/image/BufferedImage", remap = false))
    private BufferedImage skipMissingTexImage(int width, int height, int type, Operation<BufferedImage> original) {
        return null;
    }

    @Redirect(method = "<init>", at = @At(
        value = "INVOKE", target = "Ljava/awt/image/BufferedImage;getGraphics()Ljava/awt/Graphics;", remap = false))
    private Graphics skipMissingTexGraphics(BufferedImage image) {
        return null;
    }

    @Redirect(method = "<init>", at = @At(
        value = "INVOKE", target = "Ljava/awt/Graphics;setColor(Ljava/awt/Color;)V", remap = false))
    private void skipMissingTexColor(Graphics graphics, Color color) {
    }

    @Redirect(method = "<init>", at = @At(
        value = "INVOKE", target = "Ljava/awt/Graphics;fillRect(IIII)V", remap = false))
    private void skipMissingTexFill(Graphics graphics, int x, int y, int width, int height) {
    }

    @Redirect(method = "<init>", at = @At(
        value = "INVOKE", target = "Ljava/awt/Graphics;drawString(Ljava/lang/String;II)V", remap = false))
    private void skipMissingTexText(Graphics graphics, String text, int x, int y) {
    }

    @Redirect(method = "<init>", at = @At(
        value = "INVOKE", target = "Ljava/awt/Graphics;dispose()V", remap = false))
    private void skipMissingTexDispose(Graphics graphics) {
    }

    @Shadow
    public abstract void releaseTexture(int id);

    @Inject(method = "releaseTexture", at = @At("HEAD"))
    private void releaseLoadedBuffer(int id, CallbackInfo ci) {
        this.loadedBuffers.remove(id);
    }

    // Every caller that uploads a BufferedImage is replaced; the only ones left are for HTTP
    // textures, whose downloads are skipped (see MixinHttpTexture$1), so these cannot be reached.

    @Overwrite
    public int getTexture(BufferedImage image) {
        throw new UnsupportedOperationException("BufferedImage textures are not supported; use ExTextureManager.registerTexture(ImageBuffer).");
    }

    @Overwrite
    public void loadTexture(BufferedImage image, int texId) {
        throw new UnsupportedOperationException("BufferedImage textures are not supported; use ExTextureManager.loadTexture(ImageBuffer, int).");
    }

    @Unique
    @Override
    public void loadTexture(ImageBuffer image, int texId) {
        long start = System.nanoTime();
        var options = (ExGameOptions) this.options;
        int texW = image.getWidth();
        int texH = image.getHeight();
        var texRect = new IntRect(0, 0, texW, texH);

        final var target = GLTextureTarget.TEXTURE_2D;
        GL11.glBindTexture(target.symbol, texId);

        int mipLevel = options.ofMipmapLevel();
        GLMipMode mipMode = GLMipMode.NONE;
        GLFilter filter = this.blur ? GLFilter.LINEAR : GLFilter.NEAREST;
        // The missing texture repeats, even in place of a texture that asked to be clamped.
        boolean clamp = this.clamp && image != MissingTexture.IMAGE;
        int wrapping = clamp ? GL12.GL_CLAMP_TO_EDGE : GL12.GL_REPEAT;

        MIPMAP = mipLevel > 0;
        if (MIPMAP /* TODO && texId != this.guiItemsTextureId*/) {
            mipMode = options.ofMipmapMode();
            mipLevel = ImageMipmapper.clampLevel(texW, texH, mipLevel);
        }

        if (GLContext.getCapabilities().GL_EXT_texture_filter_anisotropic) {
            float anisoLevel = 1f;
            if (mipLevel > 0) {
                // TODO: cache this
                FloatBuffer buf = BufferUtils.createFloatBuffer(1);
                buf.rewind();
                GL11.glGetFloat(GL_MAX_TEXTURE_MAX_ANISOTROPY_EXT, buf);
                float anisoLimit = buf.get(0);

                anisoLevel = Math.min(((ExGameOptions) this.options).ofAfLevel(), anisoLimit);
            }
            GL11.glTexParameterf(target.symbol, GL_TEXTURE_MAX_ANISOTROPY_EXT, anisoLevel);
        }

        GL11.glTexParameteri(target.symbol, GL12.GL_TEXTURE_BASE_LEVEL, 0);
        GL11.glTexParameteri(target.symbol, GL12.GL_TEXTURE_MAX_LEVEL, mipLevel);

        GL11.glTexParameteri(target.symbol, GL11.GL_TEXTURE_MIN_FILTER, filter.getMinSymbol(mipMode));
        GL11.glTexParameteri(target.symbol, GL11.GL_TEXTURE_MAG_FILTER, filter.getMagSymbol(mipMode));

        GL11.glTexParameteri(target.symbol, GL11.GL_TEXTURE_WRAP_S, wrapping);
        GL11.glTexParameteri(target.symbol, GL11.GL_TEXTURE_WRAP_T, wrapping);

        var pixelBuffer = this.getPixelBuffer(texW, texH).asIntBuffer();

        var level0Buffer = pixelBuffer.slice(0, texW * texH);
        image.copyTo(level0Buffer, ImageFormat.RGBA_U8);

        boolean anaglyph = this.options != null && this.options.anaglyph3d;
        if (image.getFormat().hasAlpha() || anaglyph) {
            // TODO: do any textures actually need average color?
            int avgColor = 0;
            avgColor = anaglyph
                ? this.copyAlphaReplaceAnaglyph(level0Buffer, avgColor)
                : this.copyAlphaReplace(level0Buffer, avgColor);
        }

        if (mipLevel >= 1) {
            ImageMipmapper.generate(pixelBuffer, texW, texH, 1, mipLevel);
        }

        this.initTextureLevels(target, texW, texH, mipLevel);
        this.uploadTextureLevels(target, texRect, 0, mipLevel, 1, pixelBuffer);

        if (ACMod.LOGGER.isDebugEnabled()) {
            long end = System.nanoTime();
            String time = String.format("%.3g ms", (end - start) / (double) 1_000_000);
            String name = this.findTextureById(texId).orElse("");
            var info = new GLTextureInfo(target, name, texId);
            ACMod.LOGGER.debug("Texture processed - {}, {}", info, time);
        }
    }

    @Unique
    private int copyAlphaReplaceAnaglyph(IntBuffer buffer, int avgColor) {
        int len = buffer.limit();
        for (int i = 0; i < len; ++i) {
            int color = buffer.get(i);

            int r = color & 255;
            int g = (color >>> 8) & 255;
            int b = (color >>> 16) & 255;
            int a = (color >>> 24);

            int r3D = (r * 30 + g * 59 + b * 11) / 100;
            int g3D = (r * 30 + g * 70) / 100;
            int b3D = (r * 30 + b * 70) / 100;
            color = Rgba.fromRgba8(r3D, g3D, b3D, a);

            if (a == 0) {
                if (avgColor == 0) {
                    avgColor = ImageMipmapper.getAverageRgb(buffer);
                }
                color = Rgba.withAlpha(avgColor, a);
            }
            buffer.put(i, color);
        }
        return avgColor;
    }

    @Unique
    private int copyAlphaReplace(IntBuffer buffer, int avgColor) {
        int len = buffer.limit();
        for (int i = 0; i < len; ++i) {
            int color = buffer.get(i);
            int a = color >>> 24;
            if (a == 0) {
                if (avgColor == 0) {
                    avgColor = ImageMipmapper.getAverageRgb(buffer);
                }
                color = Rgba.withAlpha(avgColor, a);
            }
            buffer.put(i, color);
        }
        return avgColor;
    }

    @Unique
    private Optional<String> findTextureById(int id) {
        return this.idMap.entrySet().stream().filter(e -> e.getValue() == id).findAny().map(Map.Entry::getKey);
    }

    @Override
    public int loadTexture(ImageBuffer buffer) {
        this.ib.clear();
        MemoryTracker.genTextures(this.ib);
        int id = this.ib.get(0);
        this.loadTexture(buffer, id);
        return id;
    }

    @Override
    public int registerTexture(ImageBuffer image) {
        int id = this.loadTexture(image);
        this.loadedBuffers.put(id, image.freeze());
        return id;
    }

    @SuppressWarnings("unchecked")
    @Override
    public <T extends DynamicTexture> Stream<T> getTextureBinders(Class<T> type) {
        return this.dynamicTextures.stream().filter(type::isInstance).map(binder -> (T) binder);
    }

    @Override
    public ImageBuffer getTextureImage(String name)
        throws IOException {
        InputStream stream = this.skins.selected.getResource(name);
        if (stream == null) {
            throw new FileNotFoundException(name);
        }
        try (stream) {
            return ImageLoader.load(stream, LOAD_RGBA_U8);
        }
    }

    /**
     * Reads the pixels of a texture pack image as ARGB, for code that samples them on the CPU,
     * such as the water, grass and foliage color maps.
     */
    @Overwrite
    public int[] getPixels(String name) {
        int[] cached = this.pixelMap.get(name);
        if (cached != null) {
            return cached;
        }

        int[] pixels;
        try (ImageBuffer image = this.readPixelImage(name)) {
            pixels = new int[image.getWidth() * image.getHeight()];
            image.copyTo(IntBuffer.wrap(pixels), ImageFormat.BGRA_U8);
        }
        catch (IOException ex) {
            ACMod.LOGGER.error("Failed to read pixels of \"{}\".", name, ex);
            pixels = new int[MissingTexture.IMAGE.getWidth() * MissingTexture.IMAGE.getHeight()];
            MissingTexture.IMAGE.copyTo(IntBuffer.wrap(pixels), ImageFormat.BGRA_U8);
        }
        this.pixelMap.put(name, pixels);
        return pixels;
    }

    @Unique
    private ImageBuffer readPixelImage(String name)
        throws IOException {
        // The %clamp% and %blur% prefixes only change how a texture is sampled, not its pixels.
        if (name.startsWith("%clamp%")) {
            name = name.substring(7);
        }
        else if (name.startsWith("%blur%")) {
            name = name.substring(6);
        }
        else if (name.startsWith("##")) {
            throw new IOException("Strip textures (\"##\") are not supported here.");
        }

        InputStream stream = this.skins.selected.getResource(name);
        if (stream == null) {
            throw new FileNotFoundException(name);
        }
        try (stream) {
            return ImageLoader.load(stream, LOAD_RGBA_U8);
        }
    }

    @Overwrite
    public int loadTexture(String name) {
        Integer prevId = this.idMap.get(name);
        if (prevId != null) {
            return prevId;
        }

        this.ib.clear();
        MemoryTracker.genTextures(this.ib);
        int id = this.ib.get(0);
        this.idMap.put(name, id);
        this.loadTexture(id, name);
        return id;
    }

    @Override
    public void loadTexture(int id, String name) {
        String originalName = name;
        try {
            TexturePack texPack = this.skins.selected;
            if (name.startsWith("##")) {
                this.strip = true;
                name = name.substring(2);
            }
            else if (name.startsWith("%clamp%")) {
                this.clamp = true;
                name = name.substring(7);
            }
            else if (name.startsWith("%blur%")) {
                this.blur = true;
                name = name.substring(6);
            }
            else {
                if (Paths.get(name).getFileName().toString().startsWith("terrain")) {
                    this.clamp = true;
                }
            }

            ImageBuffer image = null;
            if (Minecraft.instance.level != null) {
                image = ((ExWorld) Minecraft.instance.level).loadMapTexture(name);
            }

            if (image == null) {
                InputStream stream = texPack.getResource(name);
                if (stream == null) {
                    var file = new File(name);
                    if (file.exists()) {
                        image = ImageLoader.load(file, LOAD_RGBA_U8);
                    }
                }
                else {
                    try (stream) {
                        image = ImageLoader.load(stream, LOAD_RGBA_U8);
                    }
                }
            }

            if (image == null) {
                image = MissingTexture.IMAGE;
            }

            if (this.strip) {
                // TODO:
                // image = this.makeStrip(image);
            }

            if (Integer.valueOf(id).equals(this.idMap.get("/terrain.png"))) {
                this.updateGrassTop(image);
            }

            try {
                this.loadTexture(image, id);
            }
            finally {
                image.close();
            }
        }
        catch (IOException ex) {
            ACMod.LOGGER.error("Failed to load texture \"{}\".", originalName, ex);
            this.loadTexture(MissingTexture.IMAGE, id);
        }
        finally {
            this.strip = false;
            this.clamp = false;
            this.blur = false;
        }
    }

    @Override
    public float getGrassTop() {
        // Each frame could have another height.
        return this.isGrassAnimated ? 0 : this.grassTop;
    }

    @Unique
    private void setGrassTop(float top, boolean isAnimated) {
        float prevTop = this.getGrassTop();
        this.grassTop = top;
        this.isGrassAnimated = isAnimated;
        if (this.getGrassTop() != prevTop && Minecraft.instance.level != null) {
            ((ExWorldEventRenderer) Minecraft.instance.levelRenderer).updateAllTheRenderers();
        }
    }

    @Unique
    private boolean drawsOnGrass(AC_TextureAnimated animation) {
        IntRect rect = ((AC_TextureBinder) animation).getCurrentFrameRect();
        return animation.texName.equals("/terrain.png") && !rect.intersect(this.grassTiles).isEmpty();
    }

    /** Maps can have their own grass, so the height of its blades isn't known. */
    @Unique
    private void updateGrassTop(ImageBuffer terrain) {
        int w = terrain.getWidth();
        int h = terrain.getHeight();
        var tiles = IntRect.fromEdges(128 * w / 256, 160 * h / 256, 176 * w / 256, 176 * h / 256);
        int rows = 0;
        while (rows < tiles.h && !hasVisiblePixel(terrain.getRowSlice(tiles.y + rows), tiles.left(), tiles.right())) {
            rows++;
        }

        this.grassTiles = tiles;
        this.setGrassTop(
            tiles.h == 0 ? 0 : rows / (float) tiles.h,
            this.textureAnimations.values().stream().anyMatch(this::drawsOnGrass));
    }

    @Unique
    private static boolean hasVisiblePixel(ByteBuffer row, int x0, int x1) {
        for (int x = x0; x < x1; x++) {
            // The alpha test of terrain is at 0.1.
            if ((row.get(x * 4 + 3) & 255) > 25) {
                return true;
            }
        }
        return false;
    }

    // TODO: move to GLDevice/GLTexture
    @Unique
    private void initTextureLevels(GLTextureTarget target, int width, int height, int maxLevel) {
        final int type = GL11.GL_UNSIGNED_BYTE;
        final int format = GL11.GL_RGBA;
        final int internalFormat = GL11.GL_RGBA8;

        int levelCount = maxLevel + 1;
        int levelLimit = MathF.log2(Math.max(width, height)) + 1;
        if (levelCount > levelLimit) {
            throw new RuntimeException();
        }

        // TODO: immutable GLTextures
        //if (GLContext.getCapabilities().GL_ARB_texture_storage) {
        //    ARBTextureStorage.glTexStorage2D(target.id, levelCount, internalFormat, width, height);
        //    return;
        //}

        for (int level = 0; level <= maxLevel; ++level) {
            int w = Math.max(1, width >> level);
            int h = Math.max(1, height >> level);
            GL11.glTexImage2D(target.symbol, level, internalFormat, w, h, 0, format, type, (ByteBuffer) null);
        }
    }

    // TODO: move to GLDevice/GLTexture
    @Unique
    private void uploadTextureLevels(
        GLTextureTarget target,
        IntRect rect,
        int minLevel,
        int maxLevel,
        int replicate,
        IntBuffer levelBuffer
    ) {
        if (replicate < 1) {
            throw new IllegalArgumentException();
        }
        final int format = GL11.GL_RGBA;
        final int type = GL11.GL_UNSIGNED_BYTE;

        // TODO: holy moly the atlas is the wrong size
        var info = new GLTextureInfo(target, "tmp", GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D));

        int levelOffset = ImageMipmapper.getPixelOffset(rect.w, rect.h, minLevel);

        for (int level = minLevel; level <= maxLevel; ++level) {
            int lW = Math.max(1, rect.w >> level);
            int lH = Math.max(1, rect.h >> level);
            int lX = rect.x >> level;
            int lY = rect.y >> level;

            IntBuffer levelSpan = levelBuffer.slice(levelOffset, lW * lH);
            levelOffset += levelSpan.limit();

            for (int tileY = 0; tileY < replicate; ++tileY) {
                int tY = lY + tileY * lH;

                for (int tileX = 0; tileX < replicate; ++tileX) {
                    int tX = lX + tileX * lW;

                    // glCopyTexSubImage2D would be good here... if it didn't need the texture wrapped in a framebuffer
                    GL11.glTexSubImage2D(target.symbol, level, tX, tY, lW, lH, format, type, levelSpan);
                }
            }
        }
    }

    @Overwrite
    public void addDynamicTexture(DynamicTexture binder) {
        for (int i = 0; i < this.dynamicTextures.size(); ++i) {
            DynamicTexture b = this.dynamicTextures.get(i);
            if (b.textureId == binder.textureId && b.tex == binder.tex) {
                this.dynamicTextures.remove(i);
                --i;
                ACMod.LOGGER.info("Texture removed: {}, image: {}, index: {}", b, b.textureId, b.tex);
            }
        }

        this.updateBinder(binder);
        this.dynamicTextures.add(binder);
        ACMod.LOGGER.info("Texture registered: {}, image: {}, index: {}", binder, binder.textureId, binder.tex);
    }

    @Overwrite
    public void tick() {
        // TODO:
        //this.terrainTextureId = this.getTextureId("/terrain.png");
        //this.guiItemsTextureId = this.getTextureId("/gui/items.png");

        this.dynamicTextures.forEach(this::updateBinder);
        this.textureAnimations.values().forEach(this::updateBinder);

        //updateTextureAnimations();
    }

    @Unique
    private void updateBinder(DynamicTexture binder) {
        binder.anaglyph3d = this.options.anaglyph3d;

        var acBinder = (AC_TextureBinder) binder;
        binder.bind((Textures) (Object) this);

        Size texSize = GLTexture.getSize(GLTextureTarget.TEXTURE_2D, 0);
        acBinder.onTick(texSize);

        AC_TextureBinder.Frame frame = acBinder.getCurrentFrame();
        if (frame == null) {
            return;
        }
        // TODO: clamp coords to image size

        ImageBuffer image = frame.image();
        IntRect rect = frame.targetRect();

        ByteBuffer byteBuffer = this.getPixelBuffer(rect.w, rect.h);
        IntBuffer pixelBuffer = byteBuffer.asIntBuffer();

        ImageBuffer level0 = ImageBuffer.wrap(byteBuffer, rect.w, rect.h, ImageFormat.RGBA_U8);
        ImageResizer.resize(image, level0);

        final var target = GLTextureTarget.TEXTURE_2D;
        int maxLevel = GL11.glGetTexParameteri(target.symbol, GL12.GL_TEXTURE_MAX_LEVEL);
        int mipLevel = ImageMipmapper.clampLevel(rect.w, rect.h, maxLevel);
        if (mipLevel >= 1) {
            ImageMipmapper.generate(pixelBuffer, rect.w, rect.h, 1, mipLevel);
        }

        int replicate = Math.max(1, binder.replicate);
        this.uploadTextureLevels(target, rect, 0, mipLevel, replicate, pixelBuffer);

        if (binder.copyTo > 0) {
            throw new NotImplementedException("Binder copying is not implemented.");
        }
    }

    @Overwrite
    private int crispBlend(int L, int R) {
        return Rgba.crispBlend(L, R);
    }

    @Overwrite
    public void reloadAll() {
        for (Map.Entry<Integer, ImageBuffer> entry : this.loadedBuffers.entrySet()) {
            this.loadTexture(entry.getValue(), entry.getKey());
        }

        for (HttpTexture texture : this.htt.values()) {
            texture.isLoaded = false;
        }

        var httpIds = this.htt.values().stream().map(t -> t.id).collect(Collectors.toSet());

        // TODO: why? add docs!
        for (String key : this.idMap.keySet()) {
            int id = this.idMap.get(key);
            if (httpIds.contains(id)) {
                // Skip reloading HTTP textures.
                continue;
            }
            this.loadTexture(id, key);
        }

        // Fill the arrays in place: callers such as GrassColor keep a reference to them.
        for (Map.Entry<String, int[]> entry : this.pixelMap.entrySet()) {
            String name = entry.getKey();
            int[] pixels = entry.getValue();
            try (ImageBuffer image = this.readPixelImage(name)) {
                if (image.getWidth() * image.getHeight() != pixels.length) {
                    throw new IOException(String.format(
                        "Image is %dx%d but must have %d pixels.", image.getWidth(), image.getHeight(), pixels.length));
                }
                image.copyTo(IntBuffer.wrap(pixels), ImageFormat.BGRA_U8);
            }
            catch (IOException ex) {
                ACMod.LOGGER.error("Failed to reload pixels of \"{}\".", name, ex);
            }
        }
    }

    @Unique
    private ByteBuffer getPixelBuffer(int width, int height) {
        // Room for the image and its whole mip chain, as laid out by ImageMipmapper.
        int size = Math.multiplyExact(ImageMipmapper.getChainSize(width, height), 4);
        if (this.pixels == null || this.pixels.capacity() < size) {
            this.pixels = MemoryTracker.createByteBuffer(size);
        }
        return this.pixels.clear();
    }

    @Override
    public void clearTextureAnimations() {
        // TODO: dispose resources?
        this.textureAnimations.clear();
        this.setGrassTop(this.grassTop, false); // Only called for a new map, after its textures are loaded.
    }

    @Override
    public void registerTextureAnimation(String animationName, AC_TextureAnimated animation) {
        this.textureAnimations.put(animationName, animation);
        if (this.drawsOnGrass(animation)) {
            this.setGrassTop(this.grassTop, true);
        }
    }

    @Override
    public void unregisterTextureAnimation(String animationName) {
        this.textureAnimations.remove(animationName);
    }

    @Override
    public void replaceTexture(String keyName, String replacementName) {
        int id = this.loadTexture(keyName);
        this.loadTexture(id, replacementName);
        this.replacedTextures.put(keyName, replacementName);
    }

    @Override
    public void revertTextures() {
        this.replacedTextures.forEach((key, name) -> {
            Integer id = this.idMap.get(key);
            if (id != null) {
                this.loadTexture(id, key);
            }
        });
    }
}
