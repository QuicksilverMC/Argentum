package dev.rdh.argentum.impl.render.gui;

import dev.rdh.argentum.impl.Argentum;
import dev.rdh.argentum.impl.render.entity.NameTagBatch;
import dev.rdh.argentum.impl.render.gui.font.FontSet;
import dev.rdh.argentum.impl.render.gui.font.Glyph;

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.client.render.texture.TextureManager;
import net.minecraft.client.render.texture.TextureUtil;
import net.minecraft.client.render.vertex.BufferBuilder;
import net.minecraft.client.render.vertex.BufferUploader;
import net.minecraft.client.render.vertex.DefaultVertexFormat;
import net.minecraft.client.render.vertex.VertexBuffer;
import net.minecraft.client.render.vertex.VertexFormat;
import net.minecraft.resource.Identifier;

import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.random.RandomGenerator;
import java.util.stream.IntStream;

public final class TextBatcher {
    private static final int WIDTH_CACHE_SIZE = 2048;
    private static final int GEOMETRY_CACHE_SIZE = 1024;

    public static final char SECTION = '§';
    public static final String FORMATTING = "0123456789abcdefklmnor";

    public static final int OBFUSCATED =    0b00001;
    public static final int BOLD =          0b00010;
    public static final int STRIKETHROUGH = 0b00100;
    public static final int UNDERLINED =    0b01000;
    public static final int ITALIC =        0b10000;
    private static final VertexFormat FORMAT = DefaultVertexFormat.POSITION_TEX_COLOR;
    private static final int ALPHA_SHIFT = ByteOrder.nativeOrder() == ByteOrder.LITTLE_ENDIAN ? 24 : 0;

    // this got proguarded out in vanilla so we have to duplicate it
    public static final String CHARACTERS = "ÀÁÂÈÊËÍÓÔÕÚßãõğİıŒœŞşŴŵžȇ\u0000\u0000\u0000\u0000\u0000\u0000\u0000 !\"#$%&'()*+,-./0123456789:;<=>?@ABCDEFGHIJKLMNOPQRSTUVWXYZ[\\]^_`abcdefghijklmnopqrstuvwxyz{|}~\u0000ÇüéâäàåçêëèïîìÄÅÉæÆôöòûùÿÖÜø£Ø×ƒáíóúñÑªº¿®¬½¼¡«»░▒▓│┤╡╢╖╕╣║╗╝╜╛┐└┴┬├─┼╞╟╚╔╩╦╠═╬╧╨╤╥╙╘╒╓╫╪┘┌█▄▌▐▀αβΓπΣσμτΦΘΩδ∞∅∈∩≡±≥≤⌠⌡÷≈°∙·√ⁿ²■\u0000";

    private final BufferBuilder buffer = new BufferBuilder(64 * 1024 / Integer.BYTES);
    private final Map<Identifier, BufferBuilder> elementBuffers = new Object2ObjectLinkedOpenHashMap<>(4);
    private final BufferUploader uploader = new BufferUploader();

    private final float[] widths = new float[256];
    private final FontSet fonts = new FontSet(this.widths);

    private final Object2IntOpenHashMap<String> widthCache = new Object2IntOpenHashMap<>(256);
    { this.widthCache.defaultReturnValue(-1); }
    private final Object2ObjectOpenHashMap<GeometryKey, Geometry> geometryCache = new Object2ObjectOpenHashMap<>(256);
    private long lookups;
    private static final int KEPT_BATCHES = 4;
    private static final int KEPT_BATCH_VERTICES = 64;
    private final Map<Identifier, KeptBatch[]> keptBatches = new Object2ObjectOpenHashMap<>(4);
    private final GeometryKey lookupKey = new GeometryKey();
    private final Object2IntOpenHashMap<GeometryKey> shades = new Object2IntOpenHashMap<>(256);
    { this.shades.defaultReturnValue(-1); }
    private int shade;
    private final Object2ObjectOpenHashMap<String, ShadowText> shadowTexts = new Object2ObjectOpenHashMap<>(256);
    private ShadowText heldShadow;
    private float heldX;
    private float heldY;
    private int heldColor;
    private String scannedText;
    private boolean scannedCacheable;
    private final Thread owner = Thread.currentThread();
    private String lastWidthText;
    private int lastWidth;

    private Identifier texture;
    private boolean drawing;
    private boolean blend;
    private final boolean vanilla = Boolean.getBoolean("argentum.vanillaText");
    private final Random random = new Random();
    private Int2ObjectMap<int[]> asciiObfuscation;
    private Int2ObjectMap<int[]> unicodeObfuscation;
    private boolean obfuscationUnicode;

    private float red = 1.0F;
    private float green = 1.0F;
    private float blue = 1.0F;
    private float alpha = 1.0F;

    private GeometryKey pendingKey;
    private final List<Segment> pendingSegments = new ObjectArrayList<>(4);
    private boolean appendable;
    private float originX;
    private float originY;

    private int elementBatchDepth;
    private NameTagBatch nameTags;
    private Runnable beforeImmediateText;

    private int endStyle;
    private int generation;
    private int endColor;
    private ByteBuffer uploadBuffer;

    public void readWidths(Identifier fontLocation, int[] characterWidths) {
        this.readWidths(fontLocation, characterWidths, 0, true);
    }

    public void readWidths(Identifier fontLocation, int[] characterWidths, int alphaThreshold, boolean round) {
        this.fonts.setSheet(fontLocation);
        BufferedImage image;
        try {
            image = TextureUtil.readImage(
                    Minecraft.getInstance().getResourceManager().getResource(fontLocation).asStream());
        } catch (IOException e) {
            Argentum.LOGGER.warn("Could not read font {} for glyph widths", fontLocation, e);
            for (int i = 0; i < this.widths.length; i++) this.widths[i] = characterWidths[i];
            return;
        }

        int imageWidth = image.getWidth();
        int imageHeight = image.getHeight();
        int[] pixels = new int[imageWidth * imageHeight];
        image.getRGB(0, 0, imageWidth, imageHeight, pixels, 0, imageWidth);

        int glyphHeight = imageHeight / 16;
        int glyphWidth = imageWidth / 16;
        float scale = 8.0F / glyphWidth;

        for (int character = 0; character < 256; character++) {
            int column = character % 16;
            int row = character / 16;

            int lastUsed;
            for (lastUsed = glyphWidth - 1; lastUsed >= 0; lastUsed--) {
                int x = column * glyphWidth + lastUsed;
                boolean empty = true;
                for (int y = 0; y < glyphHeight; y++) {
                    if ((pixels[x + (row * glyphWidth + y) * imageWidth] >> 24 & 0xFF) > alphaThreshold) {
                        empty = false;
                        break;
                    }
                }
                if (!empty) break;
            }

            float width = (lastUsed + 1) * scale;
            this.widths[character] = (round ? (int) (0.5 + width) : width) + 1.0F;
        }

        // vanilla leaves widths[32]=1 and hardcodes 4 in getWidth(), but we want people to be able to override this
        this.widths[32] = 4.0F;

        for (int i = 0; i < characterWidths.length; i++) {
            characterWidths[i] = Math.round(this.widths[i]);
        }
        this.clearCaches();
    }

    public float getCharWidth(int index) {
        return this.widths[index];
    }

    public void setCharWidth(int index, float width) {
        this.widths[index] = width;
    }

    public int generation() {
        return this.generation;
    }

    public void clearCaches() {
        this.generation++;
        this.widthCache.clear();
        this.lastWidthText = null;
        this.shades.clear();
        this.shadowTexts.clear();
        this.asciiObfuscation = null;
        this.unicodeObfuscation = null;
        this.fonts.reset();
        this.invalidateGeometry();
    }

    public FontSet fonts() {
        return this.fonts;
    }

    public float charWidth(int codepoint, boolean unicode) {
        if (codepoint == SECTION) return -1.0F;
        return this.fonts.glyph(codepoint, unicode).advance;
    }

    public int stringWidth(String text, boolean unicode) {
        if (text == null) return 0;

        boolean cache = Thread.currentThread() == this.owner;
        if (cache && text == this.lastWidthText) return this.lastWidth;
        int cached = cache ? this.widthCache.getInt(text) : -1;
        if (cached != -1) {
            this.lastWidthText = text;
            this.lastWidth = cached;
            return cached;
        }

        float total = 0.0F;
        boolean bold = false;
        for (int i = 0; i < text.length(); i++) {
            int codepoint = text.codePointAt(i);
            i += Character.charCount(codepoint) - 1;
            if (codepoint == SECTION && i < text.length() - 1) {
                int code = FORMATTING.indexOf(Character.toLowerCase(text.charAt(++i)));
                if (code == 17) bold = true;
                else if (code < 16 || code == 21) bold = false;
                continue;
            }
            total += codepoint == SECTION ? -1.0F : this.fonts.glyph(codepoint, unicode).advance(bold);
        }

        int rounded = Math.round(total);
        if (cache) {
            this.widthCache.put(text, rounded);
            if (this.widthCache.size() > WIDTH_CACHE_SIZE) this.widthCache.clear();
            this.lastWidthText = text;
            this.lastWidth = rounded;
        }
        return rounded;
    }

    public void setColor(float red, float green, float blue, float alpha) {
        this.red = red;
        this.green = green;
        this.blue = blue;
        this.alpha = alpha;
    }

    private int color() {
        return Math.round(this.red * 255.0F) << 16 | Math.round(this.green * 255.0F) << 8 | Math.round(this.blue * 255.0F);
    }

    public boolean shouldFlushBeforeImmediate(String text) {
        return this.elementBatchDepth > 0 && this.beforeImmediateText != null
                && text != null && !text.isEmpty()
                && (!Argentum.CONFIG.fontBatching || !this.cacheable(text));
    }

    public void runBeforeImmediateText() {
        this.beforeImmediateText.run();
    }

    // holds a shadow back so it can be drawn together with its text, or returns NaN when it must be drawn now
    public float holdShadow(String text, int style, float x, float y, int[] colors, boolean unicode) {
        if (this.vanilla || unicode || !Argentum.CONFIG.fontBatching || this.heldShadow != null
                || style != 0 || this.alpha != 1.0F || text.isEmpty()) return Float.NaN;

        ShadowText shadow = this.shadowTexts.get(text);
        if (shadow == null) {
            shadow = this.scanShadow(text, colors);
            this.shadowTexts.put(text, shadow);
            if (this.shadowTexts.size() > WIDTH_CACHE_SIZE) this.shadowTexts.clear();
        }
        if (Float.isNaN(shadow.advance)) return Float.NaN;

        this.heldShadow = shadow;
        this.heldX = x;
        this.heldY = y;
        this.heldColor = this.color();
        this.endStyle = 0;
        this.endColor = -1;
        return shadow.advance;
    }

    public void drawHeldShadow(TextureManager textureManager, int[] colors) {
        if (this.heldShadow == null) return;

        String text = this.heldShadow.text;
        float red = this.red;
        float green = this.green;
        float blue = this.blue;
        float alpha = this.alpha;
        this.heldShadow = null;
        this.setColor((this.heldColor >> 16) / 255.0F, (this.heldColor >> 8 & 0xFF) / 255.0F, (this.heldColor & 0xFF) / 255.0F, 1.0F);
        this.begin(text, true, 0, this.heldX, this.heldY, textureManager, colors, false);
        this.setColor(red, green, blue, alpha);
    }

    private int shadowShade(ShadowText shadow, int color) {
        GeometryKey key = this.lookupKey.set(shadow.text, true, -1, color, 0, 0, 0);
        int cached = this.shades.getInt(key);
        if (cached != -1) return cached;

        int shade = this.findShade(shadow, color);
        this.shades.put(new GeometryKey(key), shade);
        if (this.shades.size() > WIDTH_CACHE_SIZE) this.shades.clear();
        return shade;
    }

    private ShadowText scanShadow(String text, int[] colors) {
        float advance = 0.0F;
        IntArrayList pairs = new IntArrayList();
        List<Glyph> glyphs = new ObjectArrayList<>(text.length());
        for (int i = 0; i < text.length(); i++) {
            char character = text.charAt(i);
            if (character == SECTION && i + 1 < text.length()) {
                int code = FORMATTING.indexOf(Character.toLowerCase(text.charAt(++i)));
                if (code >= 16 && code < 21) return new ShadowText(text, Float.NaN, null, null);
                if (code < 16) {
                    int index = code < 0 ? 15 : code;
                    pairs.add(colors[index] & 0xFFFFFF);
                    pairs.add(colors[index + 16] & 0xFFFFFF);
                }
                continue;
            }
            int codepoint = text.codePointAt(i);
            i += Character.charCount(codepoint) - 1;
            Glyph glyph = this.fonts.glyph(codepoint, false);
            if (glyph.visible()) {
                if (glyph.unicodePage) return new ShadowText(text, Float.NaN, null, null);
                glyphs.add(glyph);
            }
            advance += glyph.advance;
        }
        return new ShadowText(text, advance, pairs, glyphs);
    }

    private int findShade(ShadowText shadow, int color) {
        shades:
        for (int shade = Glyph.Shadowed.FIRST_SHADE; shade < Glyph.Shadowed.FIRST_SHADE + 4; shade++) {
            if (!tints(shade, color, (color & 0xFCFCFC) >> 2)) continue;
            for (int i = 0; i < shadow.pairs.size(); i += 2) {
                if (!tints(shade, shadow.pairs.getInt(i), shadow.pairs.getInt(i + 1))) continue shades;
            }
            for (Glyph glyph : shadow.glyphs) {
                if (this.fonts.bakeShadowed(glyph, shade) == null) return 0;
            }
            return shade;
        }
        return 0;
    }

    // whether a texel of gray `shade` tinted by `main` comes out as `shadow` in every channel
    private static boolean tints(int shade, int main, int shadow) {
        for (int shift = 0; shift < 24; shift += 8) {
            double tinted = shade * (main >> shift & 0xFF) / 255.0;
            long rounded = Math.round(tinted);
            if (rounded != (shadow >> shift & 0xFF) || Math.abs(tinted - rounded) > 0.45) return false;
        }
        return true;
    }

    public float begin(String text, boolean shadow, int style, float x, float y, TextureManager textureManager,
            int[] colors, boolean unicode) {
        if (text.isEmpty()) return 0.0F;
        if (this.vanilla) return Float.NaN;

        this.shade = 0;
        if (this.heldShadow != null) {
            int color = this.color();
            if (!shadow && !unicode && style == 0 && this.alpha == 1.0F && this.heldX == x + 1.0F && this.heldY == y + 1.0F
                    && this.heldColor == (color & 0xFCFCFC) >> 2 && this.heldShadow.text.equals(text)) {
                this.shade = this.shadowShade(this.heldShadow, color);
            }
            if (this.shade == 0) this.drawHeldShadow(textureManager, colors);
            this.heldShadow = null;
        }
        boolean batching = Argentum.CONFIG.fontBatching;
        this.pendingKey = null;
        this.pendingSegments.clear();
        this.appendable = false;
        this.nameTags = batching ? NameTagBatch.capturing() : null;
        if (this.nameTags != null && !this.nameTags.canCaptureText()) {
            this.nameTags.flush();
            this.nameTags = null;
        }

        if (!batching || (style & OBFUSCATED) != 0) {
            this.flushElementBatch(textureManager);
            return this.draw(text, shadow, style, x, y, textureManager, colors, unicode);
        }

        GeometryKey key = this.lookupKey.set(text, shadow, style,
                Float.floatToIntBits(this.red), Float.floatToIntBits(this.green), Float.floatToIntBits(this.blue), this.shade
        );
        Geometry geometry = this.geometryCache.get(key);
        if (geometry == null && !this.cacheable(text)) {
            this.flushElementBatch(textureManager);
            return this.draw(text, shadow, style, x, y, textureManager, colors, unicode);
        }
        this.appendable = this.elementBatchDepth > 0 || this.nameTags != null;
        if (geometry != null) {
            geometry.used = ++this.lookups;
            int alpha = this.alphaByte();
            for (Segment segment : geometry.segments) {
                if (this.appendable) {
                    if (this.nameTags == null) segment.setAlpha(alpha);
                    this.append(segment, x, y);
                } else {
                    textureManager.bind(segment.texture);
                    this.drawCached(segment, alpha, x, y);
                }
            }
            GlStateManager.color4f(geometry.red, geometry.green, geometry.blue, this.alpha);
            this.setColor(geometry.red, geometry.green, geometry.blue, this.alpha);
            this.endStyle = geometry.style;
            this.endColor = geometry.color;
            return geometry.advance;
        }

        this.pendingKey = new GeometryKey(key);
        this.originX = x;
        this.originY = y;
        return this.draw(text, shadow, style, x, y, textureManager, colors, unicode);
    }

    private float draw(String text, boolean shadow, int style, float x, float y, TextureManager textureManager,
            int[] colors, boolean unicode) {
        float advance = this.layout(text, shadow, style, x, y, textureManager, colors, unicode);
        this.end(x + advance, this.endStyle, this.endColor);
        GlStateManager.color4f(this.red, this.green, this.blue, this.alpha);
        return advance;
    }

    private float layout(String text, boolean shadow, int style, float x, float y, TextureManager textureManager,
            int[] colors, boolean unicode) {
        float red = this.red;
        float green = this.green;
        float blue = this.blue;
        float pen = x;
        this.endColor = -1;

        for (int i = 0; i < text.length(); i++) {
            char character = text.charAt(i);
            if (character == SECTION && i + 1 < text.length()) {
                int code = FORMATTING.indexOf(Character.toLowerCase(text.charAt(++i)));
                if (code < 16) {
                    style = 0;
                    int color = colors[(code < 0 ? 15 : code) + (shadow ? 16 : 0)];
                    this.endColor = color;
                    this.setColor((color >> 16) / 255.0F, (color >> 8 & 0xFF) / 255.0F, (color & 0xFF) / 255.0F, this.alpha);
                } else if (code == 21) {
                    style = 0;
                    this.setColor(red, green, blue, this.alpha);
                } else {
                    style |= 1 << (code - 16);
                }
                continue;
            }

            int codepoint = text.codePointAt(i);
            i += Character.charCount(codepoint) - 1;
            if ((style & OBFUSCATED) != 0) codepoint = this.obfuscate(codepoint, unicode, this.random);
            Glyph glyph = this.fonts.glyph(codepoint, unicode);
            boolean bold = (style & BOLD) != 0;
            float advance = glyph.advance(bold);
            if (glyph.visible()) {
                float shift = glyph.boldOffset(unicode);
                float pull = shadow && shift < 1.0F ? shift : 0.0F;
                boolean italic = (style & ITALIC) != 0;
                this.glyph(glyph, pen - pull, y - pull, italic, textureManager);
                if (bold) this.glyph(glyph, pen + shift - pull, y - pull, italic, textureManager);
            }
            if ((style & STRIKETHROUGH) != 0) this.decoration(pen, y + 4.0F, pen + advance, y + 3.0F, textureManager, unicode);
            if ((style & UNDERLINED) != 0) this.decoration(pen - 1.0F, y + 9.0F, pen + advance, y + 8.0F, textureManager, unicode);
            pen += advance;
        }

        this.endStyle = style;
        return pen - x;
    }

    public int obfuscate(int codepoint, boolean unicode, RandomGenerator random) {
        if (codepoint >= Character.MIN_SUPPLEMENTARY_CODE_POINT) return codepoint;

        if (this.obfuscationUnicode != unicode) {
            this.asciiObfuscation = null;
            this.unicodeObfuscation = null;
            this.obfuscationUnicode = unicode;
        }
        Int2ObjectMap<int[]> buckets;
        if (CHARACTERS.indexOf(codepoint) != -1) {
            if (this.asciiObfuscation == null) this.asciiObfuscation = this.byWidth(CHARACTERS.chars(), unicode);
            buckets = this.asciiObfuscation;
        } else {
            if (this.unicodeObfuscation == null) {
                this.unicodeObfuscation = this.byWidth(IntStream.range(0, Character.MIN_SUPPLEMENTARY_CODE_POINT)
                        .filter(candidate -> this.fonts.glyph(candidate, unicode).visible()), unicode);
            }
            buckets = this.unicodeObfuscation;
        }
        int[] candidates = buckets.get(Math.round(this.charWidth(codepoint, unicode)));
        return candidates == null ? codepoint : candidates[random.nextInt(candidates.length)];
    }

    private Int2ObjectMap<int[]> byWidth(IntStream codepoints, boolean unicode) {
        Int2ObjectMap<IntArrayList> lists = new Int2ObjectOpenHashMap<>();
        codepoints.forEach(codepoint -> lists.computeIfAbsent(Math.round(this.charWidth(codepoint, unicode)), _ -> new IntArrayList()).add(codepoint));
        Int2ObjectMap<int[]> buckets = new Int2ObjectOpenHashMap<>();
        lists.forEach((width, candidates) -> buckets.put((int) width, candidates.toIntArray()));
        return buckets;
    }

    private void glyph(Glyph glyph, float x, float y, boolean italic, TextureManager textureManager) {
        if (this.shade != 0) {
            Glyph.Shadowed shadowed = this.fonts.bakeShadowed(glyph, this.shade);
            this.useTexture(textureManager, shadowed.page());
            float top = y + glyph.top;
            this.quad(
                    x, top, shadowed.u0(), shadowed.v0(),
                    x, top + glyph.height + 1.0F - 0.01F, shadowed.u0(), shadowed.v1(),
                    x + glyph.width + 1.0F - 0.01F, top, shadowed.u1(), shadowed.v0(),
                    x + glyph.width + 1.0F - 0.01F, top + glyph.height + 1.0F - 0.01F, shadowed.u1(), shadowed.v1()
            );
            return;
        }
        Identifier page = this.fonts.bake(glyph);
        if (page == null) return;

        this.useTexture(textureManager, page);
        float top = y + glyph.top;
        float bottom = top + glyph.height - 0.01F;
        float right = x + glyph.width - 0.01F;
        float topSlant = glyph.topSlant(italic);
        float bottomSlant = glyph.bottomSlant(italic);
        this.quad(
                x + topSlant, top, glyph.u0, glyph.v0,
                x + bottomSlant, bottom, glyph.u0, glyph.v1,
                right + topSlant, top, glyph.u1, glyph.v0,
                right + bottomSlant, bottom, glyph.u1, glyph.v1
        );
    }

    private void decoration(float x0, float y0, float x1, float y1, TextureManager textureManager, boolean unicode) {
        this.useTexture(textureManager, this.fonts.whitePage(this.drawing ? this.texture : null, unicode));
        float white = FontSet.whiteUv();
        this.vertex(x0, y0, white, white);
        this.vertex(x1, y0, white, white);
        this.vertex(x1, y1, white, white);
        this.vertex(x0, y1, white, white);
    }

    public int endStyle() {
        return this.endStyle;
    }

    public int endColor() {
        return this.endColor;
    }

    public void end(float x, int style, int color) {
        this.flush();
        if (!this.pendingSegments.isEmpty()) {
            Geometry geometry = new Geometry(this.pendingSegments.toArray(new Segment[0]),
                    x - this.originX, style, this.red, this.green, this.blue,
                    hasColorCode(this.pendingKey.text) ? color : -1);
            geometry.used = ++this.lookups;
            this.geometryCache.put(this.pendingKey, geometry);
            if (this.geometryCache.size() > GEOMETRY_CACHE_SIZE) this.evictOlderHalf();
        }
        this.pendingKey = null;
        this.pendingSegments.clear();
        this.appendable = false;
        this.nameTags = null;
    }

    public void beginElementBatch(Runnable beforeImmediateText) {
        if (this.elementBatchDepth++ == 0) this.beforeImmediateText = beforeImmediateText;
    }

    public void endElementBatch(TextureManager textureManager) {
        if (this.elementBatchDepth == 0) throw new IllegalStateException("Text batch not active");
        if (--this.elementBatchDepth == 0) {
            this.flushElementBatch(textureManager);
            this.beforeImmediateText = null;
        }
    }

    private void evictOlderHalf() {
        long[] used = new long[this.geometryCache.size()];
        int i = 0;
        for (Geometry geometry : this.geometryCache.values()) used[i++] = geometry.used;
        Arrays.sort(used);
        long cutoff = used[used.length / 2];
        var entries = this.geometryCache.values().iterator();
        while (entries.hasNext()) {
            Geometry geometry = entries.next();
            if (geometry.used < cutoff) {
                delete(geometry);
                entries.remove();
            }
        }
    }

    public void invalidateGeometry() {
        for (Geometry geometry : this.geometryCache.values()) {
            delete(geometry);
        }
        this.geometryCache.clear();
    }

    private static void delete(Geometry geometry) {
        for (Segment segment : geometry.segments) {
            if (segment.buffer != null) segment.buffer.delete();
        }
    }

    public void setBlend(boolean blend) {
        this.blend = blend;
    }

    public boolean isBlending() {
        return this.blend;
    }

    private boolean pushBlend() {
        if (!this.blend || GlStateManager.BLEND.state.enabled) return false;
        GlStateManager.enableBlend();
        GlStateManager.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO);
        return true;
    }

    private void popBlend(boolean pushed) {
        if (pushed) GlStateManager.disableBlend();
    }

    private void upload(BufferBuilder buffer) {
        boolean pushed = this.pushBlend();
        try {
            this.uploader.end(buffer);
        } finally {
            this.popBlend(pushed);
        }
    }

    private void flush() {
        if (!this.drawing) return;

        this.buffer.end();
        if (this.pendingKey == null && this.nameTags != null) {
            this.nameTags.text(this.texture, this.buffer.getBuffer().asIntBuffer(), this.alphaByte());
            this.buffer.clear();
        } else if (this.pendingKey == null) {
            this.upload(this.buffer);
        } else {
            IntBuffer source = this.buffer.getBuffer().asIntBuffer();
            int[] vertices = new int[source.remaining()];
            source.get(vertices);
            Segment segment = new Segment(this.texture, vertices, this.alphaByte());
            this.pendingSegments.add(segment);
            if (this.appendable) {
                this.append(segment, this.originX, this.originY);
            } else {
                GlStateManager.pushMatrix();
                GlStateManager.translatef(this.originX, this.originY, 0.0F);
                this.upload(this.buffer);
                GlStateManager.popMatrix();
            }
        }
        this.drawing = false;
    }

    private void useTexture(TextureManager textureManager, Identifier texture) {
        if (this.drawing && (texture == this.texture || texture.equals(this.texture))) return;

        this.flush();
        textureManager.bind(texture);
        this.texture = texture;
        this.drawing = true;
        this.buffer.begin(GL11.GL_QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
    }

    private void quad(float x0, float y0, float u0, float v0,
            float x1, float y1, float u1, float v1,
            float x2, float y2, float u2, float v2,
            float x3, float y3, float u3, float v3) {
        this.vertex(x0, y0, u0, v0);
        this.vertex(x1, y1, u1, v1);
        this.vertex(x3, y3, u3, v3);
        this.vertex(x2, y2, u2, v2);
    }

    private void vertex(float x, float y, float u, float v) {
        if (this.pendingKey != null) {
            x -= this.originX;
            y -= this.originY;
        }
        this.buffer.vertex(x, y, 0.0D).texture(u, v)
                .color(this.red, this.green, this.blue, this.alpha)
                .nextVertex();
    }

    private static boolean hasColorCode(String text) {
        for (int i = 0; i + 1 < text.length(); i++) {
            if (text.charAt(i) == SECTION && "klmnor".indexOf(Character.toLowerCase(text.charAt(i + 1))) == -1) return true;
        }
        return false;
    }

    private boolean cacheable(String text) {
        if (text != this.scannedText) {
            this.scannedText = text;
            this.scannedCacheable = scanCacheable(text);
        }
        return this.scannedCacheable;
    }

    private static boolean scanCacheable(String text) {
        if (text.isEmpty()) return false;

        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == SECTION && i + 1 < text.length()) {
                char formatting = Character.toLowerCase(text.charAt(++i));
                // obfuscated text changes every frame
                if (formatting == 'k') return false;
            }
        }
        return true;
    }

    private int alphaByte() {
        return (int) (this.alpha * 255.0F);
    }

    private void drawCached(Segment segment, int alpha, float x, float y) {
        if (segment.buffer != null && segment.bufferAlpha == alpha) {
            this.draw(segment.buffer, segment.format, x, y);
            return;
        }

        segment.setAlpha(alpha);
        if (segment.lastAlpha == alpha) {
            if (segment.buffer == null) segment.buffer = new VertexBuffer(segment.format);
            segment.buffer.upload(this.uploadBuffer(segment.vertices));
            segment.bufferAlpha = alpha;
            this.draw(segment.buffer, segment.format, x, y);
            return;
        }

        segment.lastAlpha = alpha;
        this.buffer.begin(GL11.GL_QUADS, segment.format);
        this.buffer.argentum$appendTranslated(segment.vertices, x, y);
        this.buffer.end();
        this.upload(this.buffer);
    }

    private ByteBuffer uploadBuffer(int[] vertices) {
        int bytes = vertices.length * Integer.BYTES;
        if (this.uploadBuffer == null || this.uploadBuffer.capacity() < bytes) {
            this.uploadBuffer = BufferUtils.createByteBuffer(Math.max(bytes, 16 * 1024));
        }
        this.uploadBuffer.clear();
        this.uploadBuffer.asIntBuffer().put(vertices);
        this.uploadBuffer.limit(bytes);
        return this.uploadBuffer;
    }

    private void draw(VertexBuffer buffer, VertexFormat format, float x, float y) {
        boolean pushed = this.pushBlend();
        GlStateManager.pushMatrix();
        GlStateManager.translatef(x, y, 0.0F);
        buffer.bind();
        GL11.glEnableClientState(GL11.GL_VERTEX_ARRAY);
        GL11.glEnableClientState(GL11.GL_TEXTURE_COORD_ARRAY);
        GL11.glEnableClientState(GL11.GL_COLOR_ARRAY);
        int stride = format.getVertexSize();
        GL11.glVertexPointer(3, GL11.GL_FLOAT, stride, format.getOffset(0));
        GL11.glTexCoordPointer(2, GL11.GL_FLOAT, stride, format.getUvOffset(0));
        GL11.glColorPointer(4, GL11.GL_UNSIGNED_BYTE, stride, format.getColorOffset());
        buffer.draw(GL11.GL_QUADS);
        GL11.glDisableClientState(GL11.GL_COLOR_ARRAY);
        GlStateManager.clearColor();
        GL11.glDisableClientState(GL11.GL_TEXTURE_COORD_ARRAY);
        GL11.glDisableClientState(GL11.GL_VERTEX_ARRAY);
        buffer.unbind();
        GlStateManager.popMatrix();
        this.popBlend(pushed);
    }

    private void append(Segment segment, float x, float y) {
        Identifier texture = segment.texture;
        int[] vertices = segment.vertices;
        if (this.nameTags != null) {
            this.nameTags.text(texture, vertices, vertices.length, x, y, this.alphaByte(), segment.quads);
            return;
        }
        BufferBuilder buffer = this.elementBuffers.get(texture);
        if (buffer == null) {
            buffer = new BufferBuilder(256 * 1024 / Integer.BYTES);
            this.elementBuffers.put(texture, buffer);
        }
        if (buffer.getVertexCount() == 0) {
            buffer.begin(GL11.GL_QUADS, FORMAT);
        }
        buffer.argentum$appendTranslated(vertices, x, y);
    }

    private void flushElementBatch(TextureManager textureManager) {
        for (Map.Entry<Identifier, BufferBuilder> entry : this.elementBuffers.entrySet()) {
            BufferBuilder buffer = entry.getValue();
            if (buffer.getVertexCount() == 0) continue;

            buffer.end();
            textureManager.bind(entry.getKey());
            if (buffer.getVertexCount() < KEPT_BATCH_VERTICES) {
                this.upload(buffer);
                continue;
            }
            this.draw(this.keptBatch(entry.getKey(), buffer), FORMAT, 0.0F, 0.0F);
            buffer.clear();
        }
    }

    private VertexBuffer keptBatch(Identifier texture, BufferBuilder buffer) {
        IntBuffer vertices = buffer.getBuffer().asIntBuffer();
        vertices.limit(buffer.getVertexCount() * FORMAT.getIntSize());
        KeptBatch[] kept = this.keptBatches.computeIfAbsent(texture, _ -> new KeptBatch[KEPT_BATCHES]);
        int oldest = 0;
        for (int i = 0; i < kept.length; i++) {
            KeptBatch batch = kept[i];
            if (batch == null) {
                oldest = i;
                break;
            }
            if (batch.vertices.length == vertices.remaining() && IntBuffer.wrap(batch.vertices).equals(vertices)) {
                batch.used = ++this.lookups;
                return batch.buffer;
            }
            if (batch.used < kept[oldest].used) oldest = i;
        }

        KeptBatch batch = kept[oldest];
        if (batch == null) batch = kept[oldest] = new KeptBatch();
        batch.vertices = new int[vertices.remaining()];
        vertices.get(batch.vertices);
        batch.used = ++this.lookups;
        batch.buffer.upload(this.uploadBuffer(batch.vertices));
        return batch.buffer;
    }

    private static final class KeptBatch {
        private final VertexBuffer buffer = new VertexBuffer(FORMAT);
        private int[] vertices;
        private long used;
    }

    private record ShadowText(String text, float advance, IntArrayList pairs, List<Glyph> glyphs) {}

    private static final class GeometryKey {
        private String text;
        private boolean shadow;
        private int style;
        private int red;
        private int green;
        private int blue;
        private int shade;

        private GeometryKey() {
        }

        private GeometryKey(GeometryKey key) {
            this.set(key.text, key.shadow, key.style, key.red, key.green, key.blue, key.shade);
        }

        private GeometryKey set(String text, boolean shadow, int style, int red, int green, int blue, int shade) {
            this.text = text;
            this.shadow = shadow;
            this.style = style;
            this.red = red;
            this.green = green;
            this.blue = blue;
            this.shade = shade;
            return this;
        }

        @Override
        public boolean equals(Object object) {
            if (this == object) return true;
            if (!(object instanceof GeometryKey key)) return false;
            return this.shadow == key.shadow
                    && this.style == key.style
                    && this.red == key.red
                    && this.green == key.green
                    && this.blue == key.blue
                    && this.shade == key.shade
                    && this.text.equals(key.text);
        }

        @Override
        public int hashCode() {
            int hash = this.text.hashCode();
            hash = 31 * hash + Boolean.hashCode(this.shadow);
            hash = 31 * hash + this.style;
            hash = 31 * hash + this.red;
            hash = 31 * hash + this.green;
            hash = 31 * hash + this.blue;
            return 31 * hash + this.shade;
        }
    }

    private static final class Segment {
        private final Identifier texture;
        private final VertexFormat format;
        private final int[] vertices;
        private final NameTagBatch.CachedQuads quads = new NameTagBatch.CachedQuads();
        private int verticesAlpha;
        private int lastAlpha;
        private VertexBuffer buffer;
        private int bufferAlpha;

        private Segment(Identifier texture, int[] vertices, int alpha) {
            this.texture = texture;
            this.format = FORMAT;
            this.vertices = vertices;
            this.verticesAlpha = alpha;
            this.lastAlpha = alpha;
        }

        private void setAlpha(int alpha) {
            if (alpha == this.verticesAlpha) return;
            int stride = this.format.getIntSize();
            for (int i = this.format.getColorOffset() / Integer.BYTES; i < this.vertices.length; i += stride) {
                this.vertices[i] = this.vertices[i] & ~(0xFF << ALPHA_SHIFT) | alpha << ALPHA_SHIFT;
            }
            this.verticesAlpha = alpha;
        }
    }

    private static final class Geometry {
        private final Segment[] segments;
        private final float advance;
        private final int style;
        private final float red;
        private final float green;
        private final float blue;
        private final int color;
        private long used;

        private Geometry(Segment[] segments, float advance, int style, float red, float green, float blue, int color) {
            this.segments = segments;
            this.advance = advance;
            this.style = style;
            this.red = red;
            this.green = green;
            this.blue = blue;
            this.color = color;
        }
    }
}
