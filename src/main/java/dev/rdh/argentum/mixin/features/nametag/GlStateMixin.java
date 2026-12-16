package dev.rdh.argentum.mixin.features.nametag;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import dev.rdh.argentum.impl.render.entity.NameTagBatch;
import net.minecraft.client.render.platform.GlStateManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(GlStateManager.GlState.class)
public abstract class GlStateMixin {
    @WrapWithCondition(method = "setEnabled", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL11;glEnable(I)V", remap = false))
    private boolean argentum$deferNameTagEnable(int cap) {
        return argentum$apply(cap, true);
    }

    @WrapWithCondition(method = "setEnabled", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL11;glDisable(I)V", remap = false))
    private boolean argentum$deferNameTagDisable(int cap) {
        return argentum$apply(cap, false);
    }

    @Unique
    private static boolean argentum$apply(int cap, boolean enabled) {
        NameTagBatch batch = NameTagBatch.capturing();
        if (batch == null || !batch.defers()) return true;
        batch.deferCap(cap, enabled);
        return false;
    }
}
