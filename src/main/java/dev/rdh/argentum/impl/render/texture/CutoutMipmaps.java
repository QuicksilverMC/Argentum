package dev.rdh.argentum.impl.render.texture;

import org.embeddedt.embeddium.impl.texture.MipmapStrategy;
import org.jetbrains.annotations.Nullable;

// temp until celery gets cutout upstream
public final class CutoutMipmaps {
    private static final float ALPHA_CUTOFF = 0.5F;
    private static final int SCALE_SEARCH_STEPS = 5;
    private static final float MAX_ALPHA_SCALE = 4.0F;
    private static final float ALPHA_BIAS = 0.025F;

    private CutoutMipmaps() {
    }

    public static int @Nullable [][] generate(int[] base, int width, int height, int levels) {
        if (levels <= 0 || (width >> levels) == 0 || (height >> levels) == 0) {
            return null;
        }

        float target = coverage(base, width, height, 1.0F);
        int[][] result = new int[levels + 1][];
        result[0] = base;
        for (int level = 1; level <= levels; level++) {
            int[] previous = result[level - 1];
            int previousWidth = width >> (level - 1);
            int levelWidth = width >> level;
            int levelHeight = height >> level;
            int[] pixels = new int[levelWidth * levelHeight];
            for (int y = 0; y < levelHeight; y++) {
                for (int x = 0; x < levelWidth; x++) {
                    int i = y * 2 * previousWidth + x * 2;
                    pixels[y * levelWidth + x] = MipmapStrategy.blend(previous[i], previous[i + 1],
                            previous[i + previousWidth], previous[i + previousWidth + 1]);
                }
            }
            scaleAlphaToCoverage(pixels, levelWidth, levelHeight, target);
            result[level] = pixels;
        }
        return result;
    }

    static float coverage(int[] pixels, int width, int height, float alphaScale) {
        float coverage = 0.0F;
        for (int y = 0; y < height - 1; y++) {
            for (int x = 0; x < width - 1; x++) {
                int i = y * width + x;
                float a00 = alpha(pixels[i], alphaScale);
                float a10 = alpha(pixels[i + 1], alphaScale);
                float a01 = alpha(pixels[i + width], alphaScale);
                float a11 = alpha(pixels[i + width + 1], alphaScale);
                int passing = 0;
                for (int sy = 0; sy < 4; sy++) {
                    float fy = (sy + 0.5F) / 4.0F;
                    for (int sx = 0; sx < 4; sx++) {
                        float fx = (sx + 0.5F) / 4.0F;
                        float alpha = a00 * (1.0F - fx) * (1.0F - fy) + a10 * fx * (1.0F - fy)
                                + a01 * (1.0F - fx) * fy + a11 * fx * fy;
                        if (alpha > ALPHA_CUTOFF) passing++;
                    }
                }
                coverage += passing / 16.0F;
            }
        }
        return coverage / ((width - 1) * (height - 1));
    }

    private static void scaleAlphaToCoverage(int[] pixels, int width, int height, float target) {
        float low = 0.0F;
        float high = MAX_ALPHA_SCALE;
        float scale = 1.0F;
        float bestScale = 1.0F;
        float bestError = Float.MAX_VALUE;
        for (int step = 0; step < SCALE_SEARCH_STEPS; step++) {
            float coverage = coverage(pixels, width, height, scale);
            float error = Math.abs(coverage - target);
            if (error < bestError) {
                bestError = error;
                bestScale = scale;
            }
            if (coverage < target) {
                low = scale;
            } else if (coverage > target) {
                high = scale;
            } else {
                break;
            }
            scale = (low + high) * 0.5F;
        }

        for (int i = 0; i < pixels.length; i++) {
            float alpha = Math.clamp((pixels[i] >>> 24) / 255.0F * bestScale + ALPHA_BIAS, 0.0F, 1.0F);
            pixels[i] = (int)Math.floor(alpha * 255.0F) << 24 | (pixels[i] & 0x00FFFFFF);
        }
    }

    private static float alpha(int color, float scale) {
        return Math.clamp((color >>> 24) / 255.0F * scale, 0.0F, 1.0F);
    }
}
