package dev.rdh.argentum.mixin.features.entity.outline;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.render.PostChain;
import net.minecraft.client.render.world.WorldRenderer;

@Mixin(WorldRenderer.class)
public abstract class WorldRendererMixin {
    @Unique
    private boolean argentum$outlinesDrawn;

    @Inject(method = "renderEntities", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/pipeline/RenderTarget;clear()V", ordinal = 0))
    private void argentum$resetOutlines(CallbackInfo ci) {
        this.argentum$outlinesDrawn = false;
    }

    @Inject(method = "renderEntities", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/entity/EntityRenderDispatcher;render(Lnet/minecraft/entity/Entity;F)Z", ordinal = 1))
    private void argentum$noteOutline(CallbackInfo ci) {
        this.argentum$outlinesDrawn = true;
    }

    @WrapWithCondition(method = "renderEntities", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/PostChain;process(F)V"))
    private boolean argentum$processOnlyDrawnOutlines(PostChain chain, float tickDelta) {
        return this.argentum$outlinesDrawn;
    }

    @Inject(method = "renderEntityOutlines", at = @At("HEAD"), cancellable = true)
    private void argentum$skipEmptyOutlines(CallbackInfo ci) {
        if (!this.argentum$outlinesDrawn) ci.cancel();
    }
}
