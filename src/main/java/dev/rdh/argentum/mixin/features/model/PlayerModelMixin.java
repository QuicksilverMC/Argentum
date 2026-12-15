package dev.rdh.argentum.mixin.features.model;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;

import dev.rdh.argentum.impl.ext.HttpTextureExtension;

import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.living.player.ClientPlayerEntity;
import net.minecraft.client.render.model.entity.PlayerModel;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.entity.Entity;
import org.lwjgl.opengl.GL11;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(PlayerModel.class)
public abstract class PlayerModelMixin {
    @WrapMethod(method = "render(Lnet/minecraft/entity/Entity;FFFFFF)V")
    private void argentum$blendSkin(Entity entity, float walkAnimationProgress, float walkAnimationSpeed,
            float bob, float yaw, float pitch, float scale, Operation<Void> original) {
        boolean blend = entity instanceof ClientPlayerEntity player && argentum$beginBlend(player);
        try {
            original.call(entity, walkAnimationProgress, walkAnimationSpeed, bob, yaw, pitch, scale);
        } finally {
            if (blend) GlStateManager.disableBlend();
        }
    }

    @WrapMethod(method = {"renderRightArm", "renderLeftArm"})
    private void argentum$blendArm(Operation<Void> original) {
        boolean blend = argentum$beginBlend(Minecraft.getInstance().player);
        try {
            original.call();
        } finally {
            if (blend) GlStateManager.disableBlend();
        }
    }

    @Unique
    private static boolean argentum$beginBlend(ClientPlayerEntity player) {
        if (player == null || GlStateManager.BLEND.state.enabled || !HttpTextureExtension.hasTranslucency(player.getSkinTextureLocation())) return false;
        GlStateManager.enableBlend();
        GlStateManager.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO);
        return true;
    }
}
