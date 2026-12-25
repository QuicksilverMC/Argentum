package dev.rdh.argentum.mixin.features.model.instancing;

import net.minecraft.client.render.vertex.VertexBuffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import dev.rdh.argentum.impl.render.entity.instancing.EntityInstancing;

@Mixin(VertexBuffer.class)
public abstract class VertexBufferMixin {
    @Inject(method = "draw", at = @At("HEAD"))
    private void argentum$beforeDraw(int mode, CallbackInfo ci) {
        EntityInstancing instancing = EntityInstancing.current();
        if (instancing != null) instancing.beforeImmediateDraw();
    }
}
