package dev.adventurecraft.awakening.mixin.client.render;

import com.llamalad7.mixinextras.sugar.Local;
import dev.adventurecraft.awakening.common.TextRect;
import dev.adventurecraft.awakening.common.TextRendererState;
import dev.adventurecraft.awakening.extension.client.ExTextureManager;
import dev.adventurecraft.awakening.extension.client.render.ExTextRenderer;
import dev.adventurecraft.awakening.image.ImageBuffer;
import dev.adventurecraft.awakening.image.ImageFormat;
import dev.adventurecraft.awakening.image.ImageLoadOptions;
import dev.adventurecraft.awakening.image.ImageLoader;
import dev.adventurecraft.awakening.image.Rgba;
import dev.adventurecraft.awakening.layout.IntRect;
import org.jetbrains.annotations.NotNull;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.awt.image.BufferedImage;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.IntBuffer;

import net.minecraft.client.Options;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.Tesselator;
import net.minecraft.client.renderer.Textures;

@Mixin(Font.class)
public abstract class MixinTextRenderer2 implements ExTextRenderer {

    @Shadow
    private int[] charWidths;

    @Unique
    private int[] colorBuffer;

    @Override
    public int[] getCharWidths() {
        return this.charWidths;
    }

    @Override
    public int[] getColorPalette() {
        return this.colorBuffer;
    }

    @Redirect(
        method = "<init>",
        at = @At(
            value = "INVOKE",
            target = "Ljava/lang/Class;getResourceAsStream(Ljava/lang/String;)Ljava/io/InputStream;",
            remap = false
        )
    )
    private InputStream redirectLoadToTexturePack(
        Class<?> instance,
        String name,
        @Local(argsOnly = true) Textures texMan
    ) {
        return texMan.skins.selected.getResource(name);
    }

    // The constructor decodes the font with ImageIO into a BufferedImage, measures each glyph from
    // its pixels and uploads it. Decode with ImageLoader instead: ImageIO.read returns null and the
    // BufferedImage calls after it read from fontImage.

    @Unique
    private ImageBuffer fontImage;

    @Redirect(
        method = "<init>",
        at = @At(
            value = "INVOKE",
            target = "Ljavax/imageio/ImageIO;read(Ljava/io/InputStream;)Ljava/awt/image/BufferedImage;",
            remap = false
        )
    )
    private BufferedImage readFontImage(InputStream stream, @Local(argsOnly = true) String name)
        throws IOException {
        if (stream == null) {
            throw new FileNotFoundException(name);
        }
        try (stream) {
            this.fontImage = ImageLoader.load(stream, ImageLoadOptions.withFormat(ImageFormat.RGBA_U8));
        }
        return null;
    }

    @Redirect(
        method = "<init>",
        at = @At(value = "INVOKE", target = "Ljava/awt/image/BufferedImage;getWidth()I", remap = false)
    )
    private int getFontImageWidth(BufferedImage image) {
        return this.fontImage.getWidth();
    }

    @Redirect(
        method = "<init>",
        at = @At(value = "INVOKE", target = "Ljava/awt/image/BufferedImage;getHeight()I", remap = false)
    )
    private int getFontImageHeight(BufferedImage image) {
        return this.fontImage.getHeight();
    }

    @Redirect(
        method = "<init>",
        at = @At(value = "INVOKE", target = "Ljava/awt/image/BufferedImage;getRGB(IIII[III)[I", remap = false)
    )
    private int[] getFontImagePixels(
        BufferedImage image, int x, int y, int w, int h, int[] pixels, int offset, int scan
    ) {
        // Vanilla always reads whole rows into the start of the array.
        if (offset != 0 || scan != w) {
            throw new IllegalArgumentException("getRGB with offset " + offset + " and scan " + scan + " for width " + w);
        }
        this.fontImage.slice(new IntRect(x, y, w, h)).copyTo(IntBuffer.wrap(pixels), ImageFormat.BGRA_U8);
        return pixels;
    }

    @Redirect(
        method = "<init>",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/Textures;getTexture(Ljava/awt/image/BufferedImage;)I"
        )
    )
    private int uploadFontImage(Textures textures, BufferedImage image) {
        int id = ((ExTextureManager) textures).getTexture(this.fontImage);
        this.fontImage = null;
        return id;
    }

    @Inject(
        method = "<init>",
        at = @At("TAIL")
    )
    private void initialize(Options arg, String string, Textures arg2, CallbackInfo ci) {
        var colorBuffer = new int[32];
        for (int i = 0; i < 32; ++i) {
            int n4 = (i >> 3 & 1) * 85;
            int r = (i >> 2 & 1) * 170 + n4;
            int g = (i >> 1 & 1) * 170 + n4;
            int b = (i >> 0 & 1) * 170 + n4;
            if (i == 6) {
                r += 85;
            }

            if (arg.anaglyph3d) {
                int newR = (r * 30 + g * 59 + b * 11) / 100;
                int newG = (r * 30 + g * 70) / 100;
                int newB = (r * 30 + b * 70) / 100;
                r = newR;
                g = newG;
                b = newB;
            }

            boolean shadow = i >= 16;
            if (shadow) {
                r >>= 2;
                g >>= 2;
                b >>= 2;
            }
            colorBuffer[i] = Rgba.fromRgb8(r, g, b);
        }
        this.colorBuffer = colorBuffer;
    }

    @Overwrite
    public void drawShadow(String text, int x, int y, int color) {
        if (text == null) {
            return;
        }
        color = Rgba.fromBgra(color);
        this.drawText(text, 0, text.length(), x, y, color, true, 1, 1, ExTextRenderer.getShadowColor(color));
    }

    @Overwrite
    public void draw(String text, int x, int y, int color) {
        if (text == null) {
            return;
        }
        color = Rgba.fromBgra(color);
        this.drawText(text, 0, text.length(), (float) x, (float) y, color, false, 0, 0, 0);
    }

    @Overwrite
    public void draw(String text, int x, int y, int color, boolean shadow) {
        if (text == null) {
            return;
        }
        color = Rgba.fromBgra(color);
        if (shadow) {
            color = ExTextRenderer.getShadowColor(color);
        }
        this.drawText(text, 0, text.length(), (float) x, (float) y, color, false, 0, 0, 0);
    }

    @Override
    public void drawText(
        CharSequence text,
        int start,
        int end,
        float x,
        float y,
        int color,
        boolean hasShadow,
        float sX,
        float sY,
        int shadow
    ) {
        if (text == null || end - start == 0) {
            return;
        }

        TextRendererState state = this.createState();
        state.setColor(Rgba.alphaOrOpaque(color));
        if (hasShadow) {
            state.setShadowOffset(sX, sY);
            state.setShadow(Rgba.alphaOrOpaque(shadow));
        }

        state.begin(Tesselator.instance);
        state.drawText(text, start, end, x, y);
        state.end();
    }

    @Overwrite
    public int width(String text) {
        var rect = this.measureText(text, 0);
        return rect.width();
    }

    @Override
    @NotNull
    public TextRendererState createState() {
        return new TextRendererState((Font) (Object) this);
    }

    @Override
    @NotNull
    public TextRect measureText(CharSequence text, int start, int end, long maxWidth, boolean newLines) {
        if (text == null) {
            return TextRect.EMPTY;
        }
        TextRendererState.validateCharSequence(text, start, end);
        if (end - start == 0) {
            return TextRect.EMPTY;
        }

        int[] widthLookup = this.getCharWidths();

        int width = 0;
        int i;
        for (i = start; i < end; ++i) {
            char c = text.charAt(i);
            if (end > i + 1 && c == '§') {
                i++; // skip the format code digit
                continue;
            }

            int charIndex = this.getCharIndex(c);
            if (charIndex == -1) {
                continue;
            }
            width += widthLookup[charIndex];

            if (width > maxWidth) {
                break;
            }
            else if (newLines && c == '\n') {
                i++;
                break;
            }
        }

        return new TextRect(i - start, width);
    }
}
