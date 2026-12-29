package dev.rdh.argentum.mixin.features.terrain;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.render.block.entity.MovingBlockRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(MovingBlockRenderer.class)
public abstract class MovingBlockRendererMixin {
    // keep drawing after the move ends, or the block flickers until the chunk mesh updates
    @ModifyExpressionValue(method = "render(Lnet/minecraft/block/entity/MovingBlockEntity;DDDFI)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/block/entity/MovingBlockEntity;getProgress(F)F", ordinal = 0))
    private float argentum$drawFinishedBlock(float progress) {
        return 0.0F;
    }
}
