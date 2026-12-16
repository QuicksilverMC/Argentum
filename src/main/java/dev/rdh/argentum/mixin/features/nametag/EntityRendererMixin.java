package dev.rdh.argentum.mixin.features.nametag;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.rdh.argentum.impl.render.entity.NameTagBatch;
import net.minecraft.client.render.entity.EntityRenderer;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(EntityRenderer.class)
public abstract class EntityRendererMixin {
    @WrapMethod(method = "renderNameTag(Lnet/minecraft/entity/Entity;Ljava/lang/String;DDDI)V")
    private void argentum$batchNameTag(Entity entity, String text, double x, double y, double z, int maxDistance, Operation<Void> original) {
        NameTagBatch batch = NameTagBatch.active();
        if (batch == null) {
            original.call(entity, text, x, y, z, maxDistance);
            return;
        }
        batch.enter();
        try {
            original.call(entity, text, x, y, z, maxDistance);
        } finally {
            batch.exit();
        }
    }

    @WrapWithCondition(method = "renderNameTag(Lnet/minecraft/entity/Entity;Ljava/lang/String;DDDI)V", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL11;glNormal3f(FFF)V", remap = false))
    private boolean argentum$deferNameTagNormal(float x, float y, float z) {
        NameTagBatch batch = NameTagBatch.capturing();
        if (batch == null || !batch.defers()) return true;
        batch.deferNormal(x, y, z);
        return false;
    }
}
