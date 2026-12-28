package dev.rdh.argentum.impl.render.terrain;

import org.embeddedt.embeddium.impl.gl.device.CommandList;
import org.embeddedt.embeddium.impl.gl.device.RenderDevice;
import org.embeddedt.embeddium.impl.gl.shader.GlProgram;
import org.embeddedt.embeddium.impl.render.chunk.DefaultChunkRenderer;
import org.embeddedt.embeddium.impl.render.chunk.RenderPassConfiguration;
import org.embeddedt.embeddium.impl.render.chunk.RenderSection;
import org.embeddedt.embeddium.impl.render.chunk.RenderSectionManager;
import org.embeddedt.embeddium.impl.render.chunk.compile.ChunkBuildOutput;
import org.embeddedt.embeddium.impl.render.chunk.data.BuiltRenderSectionData;
import org.embeddedt.embeddium.impl.render.chunk.fog.FogService;
import org.embeddedt.embeddium.impl.render.chunk.compile.tasks.ChunkBuilderTask;
import org.embeddedt.embeddium.impl.render.chunk.occlusion.AsyncOcclusionMode;
import org.embeddedt.embeddium.impl.render.chunk.lists.SectionTicker;
import org.embeddedt.embeddium.impl.render.chunk.sprite.GenericSectionSpriteTicker;
import org.embeddedt.embeddium.impl.render.chunk.shader.ChunkFogMode;
import org.embeddedt.embeddium.impl.render.chunk.shader.ChunkShaderInterface;
import org.embeddedt.embeddium.impl.render.chunk.shader.ChunkShaderComponent;
import org.embeddedt.embeddium.impl.render.chunk.shader.ChunkShaderOptions;
import org.embeddedt.embeddium.impl.render.chunk.shader.ChunkShaderTextureSlot;
import org.embeddedt.embeddium.impl.render.chunk.terrain.sampling.TerrainSampling;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.ChunkVertexType;
import org.embeddedt.embeddium.impl.render.viewport.Viewport;
import org.embeddedt.embeddium.impl.util.PositionUtil;
import org.embeddedt.embeddium.impl.util.position.SectionPos;
import org.jetbrains.annotations.Nullable;
import dev.rdh.argentum.api.render.terrain.TerrainDrawTarget;
import dev.rdh.argentum.impl.Argentum;
import dev.rdh.argentum.impl.ext.ItemFrameEntityExtension;
import dev.rdh.argentum.impl.render.ArgentumGlStateService;
import dev.rdh.argentum.impl.render.blockentity.BakedItemFrames;
import dev.rdh.argentum.impl.render.blockentity.SlotSheet;
import dev.rdh.argentum.impl.render.terrain.compile.ArgentumChunkBuildContext;
import dev.rdh.argentum.impl.render.terrain.compile.PrimitiveBuiltRenderSectionData;
import dev.rdh.argentum.impl.render.terrain.compile.task.ChunkBuilderMeshingTask;
import dev.rdh.argentum.impl.render.terrain.fog.ArgentumFogService;
import dev.rdh.argentum.impl.world.cloned.ChunkRenderContext;
import dev.rdh.argentum.impl.world.cloned.ClonedChunkSectionCache;

import net.minecraft.client.Minecraft;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.util.math.BlockPos;
import net.minecraft.client.render.texture.TextureAtlasSprite;
import net.minecraft.world.World;

import java.util.List;

public class ArgentumRenderSectionManager extends RenderSectionManager {
    private final World world;
    private final ClonedChunkSectionCache sectionCache;
    private boolean deferringRebuild;
    private boolean playerEdit;
    private boolean movingBlockChange;
    private boolean awaitingRenderList;

    public ArgentumRenderSectionManager(RenderPassConfiguration<?> configuration, World world, int renderDistance, CommandList commandList, int minSection, int maxSection, int requestedThreads, boolean hasShadowPass, ChunkProgramCache programs) {
        super(configuration, () -> new ArgentumChunkBuildContext(configuration), (device, config) -> createChunkRenderer(device, config, programs), renderDistance, commandList, minSection, maxSection, requestedThreads, hasShadowPass);
        this.world = world;
        this.sectionCache = new ClonedChunkSectionCache(world);
    }

    private static DefaultChunkRenderer createChunkRenderer(RenderDevice device, RenderPassConfiguration<?> configuration, ChunkProgramCache programs) {
        TerrainDrawTarget target = Minecraft.getInstance().argentum$getTerrainDrawTarget();
        return target != null && target.vertexType() != null
                ? new TargetChunkRenderer(device, configuration, target)
                : new ChunkRenderer(device, configuration, programs);
    }

    public static ArgentumRenderSectionManager create(ChunkVertexType vertexType, boolean separateCutout, boolean hasShadowPass, World world, int renderDistance, CommandList commandList, ChunkProgramCache programs) {
        int maxSection = world.getHeight() / 16;
        return new ArgentumRenderSectionManager(RenderPassConfigurationBuilder.build(vertexType,
                Argentum.CONFIG.translucencySorting, Argentum.CONFIG.chunkFadeInDuration, separateCutout), world, renderDistance, commandList,
                0, maxSection,
                Argentum.CONFIG.chunkBuilderThreads, hasShadowPass, programs
        );
    }

    @Override
    public boolean isInShadowPass() {
        return this.hasShadowPass() && Minecraft.getInstance().argentum$getTerrainDrawTarget().isShadowPass();
    }

    @Override
    protected AsyncOcclusionMode getAsyncOcclusionMode() {
        return Argentum.CONFIG.asyncOcclusion;
    }

    @Override
    protected @Nullable SectionTicker createSectionTicker() {
        return new GenericSectionSpriteTicker<>(TextureAtlasSprite::argentum$markActive);
    }

	@Override
    protected boolean useFogOcclusion() {
        return Argentum.CONFIG.fogCulling && GlStateManager.FOG.end >= 16.0F;
    }

    @Override
    protected boolean useRasterOcclusionCulling() {
        return Argentum.CONFIG.rasterCulling;
    }

    @Override
    public FogService getFogService() {
        return ArgentumFogService.INSTANCE;
    }

    @Override
    protected boolean shouldUseOcclusionCulling(Viewport positionedViewport, boolean spectator) {
        var camBlockPos = positionedViewport.getBlockCoord();

        var block = this.world.getBlockState(new BlockPos(camBlockPos.x(), camBlockPos.y(), camBlockPos.z())).getBlock();

		return !spectator || !block.isSolidRender();
    }

    @Override
    protected boolean updateSectionInfo(RenderSection render, @Nullable BuiltRenderSectionData info) {
        BuiltRenderSectionData previous = render.getBuiltContext();
        boolean changed = super.updateSectionInfo(render, info);
        if (changed) {
            if (previous != null && info != null && (info.getVisualBitmaskForSection() & ~previous.getVisualBitmaskForSection()) != 0) {
                this.awaitingRenderList = true;
            }
            if (previous instanceof PrimitiveBuiltRenderSectionData data) {
                data.slots.forEach(SlotSheet.Entry::release);
                for (BakedItemFrames.Baked frame : data.frames) {
                    ItemFrameEntityExtension entity = (ItemFrameEntityExtension)frame.entity();
                    if (entity.argentum$getBakedFrame() == frame.state()) entity.argentum$setBakedFrame(BakedItemFrames.NONE);
                }
            }
            if (info instanceof PrimitiveBuiltRenderSectionData data) {
                for (SlotSheet.Entry entry : data.slots) {
                    if (!entry.acquire()) this.scheduleRebuild(render.getChunkX(), render.getChunkY(), render.getChunkZ(), false);
                }
                for (BakedItemFrames.Baked frame : data.frames) {
                    ((ItemFrameEntityExtension)frame.entity()).argentum$setBakedFrame(frame.state());
                }
            }
        }
        return changed;
    }

    @Override
    public void update(Viewport positionedViewport, int frame, boolean spectator) {
        super.update(positionedViewport, frame, spectator);
        if (this.awaitingRenderList && this.needsUpdate()) {
            // after a shadow pass the first call makes no list, so sections uploaded since then are missing from it
            this.finishAllGraphUpdates();
            super.update(positionedViewport, frame, spectator);
        }
        this.awaitRenderList();
    }

    @Override
    public void updateForShadowPass(Viewport playerViewport, Viewport shadowViewport, int frame, boolean spectator) {
        super.updateForShadowPass(playerViewport, shadowViewport, frame, spectator);
        this.awaitRenderList();
    }

    /**
     * Render lists only hold the kinds of visuals a section had when they were made. A section that gains its first
     * block entity or geometry would miss them for a frame, so this waits for the new list.
     */
    private void awaitRenderList() {
        if (this.awaitingRenderList && !this.needsUpdate()) {
            this.awaitingRenderList = false;
            this.finishAllGraphUpdates();
        }
    }

    @Override
    protected boolean isSectionVisuallyEmpty(int x, int y, int z) {
        return ChunkRenderContext.isSectionEmpty(this.world, x, y, z);
    }

    @Override
    protected @Nullable ChunkBuilderTask<ChunkBuildOutput> createRebuildTask(RenderSection render, int frame) {
        ChunkRenderContext context = ChunkRenderContext.prepare(this.world,
                new SectionPos(render.getChunkX(), render.getChunkY(), render.getChunkZ()), this.sectionCache
        );
        if (context == null) {
            return null;
        }

        return new ChunkBuilderMeshingTask(render, context, frame, this.cameraPosition, this.useRasterOcclusionCulling());
    }

    @Override
    protected void scheduleSectionForRebuild(int x, int y, int z, boolean important) {
        this.sectionCache.invalidate(x, y, z);
        super.scheduleSectionForRebuild(x, y, z, important || this.playerEdit);
    }

    @Override
    protected void invalidateCachedSectionData(RenderSection section) {
        this.sectionCache.invalidate(section.getChunkX(), section.getChunkY(), section.getChunkZ());
    }

    public void scheduleDeferredRebuild(int x, int y, int z) {
        this.deferringRebuild = true;
        try {
            this.scheduleRebuild(x, y, z, false);
        } finally {
            this.deferringRebuild = false;
        }
    }

    public void setPlayerEdit(boolean playerEdit) {
        this.playerEdit = playerEdit;
    }

    /**
     * Rebuilds the section in this frame if it is the camera's own or one next to it. A moving block is drawn
     * by its block entity and is missing from the terrain mesh, so a mesh that comes a frame later leaves a frame
     * without the block.
     */
    public void scheduleMovingBlockRebuild(int x, int y, int z) {
        boolean near = Math.abs(x - PositionUtil.posToSectionCoord(this.cameraPosition.x)) <= 1
                && Math.abs(y - PositionUtil.posToSectionCoord(this.cameraPosition.y)) <= 1
                && Math.abs(z - PositionUtil.posToSectionCoord(this.cameraPosition.z)) <= 1;
        this.movingBlockChange = true;
        try {
            this.scheduleRebuild(x, y, z, near);
        } finally {
            this.movingBlockChange = false;
        }
    }

    @Override
    protected boolean allowImportantRebuilds() {
        return (this.playerEdit || this.movingBlockChange || !Argentum.CONFIG.deferChunkUpdates) && !this.deferringRebuild;
    }

    @Override
    protected boolean isDebugInfoShown() {
        return Minecraft.getInstance().options.debugEnabled;
    }

    private static class ChunkRenderer extends DefaultChunkRenderer {
        private final ChunkProgramCache cache;

        public ChunkRenderer(RenderDevice device, RenderPassConfiguration<?> renderPassConfiguration, ChunkProgramCache cache) {
            super(device, renderPassConfiguration, ArgentumFogService.INSTANCE, ArgentumGlStateService.INSTANCE);
            this.cache = cache;
            renderPassConfiguration.getAllKnownRenderPasses().forEach(pass -> {
                for (ChunkFogMode fogMode : ChunkFogMode.values()) {
                    this.compileProgram(new ChunkShaderOptions(List.of(fogMode), pass, renderPassConfiguration.terrainSampling()));
                }
            });
        }

        @Override
        protected GlProgram<ChunkShaderInterface> createShader(String path, ChunkShaderOptions options) {
            GlProgram<ChunkShaderInterface> shared = this.cache.get(path, options, o -> super.createShader(path, o));
            return new GlProgram<>(shared.handle(), _ -> shared.getInterface()) {
                @Override
                protected void destroyInternal() {}
            };
        }

        @Override
        protected GlProgram<ChunkShaderInterface> compileProgram(ChunkShaderOptions options) {
            TerrainSampling sampling = RenderPassConfigurationBuilder.samplingFor(options.pass(), options.sampling());
            return super.compileProgram(sampling == options.sampling() ? options
                    : new ChunkShaderOptions(options.components(), options.pass(), sampling));
        }

        @Override
        protected List<ChunkShaderComponent.Factory<?>> getShaderComponents() {
            return List.of(ArgentumFogService.INSTANCE.getTerrainFogMode());
        }

        @Override
        protected boolean useBlockFaceCulling() {
            return Argentum.CONFIG.blockFaceCulling;
        }

        @Override
        protected void configureShaderInterface(ChunkShaderInterface shader) {
            shader.setTextureSlot(ChunkShaderTextureSlot.BLOCK, 0);
            shader.setTextureSlot(ChunkShaderTextureSlot.LIGHT, 1);
            shader.setTextureSlot(ChunkShaderTextureSlot.ATLAS_EDGE_MASK, RenderPassConfigurationBuilder.ATLAS_EDGE_MASK_TEXTURE_UNIT);
        }
    }
}
