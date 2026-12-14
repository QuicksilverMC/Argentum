package dev.rdh.cera.mixin.shaders;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import dev.rdh.cera.modules.shaders.ShaderRender;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.entity.LivingEntityRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.nio.FloatBuffer;

@Mixin(LivingEntityRenderer.class)
public abstract class LivingEntityRendererMixin {
    @Shadow
    protected FloatBuffer tintBuffer;

    @ModifyReturnValue(method = "setupOverlayColor(Lnet/minecraft/entity/living/LivingEntity;FZ)Z", at = @At("RETURN"))
    private boolean cera$entityColor(boolean overlay) {
        if (!ShaderRender.isManaged()) {
            return overlay;
        }
        if (overlay) {
            Minecraft.getInstance().cera$getShaderEngine().state().updateEntityColor(
                    this.tintBuffer.get(0), this.tintBuffer.get(1), this.tintBuffer.get(2), this.tintBuffer.get(3));
        } else {
            ShaderRender.resetEntityColor();
        }
        return overlay;
    }

    @WrapWithCondition(method = "setupOverlayColor(Lnet/minecraft/entity/living/LivingEntity;FZ)Z", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL11;glTexEnvi(III)V"))
    private boolean cera$skipTexEnvi(int target, int name, int value) {
        return !ShaderRender.isManaged();
    }

    @WrapWithCondition(method = "setupOverlayColor(Lnet/minecraft/entity/living/LivingEntity;FZ)Z", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL11;glTexEnv(IILjava/nio/FloatBuffer;)V"))
    private boolean cera$skipTexEnv(int target, int name, FloatBuffer params) {
        return !ShaderRender.isManaged();
    }

    @WrapWithCondition(method = "setupOverlayColor(Lnet/minecraft/entity/living/LivingEntity;FZ)Z", at = {
            @At(value = "INVOKE", target = "Lnet/minecraft/client/render/platform/GlStateManager;activeTexture(I)V"),
            @At(value = "INVOKE", target = "Lnet/minecraft/client/render/platform/GlStateManager;bindTexture(I)V")
    })
    private boolean cera$skipTextureUnit(int value) {
        return !ShaderRender.isManaged();
    }

    @WrapWithCondition(method = "setupOverlayColor(Lnet/minecraft/entity/living/LivingEntity;FZ)Z", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/platform/GlStateManager;enableTexture()V"))
    private boolean cera$skipEnableTexture() {
        return !ShaderRender.isManaged();
    }

    @Inject(method = "tearDownOverlayColor", at = @At("HEAD"), cancellable = true)
    private void cera$resetEntityColor(CallbackInfo ci) {
        if (ShaderRender.isManaged()) {
            ShaderRender.resetEntityColor();
            ci.cancel();
        }
    }
}
