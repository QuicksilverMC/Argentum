package dev.rdh.argentum.extras.mixin;

import dev.rdh.argentum.extras.ArgentumExtras;
import net.minecraft.client.render.entity.layer.ItemInHandLayer;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.entity.living.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemInHandLayer.class)
public class ItemInHandLayerMixin {
    @Inject(method = "render",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/render/model/entity/HumanoidModel;translateRightArm(F)V",
                    shift = At.Shift.AFTER))
    private void argentumExtras$mirrorHeldItem(LivingEntity entity, float limbAngle, float limbDistance,
            float tickDelta, float animationProgress, float headYaw, float headPitch, float scale, CallbackInfo ci) {
        if (ArgentumExtras.isLeftHanded(entity)) GlStateManager.scalef(-1.0F, 1.0F, 1.0F);
    }
}
