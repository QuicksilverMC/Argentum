package dev.rdh.cera.mixin.shaders;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.sugar.Local;
import com.ventooth.swansong.shader.ShaderEntityData;
import dev.rdh.argentum.impl.render.terrain.compile.PrimitiveBuiltRenderSectionData;
import dev.rdh.argentum.impl.render.terrain.compile.pipeline.FastBlockRenderer;
import dev.rdh.argentum.impl.world.cloned.ChunkRenderContext;
import net.minecraft.block.state.BlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.block.BlockLayer;
import net.minecraft.util.math.BlockPos;
import org.embeddedt.embeddium.impl.model.quad.BakedQuadView;
import org.embeddedt.embeddium.impl.render.chunk.compile.ChunkBuildBuffers;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = FastBlockRenderer.class, remap = false)
abstract class FastBlockRendererMixin {
    @WrapMethod(method = "render")
    private void cera$blockContext(BlockState state,
                                   BlockPos pos,
                                   ChunkRenderContext world,
                                   BlockLayer layer,
                                   ChunkBuildBuffers buffers,
                                   PrimitiveBuiltRenderSectionData renderData,
                                   Operation<Void> original) {
        if (!Minecraft.getInstance().cera$getShaderEngine().pushBlock(state)) {
            original.call(state, pos, world, layer, buffers, renderData);
            return;
        }
        try {
            original.call(state, pos, world, layer, buffers, renderData);
        } finally {
            ShaderEntityData.get().popEntity();
        }
    }

    @ModifyExpressionValue(method = "writeQuad", at = @At(value = "INVOKE", target = "Lorg/embeddedt/embeddium/impl/model/quad/BakedQuadView;getColor(I)I"))
    private int cera$removeBakedFaceShade(int color, @Local(argsOnly = true) BakedQuadView quad) {
        var engine = Minecraft.getInstance().cera$getShaderEngine();
        if (!engine.isInitializedImpl() || engine.state().blockLightLevel(0.6F) != 1F) return color;
        int shade = cera$uniformVanillaShade(quad);
        if (shade < 0 || (color & 0xFFFFFF) != shade) return color;
        return color | 0xFFFFFF;
    }

    @Unique
    private static int cera$uniformVanillaShade(BakedQuadView quad) {
        int rgb = quad.getColor(0) & 0xFFFFFF;
        if (rgb != 0x7F7F7F && rgb != 0x999999 && rgb != 0xCCCCCC) return -1;
        for (int i = 1; i < 4; i++) if ((quad.getColor(i) & 0xFFFFFF) != rgb) return -1;
        return rgb;
    }
}
