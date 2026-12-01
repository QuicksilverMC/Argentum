package dev.rdh.argentum.mixin.features.texture;

import net.minecraft.client.render.texture.Texture;
import net.minecraft.client.render.texture.TextureManager;
import net.minecraft.resource.Identifier;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.rdh.argentum.impl.render.entity.instancing.EntityCapture;
import dev.rdh.argentum.impl.render.entity.instancing.EntityInstancing;

import java.util.Map;

@Mixin(TextureManager.class)
public abstract class TextureManagerMixin {
    @Shadow
    @Final
    private Map<Identifier, Texture> textures;

    @Inject(method = "bind", at = @At("HEAD"))
    private void celeritas$captureEntityTexture(Identifier identifier, CallbackInfo ci) {
        EntityCapture capture = EntityCapture.current();
        if (capture != null) {
            capture.setTexture(identifier);
        }
    }

    @WrapOperation(method = "bind", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/texture/TextureUtil;bind(I)V"))
    private void argentum$deferEntityTexture(int texture, Operation<Void> original) {
        EntityInstancing instancing = EntityInstancing.current();
        if (instancing == null || !instancing.deferTexture(texture)) original.call(texture);
    }

    @Inject(method = "close", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/texture/TextureUtil;deleteTextures(I)V"))
    private void celeritas$removeClosedTexture(Identifier identifier, CallbackInfo ci) {
        this.textures.remove(identifier);
    }
}
