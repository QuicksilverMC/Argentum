package dev.rdh.cera.mixin.shaders;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.rdh.cera.modules.shaders.ShaderRender;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(targets = "dev.rdh.argentum.impl.render.particle.ParticleCaptureBuffer", remap = false)
abstract class ParticleCaptureBrightnessMixin {
    // Only the captured vertex writer reads this field; a wildcard avoids mapping its inherited method name.
    @ModifyExpressionValue(method = "*", at = @At(value = "FIELD", target = "Ldev/rdh/argentum/impl/render/particle/ParticleCaptureBuffer;light:I", opcode = Opcodes.GETFIELD, remap = false), remap = false)
    private int cera$fullBrightParticleLight(int light) {
        return ShaderRender.isManaged() ? 0x00F000F0 : light;
    }
}
