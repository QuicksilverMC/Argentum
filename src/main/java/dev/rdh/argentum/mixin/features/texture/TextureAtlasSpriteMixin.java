package dev.rdh.argentum.mixin.features.texture;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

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
import dev.rdh.argentum.impl.render.texture.CutoutMipmaps;

import java.awt.image.BufferedImage;
import java.nio.IntBuffer;
import java.util.List;

@Mixin(TextureAtlasSprite.class)
public abstract class TextureAtlasSpriteMixin implements TextureAtlasSpriteExtension {
    @Shadow
    protected List<int[][]> frames;

    @Shadow @Final
    private String name;

    @Shadow
    protected int width;

    @Unique
    private MipmapStrategy argentum$mipmapStrategy = MipmapStrategy.DEFAULT;

    @Unique
    private boolean argentum$cutout;

    @Unique
    private boolean celeritas$active;
    @Unique
    private SpriteTransparencyLevel celeritas$transparency = SpriteTransparencyLevel.TRANSLUCENT;

    @Inject(method = "load", at = @At("RETURN"))
    private void celeritas$analyzeTransparency(BufferedImage[] images, AnimationMetadata animation, CallbackInfo ci) {
        SpriteTransparencyLevel level = SpriteTransparencyLevel.OPAQUE;
        for (int[][] frame : this.frames) {
            if (frame == null || frame.length == 0 || frame[0] == null) continue;
            level = level.chooseNextLevel(SpriteTransparencyLevel.of(IntBuffer.wrap(frame[0]), frame[0].length));
        }
        this.celeritas$transparency = level;

        String path = this.name.substring(this.name.indexOf(':') + 1);
        if (!path.startsWith("blocks/")) return;
        this.argentum$mipmapStrategy = MipmapStrategy.choose(path, level);
        this.argentum$cutout = this.argentum$mipmapStrategy == MipmapStrategy.DEFAULT && level == SpriteTransparencyLevel.TRANSPARENT;
        for (int[][] frame : this.frames) {
            if (frame == null || frame.length == 0 || frame[0] == null) continue;
            this.argentum$mipmapStrategy.fillHoles(IntBuffer.wrap(frame[0]), this.width, frame[0].length / this.width);
        }
    }

    @WrapOperation(method = "applyMipmaps", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/texture/TextureUtil;generateMipmaps(II[[I)[[I"))
    private int[][] argentum$generateMipmaps(int levels, int width, int[][] frame, Operation<int[][]> original) {
        if (frame[0] != null && width > 0) {
            int height = frame[0].length / width;
            int[][] mips = this.argentum$cutout ? CutoutMipmaps.generate(frame[0], width, height, levels)
                    : this.argentum$mipmapStrategy.generate(frame[0], width, height, levels);
            if (mips != null) return mips;
        }
        return original.call(levels, width, frame);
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
