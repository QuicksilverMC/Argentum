package dev.rdh.argentum.extras.mixin;

import dev.rdh.argentum.extras.ArgentumExtras;
import dev.rdh.argentum.extras.LeftHandedModel;
import net.minecraft.client.entity.living.player.ClientPlayerEntity;
import net.minecraft.client.render.entity.PlayerRenderer;
import net.minecraft.client.render.model.entity.PlayerModel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerRenderer.class)
public abstract class PlayerRendererMixin {
    @Shadow
    public abstract PlayerModel getModel();

    @Inject(method = "render(Lnet/minecraft/client/entity/living/player/ClientPlayerEntity;DDDFF)V", at = @At("HEAD"))
    private void argentumExtras$setMainHand(ClientPlayerEntity player, double x, double y, double z, float yaw,
            float tickDelta, CallbackInfo ci) {
        ((LeftHandedModel) this.getModel()).argentumExtras$setLeftHanded(ArgentumExtras.isLeftHanded(player));
    }

    @Inject(method = {"renderRightHand", "renderPlayerLeftHandModel"}, at = @At("HEAD"))
    private void argentumExtras$resetMainHand(ClientPlayerEntity player, CallbackInfo ci) {
        ((LeftHandedModel) this.getModel()).argentumExtras$setLeftHanded(false);
    }
}
