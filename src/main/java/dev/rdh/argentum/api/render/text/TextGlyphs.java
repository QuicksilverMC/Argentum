package dev.rdh.argentum.api.render.text;

import net.minecraft.client.render.TextRenderer;
import org.jetbrains.annotations.Nullable;

import java.util.random.RandomGenerator;

/** Reads glyphs from Argentum's font renderer. All methods use the renderer's current unicode setting. */
public final class TextGlyphs {
    private TextGlyphs() {
    }

    /** {@return the metrics of {@code codepoint}, or {@code null} if the font has no glyph for it} */
    public static @Nullable GlyphInfo glyph(TextRenderer renderer, int codepoint) {
        boolean unicode = renderer.getUnicode();
        return renderer.argentum$getBatcher().fonts().glyph(codepoint, unicode).info(unicode);
    }

    /**
     * Copies a glyph's bitmap into {@code dst} as ARGB rows of {@link GlyphInfo#imageWidth()} pixels.
     *
     * @return whether the glyph has a bitmap
     * @throws IllegalArgumentException if {@code dst} is too small
     */
    public static boolean pixels(TextRenderer renderer, int codepoint, int[] dst) {
        return renderer.argentum$getBatcher().fonts().glyph(codepoint, renderer.getUnicode()).copyPixels(dst);
    }

    /** {@return a random codepoint with the same advance as {@code codepoint}, as drawn by {@code §k}} */
    public static int obfuscate(TextRenderer renderer, int codepoint, RandomGenerator random) {
        return renderer.argentum$getBatcher().obfuscate(codepoint, renderer.getUnicode(), random);
    }
}
