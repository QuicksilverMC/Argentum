package dev.rdh.argentum.mixin.features.model.instancing;

import net.minecraft.client.render.vertex.BufferBuilder;
import net.minecraft.client.render.vertex.BufferUploader;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import dev.rdh.argentum.impl.render.entity.instancing.EntityInstancing;

@Mixin(BufferUploader.class)
public abstract class BufferUploaderMixin {
    @Inject(method = "end", at = @At("HEAD"))
    private void argentum$applyDeferredTexture(BufferBuilder builder, CallbackInfo ci) {
        EntityInstancing instancing = EntityInstancing.current();
        if (instancing != null) instancing.applyDeferredTexture();
    }
}
