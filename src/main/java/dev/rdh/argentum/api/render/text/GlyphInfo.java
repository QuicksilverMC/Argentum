package dev.rdh.argentum.api.render.text;

/**
 * A glyph's metrics, in font units unless noted.
 *
 * @param advance       distance to the next glyph
 * @param boldShift     offset of the second pass when drawn bold
 * @param top           offset from the line top to the glyph's top
 * @param width         drawn width
 * @param height        drawn height
 * @param texelsPerUnit bitmap texels per font unit, or 0 if the glyph has no bitmap
 * @param imageWidth    bitmap width in texels, or 0 if the glyph has no bitmap
 * @param imageHeight   bitmap height in texels, or 0 if the glyph has no bitmap
 */
public record GlyphInfo(
        float advance, float boldShift, float top, float width, float height,
        float texelsPerUnit, int imageWidth, int imageHeight) {
}
