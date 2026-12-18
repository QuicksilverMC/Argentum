package dev.rdh.argentum.mixin.features.nametag;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import dev.rdh.argentum.impl.render.entity.NameTagBatch;
import net.minecraft.client.render.platform.GLX;
import net.minecraft.client.render.platform.GlStateManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GlStateManager.class)
public abstract class GlStateManagerMixin {
    @WrapWithCondition(method = "depthMask", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL11;glDepthMask(Z)V", remap = false))
    private static boolean argentum$deferNameTagDepthMask(boolean mask) {
        NameTagBatch batch = NameTagBatch.capturing();
        if (batch == null || !batch.defers()) return true;
        batch.deferDepthMask(mask);
        return false;
    }

    @WrapWithCondition(method = "color4f", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL11;glColor4f(FFFF)V", remap = false))
    private static boolean argentum$deferNameTagColor(float red, float green, float blue, float alpha) {
        NameTagBatch batch = NameTagBatch.capturing();
        return batch == null || !batch.defers();
    }

    @Inject(method = "activeTexture", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/platform/GLX;activeTexture(I)V"))
    private static void argentum$loadNameTagBeforeUnit(int texture, CallbackInfo ci) {
        NameTagBatch batch = NameTagBatch.capturing();
        if (batch != null) batch.load();
    }
}
