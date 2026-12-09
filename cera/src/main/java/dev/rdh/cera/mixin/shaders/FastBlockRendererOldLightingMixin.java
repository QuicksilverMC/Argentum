package dev.rdh.cera.mixin.shaders;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.rdh.argentum.impl.render.terrain.compile.pipeline.FastBlockRenderer;
import net.minecraft.client.Minecraft;
import org.embeddedt.embeddium.impl.model.quad.BakedQuadView;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = FastBlockRenderer.class, remap = false)
abstract class FastBlockRendererOldLightingMixin {
    @ModifyExpressionValue(method = "writeQuad", at = @At(value = "INVOKE", target = "Lorg/embeddedt/embeddium/impl/model/quad/BakedQuadView;getColor(I)I", remap = false), remap = false)
    private int cera$removeBakedFaceShade(int color, @Local(argsOnly = true) BakedQuadView quad) {
        var engine = Minecraft.getInstance().cera$getShaderEngine();
        if (engine == null || !engine.isInitializedImpl() || engine.state() == null
                || Float.compare(engine.state().blockLightLevel(0.6F), 1F) != 0) return color;
        int shade = cera$uniformVanillaShade(quad);
        if (shade < 0 || (color & 0xFFFFFF) != shade) return color;
        return (color & 0xFF000000) | 0xFFFFFF;
    }

    @Unique
    private static int cera$uniformVanillaShade(BakedQuadView quad) {
        int rgb = quad.getColor(0) & 0xFFFFFF;
        if (rgb != 0x7F7F7F && rgb != 0x999999 && rgb != 0xCCCCCC) return -1;
        for (int i = 1; i < 4; i++) if ((quad.getColor(i) & 0xFFFFFF) != rgb) return -1;
        return rgb;
    }
}
