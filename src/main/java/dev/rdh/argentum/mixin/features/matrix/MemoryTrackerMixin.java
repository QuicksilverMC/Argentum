package dev.rdh.argentum.mixin.features.matrix;

import net.minecraft.client.render.platform.MemoryTracker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import dev.rdh.argentum.impl.render.matrix.ModelViewDeferral;

@Mixin(MemoryTracker.class)
public abstract class MemoryTrackerMixin {
    @Inject(method = "getLists", at = @At("HEAD"))
    private static void argentum$loadModelView(int count, CallbackInfoReturnable<Integer> cir) {
        ModelViewDeferral.loadCurrent();
    }
}
