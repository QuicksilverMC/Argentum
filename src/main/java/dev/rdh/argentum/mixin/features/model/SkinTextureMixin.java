package dev.rdh.argentum.mixin.features.model;

import dev.rdh.argentum.impl.ext.HttpTextureExtension;

import net.minecraft.client.render.texture.HttpTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.awt.image.BufferedImage;

@Mixin(HttpTexture.class)
public abstract class SkinTextureMixin implements HttpTextureExtension {
    @Unique
    private volatile boolean argentum$translucent;

    @Inject(method = "setImage", at = @At("HEAD"))
    private void argentum$detectTranslucency(BufferedImage image, CallbackInfo ci) {
        this.argentum$translucent = image != null && argentum$hasTranslucentPixels(image);
    }

    @Unique
    private static final int[][] OVERLAY_BOXES = {
            {32, 0, 8, 8, 8},
            {16, 32, 8, 12, 4},
            {40, 32, 4, 12, 4},
            {0, 32, 4, 12, 4},
            {0, 48, 4, 12, 4},
            {48, 48, 4, 12, 4},
    };

    @Unique
    private static boolean argentum$hasTranslucentPixels(BufferedImage image) {
        int scale = image.getWidth() / 64;
        if (scale == 0) return false;
        int boxes = image.getHeight() == image.getWidth() ? OVERLAY_BOXES.length : 1;
        for (int i = 0; i < boxes; i++) {
            int[] box = OVERLAY_BOXES[i];
            int u = box[0], v = box[1], width = box[2], height = box[3], depth = box[4];
            if (argentum$hasTranslucentPixels(image, scale, u + depth, v, 2 * width, depth)
                    || argentum$hasTranslucentPixels(image, scale, u, v + depth, 2 * (width + depth), height)) {
                return true;
            }
        }
        return false;
    }

    @Unique
    private static boolean argentum$hasTranslucentPixels(BufferedImage image, int scale, int x, int y, int width, int height) {
        int[] pixels = image.getRGB(x * scale, y * scale, width * scale, height * scale, null, 0, width * scale);
        for (int pixel : pixels) {
            int alpha = pixel >>> 24;
            if (alpha > 25 && alpha < 254) return true;
        }
        return false;
    }

    @Override
    public boolean argentum$hasTranslucency() {
        return this.argentum$translucent;
    }
}
