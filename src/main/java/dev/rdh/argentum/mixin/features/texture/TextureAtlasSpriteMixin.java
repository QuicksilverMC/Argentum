package dev.rdh.argentum.mixin.features.texture;

import net.minecraft.client.render.texture.TextureAtlasSprite;
import net.minecraft.client.resource.metadata.AnimationMetadata;
import org.embeddedt.embeddium.impl.render.chunk.sprite.SpriteTransparencyLevel;
import org.embeddedt.embeddium.impl.texture.MipmapStrategy;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import dev.rdh.argentum.impl.ext.TextureAtlasSpriteExtension;

import java.awt.image.BufferedImage;
import java.nio.IntBuffer;
import java.util.List;

@Mixin(TextureAtlasSprite.class)
public abstract class TextureAtlasSpriteMixin implements TextureAtlasSpriteExtension {
    @Shadow
    protected List<int[][]> frames;

    @Shadow @Final
    private String name;

    private boolean celeritas$active;
    private SpriteTransparencyLevel celeritas$transparency = SpriteTransparencyLevel.TRANSLUCENT;

    @Inject(method = "load", at = @At("RETURN"))
    private void celeritas$analyzeTransparency(BufferedImage[] images, AnimationMetadata animation, CallbackInfo ci) {
        boolean fillHoles = argentum$shouldFillHoles(this.name);
        SpriteTransparencyLevel level = SpriteTransparencyLevel.OPAQUE;
        for (int[][] frame : this.frames) {
            if (frame == null || frame.length == 0 || frame[0] == null) continue;
            IntBuffer pixels = IntBuffer.wrap(frame[0]);
            if (fillHoles) MipmapStrategy.DEFAULT.fillHoles(pixels, frame[0].length, 1);
            level = level.chooseNextLevel(SpriteTransparencyLevel.of(pixels, frame[0].length));
        }
        this.celeritas$transparency = level;
    }

    @Unique
    private static boolean argentum$shouldFillHoles(String name) {
        String path = name.substring(name.indexOf(':') + 1);
        return path.startsWith("blocks/") && !path.contains("leaves");
    }

    @Inject(method = {"getUMin", "getU"}, at = @At("RETURN"))
    private void celeritas$markUsed(CallbackInfoReturnable<Float> cir) {
        this.celeritas$active = true;
    }

    @Override
    public void argentum$markActive() {
        this.celeritas$active = true;
    }

    @Override
    public boolean argentum$shouldUpdate() {
        boolean active = this.celeritas$active;
        this.celeritas$active = false;
        return active;
    }

    @Override
    public SpriteTransparencyLevel embeddium$getTransparencyLevel() {
        return this.celeritas$transparency;
    }
}
