package dev.rdh.argentum.impl.render.terrain;

import it.unimi.dsi.fastutil.objects.Reference2ReferenceOpenHashMap;
import org.embeddedt.embeddium.impl.render.chunk.RenderPassConfiguration;
import org.embeddedt.embeddium.impl.render.chunk.compile.sorting.QuadPrimitiveType;
import org.embeddedt.embeddium.impl.render.chunk.terrain.TerrainRenderPass;
import org.embeddedt.embeddium.impl.render.chunk.terrain.TerrainRenderPass.PipelineState;
import org.embeddedt.embeddium.impl.render.chunk.terrain.material.Material;
import org.embeddedt.embeddium.impl.render.chunk.terrain.material.parameters.AlphaCutoffParameter;
import org.embeddedt.embeddium.impl.render.chunk.terrain.sampling.AtlasEdgeMask;
import org.embeddedt.embeddium.impl.render.chunk.terrain.sampling.TerrainSampling;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.ChunkVertexType;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL33C;
import dev.rdh.argentum.impl.Argentum;
import dev.rdh.argentum.impl.render.ArgentumGlStateService;
import dev.rdh.argentum.impl.render.blockentity.BakedBlockEntities;
import dev.rdh.argentum.impl.render.blockentity.SlotSheet;

import net.minecraft.client.Minecraft;
import net.minecraft.client.render.block.BlockLayer;
import net.minecraft.client.render.platform.GLX;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.client.render.texture.TextureAtlas;
import net.minecraft.client.render.texture.TextureManager;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class RenderPassConfigurationBuilder {
    public static final Object DECAL = new Object();
    public static final Object BLENDED_DECAL = new Object();
    public static final Object UNMIPPED_SOLID = new Object();
    public static final Object[] MAP_PAGES = new Object[BakedBlockEntities.MAX_MAP_PAGES];
    private static final String MAP_PAGE_DEFINE = "ARGENTUM_MAP_PAGE";
    static final int ATLAS_EDGE_MASK_TEXTURE_UNIT = 2;

    private static int linearAtlasSampler;

    static {
        Arrays.setAll(MAP_PAGES, page -> new Object());
    }

    private static int getLinearAtlasSampler() {
        if (linearAtlasSampler == 0) {
            int sampler = GL33C.glGenSamplers();
            GL33C.glSamplerParameteri(sampler, GL33C.GL_TEXTURE_MIN_FILTER, GL33C.GL_LINEAR_MIPMAP_LINEAR);
            GL33C.glSamplerParameteri(sampler, GL33C.GL_TEXTURE_MAG_FILTER, GL33C.GL_LINEAR);
            GL33C.glSamplerParameteri(sampler, GL33C.GL_TEXTURE_WRAP_S, GL33C.GL_CLAMP_TO_EDGE);
            GL33C.glSamplerParameteri(sampler, GL33C.GL_TEXTURE_WRAP_T, GL33C.GL_CLAMP_TO_EDGE);
            linearAtlasSampler = sampler;
        }
        return linearAtlasSampler;
    }

    private static PipelineState withEdgeMask(PipelineState base, @Nullable AtlasEdgeMask edgeMask) {
        if (edgeMask == null) {
            return base;
        }
        return new PipelineState() {
            @Override
            public void setup() {
                base.setup();
                GL33C.glBindSampler(0, getLinearAtlasSampler());
                int previous = ArgentumGlStateService.INSTANCE.activateTextureUnit(GLX.GL_TEXTURE0 + ATLAS_EDGE_MASK_TEXTURE_UNIT);
                GlStateManager.bindTexture(edgeMask.handle());
                edgeMask.upload();
                GL33C.glBindSampler(ATLAS_EDGE_MASK_TEXTURE_UNIT, 0);
                ArgentumGlStateService.INSTANCE.activateTextureUnit(previous);
            }

            @Override
            public void clear() {
                GL33C.glBindSampler(0, 0);
                ArgentumGlStateService.INSTANCE.bindTexture(ATLAS_EDGE_MASK_TEXTURE_UNIT, GL11.GL_TEXTURE_2D, 0);
                base.clear();
            }
        };
    }

    private static PipelineState mapPage(int page, boolean filtered) {
        return new PipelineState() {
            @Override
            public void setup() {
                GlStateManager.disableAlphaTest();
                GlStateManager.enablePolygonOffset();
                GlStateManager.polygonOffset(-1.0F, -1.0F);
                SlotSheet maps = Minecraft.getInstance().getBlocksAtlas().argentum$getMaps();
                GlStateManager.bindTexture(maps == null ? 0 : maps.pageTexture(page));
                if (filtered) GL33C.glBindSampler(0, getLinearAtlasSampler());
            }

            @Override
            public void clear() {
                if (filtered) GL33C.glBindSampler(0, 0);
                Minecraft.getInstance().getTextureManager().bind(TextureAtlas.BLOCKS_LOCATION);
                GlStateManager.disablePolygonOffset();
                GlStateManager.enableAlphaTest();
            }
        };
    }

    public static TerrainSampling samplingFor(TerrainRenderPass pass, TerrainSampling sampling) {
        if (!pass.extraDefines().containsKey(MAP_PAGE_DEFINE) || !(sampling instanceof TerrainSampling.EdgeMasked masked)) {
            return sampling;
        }
        int size = BakedBlockEntities.MAP_PAGE_SIZE;
        return new TerrainSampling.Padded(masked.filter(), size, size, size);
    }

    private static TerrainSampling createTerrainSampling(boolean allowFiltering) {
        if (!allowFiltering || !Argentum.CONFIG.rgssTextureFiltering || !Argentum.rgssFilteringSupported()) {
            return TerrainSampling.NATIVE;
        }
        TextureAtlas atlas = Minecraft.getInstance().getBlocksAtlas();
        AtlasEdgeMask mask = AtlasEdgeMask.create(
                atlas.argentum$getWidth(),
                atlas.argentum$getHeight(),
                atlas.argentum$getMipLevel(),
                atlas.argentum$getSpriteRects()
        );
        return mask != null ? new TerrainSampling.EdgeMasked(TerrainSampling.Filter.RGSS, mask) : TerrainSampling.NATIVE;
    }

    private static final TerrainRenderPass.PipelineState DISABLE_BLEND_PIPELINE_STATE = new PipelineState() {
        @Override
        public void setup() {
            GlStateManager.disableAlphaTest();
        }

        @Override
        public void clear() {
            GlStateManager.enableAlphaTest();
        }
    };

    private static final TerrainRenderPass.PipelineState DECAL_PIPELINE_STATE = new PipelineState() {
        @Override
        public void setup() {
            GlStateManager.disableAlphaTest();
            GlStateManager.enablePolygonOffset();
            GlStateManager.polygonOffset(-1.0F, -1.0F);
            TextureManager textureManager = Minecraft.getInstance().getTextureManager();
            textureManager.bind(TextureAtlas.BLOCKS_LOCATION);
            textureManager.get(TextureAtlas.BLOCKS_LOCATION).pushFilter(false, false);
        }

        @Override
        public void clear() {
            Minecraft.getInstance().getTextureManager().get(TextureAtlas.BLOCKS_LOCATION).popFilter();
            GlStateManager.disablePolygonOffset();
            GlStateManager.enableAlphaTest();
        }
    };

    private static final TerrainRenderPass.PipelineState UNMIPPED_PIPELINE_STATE = new PipelineState() {
        @Override
        public void setup() {
            GlStateManager.disableAlphaTest();
            TextureManager textureManager = Minecraft.getInstance().getTextureManager();
            textureManager.bind(TextureAtlas.BLOCKS_LOCATION);
            textureManager.get(TextureAtlas.BLOCKS_LOCATION).pushFilter(false, false);
        }

        @Override
        public void clear() {
            Minecraft.getInstance().getTextureManager().get(TextureAtlas.BLOCKS_LOCATION).popFilter();
            GlStateManager.enableAlphaTest();
        }
    };

    private static TerrainRenderPass.TerrainRenderPassBuilder builderForRenderType(PipelineState pipelineState, ChunkVertexType vertexType, Map<String, String> extraDefines) {
        var builder = TerrainRenderPass.builder();
        builder.pipelineState(pipelineState);
        builder.vertexType(vertexType).primitiveType(QuadPrimitiveType.TRIANGULATED).extraDefines(extraDefines);
        return builder;
    }

    public static RenderPassConfiguration<?> build(ChunkVertexType vertexType, boolean translucencySorting, int chunkFadeInDuration, boolean separateCutout) {
        TerrainSampling sampling = createTerrainSampling(!separateCutout);
        AtlasEdgeMask edgeMask = sampling instanceof TerrainSampling.EdgeMasked masked ? masked.mask() : null;
        PipelineState opaqueState = withEdgeMask(DISABLE_BLEND_PIPELINE_STATE, edgeMask);
        PipelineState decalState = withEdgeMask(DECAL_PIPELINE_STATE, edgeMask);
        PipelineState translucentState = withEdgeMask(PipelineState.DEFAULT, edgeMask);

        Map<String, String> extraDefines = chunkFadeInDuration > 0
                ? Map.of("CHUNK_FADE_IN_DURATION_MS", Integer.toString(chunkFadeInDuration))
                : Map.of();
        TerrainRenderPass solidPass = builderForRenderType(opaqueState, vertexType, extraDefines)
                .name("solid")
                .fragmentDiscard(false)
                .useReverseOrder(false)
                .build();
        TerrainRenderPass cutoutMippedPass = builderForRenderType(opaqueState, vertexType, extraDefines)
                .name("cutout_mipped")
                .fragmentDiscard(true)
                .useReverseOrder(false)
                .build();
        TerrainRenderPass cutoutPass = !separateCutout ? cutoutMippedPass : builderForRenderType(UNMIPPED_PIPELINE_STATE, vertexType, extraDefines)
                .name("cutout")
                .fragmentDiscard(true)
                .useReverseOrder(false)
                .build();
        TerrainRenderPass decalPass = builderForRenderType(decalState, vertexType, extraDefines)
                .name("decal")
                .fragmentDiscard(true)
                .useReverseOrder(false)
                .build();
        TerrainRenderPass translucentPass = builderForRenderType(translucentState, vertexType, extraDefines)
                .name("translucent")
                .fragmentDiscard(false)
                .useReverseOrder(true)
                .useTranslucencySorting(translucencySorting)
                .build();
        Material translucentMaterial = new Material(translucentPass, AlphaCutoffParameter.ZERO, true);
        Material solidMaterial = new Material(solidPass, AlphaCutoffParameter.ZERO, true);
        Material cutoutMippedMaterial = new Material(cutoutMippedPass, AlphaCutoffParameter.ONE_TENTH, true);
        Material cutoutMaterial = new Material(cutoutPass, AlphaCutoffParameter.ONE_TENTH, false);
        Material decalMaterial = new Material(decalPass, AlphaCutoffParameter.ONE_TENTH, false);

        Map<String, String> mapPageDefines = new HashMap<>(extraDefines);
        mapPageDefines.put(MAP_PAGE_DEFINE, "1");
        List<TerrainRenderPass> solidStage = new ArrayList<>(separateCutout
                ? List.of(solidPass, cutoutMippedPass, cutoutPass, decalPass)
                : List.of(solidPass, cutoutMippedPass, decalPass));
        Map<Object, Material> renderTypeToMaterialMap = new Reference2ReferenceOpenHashMap<>();
        for (int page = 0; page < MAP_PAGES.length; page++) {
            TerrainRenderPass mapPass = builderForRenderType(mapPage(page, edgeMask != null), vertexType, mapPageDefines)
                    .name("map_page_" + page)
                    .fragmentDiscard(true)
                    .useReverseOrder(false)
                    .build();
            solidStage.add(mapPass);
            renderTypeToMaterialMap.put(MAP_PAGES[page], new Material(mapPass, AlphaCutoffParameter.ONE_TENTH, false));
        }

        Map<Object, Collection<TerrainRenderPass>> vanillaRenderStages = new Reference2ReferenceOpenHashMap<>();
        vanillaRenderStages.put(BlockLayer.SOLID, List.copyOf(solidStage));
        vanillaRenderStages.put(BlockLayer.TRANSLUCENT, List.of(translucentPass));

        renderTypeToMaterialMap.put(BlockLayer.SOLID, solidMaterial);
        renderTypeToMaterialMap.put(BlockLayer.CUTOUT, cutoutMaterial);
        renderTypeToMaterialMap.put(BlockLayer.CUTOUT_MIPPED, cutoutMippedMaterial);
        renderTypeToMaterialMap.put(BlockLayer.TRANSLUCENT, translucentMaterial);
        renderTypeToMaterialMap.put(DECAL, decalMaterial);
        renderTypeToMaterialMap.put(BLENDED_DECAL, new Material(translucentPass, AlphaCutoffParameter.ZERO, false));
        renderTypeToMaterialMap.put(UNMIPPED_SOLID, new Material(solidPass, AlphaCutoffParameter.ZERO, false));

        return new RenderPassConfiguration<>(renderTypeToMaterialMap, vanillaRenderStages, solidMaterial, cutoutMippedMaterial, translucentMaterial, sampling);
    }
}
