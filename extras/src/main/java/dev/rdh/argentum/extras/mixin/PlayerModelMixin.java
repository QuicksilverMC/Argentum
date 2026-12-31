package dev.rdh.argentum.extras.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.rdh.argentum.extras.LeftHandedModel;
import net.minecraft.client.render.model.ModelPart;
import net.minecraft.client.render.model.entity.HumanoidModel;
import net.minecraft.client.render.model.entity.PlayerModel;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(PlayerModel.class)
public abstract class PlayerModelMixin extends HumanoidModel {
    @ModifyExpressionValue(method = "translateRightArm",
            at = @At(value = "FIELD", opcode = Opcodes.GETFIELD,
                    target = "Lnet/minecraft/client/render/model/entity/PlayerModel;rightArm:Lnet/minecraft/client/render/model/ModelPart;"),
            require = 4)
    private ModelPart argentumExtras$translateMainArm(ModelPart arm) {
        return ((LeftHandedModel) this).argentumExtras$isLeftHanded() ? this.leftArm : arm;
    }

    @ModifyExpressionValue(method = "translateRightArm",
            at = @At(value = "CONSTANT", args = "floatValue=1.0F"), require = 2)
    private float argentumExtras$mirrorThinArmOffset(float offset) {
        return ((LeftHandedModel) this).argentumExtras$isLeftHanded() ? -offset : offset;
    }
}
