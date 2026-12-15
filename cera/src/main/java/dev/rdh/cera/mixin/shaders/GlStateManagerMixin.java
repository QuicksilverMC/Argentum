package dev.rdh.cera.mixin.shaders;

import net.minecraft.client.Minecraft;
import net.minecraft.client.render.platform.GlStateManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GlStateManager.class)
public abstract class GlStateManagerMixin {
    @Inject(method = "enableFog", at = @At("HEAD"), require = 1)
    private static void cera$enableFog(CallbackInfo ci) {
        cera$updateFogEnabled(true);
    }

    @Inject(method = "disableFog", at = @At("HEAD"), require = 1)
    private static void cera$disableFog(CallbackInfo ci) {
        cera$updateFogEnabled(false);
    }

    @Unique
    private static void cera$updateFogEnabled(boolean enabled) {
        var engine = Minecraft.getInstance().cera$getShaderEngine();
        if (engine.isInitializedImpl()) {
            engine.state().updateFogEnabled(enabled);
        }
    }
}
