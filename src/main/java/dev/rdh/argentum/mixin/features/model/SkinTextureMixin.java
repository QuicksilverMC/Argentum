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
    private static boolean argentum$hasTranslucentPixels(BufferedImage image) {
        int width = image.getWidth();
        int[] pixels = image.getRGB(0, 0, width, image.getHeight(), null, 0, width);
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
