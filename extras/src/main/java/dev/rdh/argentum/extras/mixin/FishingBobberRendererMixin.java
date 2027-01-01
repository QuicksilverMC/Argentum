package dev.rdh.argentum.extras.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.rdh.argentum.extras.ArgentumExtras;
import net.minecraft.client.render.entity.FishingBobberRenderer;
import net.minecraft.entity.FishingBobberEntity;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Slice;

@Mixin(FishingBobberRenderer.class)
public class FishingBobberRendererMixin {
    @ModifyExpressionValue(method = "render(Lnet/minecraft/entity/FishingBobberEntity;DDDFF)V",
            at = @At(value = "CONSTANT", args = "doubleValue=-0.36D"))
    private double argentumExtras$mirrorFirstPersonLine(double offset, @Local(argsOnly = true) FishingBobberEntity bobber) {
        return ArgentumExtras.isLeftHanded(bobber.thrower) ? -offset : offset;
    }

    @ModifyExpressionValue(method = "render(Lnet/minecraft/entity/FishingBobberEntity;DDDFF)V",
            at = @At(value = "CONSTANT", args = "doubleValue=0.35D"),
            slice = @Slice(from = @At(value = "FIELD", opcode = Opcodes.GETFIELD,
                    target = "Lnet/minecraft/client/options/GameOptions;perspective:I")),
            require = 2)
    private double argentumExtras$mirrorThirdPersonLine(double offset, @Local(argsOnly = true) FishingBobberEntity bobber) {
        return ArgentumExtras.isLeftHanded(bobber.thrower) ? -offset : offset;
    }

    @ModifyArg(method = "render(Lnet/minecraft/entity/FishingBobberEntity;DDDFF)V",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/util/math/Vec3d;rotateY(F)Lnet/minecraft/util/math/Vec3d;", ordinal = 1))
    private float argentumExtras$mirrorLineSwing(float angle, @Local(argsOnly = true) FishingBobberEntity bobber) {
        return ArgentumExtras.isLeftHanded(bobber.thrower) ? -angle : angle;
    }
}
