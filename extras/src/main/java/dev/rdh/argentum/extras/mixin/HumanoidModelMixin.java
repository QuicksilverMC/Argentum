package dev.rdh.argentum.extras.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.rdh.argentum.extras.LeftHandedModel;
import net.minecraft.client.render.model.Model;
import net.minecraft.client.render.model.ModelPart;
import net.minecraft.client.render.model.entity.HumanoidModel;
import net.minecraft.entity.Entity;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Slice;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(HumanoidModel.class)
public abstract class HumanoidModelMixin implements LeftHandedModel {
    @Shadow public ModelPart rightArm;
    @Shadow public ModelPart leftArm;
    @Shadow public boolean aimingBow;
    @Unique private boolean argentumExtras$leftHanded;

    @Override
    public boolean argentumExtras$isLeftHanded() {
        return this.argentumExtras$leftHanded;
    }

    @Override
    public void argentumExtras$setLeftHanded(boolean leftHanded) {
        this.argentumExtras$leftHanded = leftHanded;
    }

    @Inject(method = "setupAnimation", at = @At("HEAD"))
    private void argentumExtras$resetMainArmYaw(float walkAnimationProgress, float walkAnimationSpeed, float bob,
            float yaw, float pitch, float scale, Entity entity, CallbackInfo ci) {
        if (this.argentumExtras$leftHanded) this.leftArm.rotationY = 0.0F;
    }

    @ModifyExpressionValue(method = "setupAnimation",
            at = {
                    @At(value = "FIELD", slice = "holding", opcode = Opcodes.GETFIELD,
                            target = "Lnet/minecraft/client/render/model/entity/HumanoidModel;rightArm:Lnet/minecraft/client/render/model/ModelPart;"),
                    @At(value = "FIELD", slice = "swinging", opcode = Opcodes.GETFIELD,
                            target = "Lnet/minecraft/client/render/model/entity/HumanoidModel;rightArm:Lnet/minecraft/client/render/model/ModelPart;")
            },
            slice = {
                    @Slice(id = "holding",
                            from = @At(value = "FIELD", opcode = Opcodes.GETFIELD,
                                    target = "Lnet/minecraft/client/render/model/entity/HumanoidModel;itemInRightHand:I"),
                            to = @At(value = "CONSTANT", args = "floatValue=-9990.0F")),
                    @Slice(id = "swinging",
                            from = @At(value = "CONSTANT", args = "floatValue=0.75F"),
                            to = @At(value = "CONSTANT", args = "floatValue=-0.4F"))
            },
            require = 8)
    private ModelPart argentumExtras$useMainArm(ModelPart arm) {
        return this.argentumExtras$leftHanded ? this.leftArm : arm;
    }

    @ModifyExpressionValue(method = "setupAnimation",
            at = {
                    @At(value = "FIELD", slice = "holding", opcode = Opcodes.GETFIELD,
                            target = "Lnet/minecraft/client/render/model/entity/HumanoidModel;leftArm:Lnet/minecraft/client/render/model/ModelPart;"),
                    @At(value = "FIELD", slice = "swinging", ordinal = 3, opcode = Opcodes.GETFIELD,
                            target = "Lnet/minecraft/client/render/model/entity/HumanoidModel;leftArm:Lnet/minecraft/client/render/model/ModelPart;")
            },
            slice = {
                    @Slice(id = "holding",
                            from = @At(value = "FIELD", opcode = Opcodes.GETFIELD,
                                    target = "Lnet/minecraft/client/render/model/entity/HumanoidModel;itemInRightHand:I"),
                            to = @At(value = "CONSTANT", args = "floatValue=-9990.0F")),
                    @Slice(id = "swinging",
                            from = @At(value = "CONSTANT", args = "floatValue=-9990.0F"),
                            to = @At(value = "CONSTANT", args = "floatValue=0.75F"))
            },
            require = 2)
    private ModelPart argentumExtras$useOffArm(ModelPart arm) {
        return this.argentumExtras$leftHanded ? this.rightArm : arm;
    }

    @ModifyExpressionValue(method = "setupAnimation",
            at = {
                    @At(value = "CONSTANT", args = "floatValue=-0.5235988F"),
                    @At(value = "CONSTANT", args = "floatValue=0.2F"),
                    @At(value = "CONSTANT", args = "floatValue=-0.4F"),
                    @At(value = "FIELD", target = "Lnet/minecraft/client/render/model/ModelPart;rotationY:F",
                            opcode = Opcodes.GETFIELD, ordinal = 8)
            },
            require = 4)
    private float argentumExtras$mirrorArmAngle(float angle) {
        return this.argentumExtras$leftHanded ? -angle : angle;
    }

    @Inject(method = "setupAnimation", at = @At("RETURN"))
    private void argentumExtras$mirrorBowAim(float walkAnimationProgress, float walkAnimationSpeed, float bob,
            float yaw, float pitch, float scale, Entity entity, CallbackInfo ci) {
        if (this.argentumExtras$leftHanded && this.aimingBow) {
            this.rightArm.rotationY -= 0.4F;
            this.leftArm.rotationY -= 0.4F;
        }
    }

    @Inject(method = "copyPropertiesFrom", at = @At("RETURN"))
    private void argentumExtras$copyLeftHanded(Model model, CallbackInfo ci) {
        if (model instanceof LeftHandedModel other) {
            this.argentumExtras$leftHanded = other.argentumExtras$isLeftHanded();
        }
    }

    @ModifyExpressionValue(method = "translateRightArm",
            at = @At(value = "FIELD", opcode = Opcodes.GETFIELD,
                    target = "Lnet/minecraft/client/render/model/entity/HumanoidModel;rightArm:Lnet/minecraft/client/render/model/ModelPart;"))
    private ModelPart argentumExtras$translateMainArm(ModelPart arm) {
        return this.argentumExtras$leftHanded ? this.leftArm : arm;
    }
}
