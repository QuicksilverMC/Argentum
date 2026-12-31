package dev.rdh.argentum.extras.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.rdh.argentum.extras.ArgentumExtras;
import net.minecraft.client.entity.living.player.ClientPlayerEntity;
import net.minecraft.client.render.ItemInHandRenderer;
import net.minecraft.client.render.entity.PlayerRenderer;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemInHandRenderer.class)
public class ItemInHandRendererMixin {
    @Shadow private ItemStack itemInHand;

    @Inject(method = "renderInFirstPerson",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/render/platform/GlStateManager;pushMatrix()V",
                    shift = At.Shift.AFTER))
    private void argentumExtras$mirrorFirstPerson(float tickDelta, CallbackInfo ci) {
        if (ArgentumExtras.CONFIG.leftHanded
                && (this.itemInHand == null || this.itemInHand.getItem() != Items.FILLED_MAP)) {
            GlStateManager.scalef(-1.0F, 1.0F, 1.0F);
        }
    }

    @WrapOperation(method = "renderHand",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/render/entity/PlayerRenderer;renderRightHand(Lnet/minecraft/client/entity/living/player/ClientPlayerEntity;)V"))
    private void argentumExtras$renderMainArm(PlayerRenderer renderer, ClientPlayerEntity player, Operation<Void> original) {
        if (ArgentumExtras.CONFIG.leftHanded) {
            GlStateManager.scalef(-1.0F, 1.0F, 1.0F);
            renderer.renderPlayerLeftHandModel(player);
        } else {
            original.call(renderer, player);
        }
    }
}
