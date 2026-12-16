package dev.rdh.argentum.impl.render.gui.font;

import dev.rdh.argentum.api.render.text.GlyphInfo;
import dev.rdh.argentum.impl.Argentum;

import net.minecraft.client.render.texture.TextureUtil;
import net.minecraft.client.resource.manager.ResourceManager;
import net.minecraft.resource.Identifier;
import org.jetbrains.annotations.Nullable;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;

public final class Glyph {
    static final Glyph EMPTY = new Glyph(0.0F, false);

    public final float advance;
    public final float width;
    public final float top;
    public final float height;
    public final float oversample;
    public final boolean unicodePage;

    final Sheet sheet;
    final int srcX;
    final int srcY;
    final int srcWidth;
    final int srcHeight;

    Identifier page;
    public float u0;
    public float v0;
    public float u1;
    public float v1;

    private GlyphInfo info;
    private GlyphInfo unicodeInfo;
    final Shadowed[] shadowed = new Shadowed[Shadowed.SHADES];

    public record Shadowed(Identifier page, float u0, float v0, float u1, float v1) {
        public static final int FIRST_SHADE = 62;
        static final int SHADES = 4;
        static final Shadowed NONE = new Shadowed(null, 0.0F, 0.0F, 0.0F, 0.0F);
    }

    Glyph(float advance, float width, float top, float height, float oversample, boolean unicodePage,
            Sheet sheet, int srcX, int srcY, int srcWidth, int srcHeight) {
        this.advance = advance;
        this.width = width;
        this.top = top;
        this.height = height;
        this.oversample = oversample;
        this.unicodePage = unicodePage;
        this.sheet = sheet;
        this.srcX = srcX;
        this.srcY = srcY;
        this.srcWidth = srcWidth;
        this.srcHeight = srcHeight;
    }

    Glyph(float advance, boolean unicodePage) {
        this(advance, 0.0F, 0.0F, 8.0F, 1.0F, unicodePage, null, 0, 0, 0, 0);
    }

    public boolean visible() {
        return this.sheet != null;
    }

    public float advance(boolean bold) {
        return bold && this.advance > 0.0F ? this.advance + 1.0F : this.advance;
    }

    public float boldOffset(boolean unicode) {
        return unicode || this.unicodePage ? 0.5F : 1.0F;
    }

    public float topSlant(boolean italic) {
        return italic ? 1.0F - 0.25F * this.top : 0.0F;
    }

    public float bottomSlant(boolean italic) {
        return italic ? 1.0F - 0.25F * (this.top + this.height) : 0.0F;
    }

    public Identifier page() {
        return this.page;
    }

    public Identifier texture() {
        return this.sheet.location;
    }

    public float[] texels() {
        if (!this.sheet.load()) return null;
        int scale = this.sheet.scale;
        return new float[] {this.srcX * scale, this.srcY * scale, (this.srcX + (this.width - 0.01F) * this.oversample) * scale,
                (this.srcY + (this.height - 0.01F) * this.oversample) * scale};
    }

    public @Nullable GlyphInfo info(boolean unicode) {
        if (this == EMPTY) return null;
        if (unicode) {
            if (this.unicodeInfo == null) this.unicodeInfo = this.computeInfo(true);
            return this.unicodeInfo;
        }
        if (this.info == null) this.info = this.computeInfo(false);
        return this.info;
    }

    private GlyphInfo computeInfo(boolean unicode) {
        float boldShift = this.boldOffset(unicode);
        if (this.sheet == null || !this.sheet.load()) {
            return new GlyphInfo(this.advance, boldShift, this.top, this.width, this.height, 0.0F, 0, 0);
        }

        int scale = this.sheet.scale;
        return new GlyphInfo(this.advance, boldShift, this.top, this.width, this.height, this.oversample * scale,
                this.srcWidth * scale, this.srcHeight * scale);
    }

    public boolean copyPixels(int[] dst) {
        if (this.sheet == null || !this.sheet.load()) return false;
        int scale = this.sheet.scale;
        int width = this.srcWidth * scale;
        int height = this.srcHeight * scale;
        if (dst.length < width * height) {
            throw new IllegalArgumentException("Pixel buffer holds " + dst.length + " ints, glyph needs " + width * height);
        }
        for (int row = 0; row < height; row++) {
            System.arraycopy(this.sheet.pixels, (this.srcY * scale + row) * this.sheet.width + this.srcX * scale, dst, row * width, width);
        }
        return true;
    }

    static final class Sheet {
        private final ResourceManager resources;
        private final Identifier location;
        private final int nominalWidth;
        int[] pixels;
        int width;
        int scale = 1;

        Sheet(Identifier location, int[] pixels, int width) {
            this.resources = null;
            this.location = location;
            this.nominalWidth = width;
            this.pixels = pixels;
            this.width = width;
        }

        Sheet(ResourceManager resources, Identifier location, int nominalWidth) {
            this.resources = resources;
            this.location = location;
            this.nominalWidth = nominalWidth;
        }

        boolean load() {
            if (this.pixels == null) {
                try (InputStream stream = this.resources.getResource(this.location).asStream()) {
                    BufferedImage image = TextureUtil.readImage(stream);
                    this.width = image.getWidth();
                    this.scale = Math.max(1, this.width / this.nominalWidth);
                    this.pixels = image.getRGB(0, 0, this.width, image.getHeight(), null, 0, this.width);
                } catch (IOException | RuntimeException e) {
                    Argentum.LOGGER.warn("Could not read font sheet {}", this.location, e);
                    this.pixels = new int[0];
                }
            }
            return this.pixels.length != 0;
        }
    }
}
