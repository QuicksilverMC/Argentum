package dev.rdh.argentum.extras.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.rdh.argentum.extras.ArgentumExtras;
import net.minecraft.block.StairsBlock;
import net.minecraft.client.render.entity.ItemRenderer;
import net.minecraft.client.render.model.block.ModelTransformations;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.client.resource.model.BakedModel;
import net.minecraft.entity.living.LivingEntity;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemRenderer.class)
public class ItemRendererMixin {
    @Unique private boolean argentumExtras$mirrored;

    @WrapOperation(
            method = "renderItemInHand(Lnet/minecraft/item/ItemStack;Lnet/minecraft/entity/living/LivingEntity;Lnet/minecraft/client/render/model/block/ModelTransformations$Type;)V",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/render/entity/ItemRenderer;renderItemInHand(Lnet/minecraft/item/ItemStack;Lnet/minecraft/client/resource/model/BakedModel;Lnet/minecraft/client/render/model/block/ModelTransformations$Type;)V"))
    private void argentumExtras$mirrorHeldItem(ItemRenderer renderer, ItemStack stack, BakedModel model,
            ModelTransformations.Type type, Operation<Void> original, @Local(argsOnly = true) LivingEntity entity) {
        this.argentumExtras$mirrored = ArgentumExtras.isLeftHanded(entity)
                && (type == ModelTransformations.Type.FIRST_PERSON || type == ModelTransformations.Type.THIRD_PERSON);
        try {
            original.call(renderer, stack, model, type);
        } finally {
            this.argentumExtras$mirrored = false;
        }
    }

    @Inject(
            method = "renderItemInHand(Lnet/minecraft/item/ItemStack;Lnet/minecraft/client/resource/model/BakedModel;Lnet/minecraft/client/render/model/block/ModelTransformations$Type;)V",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/render/model/block/ModelTransformations;apply(Lnet/minecraft/client/render/model/block/ModelTransformations$Type;)V",
                    shift = At.Shift.AFTER))
    private void argentumExtras$applyLeftHandTransform(ItemStack stack, BakedModel model, ModelTransformations.Type type, CallbackInfo ci) {
        if (!this.argentumExtras$mirrored) return;
        if (argentumExtras$leftHandFlipsX(stack.getItem(), model, type)) {
            GlStateManager.scalef(-1.0F, 1.0F, 1.0F);
        } else {
            GlStateManager.scalef(1.0F, 1.0F, -1.0F);
        }
    }

    @Unique
    private static boolean argentumExtras$leftHandFlipsX(Item item, BakedModel model, ModelTransformations.Type type) {
        if (model.isCustomRenderer()) return true;
        if (model.isGui3d() && item instanceof BlockItem blockItem) {
            return type == ModelTransformations.Type.THIRD_PERSON && !(blockItem.getBlock() instanceof StairsBlock);
        }
        return type == ModelTransformations.Type.FIRST_PERSON && !item.isHandheld() && item != Items.BOW;
    }
}
