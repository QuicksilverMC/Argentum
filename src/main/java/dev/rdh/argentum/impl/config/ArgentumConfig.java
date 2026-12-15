package dev.rdh.argentum.impl.config;

import org.embeddedt.embeddium.impl.render.chunk.occlusion.AsyncOcclusionMode;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.ChunkMeshFormats;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.ChunkVertexType;
import org.lwjgl.system.Platform;

import dev.rdh.argentum.impl.Argentum;
import dev.rdh.argentum.impl.render.terrain.fog.ArgentumFogService.FogShape;

public class ArgentumConfig {
    public int chunkBuilderThreads = 0;
    public boolean deferChunkUpdates = true;
    public AsyncOcclusionMode asyncOcclusion = AsyncOcclusionMode.EVERYTHING;
    public boolean fogCulling = true;
    public boolean entityCulling = true;
    public boolean entityInstancing = true;
    public boolean bakeBlockEntities = true;
    public boolean nameTagBatching = true;
    public int entityOcclusionIntervalMs = 50;
    public boolean particleCulling = true;
    public boolean fastParticles = true;
    public boolean blockFaceCulling = true;
    public boolean rasterCulling = false;
    public boolean translucencySorting = true;
    public boolean renderPassOptimization = true;
    public boolean animateOnlyVisibleTextures = true;
    public int chunkFadeInDuration = 0;
    public FogShape fogShape = FogShape.SPHERICAL;
    public boolean useSkyFog = false;
    public boolean blendLowerSky = true;
    public boolean rgssTextureFiltering = false;
    public boolean fasterClouds = true;
    public boolean defaultClouds = false;
    public boolean fasterWeather = true;
    public boolean fasterEndPortals = true;
    public int cpuRenderAheadLimit = 3;
    public int biomeBlendRadius = 3;
    public boolean safeChunkEdges = false;
    public VertexFormat vertexFormat = VertexFormat.COMPACT;
    public boolean checkGlErrors = false;
    public boolean fontBatching = true;
    public boolean guiItemAtlas = true;
    public boolean directRendering = false;
    public boolean greedyRenderThread = false;
    public boolean explicitVsyncOption = true; // file only
    public FullscreenMode fullscreenMode = FullscreenMode.BORDERLESS;
    public int fullscreenWidth = 0; // 0 = desktop mode
    public int fullscreenHeight = 0;
    public int fullscreenRefreshRate = 0;

	public void validate() {
        this.chunkBuilderThreads = Math.max(0, this.chunkBuilderThreads);
        this.entityOcclusionIntervalMs = Math.max(0, this.entityOcclusionIntervalMs);
        this.chunkFadeInDuration = Math.clamp(this.chunkFadeInDuration, 0, 2000);
        this.cpuRenderAheadLimit = Math.clamp(this.cpuRenderAheadLimit, 0, 9);
        this.biomeBlendRadius = Math.clamp(this.biomeBlendRadius, 0, 14);
        if (this.asyncOcclusion == null) {
            this.asyncOcclusion = AsyncOcclusionMode.EVERYTHING;
        }
        if (this.fogShape == null) {
            this.fogShape = FogShape.SPHERICAL;
        }
        if (this.vertexFormat == null) {
            this.vertexFormat = VertexFormat.COMPACT;
        }
        if (this.fullscreenMode == null) {
            this.fullscreenMode = FullscreenMode.BORDERLESS;
        }
    }

    public enum VertexFormat {
        VANILLA(ChunkMeshFormats.VANILLA_LIKE),
        COMPACT(ChunkMeshFormats.COMPACT),
        QUAD_RELATIVE(ChunkMeshFormats.QUAD_RELATIVE);

        public final ChunkVertexType type;

        VertexFormat(ChunkVertexType type) {
            this.type = type;
        }

        public VertexFormat fallback() {
            if (this == QUAD_RELATIVE && !Argentum.quadRelativeSupported()) {
                return COMPACT;
            } else {
                return this;
            }
        }
    }

    public enum FullscreenMode {
        BORDERLESS,
        OVERHANG,
        EXCLUSIVE;

        public FullscreenMode fallback() {
            return this == OVERHANG && Platform.get() != Platform.WINDOWS ? BORDERLESS : this;
        }
    }
}
